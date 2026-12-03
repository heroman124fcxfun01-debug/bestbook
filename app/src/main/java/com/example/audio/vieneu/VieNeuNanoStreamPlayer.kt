package com.example.audio.vieneu

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.max

/**
 * Producer-Consumer 24 kHz PCM16 streaming player backed by [VieNeuNanoOnnxEngine].
 *
 * Supports:
 * - [playChapterQueue]: Continuous cross-paragraph playback for Book Reader using ONE persistent
 *   [AudioTrack] and a 6-chunk lookahead prefetch buffer across paragraph boundaries.
 *   Eliminates "đang tải / đang tạo" pauses between sentences and paragraphs.
 * - [playSentences] / [previewVoice]: Single-sample / preview playback in Settings & Studio.
 */
class VieNeuNanoStreamPlayer(private val appContext: Context) {

    data class ChapterParagraphItem(
        val paragraphIndex: Int,
        val sentences: List<String>,
        val startSentenceIndex: Int = 0,
        val voiceName: String,
        val speakerLabel: String,
        val speed: Float
    )

    private data class RenderedChunk(
        val sentenceIndex: Int,
        val sentenceText: String,
        val isFirstChunkOfSentence: Boolean,
        val pauseAfterMs: Int,
        val pcm16: ShortArray
    )

    private data class RenderedChapterChunk(
        val paragraphIndex: Int,
        val sentencesOfParagraph: List<String>,
        val sentenceIndex: Int,
        val sentenceText: String,
        val speakerLabel: String,
        val isFirstChunkOfSentence: Boolean,
        val isLastChunkOfParagraph: Boolean,
        val pauseAfterMs: Int,
        val pcm16: ShortArray
    )

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @Volatile
    private var engine: VieNeuNanoOnnxEngine? = null

    @Volatile
    private var activeJob: Job? = null

    @Volatile
    private var activeTrack: AudioTrack? = null

    private val cancelFlag = AtomicBoolean(false)

    fun stop() {
        cancelFlag.set(true)
        activeJob?.cancel()
        activeJob = null
        releaseTrackSafe()
    }

    fun releaseEngine() {
        stop()
        synchronized(this) {
            runCatching { engine?.close() }
            engine = null
        }
    }

    fun shutdown() {
        releaseEngine()
        scope.cancel()
    }

