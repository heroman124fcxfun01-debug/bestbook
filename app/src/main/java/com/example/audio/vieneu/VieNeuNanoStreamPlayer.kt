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
import com.example.data.TtsEngineType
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
    private var turboEngine: VieNeuTurboOnnxEngine? = null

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
            runCatching { turboEngine?.close() }
            turboEngine = null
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
        engineType: TtsEngineType = TtsEngineType.VIENEU_NANO,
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
        val isTurbo = engineType == TtsEngineType.VIENEU_TURBO

        activeJob = scope.launch {
            try {
                onSynthesizingChanged(true)
                val readyNano = if (!isTurbo) ensureEngineReady() else null
                val readyTurbo = if (isTurbo) ensureTurboEngineReady() else null
                if (!isActive || cancelFlag.get()) return@launch

                // Khóa tần số lấy mẫu gốc: 48000 Hz cho Turbo, 24000 Hz cho Nano
                val sampleRate = if (isTurbo) TURBO_SAMPLE_RATE else NATIVE_SAMPLE_RATE
                val clauseSilenceBuffer = ShortArray((sampleRate * VieNeuTextNormalizer.CLAUSE_PAUSE_MS) / 1000)
                val sentenceSilenceBuffer = ShortArray((sampleRate * VieNeuTextNormalizer.SENTENCE_PAUSE_MS) / 1000)
                val paragraphPause = max(
                    VieNeuTextNormalizer.SENTENCE_PAUSE_MS,
                    interParagraphPauseMs.coerceIn(300, 950)
                )
                val paragraphSilenceBuffer = ShortArray((sampleRate * paragraphPause) / 1000)

                val channel = Channel<RenderedChapterChunk>(capacity = CHAPTER_PREFETCH_CAPACITY)

                coroutineScope {
                    val producer = launch(Dispatchers.IO) {
                        val nanoVoiceCache = HashMap<String, VieNeuVoiceData>(4)
                        val turboVoiceCache = HashMap<String, VieNeuTurboVoiceData>(4)
                        var pronunciationRevision = PronunciationDictionaryManager.currentRevision()
                        var pronunciationWindow = PronunciationDictionaryManager.createWindowForBook(appContext, bookId)
                        try {
                            for (item in items) {
                                if (!isActive || cancelFlag.get()) return@launch
                                if (item.sentences.isEmpty()) continue
                                val safeStart = item.startSentenceIndex.coerceIn(0, item.sentences.lastIndex)

                                val nanoVoice = if (!isTurbo) {
                                    nanoVoiceCache.getOrPut(item.voiceName) {
                                        VieNeuVoiceRepository.loadVoiceData(appContext, item.voiceName)
                                            ?: throw IllegalStateException(
                                                "Không tìm thấy dữ liệu giọng \"${item.voiceName}\"."
                                            )
                                    }
                                } else {
                                    null
                                }
                                val turboVoice = if (isTurbo) {
                                    turboVoiceCache.getOrPut(item.voiceName) {
                                        VieNeuTurboVoiceRepository.loadVoiceData(appContext, item.voiceName)
                                            ?: throw IllegalStateException(
                                                "Không tìm thấy dữ liệu giọng Turbo \"${item.voiceName}\"."
                                            )
                                    }
                                } else {
                                    null
                                }

                                val effectiveSteps = if (nanoVoice != null) {
                                    (nanoVoice.meta.preferredSteps ?: steps)
                                        .coerceAtLeast(VieNeuNanoOnnxEngine.DEFAULT_MOBILE_STEPS)
                                        .coerceIn(
                                            VieNeuNanoOnnxEngine.OPTIMAL_MIN_STEPS,
                                            VieNeuNanoOnnxEngine.OPTIMAL_MAX_STEPS
                                        )
                                } else {
                                    steps
                                }
                                val effectiveSway = computeSmoothSway(effectiveSteps)

                                for (sentIdx in safeStart until item.sentences.size) {
                                    if (!isActive || cancelFlag.get()) return@launch
                                    val rawSentence = item.sentences[sentIdx].trim()
                                    if (rawSentence.isEmpty()) continue

                                    val latestRev = PronunciationDictionaryManager.currentRevision()
                                    if (latestRev != pronunciationRevision) {
                                        pronunciationWindow.clear()
                                        pronunciationWindow = PronunciationDictionaryManager.createWindowForBook(appContext, bookId)
                                        pronunciationRevision = latestRev
                                    }

                                    val spokenSentence = pronunciationWindow.consumeWithLookahead(
                                        paragraphIndex = item.paragraphIndex,
                                        sentences = item.sentences,
                                        sentenceIndex = sentIdx
                                    )
                                    if (spokenSentence.isBlank()) continue

                                    val naturalUtterances = buildNaturalUtterancesForSentence(spokenSentence)
                                    if (naturalUtterances.isEmpty()) continue

                                    val isLastSentenceOfParagraph = sentIdx == item.sentences.lastIndex
                                    naturalUtterances.forEachIndexed { subIdx, subChunk ->
                                        if (!isActive || cancelFlag.get()) return@launch
                                        val seed = 42L + (item.paragraphIndex * 131L) + (sentIdx * 17L) + subIdx
                                        val pcm = if (isTurbo) {
                                            readyTurbo!!.synthesizeTextChunkPcm16(
                                                rawChunkText = subChunk.text,
                                                voice = turboVoice!!,
                                                speed = item.speed,
                                                seed = seed,
                                                alreadyNormalized = true,
                                                isCancelled = { !isActive || cancelFlag.get() }
                                            )
                                        } else {
                                            readyNano!!.synthesizeTextChunkPcm16(
                                                rawChunkText = subChunk.text,
                                                voice = nanoVoice!!,
                                                steps = effectiveSteps,
                                                cfg = cfg,
                                                sway = effectiveSway,
                                                speed = item.speed,
                                                seed = seed,
                                                clarityBoost = false,
                                                noiseScale = VieNeuNanoOnnxEngine.DEFAULT_NOISE_SCALE,
                                                noiseScaleW = VieNeuNanoOnnxEngine.DEFAULT_NOISE_SCALE_W,
                                                alreadyNormalized = true,
                                                isCancelled = { !isActive || cancelFlag.get() }
                                            )
                                        }
                                        if (!isActive || cancelFlag.get()) return@launch
                                        if (pcm.isNotEmpty()) {
                                            val isLastSub = subIdx == naturalUtterances.lastIndex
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

                    val track = createAudioTrack(sampleRate)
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
        engineType: TtsEngineType = TtsEngineType.VIENEU_NANO,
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
        val isTurbo = engineType == TtsEngineType.VIENEU_TURBO

        activeJob = scope.launch {
            try {
                onSynthesizingChanged(true)
                val readyNano = if (!isTurbo) ensureEngineReady() else null
                val readyTurbo = if (isTurbo) ensureTurboEngineReady() else null
                if (!isActive || cancelFlag.get()) return@launch

                val nanoVoice = if (!isTurbo) {
                    VieNeuVoiceRepository.loadVoiceData(appContext, voiceName)
                        ?: throw IllegalStateException("Không tìm thấy dữ liệu giọng \"$voiceName\" trong voices_v3_nano.json.")
                } else {
                    null
                }
                val turboVoice = if (isTurbo) {
                    VieNeuTurboVoiceRepository.loadVoiceData(appContext, voiceName)
                        ?: throw IllegalStateException("Không tìm thấy dữ liệu giọng \"$voiceName\" trong voices_v3_turbo.json.")
                } else {
                    null
                }

                val effectiveSteps = if (nanoVoice != null) {
                    if (voiceName == VieNeuVoiceRepository.DRAFT_VOICE_KEY) {
                        steps.coerceAtLeast(VieNeuNanoOnnxEngine.DEFAULT_MOBILE_STEPS).coerceIn(
                            VieNeuNanoOnnxEngine.OPTIMAL_MIN_STEPS,
                            VieNeuNanoOnnxEngine.OPTIMAL_MAX_STEPS
                        )
                    } else {
                        (nanoVoice.meta.preferredSteps ?: steps)
                            .coerceAtLeast(VieNeuNanoOnnxEngine.DEFAULT_MOBILE_STEPS)
                            .coerceIn(
                                VieNeuNanoOnnxEngine.OPTIMAL_MIN_STEPS,
                                VieNeuNanoOnnxEngine.OPTIMAL_MAX_STEPS
                            )
                    }
                } else {
                    steps
                }
                val sway = computeSmoothSway(effectiveSteps)
                val sampleRate = if (isTurbo) TURBO_SAMPLE_RATE else NATIVE_SAMPLE_RATE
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

                                val naturalUtterances = buildNaturalUtterancesForSentence(trimmed)
                                if (naturalUtterances.isEmpty()) return@forEachIndexed

                                naturalUtterances.forEachIndexed { subIdx, subChunk ->
                                    if (!isActive || cancelFlag.get()) return@launch
                                    val seed = 42L + (idx * 17L) + subIdx
                                    val pcm = if (isTurbo) {
                                        readyTurbo!!.synthesizeTextChunkPcm16(
                                            rawChunkText = subChunk.text,
                                            voice = turboVoice!!,
                                            speed = speed,
                                            seed = seed,
                                            alreadyNormalized = true,
                                            isCancelled = { !isActive || cancelFlag.get() }
                                        )
                                    } else {
                                        readyNano!!.synthesizeTextChunkPcm16(
                                            rawChunkText = subChunk.text,
                                            voice = nanoVoice!!,
                                            steps = effectiveSteps,
                                            cfg = cfg,
                                            sway = sway,
                                            speed = speed,
                                            seed = seed,
                                            clarityBoost = false,
                                            noiseScale = VieNeuNanoOnnxEngine.DEFAULT_NOISE_SCALE,
                                            noiseScaleW = VieNeuNanoOnnxEngine.DEFAULT_NOISE_SCALE_W,
                                            alreadyNormalized = true,
                                            isCancelled = { !isActive || cancelFlag.get() }
                                        )
                                    }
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

                    val track = createAudioTrack(sampleRate)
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
        engineType: TtsEngineType = TtsEngineType.VIENEU_NANO,
        steps: Int,
        cfg: Float = VieNeuNanoOnnxEngine.DEFAULT_CFG,
        clarityBoost: Boolean = true,
        speed: Float,
        onSynthesizingChanged: (Boolean) -> Unit,
        onCompleted: () -> Unit,
        onError: (String) -> Unit
    ) {
        val isTurbo = engineType == TtsEngineType.VIENEU_TURBO
        val effectiveVoiceName = if (isTurbo && voiceName == VieNeuVoiceRepository.DRAFT_VOICE_KEY) {
            VieNeuTurboVoiceRepository.DRAFT_VOICE_KEY
        } else {
            voiceName
        }
        val sampleText = when {
            effectiveVoiceName == VieNeuVoiceRepository.DRAFT_VOICE_KEY -> {
                val draftName = VieNeuVoiceRepository.getDraftVoice()?.meta?.name?.takeIf { it.isNotBlank() }
                if (draftName != null) {
                    "Xin chào, đây là giọng đọc nhân bản $draftName. Giọng này được tạo từ tệp âm thanh bạn vừa tải lên."
                } else {
                    "Xin chào, đây là giọng đọc sách vừa được nhân bản từ tệp âm thanh mẫu của bạn."
                }
            }
            effectiveVoiceName == VieNeuTurboVoiceRepository.DRAFT_VOICE_KEY -> {
                val draftName = VieNeuTurboVoiceRepository.getDraftVoice()?.meta?.name?.takeIf { it.isNotBlank() }
                if (draftName != null) {
                    "Xin chào, đây là giọng đọc nhân bản Turbo $draftName chất lượng cao 48 kHz."
                } else {
                    "Xin chào, đây là giọng đọc sách Turbo 48 kHz vừa được nhân bản từ tệp âm thanh mẫu của bạn."
                }
            }
            isTurbo -> "Xin chào, tôi là $voiceName. Đây là giọng đọc sách trí tuệ nhân tạo VieNeu v3 Turbo 48 kHz chạy hoàn toàn ngoại tuyến."
            else -> "Xin chào, tôi là $voiceName. Đây là giọng đọc sách trí tuệ nhân tạo VieNeu v3 Nano chạy hoàn toàn ngoại tuyến."
        }
        playSentences(
            sentences = listOf(sampleText),
            sentenceIndexOffset = 0,
            voiceName = effectiveVoiceName,
            engineType = engineType,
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
        engineType: TtsEngineType = TtsEngineType.VIENEU_NANO,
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
            engineType = engineType,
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
     * Đọc trọn vẹn từng câu tự nhiên kết thúc bằng `.`, `?`, `!`, `...` hoặc `\n` để
     * `duration_predictor.onnx` tự tính toán trường độ và nhịp ngắt nghỉ tự nhiên của cả câu.
     * Chỉ tách theo dấu phẩy `,` sẵn có nếu một câu đơn lẻ quá dài trên 30 từ (tuyệt đối không băm theo từ nối
     * và không chèn thêm dấu phẩy giả lập).
     */
    private fun buildNaturalUtterancesForSentence(
        rawSentence: String
    ): List<VieNeuTextNormalizer.SmartSubChunk> {
        val natural = VieNeuTextNormalizer.splitIntoNaturalSentences(
            rawText = rawSentence,
            maxWords = VieNeuTextNormalizer.MAX_NATURAL_SENTENCE_WORDS
        )
        if (natural.isEmpty()) return emptyList()

        val finalUtterances = ArrayList<VieNeuTextNormalizer.SmartSubChunk>(natural.size)
        for (part in natural) {
            val normalized = VieNeuTextNormalizer.normalize(part.text, appContext)
            if (normalized.isBlank()) continue
            if (VieNeuTextNormalizer.countWords(normalized) > VieNeuTextNormalizer.MAX_NATURAL_SENTENCE_WORDS) {
                val refined = VieNeuTextNormalizer.splitIntoNaturalSentences(
                    rawText = normalized,
                    maxWords = VieNeuTextNormalizer.MAX_NATURAL_SENTENCE_WORDS,
                    finalPauseMs = part.pauseAfterMs
                )
                if (refined.isNotEmpty()) {
                    finalUtterances.addAll(refined)
                    continue
                }
            }
            finalUtterances.add(
                VieNeuTextNormalizer.SmartSubChunk(
                    text = normalized,
                    pauseAfterMs = part.pauseAfterMs
                )
            )
        }
        return finalUtterances
    }

    private fun computeSmoothSway(steps: Int): Float = when {
        steps <= 8 -> -1.0f  // Khuyến nghị chính thức VieNeu-TTS v3 Nano cho chế độ 8 bước
        steps <= 12 -> -0.7f
        else -> VieNeuNanoOnnxEngine.DEFAULT_SWAY // -0.5f ở 16 bước giúp tăng độ nét âm sắc đầu quỹ đạo
    }

    @Synchronized
    private fun ensureEngineReady(): VieNeuNanoOnnxEngine {
        runCatching { turboEngine?.close() }
        turboEngine = null
        val existing = engine
        if (existing != null && existing.isInitialized) return existing
        val instance = existing ?: VieNeuNanoOnnxEngine(appContext).also { engine = it }
        val res = instance.ensureInitialized()
        if (res.isFailure) {
            throw res.exceptionOrNull() ?: IllegalStateException("Không thể khởi tạo mô hình VieNeu-TTS v3 Nano.")
        }
        return instance
    }

    @Synchronized
    private fun ensureTurboEngineReady(): VieNeuTurboOnnxEngine {
        runCatching { engine?.close() }
        engine = null
        val existing = turboEngine
        if (existing != null && existing.isInitialized) return existing
        val instance = existing ?: VieNeuTurboOnnxEngine(appContext).also { turboEngine = it }
        val res = instance.ensureInitialized()
        if (res.isFailure) {
            throw res.exceptionOrNull() ?: IllegalStateException("Không thể khởi tạo mô hình VieNeu-TTS v3 Turbo.")
        }
        return instance
    }

    /**
     * Khóa cứng AudioTrack đúng tần số gốc (48000 Hz cho Turbo, 24000 Hz cho Nano), MONO, PCM 16-bit,
     * với kích thước bộ đệm = AudioTrack.getMinBufferSize(...) * 4 để triệt tiêu rè/giật khi chuyển câu.
     */
    private fun createAudioTrack(sampleRate: Int = NATIVE_SAMPLE_RATE): AudioTrack {
        val minBuf = AudioTrack.getMinBufferSize(
            sampleRate,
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
                    .setSampleRate(sampleRate)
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
        private const val TURBO_SAMPLE_RATE = VieNeuTurboOnnxEngine.SAMPLE_RATE // 48000 Hz
        private const val AUDIO_TRACK_BUFFER_MULTIPLIER = 4
        private const val CHAPTER_PREFETCH_CAPACITY = 8
        private const val PREVIEW_PREFETCH_CAPACITY = 6
    }
}