    /**
     * Continuously plays an entire chapter's remaining paragraphs on a SINGLE [AudioTrack]
     * locked at native 24 kHz Mono PCM16 with a 4x min-buffer ring and background prefetch queue
     * (up to 8 smart sub-chunks ahead) so transitions between clauses/sentences never stutter or crackle.
     */
    fun playChapterQueue(
        items: List<ChapterParagraphItem>,
        bookId: String? = null,
        steps: Int,
        cfg: Float = VieNeuNanoOnnxEngine.DEFAULT_CFG,
        clarityBoost: Boolean = true,
        sentencePauseMs: Int,
        interParagraphPauseMs: Int,
        onSynthesizingChanged: (Boolean) -> Unit,
        onItemStarted: (
            paragraphIndex: Int,
            sentencesOfParagraph: List<String>,
            sentenceIndex: Int,
            sentenceText: String,
            speakerLabel: String
        ) -> Unit,
        onChapterCompleted: () -> Unit,
        onError: (String) -> Unit
    ) {
        stop()
        if (items.isEmpty()) {
            onChapterCompleted()
            return
        }

        cancelFlag.set(false)

        activeJob = scope.launch {
            try {
                onSynthesizingChanged(true)
                val readyEngine = ensureEngineReady()
                if (!isActive || cancelFlag.get()) return@launch

                // Khóa tần số lấy mẫu gốc 24000 Hz và tạo sẵn bộ đệm khoảng lặng sạch (mảng số 0)
                val sampleRate = NATIVE_SAMPLE_RATE
                val clauseSilenceBuffer = ShortArray((sampleRate * VieNeuTextNormalizer.CLAUSE_PAUSE_MS) / 1000)
                val sentenceSilenceBuffer = ShortArray((sampleRate * VieNeuTextNormalizer.SENTENCE_PAUSE_MS) / 1000)
                val paragraphPause = max(
                    VieNeuTextNormalizer.SENTENCE_PAUSE_MS,
                    interParagraphPauseMs.coerceIn(300, 950)
                )
                val paragraphSilenceBuffer = ShortArray((sampleRate * paragraphPause) / 1000)

                val channel = Channel<RenderedChapterChunk>(capacity = CHAPTER_PREFETCH_CAPACITY)

                coroutineScope {
                    // Producer chạy ngầm trên Dispatchers.IO:
                    // Áp dụng "Sửa cách đọc" trên cửa sổ đệm nhỏ 1–2 câu trong RAM, giải phóng ngay sau khi đọc,
                    // đồng thời giữ nguyên 100% văn bản gốc để đồng bộ highlight trên màn hình đọc.
                    val producer = launch(Dispatchers.IO) {
                        val voiceCache = HashMap<String, VieNeuVoiceData>(4)
                        var pronunciationRevision = PronunciationDictionaryManager.currentRevision()
                        var pronunciationWindow = PronunciationDictionaryManager.createWindowForBook(appContext, bookId)
                        try {
                            for (item in items) {
                                if (!isActive || cancelFlag.get()) return@launch
                                if (item.sentences.isEmpty()) continue
                                val safeStart = item.startSentenceIndex.coerceIn(0, item.sentences.lastIndex)

                                val voiceData = voiceCache.getOrPut(item.voiceName) {
                                    VieNeuVoiceRepository.loadVoiceData(appContext, item.voiceName)
                                        ?: throw IllegalStateException(
                                            "Không tìm thấy dữ liệu giọng \"${item.voiceName}\"."
                                        )
                                }
                                // Khóa 10–12 bước Euler và noiseScale = 0.6f để giọng trong, chắc và ít nhiễu
                                val effectiveSteps = (voiceData.meta.preferredSteps ?: steps).coerceIn(
                                    VieNeuNanoOnnxEngine.OPTIMAL_MIN_STEPS,
                                    VieNeuNanoOnnxEngine.OPTIMAL_MAX_STEPS
                                )
                                val effectiveSway = computeSmoothSway(effectiveSteps)

                                for (sentIdx in safeStart until item.sentences.size) {
                                    if (!isActive || cancelFlag.get()) return@launch
                                    val rawSentence = item.sentences[sentIdx].trim()
                                    if (rawSentence.isEmpty()) continue

                                    // Tự động cập nhật quy tắc "Sửa cách đọc" nếu người dùng vừa thêm/sửa/xóa khi đang nghe
                                    val latestRev = PronunciationDictionaryManager.currentRevision()
                                    if (latestRev != pronunciationRevision) {
                                        pronunciationWindow.clear()
                                        pronunciationWindow = PronunciationDictionaryManager.createWindowForBook(appContext, bookId)
                                        pronunciationRevision = latestRev
                                    }

                                    // Biến đổi chỉ trên cửa sổ đệm 1–2 câu (không chạm vào chữ hiển thị gốc rawSentence)
                                    val spokenSentence = pronunciationWindow.consumeWithLookahead(
                                        paragraphIndex = item.paragraphIndex,
                                        sentences = item.sentences,
                                        sentenceIndex = sentIdx
                                    )
                                    if (spokenSentence.isBlank()) continue

                                    val smartChunks = buildSmartSubChunksForSentence(spokenSentence)
                                    if (smartChunks.isEmpty()) continue

                                    val isLastSentenceOfParagraph = sentIdx == item.sentences.lastIndex
                                    smartChunks.forEachIndexed { subIdx, subChunk ->
                                        if (!isActive || cancelFlag.get()) return@launch
                                        val seed = 42L + (item.paragraphIndex * 131L) + (sentIdx * 17L) + subIdx
                                        val pcm = readyEngine.synthesizeTextChunkPcm16(
                                            rawChunkText = subChunk.text,
                                            voice = voiceData,
                                            steps = effectiveSteps,
                                            cfg = cfg,
                                            sway = effectiveSway,
                                            speed = item.speed,
                                            seed = seed,
                                            clarityBoost = clarityBoost,
                                            noiseScale = VieNeuNanoOnnxEngine.DEFAULT_NOISE_SCALE,
                                            isCancelled = { !isActive || cancelFlag.get() }
                                        )
                                        if (!isActive || cancelFlag.get()) return@launch
                                        if (pcm.isNotEmpty()) {
                                            val isLastSub = subIdx == smartChunks.lastIndex
                                            channel.send(
                                                RenderedChapterChunk(
                                                    paragraphIndex = item.paragraphIndex,
                                                    sentencesOfParagraph = item.sentences,
                                                    sentenceIndex = sentIdx,
                                                    sentenceText = rawSentence,
                                                    speakerLabel = item.speakerLabel,
                                                    isFirstChunkOfSentence = subIdx == 0,
                                                    isLastChunkOfParagraph = isLastSentenceOfParagraph && isLastSub,
                                                    pauseAfterMs = subChunk.pauseAfterMs,
                                                    pcm16 = pcm
                                                )
                                            )
                                        }
                                    }
                                }
                            }
                        } catch (t: Throwable) {
                            channel.close(t)
                            return@launch
                        } finally {
                            pronunciationWindow.clear()
                        }
                        channel.close()
                    }

                    // Consumer: một AudioTrack 24 kHz Mono PCM16 duy nhất với buffer = minBuf * 4
                    val track = createAudioTrack()
                    activeTrack = track
                    var showingLoading = true
                    try {
                        track.play()
                        while (isActive && !cancelFlag.get()) {
                            val immediate = channel.tryReceive()
                            val chunk = when {
                                immediate.isSuccess -> immediate.getOrNull()
                                immediate.isClosed -> {
                                    immediate.exceptionOrNull()?.let { throw it }
                                    break
                                }
                                else -> {
                                    if (!showingLoading) {
                                        showingLoading = true
                                        onSynthesizingChanged(true)
                                    }
                                    val awaited = channel.receiveCatching()
                                    if (awaited.isClosed) {
                                        awaited.exceptionOrNull()?.let { throw it }
                                        break
                                    }
                                    awaited.getOrNull()
                                }
                            } ?: break

                            if (showingLoading) {
                                showingLoading = false
                                onSynthesizingChanged(false)
                            }

                            if (chunk.isFirstChunkOfSentence) {
                                onItemStarted(
                                    chunk.paragraphIndex,
                                    chunk.sentencesOfParagraph,
                                    chunk.sentenceIndex,
                                    chunk.sentenceText,
                                    chunk.speakerLabel
                                )
                            }

                            writePcmChunked(track, chunk.pcm16) { !isActive || cancelFlag.get() }

                            if (isActive && !cancelFlag.get()) {
                                val silence = when {
                                    chunk.isLastChunkOfParagraph -> paragraphSilenceBuffer
                                    chunk.pauseAfterMs >= VieNeuTextNormalizer.SENTENCE_PAUSE_MS -> sentenceSilenceBuffer
                                    else -> clauseSilenceBuffer
                                }
                                if (silence.isNotEmpty()) {
                                    writePcmChunked(track, silence) { !isActive || cancelFlag.get() }
                                }
                            }
                        }
                        if (showingLoading) {
                            onSynthesizingChanged(false)
                        }
                    } finally {
                        producer.cancel()
                        releaseTrackSafe()
                    }
                }

                if (isActive && !cancelFlag.get()) {
                    onChapterCompleted()
                }
            } catch (_: CancellationException) {
                onSynthesizingChanged(false)
            } catch (t: Throwable) {
                onSynthesizingChanged(false)
                if (!cancelFlag.get()) {
                    onError(t.message ?: "Lỗi tổng hợp giọng nói VieNeu-TTS v3 Nano.")
                }
            }
        }
    }

    /**
     * Plays a list of sentences seamlessly with smart sub-chunking and background prefetching
     * (used for voice preview & short clips).
     */
    fun playSentences(
        sentences: List<String>,
        sentenceIndexOffset: Int,
        voiceName: String,
        steps: Int,
        cfg: Float = VieNeuNanoOnnxEngine.DEFAULT_CFG,
        clarityBoost: Boolean = true,
        speed: Float,
        sentencePauseMs: Int,
        onSynthesizingChanged: (Boolean) -> Unit,
        onSentenceStarted: (sentenceIndex: Int, sentenceText: String) -> Unit,
        onCompleted: () -> Unit,
        onError: (String) -> Unit
    ) {
        stop()
        if (sentences.isEmpty()) {
            onCompleted()
            return
        }

        cancelFlag.set(false)

        activeJob = scope.launch {
            try {
                onSynthesizingChanged(true)
                val readyEngine = ensureEngineReady()
                if (!isActive || cancelFlag.get()) return@launch

                val voiceData = VieNeuVoiceRepository.loadVoiceData(appContext, voiceName)
                    ?: throw IllegalStateException("Không tìm thấy dữ liệu giọng \"$voiceName\" trong voices_v3_nano.json.")

                val effectiveSteps = if (voiceName == VieNeuVoiceRepository.DRAFT_VOICE_KEY) {
                    steps.coerceIn(
                        VieNeuNanoOnnxEngine.OPTIMAL_MIN_STEPS,
                        VieNeuNanoOnnxEngine.OPTIMAL_MAX_STEPS
                    )
                } else {
                    (voiceData.meta.preferredSteps ?: steps).coerceIn(
                        VieNeuNanoOnnxEngine.OPTIMAL_MIN_STEPS,
                        VieNeuNanoOnnxEngine.OPTIMAL_MAX_STEPS
                    )
                }
                val sway = computeSmoothSway(effectiveSteps)
                val sampleRate = NATIVE_SAMPLE_RATE
                val clauseSilenceBuffer = ShortArray((sampleRate * VieNeuTextNormalizer.CLAUSE_PAUSE_MS) / 1000)
                val sentenceSilenceBuffer = ShortArray((sampleRate * VieNeuTextNormalizer.SENTENCE_PAUSE_MS) / 1000)

                val channel = Channel<RenderedChunk>(capacity = PREVIEW_PREFETCH_CAPACITY)

                coroutineScope {
                    val producer = launch(Dispatchers.IO) {
                        try {
                            sentences.forEachIndexed { idx, rawSentence ->
                                if (!isActive || cancelFlag.get()) return@launch
                                val trimmed = rawSentence.trim()
                                if (trimmed.isEmpty()) return@forEachIndexed

                                val smartChunks = buildSmartSubChunksForSentence(trimmed)
                                if (smartChunks.isEmpty()) return@forEachIndexed

                                smartChunks.forEachIndexed { subIdx, subChunk ->
                                    if (!isActive || cancelFlag.get()) return@launch
                                    val pcm = readyEngine.synthesizeTextChunkPcm16(
                                        rawChunkText = subChunk.text,
                                        voice = voiceData,
                                        steps = effectiveSteps,
                                        cfg = cfg,
                                        sway = sway,
                                        speed = speed,
                                        seed = 42L + (idx * 17L) + subIdx,
                                        clarityBoost = clarityBoost,
                                        noiseScale = VieNeuNanoOnnxEngine.DEFAULT_NOISE_SCALE,
                                        isCancelled = { !isActive || cancelFlag.get() }
                                    )
                                    if (!isActive || cancelFlag.get()) return@launch
                                    if (pcm.isNotEmpty()) {
                                        channel.send(
                                            RenderedChunk(
                                                sentenceIndex = sentenceIndexOffset + idx,
                                                sentenceText = trimmed,
                                                isFirstChunkOfSentence = subIdx == 0,
                                                pauseAfterMs = subChunk.pauseAfterMs,
                                                pcm16 = pcm
                                            )
                                        )
                                    }
                                }
                            }
                        } catch (t: Throwable) {
                            channel.close(t)
                            return@launch
                        }
                        channel.close()
                    }

                    val track = createAudioTrack()
                    activeTrack = track
                    var showingLoading = true
                    try {
                        track.play()
                        while (isActive && !cancelFlag.get()) {
                            val immediate = channel.tryReceive()
                            val chunk = when {
                                immediate.isSuccess -> immediate.getOrNull()
                                immediate.isClosed -> {
                                    immediate.exceptionOrNull()?.let { throw it }
                                    break
                                }
                                else -> {
                                    if (!showingLoading) {
                                        showingLoading = true
                                        onSynthesizingChanged(true)
                                    }
                                    val awaited = channel.receiveCatching()
                                    if (awaited.isClosed) {
                                        awaited.exceptionOrNull()?.let { throw it }
                                        break
                                    }
                                    awaited.getOrNull()
                                }
                            } ?: break

                            if (showingLoading) {
                                showingLoading = false
                                onSynthesizingChanged(false)
                            }
                            if (chunk.isFirstChunkOfSentence) {
                                onSentenceStarted(chunk.sentenceIndex, chunk.sentenceText)
                            }
                            writePcmChunked(track, chunk.pcm16) { !isActive || cancelFlag.get() }
                            if (isActive && !cancelFlag.get()) {
                                val silence = if (chunk.pauseAfterMs >= VieNeuTextNormalizer.SENTENCE_PAUSE_MS) {
                                    sentenceSilenceBuffer
                                } else {
                                    clauseSilenceBuffer
                                }
                                if (silence.isNotEmpty()) {
                                    writePcmChunked(track, silence) { !isActive || cancelFlag.get() }
                                }
                            }
                        }
                        if (showingLoading) {
                            onSynthesizingChanged(false)
                        }
                    } finally {
                        producer.cancel()
                        releaseTrackSafe()
                    }
                }

                if (isActive && !cancelFlag.get()) {
                    onCompleted()
                }
            } catch (_: CancellationException) {
                onSynthesizingChanged(false)
            } catch (t: Throwable) {
                onSynthesizingChanged(false)
                if (!cancelFlag.get()) {
                    onError(t.message ?: "Lỗi tổng hợp giọng nói VieNeu-TTS v3 Nano.")
                }
            }
        }
    }

    /**
     * Synthesizes and plays a short sample phrase for voice preview.
     */
    fun previewVoice(
        voiceName: String,
        steps: Int,
        cfg: Float = VieNeuNanoOnnxEngine.DEFAULT_CFG,
        clarityBoost: Boolean = true,
        speed: Float,
        onSynthesizingChanged: (Boolean) -> Unit,
        onCompleted: () -> Unit,
        onError: (String) -> Unit
    ) {
        val sampleText = if (voiceName == VieNeuVoiceRepository.DRAFT_VOICE_KEY) {
            val draftName = VieNeuVoiceRepository.getDraftVoice()?.meta?.name?.takeIf { it.isNotBlank() }
            if (draftName != null) {
                "Xin chào, đây là giọng đọc nhân bản $draftName. Giọng này được tạo từ tệp âm thanh bạn vừa tải lên."
            } else {
                "Xin chào, đây là giọng đọc sách vừa được nhân bản từ tệp âm thanh mẫu của bạn."
            }
        } else {
            "Xin chào, tôi là $voiceName. Đây là giọng đọc sách trí tuệ nhân tạo VieNeu v3 Nano chạy hoàn toàn ngoại tuyến."
        }
        playSentences(
            sentences = listOf(sampleText),
            sentenceIndexOffset = 0,
            voiceName = voiceName,
            steps = steps,
            cfg = cfg,
            clarityBoost = clarityBoost,
            speed = speed,
            sentencePauseMs = VieNeuTextNormalizer.SENTENCE_PAUSE_MS,
            onSynthesizingChanged = onSynthesizingChanged,
            onSentenceStarted = { _, _ -> },
            onCompleted = onCompleted,
            onError = onError
        )
    }

    /**
     * Đọc thử trực tiếp một cụm từ tùy chọn (dùng cho nút nghe thử ▶ trong bảng "Sửa cách đọc").
     */
    fun previewCustomText(
        text: String,
        voiceName: String,
        steps: Int,
        cfg: Float = VieNeuNanoOnnxEngine.DEFAULT_CFG,
        clarityBoost: Boolean = true,
        speed: Float,
        onSynthesizingChanged: (Boolean) -> Unit,
        onCompleted: () -> Unit,
        onError: (String) -> Unit
    ) {
        val clean = text.trim()
        if (clean.isEmpty()) {
            onCompleted()
            return
        }
        playSentences(
            sentences = listOf(clean),
            sentenceIndexOffset = 0,
            voiceName = voiceName,
            steps = steps,
            cfg = cfg,
            clarityBoost = clarityBoost,
            speed = speed,
            sentencePauseMs = VieNeuTextNormalizer.SENTENCE_PAUSE_MS,
            onSynthesizingChanged = onSynthesizingChanged,
            onSentenceStarted = { _, _ -> },
            onCompleted = onCompleted,
            onError = onError
        )
    }

    /**
     * Áp dụng Smart Sub-chunking 2 vòng:
     * 1) Tách trên văn bản gốc để giữ nguyên dấu ngoặc (), gạch ngang —/–/-, dấu phẩy, chấm phẩy và từ nối.
     * 2) Chuẩn hóa số/ngày/viết tắt; nếu cụm nào nở dài vượt quá 14 từ thì tiếp tục chia nhỏ <= 14 từ.
     */
    private fun buildSmartSubChunksForSentence(
        rawSentence: String
    ): List<VieNeuTextNormalizer.SmartSubChunk> {
        val primary = VieNeuTextNormalizer.splitIntoSmartSubChunks(
            rawText = rawSentence,
            minWords = VieNeuTextNormalizer.SMART_SUBCHUNK_MIN_WORDS,
            maxWords = VieNeuTextNormalizer.SMART_SUBCHUNK_MAX_WORDS
        )
        if (primary.isEmpty()) return emptyList()

        val finalChunks = ArrayList<VieNeuTextNormalizer.SmartSubChunk>(primary.size)
        for (sub in primary) {
            val normalized = VieNeuTextNormalizer.normalize(sub.text, appContext)
            if (normalized.isBlank()) continue
            if (VieNeuTextNormalizer.countWords(normalized) > VieNeuTextNormalizer.SMART_SUBCHUNK_MAX_WORDS) {
                val refined = VieNeuTextNormalizer.splitIntoSmartSubChunks(
                    rawText = normalized,
                    minWords = VieNeuTextNormalizer.SMART_SUBCHUNK_MIN_WORDS,
                    maxWords = VieNeuTextNormalizer.SMART_SUBCHUNK_MAX_WORDS,
                    finalPauseMs = sub.pauseAfterMs
                )
                if (refined.isNotEmpty()) {
                    finalChunks.addAll(refined)
                    continue
                }
            }
            finalChunks.add(
                VieNeuTextNormalizer.SmartSubChunk(
                    text = normalized,
                    pauseAfterMs = sub.pauseAfterMs
                )
            )
        }
        return finalChunks
    }

    private fun computeSmoothSway(steps: Int): Float = when {
        steps <= 8 -> -0.6f
        steps <= 12 -> -0.3f
        else -> 0.0f
    }

    @Synchronized
    private fun ensureEngineReady(): VieNeuNanoOnnxEngine {
        val existing = engine
        if (existing != null && existing.isInitialized) return existing
        val instance = existing ?: VieNeuNanoOnnxEngine(appContext).also { engine = it }
        val res = instance.ensureInitialized()
        if (res.isFailure) {
            throw res.exceptionOrNull() ?: IllegalStateException("Không thể khởi tạo mô hình VieNeu-TTS v3 Nano.")
        }
        return instance
    }

    /**
     * Khóa cứng AudioTrack đúng tần số gốc 24000 Hz, MONO, PCM 16-bit,
     * với kích thước bộ đệm = AudioTrack.getMinBufferSize(...) * 4 để triệt tiêu rè/giật khi chuyển câu.
     */
    private fun createAudioTrack(): AudioTrack {
        val minBuf = AudioTrack.getMinBufferSize(
            NATIVE_SAMPLE_RATE,
            AudioFormat.CHANNEL_OUT_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        ).coerceAtLeast(4096)
        val bufSize = minBuf * AUDIO_TRACK_BUFFER_MULTIPLIER
        return AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build()
            )
            .setAudioFormat(
                AudioFormat.Builder()
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setSampleRate(NATIVE_SAMPLE_RATE)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .build()
            )
            .setBufferSizeInBytes(bufSize)
            .setTransferMode(AudioTrack.MODE_STREAM)
            .build()
    }

    private fun writePcmChunked(
        track: AudioTrack,
        pcm: ShortArray,
        isCancelled: () -> Boolean
    ) {
        val blockSize = 2048
        var offset = 0
        while (offset < pcm.size && !isCancelled()) {
            val toWrite = minOf(blockSize, pcm.size - offset)
            val written = runCatching {
                track.write(pcm, offset, toWrite, AudioTrack.WRITE_BLOCKING)
            }.getOrDefault(-1)
            if (written <= 0) break
            offset += written
        }
    }

    private fun releaseTrackSafe() {
        val track = activeTrack
        activeTrack = null
        if (track != null) {
            runCatching {
                if (track.playState == AudioTrack.PLAYSTATE_PLAYING) {
                    track.pause()
                    track.flush()
                    track.stop()
                }
            }
            runCatching { track.release() }
        }
    }

    companion object {
        private const val NATIVE_SAMPLE_RATE = VieNeuNanoOnnxEngine.DEFAULT_SAMPLE_RATE // 24000 Hz
        private const val AUDIO_TRACK_BUFFER_MULTIPLIER = 4
        private const val CHAPTER_PREFETCH_CAPACITY = 8
        private const val PREVIEW_PREFETCH_CAPACITY = 6
    }
}
