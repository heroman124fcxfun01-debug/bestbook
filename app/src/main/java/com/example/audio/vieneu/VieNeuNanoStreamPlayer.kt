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
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import com.example.audio.TtsWordHighlightTracker
import com.example.pipeline.VietnameseCompoundDictionary
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.max

// ==================== PHẦN 5: GIỌNG ĐỌC OFFLINE VIENEU-TTS (Engine ONNX, bảng âm vị G2P, trình phát & highlight) ====================

/**
 * Producer-Consumer 48 kHz Mono PCM16 streaming player backed exclusively by [VieNeuTurboOnnxEngine].
 *
 * Key optimizations for smooth transitions and lower device heat:
 * - **Smart lookahead prefetch** (`CHAPTER_PREFETCH_CAPACITY = 4`): keeps 2–4 chunks ready ahead of
 *   playback across sentence and paragraph boundaries on a single persistent [AudioTrack], eliminating
 *   multi-second loading pauses between sentences.
 * - **Short-chunk merging & balanced splitting**: merges tiny adjacent sentences (`< 20` chars) within
 *   the same paragraph (matching official `phonemize_text.py` `_merge_short_chunks` to prevent AR
 *   hallucinations on short phrases like `"Tí tách tí tách."`) and splits long clauses at natural
 *   punctuation around `18` words so synthesis latency and KV-cache cost stay low.
 * - **Thermal-aware adaptive pacing**: once `>= 2` chunks are safely buffered ahead of the speaker,
 *   the producer inserts short cooldown breathers (`140–260 ms`) between chunks so the mobile SoC can
 *   drop out of turbo-boost and stay cool without causing any playback stall.
 */
class VieNeuNanoStreamPlayer(private val appContext: Context) {

    data class ChapterParagraphItem(
        val paragraphIndex: Int,
        val sentences: List<String>,
        val startSentenceIndex: Int = 0,
        val paragraphCharOffset: Int = 0,
        val segmentEndCharOffset: Int = -1,
        val isFinalSegmentOfParagraph: Boolean = true,
        val voiceName: String,
        val speakerLabel: String,
        val speed: Float,
        val fullParagraphText: String = ""
    )

    internal data class PlannedSentenceUtterance(
        val leadSentenceIndex: Int,
        val leadSentenceText: String,
        val displayText: String,
        val spokenText: String,
        val isLastInParagraph: Boolean
    )

    private data class RenderedChunk(
        val sentenceIndex: Int,
        val sentenceText: String,
        val isFirstChunkOfSentence: Boolean,
        val pauseTier: PhrasePauseTier,
        val pcm16: ShortArray
    )

    private data class RenderedChapterChunk(
        val paragraphIndex: Int,
        val paragraphCharOffset: Int,
        val sentencesOfParagraph: List<String>,
        val sentenceIndex: Int,
        val sentenceText: String,
        val displayChunkText: String,
        val phraseWordSpans: List<TtsWordHighlightTracker.WordSpan>,
        val startWordIndex: Int,
        val endWordIndex: Int,
        val speakerLabel: String,
        val isFirstChunkOfSentence: Boolean,
        val isLastChunkOfParagraph: Boolean,
        val pauseTier: PhrasePauseTier,
        val pcm16: ShortArray
    )

    private data class ScheduledPlaybackChunk(
        val spokenStartFrame: Long,
        val spokenEndFrame: Long,
        val pauseEndFrame: Long,
        val paragraphIndex: Int,
        val paragraphCharOffset: Int,
        val sentencesOfParagraph: List<String>,
        val sentenceIndex: Int,
        val sentenceText: String,
        val displayChunkText: String,
        val phraseWordSpans: List<TtsWordHighlightTracker.WordSpan>,
        val startWordIndex: Int,
        val endWordIndex: Int,
        val pauseTier: PhrasePauseTier,
        val speakerLabel: String
    )

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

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
     * locked at native 48 kHz Mono PCM16 with a 4x min-buffer ring, bounded lookahead prefetch,
     * pre-roll runway for short opening chunks, and thermal-aware pacing.
     */
    fun playChapterQueue(
        items: List<ChapterParagraphItem>,
        bookId: String? = null,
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
        onChunkPlaybackProgress: (
            paragraphIndex: Int,
            paragraphCharOffset: Int,
            sentenceIndex: Int,
            sentenceText: String,
            displayChunkText: String,
            progressFraction: Float
        ) -> Unit = { _, _, _, _, _, _ -> },
        onWordHighlightSync: (
            paragraphIndex: Int,
            sentenceIndex: Int,
            sentenceText: String,
            wordIndexInParagraph: Int,
            phraseStartWordIndex: Int,
            phraseEndWordIndex: Int,
            wordSpan: TtsWordHighlightTracker.WordSpan,
            isInBreathPause: Boolean
        ) -> Unit = { _, _, _, _, _, _, _, _ -> },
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
                val readyTurbo = ensureTurboEngineReady()
                VietnameseCompoundDictionary.ensureLoaded(appContext)
                if (!isActive || cancelFlag.get()) return@launch

                val sampleRate = TURBO_SAMPLE_RATE
                // Khoảng lặng kể chuyện phân tầng chuẩn (140ms / 280ms / 550ms / 680ms)
                val breathSilenceBuffer = ShortArray((sampleRate * PhrasePauseTier.PHRASE_BREATH.pauseMs) / 1000)
                val clauseSilenceBuffer = ShortArray((sampleRate * PhrasePauseTier.CLAUSE_PAUSE.pauseMs) / 1000)
                val sentenceSilenceBuffer = ShortArray((sampleRate * PhrasePauseTier.SENTENCE_END.pauseMs) / 1000)
                val paragraphSilenceBuffer = ShortArray((sampleRate * PhrasePauseTier.PARAGRAPH_END.pauseMs) / 1000)

                val channel = Channel<RenderedChapterChunk>(capacity = CHAPTER_PREFETCH_CAPACITY)
                val bufferedChunks = AtomicInteger(0)

                coroutineScope {
                    val producer = launch(Dispatchers.IO) {
                        val turboVoiceCache = HashMap<String, VieNeuTurboVoiceData>(4)
                        var pronunciationRevision = PronunciationDictionaryManager.currentRevision()
                        var pronunciationWindow = PronunciationDictionaryManager.createWindowForBook(appContext, bookId)
                        try {
                            for (item in items) {
                                if (!isActive || cancelFlag.get()) return@launch

                                val sourceFullParagraph = item.fullParagraphText.ifBlank {
                                    item.sentences.joinToString(" ")
                                }
                                if (sourceFullParagraph.isBlank()) continue

                                val effectiveSegmentSource = if (
                                    item.segmentEndCharOffset > item.paragraphCharOffset &&
                                    item.segmentEndCharOffset < sourceFullParagraph.length
                                ) {
                                    sourceFullParagraph.substring(0, item.segmentEndCharOffset)
                                } else {
                                    sourceFullParagraph
                                }

                                // Bước 1: Phân tách ngữ nghĩa 3 cấp TRƯỚC KHI chuẩn hóa TTS hay chèn khoảng lặng,
                                // ánh xạ sẵn chỉ số từ gốc (startWordIndex..endWordIndex) cho từng cụm.
                                val semanticPlan = VietnameseSemanticPhraser.planParagraph(
                                    fullParagraphText = effectiveSegmentSource,
                                    startCharOffset = item.paragraphCharOffset
                                )
                                if (semanticPlan.phrases.isEmpty() || semanticPlan.sentenceTexts.isEmpty()) continue

                                val safeStartSentence = item.startSentenceIndex.coerceIn(
                                    0,
                                    semanticPlan.sentenceTexts.lastIndex
                                )

                                val turboVoice = turboVoiceCache.getOrPut(item.voiceName) {
                                    VieNeuTurboVoiceRepository.loadVoiceData(appContext, item.voiceName)
                                        ?: throw IllegalStateException(
                                            "Không tìm thấy dữ liệu giọng Turbo \"${item.voiceName}\"."
                                        )
                                }

                                // Nhóm các cụm ngữ nghĩa theo từng câu Cấp 1 để giữ nguyên cửa sổ đệm RAM 1–2 câu
                                // của từ điển "Sửa cách đọc" (PronunciationDictionaryManager).
                                val phrasesBySentence = semanticPlan.phrases
                                    .filter { it.sentenceIndex >= safeStartSentence }
                                    .groupBy { it.sentenceIndex }

                                for (sentIdx in safeStartSentence..semanticPlan.sentenceTexts.lastIndex) {
                                    if (!isActive || cancelFlag.get()) return@launch
                                    val sentencePhrases = phrasesBySentence[sentIdx].orEmpty()
                                    if (sentencePhrases.isEmpty()) continue

                                    val latestRev = PronunciationDictionaryManager.currentRevision()
                                    if (latestRev != pronunciationRevision) {
                                        pronunciationWindow.clear()
                                        pronunciationWindow = PronunciationDictionaryManager.createWindowForBook(appContext, bookId)
                                        pronunciationRevision = latestRev
                                    }

                                    // Giữ nguyên bộ đệm trượt 1–2 câu trong RAM của từ điển "Sửa cách đọc"
                                    val resolvedWholeSentence = pronunciationWindow.consumeWithLookahead(
                                        paragraphIndex = item.paragraphIndex,
                                        sentences = semanticPlan.sentenceTexts,
                                        sentenceIndex = sentIdx
                                    )

                                    sentencePhrases.forEachIndexed { subIdx, phrase ->
                                        if (!isActive || cancelFlag.get()) return@launch

                                        // Thermal-aware pacing: chỉ nghỉ mát ngắn ở đầu câu khi đã đệm >= 2 cụm phía trước
                                        if (subIdx == 0) {
                                            val queuedNow = bufferedChunks.get()
                                            if (queuedNow >= 3) {
                                                delay(THERMAL_COOLDOWN_HIGH_MS)
                                            } else if (queuedNow >= 2) {
                                                delay(THERMAL_COOLDOWN_MODERATE_MS)
                                            }
                                            if (!isActive || cancelFlag.get()) return@launch
                                        }

                                        // Áp dụng "Sửa cách đọc" trên từng cụm (không bao giờ sửa displayText gốc)
                                        val spokenAfterDict = when {
                                            !pronunciationWindow.hasRules -> phrase.displayText
                                            sentencePhrases.size == 1 -> resolvedWholeSentence
                                            else -> pronunciationWindow.applyToSentence(phrase.displayText)
                                        }
                                        if (spokenAfterDict.isBlank()) return@forEachIndexed

                                        // Gắn mồi dấu phẩy `,` nội bộ CHỈ cho chuỗi TTS (Cấp 2 & Cấp 3) để hạ giọng mềm mại
                                        val ttsInputText = VietnameseSemanticPhraser.buildVieNeuTtsInput(
                                            spokenBeforeNormalize = spokenAfterDict,
                                            pauseTier = phrase.pauseTier,
                                            context = appContext
                                        )
                                        if (ttsInputText.isBlank()) return@forEachIndexed

                                        val seed = 42L + (item.paragraphIndex * 131L) + (sentIdx * 17L) + subIdx
                                        val pcm = readyTurbo.synthesizeTextChunkPcm16(
                                            rawChunkText = ttsInputText,
                                            voice = turboVoice,
                                            speed = item.speed,
                                            seed = seed,
                                            alreadyNormalized = true,
                                            isCancelled = { !isActive || cancelFlag.get() }
                                        )
                                        if (!isActive || cancelFlag.get()) return@launch
                                        if (pcm.isNotEmpty()) {
                                            applyEdgeFadeInOut(pcm)
                                            val effectivePauseTier = if (
                                                !item.isFinalSegmentOfParagraph &&
                                                phrase.pauseTier == PhrasePauseTier.PARAGRAPH_END
                                            ) {
                                                PhrasePauseTier.CLAUSE_PAUSE
                                            } else {
                                                phrase.pauseTier
                                            }
                                            val rendered = RenderedChapterChunk(
                                                paragraphIndex = item.paragraphIndex,
                                                paragraphCharOffset = item.paragraphCharOffset,
                                                sentencesOfParagraph = semanticPlan.sentenceTexts,
                                                sentenceIndex = sentIdx,
                                                sentenceText = phrase.sentenceDisplayText,
                                                displayChunkText = phrase.displayText,
                                                phraseWordSpans = phrase.wordSpans,
                                                startWordIndex = phrase.startWordIndex,
                                                endWordIndex = phrase.endWordIndex,
                                                speakerLabel = item.speakerLabel,
                                                isFirstChunkOfSentence = subIdx == 0,
                                                isLastChunkOfParagraph = effectivePauseTier == PhrasePauseTier.PARAGRAPH_END,
                                                pauseTier = effectivePauseTier,
                                                pcm16 = pcm
                                            )
                                            channel.send(rendered)
                                            bufferedChunks.incrementAndGet()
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
                    var pendingSecondChunk: RenderedChapterChunk? = null
                    val scheduledChunks = ConcurrentLinkedQueue<ScheduledPlaybackChunk>()
                    var totalWrittenFrames = 0L

                    // Bộ đồng bộ vệt sáng theo đúng mốc PCM thực tế (AudioTrack.playbackHeadPosition):
                    // - Chạy mượt từng từ trong [spokenStartFrame..spokenEndFrame]
                    // - Dừng giữ vệt sáng ổn định ở từ cuối cụm suốt khoảng lặng hơi thở [spokenEndFrame..pauseEndFrame]
                    // - Nhảy chính xác tới startWordIndex của cụm kế tiếp ngay khi cụm mới cất tiếng.
                    val highlightTicker = launch(Dispatchers.Default) {
                        var lastAnnouncedKey = ""
                        while (isActive && !cancelFlag.get()) {
                            val headFrame = runCatching {
                                track.playbackHeadPosition.toLong() and 0xFFFFFFFFL
                            }.getOrDefault(0L)

                            // Chỉ loại bỏ cụm khi đã phát XONG CẢ phần âm thanh lẫn khoảng lặng lấy hơi của cụm đó
                            while (true) {
                                val peek = scheduledChunks.peek() ?: break
                                if (headFrame >= peek.pauseEndFrame && scheduledChunks.size > 1) {
                                    scheduledChunks.poll()
                                } else {
                                    break
                                }
                            }

                            val active = scheduledChunks.peek()
                            if (active != null && headFrame >= active.spokenStartFrame) {
                                val chunkKey = "${active.paragraphIndex}_${active.sentenceIndex}_${active.spokenStartFrame}"
                                if (chunkKey != lastAnnouncedKey) {
                                    lastAnnouncedKey = chunkKey
                                    onItemStarted(
                                        active.paragraphIndex,
                                        active.sentencesOfParagraph,
                                        active.sentenceIndex,
                                        active.sentenceText,
                                        active.speakerLabel
                                    )
                                }

                                val inBreathPause = headFrame >= active.spokenEndFrame
                                val spokenFrames = (active.spokenEndFrame - active.spokenStartFrame).coerceAtLeast(1L)
                                val spokenProgress = if (inBreathPause) {
                                    1.0f
                                } else {
                                    ((headFrame - active.spokenStartFrame).toFloat() / spokenFrames.toFloat())
                                        .coerceIn(0f, 1f)
                                }

                                val spans = active.phraseWordSpans
                                if (spans.isNotEmpty()) {
                                    val localWordIdx = if (inBreathPause) {
                                        spans.lastIndex
                                    } else {
                                        TtsWordHighlightTracker.resolveWordIndexAtProgress(spans, spokenProgress)
                                            .coerceIn(0, spans.lastIndex)
                                    }
                                    val activeSpan = spans[localWordIdx]
                                    val globalWordIdx = active.startWordIndex + localWordIdx
                                    onWordHighlightSync(
                                        active.paragraphIndex,
                                        active.sentenceIndex,
                                        active.sentenceText,
                                        globalWordIdx,
                                        active.startWordIndex,
                                        active.endWordIndex,
                                        activeSpan,
                                        inBreathPause
                                    )
                                } else {
                                    onChunkPlaybackProgress(
                                        active.paragraphIndex,
                                        active.paragraphCharOffset,
                                        active.sentenceIndex,
                                        active.sentenceText,
                                        active.displayChunkText,
                                        spokenProgress
                                    )
                                }
                            }
                            delay(WORD_SYNC_TICK_MS)
                        }
                    }

                    try {
                        val firstResult = channel.receiveCatching()
                        if (firstResult.isClosed) {
                            firstResult.exceptionOrNull()?.let { throw it }
                            if (showingLoading) onSynthesizingChanged(false)
                            return@coroutineScope
                        }
                        val firstChunk = firstResult.getOrNull() ?: return@coroutineScope
                        bufferedChunks.decrementAndGet().coerceAtLeast(0)

                        if (firstChunk.pcm16.size < PRE_ROLL_SHORT_CHUNK_SAMPLES && isActive && !cancelFlag.get()) {
                            val secondResult = channel.receiveCatching()
                            if (secondResult.isSuccess) {
                                pendingSecondChunk = secondResult.getOrNull()
                                if (pendingSecondChunk != null) {
                                    bufferedChunks.decrementAndGet().coerceAtLeast(0)
                                }
                            } else if (secondResult.exceptionOrNull() != null) {
                                throw secondResult.exceptionOrNull()!!
                            }
                        }

                        track.play()
                        var nextChunk: RenderedChapterChunk? = firstChunk
                        while (nextChunk != null && isActive && !cancelFlag.get()) {
                            val chunk = nextChunk
                            if (showingLoading) {
                                showingLoading = false
                                onSynthesizingChanged(false)
                            }

                            val silence = when (chunk.pauseTier) {
                                PhrasePauseTier.PHRASE_BREATH -> breathSilenceBuffer
                                PhrasePauseTier.CLAUSE_PAUSE -> clauseSilenceBuffer
                                PhrasePauseTier.SENTENCE_END -> sentenceSilenceBuffer
                                PhrasePauseTier.PARAGRAPH_END -> paragraphSilenceBuffer
                            }

                            val spokenStartFrame = totalWrittenFrames
                            val spokenEndFrame = spokenStartFrame + chunk.pcm16.size.toLong()
                            val pauseEndFrame = spokenEndFrame + silence.size.toLong()

                            scheduledChunks.add(
                                ScheduledPlaybackChunk(
                                    spokenStartFrame = spokenStartFrame,
                                    spokenEndFrame = spokenEndFrame,
                                    pauseEndFrame = pauseEndFrame,
                                    paragraphIndex = chunk.paragraphIndex,
                                    paragraphCharOffset = chunk.paragraphCharOffset,
                                    sentencesOfParagraph = chunk.sentencesOfParagraph,
                                    sentenceIndex = chunk.sentenceIndex,
                                    sentenceText = chunk.sentenceText,
                                    displayChunkText = chunk.displayChunkText,
                                    phraseWordSpans = chunk.phraseWordSpans,
                                    startWordIndex = chunk.startWordIndex,
                                    endWordIndex = chunk.endWordIndex,
                                    pauseTier = chunk.pauseTier,
                                    speakerLabel = chunk.speakerLabel
                                )
                            )

                            // Khởi tạo ngay vệt sáng ở từ đầu tiên của cụm mở màn trước khi AudioTrack nhích frame
                            if (spokenStartFrame == 0L) {
                                onItemStarted(
                                    chunk.paragraphIndex,
                                    chunk.sentencesOfParagraph,
                                    chunk.sentenceIndex,
                                    chunk.sentenceText,
                                    chunk.speakerLabel
                                )
                                val firstSpan = chunk.phraseWordSpans.firstOrNull()
                                if (firstSpan != null) {
                                    onWordHighlightSync(
                                        chunk.paragraphIndex,
                                        chunk.sentenceIndex,
                                        chunk.sentenceText,
                                        chunk.startWordIndex,
                                        chunk.startWordIndex,
                                        chunk.endWordIndex,
                                        firstSpan,
                                        false
                                    )
                                } else {
                                    onChunkPlaybackProgress(
                                        chunk.paragraphIndex,
                                        chunk.paragraphCharOffset,
                                        chunk.sentenceIndex,
                                        chunk.sentenceText,
                                        chunk.displayChunkText,
                                        0f
                                    )
                                }
                            }

                            writePcmChunked(track, chunk.pcm16) { !isActive || cancelFlag.get() }
                            totalWrittenFrames += chunk.pcm16.size.toLong()

                            if (isActive && !cancelFlag.get() && silence.isNotEmpty()) {
                                writePcmChunked(track, silence) { !isActive || cancelFlag.get() }
                                totalWrittenFrames += silence.size.toLong()
                            }

                            if (pendingSecondChunk != null) {
                                nextChunk = pendingSecondChunk
                                pendingSecondChunk = null
                                continue
                            }

                            val immediate = channel.tryReceive()
                            nextChunk = when {
                                immediate.isSuccess -> {
                                    bufferedChunks.decrementAndGet().coerceAtLeast(0)
                                    immediate.getOrNull()
                                }
                                immediate.isClosed -> {
                                    immediate.exceptionOrNull()?.let { throw it }
                                    null
                                }
                                else -> {
                                    if (!showingLoading) {
                                        showingLoading = true
                                        onSynthesizingChanged(true)
                                    }
                                    val awaited = channel.receiveCatching()
                                    if (awaited.isClosed) {
                                        awaited.exceptionOrNull()?.let { throw it }
                                        null
                                    } else {
                                        bufferedChunks.decrementAndGet().coerceAtLeast(0)
                                        awaited.getOrNull()
                                    }
                                }
                            }
                        }

                        // Chờ xả hết đuôi âm thanh + khoảng lặng của cụm cuối để không cắt cụt từ cuối cùng
                        var drainWaitedMs = 0L
                        while (isActive && !cancelFlag.get() && drainWaitedMs < 950L) {
                            val head = runCatching {
                                track.playbackHeadPosition.toLong() and 0xFFFFFFFFL
                            }.getOrDefault(totalWrittenFrames)
                            if (head >= (totalWrittenFrames - 1024L).coerceAtLeast(0L)) break
                            delay(30L)
                            drainWaitedMs += 30L
                        }

                        if (showingLoading) {
                            onSynthesizingChanged(false)
                        }
                    } finally {
                        highlightTicker.cancel()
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
                    onError(t.message ?: "Lỗi tổng hợp giọng nói VieNeu-TTS v3 Turbo.")
                }
            }
        }
    }

    /**
     * Plays a list of sentences seamlessly with smart sub-chunking and background prefetching
     * (used for voice preview & pronunciation dictionary samples).
     */
    fun playSentences(
        sentences: List<String>,
        sentenceIndexOffset: Int,
        voiceName: String,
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
                val readyTurbo = ensureTurboEngineReady()
                VietnameseCompoundDictionary.ensureLoaded(appContext)
                if (!isActive || cancelFlag.get()) return@launch

                val turboVoice = VieNeuTurboVoiceRepository.loadVoiceData(appContext, voiceName)
                    ?: throw IllegalStateException("Không tìm thấy dữ liệu giọng \"$voiceName\" trong voices_v3_turbo.json.")

                val sampleRate = TURBO_SAMPLE_RATE
                val breathSilenceBuffer = ShortArray((sampleRate * PhrasePauseTier.PHRASE_BREATH.pauseMs) / 1000)
                val clauseSilenceBuffer = ShortArray((sampleRate * PhrasePauseTier.CLAUSE_PAUSE.pauseMs) / 1000)
                val sentenceSilenceBuffer = ShortArray((sampleRate * PhrasePauseTier.SENTENCE_END.pauseMs) / 1000)

                val channel = Channel<RenderedChunk>(capacity = PREVIEW_PREFETCH_CAPACITY)

                coroutineScope {
                    val producer = launch(Dispatchers.IO) {
                        try {
                            sentences.forEachIndexed { idx, rawSentence ->
                                if (!isActive || cancelFlag.get()) return@launch
                                val trimmed = rawSentence.trim()
                                if (trimmed.isEmpty()) return@forEachIndexed

                                val plan = VietnameseSemanticPhraser.planParagraph(trimmed)
                                if (plan.phrases.isEmpty()) return@forEachIndexed

                                plan.phrases.forEachIndexed { subIdx, phrase ->
                                    if (!isActive || cancelFlag.get()) return@launch
                                    val ttsText = VietnameseSemanticPhraser.buildVieNeuTtsInput(
                                        spokenBeforeNormalize = phrase.displayText,
                                        pauseTier = phrase.pauseTier,
                                        context = appContext
                                    )
                                    if (ttsText.isBlank()) return@forEachIndexed
                                    val seed = 42L + (idx * 17L) + subIdx
                                    val pcm = readyTurbo.synthesizeTextChunkPcm16(
                                        rawChunkText = ttsText,
                                        voice = turboVoice,
                                        speed = speed,
                                        seed = seed,
                                        alreadyNormalized = true,
                                        isCancelled = { !isActive || cancelFlag.get() }
                                    )
                                    if (!isActive || cancelFlag.get()) return@launch
                                    if (pcm.isNotEmpty()) {
                                        applyEdgeFadeInOut(pcm)
                                        val effectiveTier = if (phrase.pauseTier == PhrasePauseTier.PARAGRAPH_END) {
                                            PhrasePauseTier.SENTENCE_END
                                        } else {
                                            phrase.pauseTier
                                        }
                                        channel.send(
                                            RenderedChunk(
                                                sentenceIndex = sentenceIndexOffset + idx,
                                                sentenceText = trimmed,
                                                isFirstChunkOfSentence = subIdx == 0,
                                                pauseTier = effectiveTier,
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
                                val silence = when (chunk.pauseTier) {
                                    PhrasePauseTier.PHRASE_BREATH -> breathSilenceBuffer
                                    PhrasePauseTier.CLAUSE_PAUSE -> clauseSilenceBuffer
                                    PhrasePauseTier.SENTENCE_END, PhrasePauseTier.PARAGRAPH_END -> sentenceSilenceBuffer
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
                    onError(t.message ?: "Lỗi tổng hợp giọng nói VieNeu-TTS v3 Turbo.")
                }
            }
        }
    }

    /**
     * Synthesizes and plays a short sample phrase for voice preview (48 kHz Turbo).
     */
    fun previewVoice(
        voiceName: String,
        speed: Float,
        onSynthesizingChanged: (Boolean) -> Unit,
        onCompleted: () -> Unit,
        onError: (String) -> Unit
    ) {
        val sampleText = if (voiceName == VieNeuTurboVoiceRepository.DRAFT_VOICE_KEY) {
            val draftName = VieNeuTurboVoiceRepository.getDraftVoice()?.meta?.name?.takeIf { it.isNotBlank() }
            if (draftName != null) {
                "Xin chào, đây là giọng đọc nhân bản Turbo $draftName chất lượng cao 48 kHz."
            } else {
                "Xin chào, đây là giọng đọc sách Turbo 48 kHz vừa được nhân bản từ tệp âm thanh mẫu của bạn."
            }
        } else {
            "Xin chào, tôi là $voiceName. Đây là giọng đọc sách trí tuệ nhân tạo VieNeu v3 Turbo 48 kHz chạy hoàn toàn ngoại tuyến."
        }
        playSentences(
            sentences = listOf(sampleText),
            sentenceIndexOffset = 0,
            voiceName = voiceName,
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
            speed = speed,
            sentencePauseMs = VieNeuTextNormalizer.SENTENCE_PAUSE_MS,
            onSynthesizingChanged = onSynthesizingChanged,
            onSentenceStarted = { _, _ -> },
            onCompleted = onCompleted,
            onError = onError
        )
    }

    /**
     * Làm mượt biên 2ms đầu / 4ms cuối của mỗi cụm PCM16 trước khi nối với khoảng lặng hơi thở
     * (`140ms` / `280ms` / `550ms` / `680ms`) để triệt tiêu hoàn toàn tiếng "tách" chuyển đoạn.
     */
    private fun applyEdgeFadeInOut(pcm: ShortArray) {
        if (pcm.size < 64) return
        val fadeInSamples = minOf(PCM_FADE_IN_SAMPLES, pcm.size / 4)
        for (i in 0 until fadeInSamples) {
            val gain = i.toFloat() / fadeInSamples.toFloat()
            pcm[i] = (pcm[i] * gain).toInt().toShort()
        }
        val fadeOutSamples = minOf(PCM_FADE_OUT_SAMPLES, pcm.size / 4)
        val fadeOutStart = pcm.size - fadeOutSamples
        for (i in 0 until fadeOutSamples) {
            val gain = (fadeOutSamples - 1 - i).toFloat() / fadeOutSamples.toFloat()
            pcm[fadeOutStart + i] = (pcm[fadeOutStart + i] * gain).toInt().toShort()
        }
    }

    @Synchronized
    private fun ensureTurboEngineReady(): VieNeuTurboOnnxEngine {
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
     * Khóa cứng AudioTrack đúng tần số gốc 48000 Hz, MONO, PCM 16-bit,
     * với kích thước bộ đệm = AudioTrack.getMinBufferSize(...) * 4 để triệt tiêu rè/giật khi chuyển câu.
     */
    private fun createAudioTrack(sampleRate: Int = TURBO_SAMPLE_RATE): AudioTrack {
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
        private const val TURBO_SAMPLE_RATE = VieNeuTurboOnnxEngine.SAMPLE_RATE // 48000 Hz
        private const val AUDIO_TRACK_BUFFER_MULTIPLIER = 4

        // Bounded lookahead keeps 2–4 chunks ready (0 ms wait at transitions) while avoiding runaway SoC heat
        internal const val CHAPTER_PREFETCH_CAPACITY = 4
        private const val PREVIEW_PREFETCH_CAPACITY = 3

        // Optimal Turbo chunk sizing: keeps full continuous sentences intact (<= 32 words) so mid-sentence
        // pauses never break natural Vietnamese flow while still capping AR attention latency.
        internal const val TURBO_MAX_CHUNK_WORDS = 32
        internal const val MIN_TURBO_CHUNK_CHARS = 20
        internal const val MAX_MERGED_CHUNK_CHARS = 170

        // Pre-roll threshold: if opening chunk is < 2.2s audio, prefetch chunk #2 before starting AudioTrack
        private const val PRE_ROLL_SHORT_CHUNK_SAMPLES = (TURBO_SAMPLE_RATE * 22) / 10

        // Thermal breathers applied ONLY when >= 2 chunks are already buffered ahead of the speaker
        private const val THERMAL_COOLDOWN_MODERATE_MS = 140L
        private const val THERMAL_COOLDOWN_HIGH_MS = 260L

        // Lightweight speaker-head polling interval for crisp word-by-word & breath-pause highlight sync
        private const val WORD_SYNC_TICK_MS = 25L

        // Micro edge-fades (2ms in, 4ms out at 48 kHz) to keep PCM-to-silence transitions 100% click-free
        private const val PCM_FADE_IN_SAMPLES = (TURBO_SAMPLE_RATE * 2) / 1000
        private const val PCM_FADE_OUT_SAMPLES = (TURBO_SAMPLE_RATE * 4) / 1000

        /**
         * Merges ultra-short adjacent sentences (`< MIN_TURBO_CHUNK_CHARS = 20` chars) within the same
         * paragraph (matching `phonemize_text.py` `_merge_short_chunks`) so Turbo's autoregressive model
         * always has sufficient phonetic context and never hallucinates on brief interjections or
         * reduplicative phrases (e.g. `"Tí tách tí tách."`).
         */
        internal fun mergeShortParagraphSentences(
            rawSentences: List<String>,
            resolvedSentences: List<Pair<Int, String>>
        ): List<PlannedSentenceUtterance> {
            if (resolvedSentences.isEmpty()) return emptyList()
            val out = ArrayList<PlannedSentenceUtterance>(resolvedSentences.size)
            var i = 0
            while (i < resolvedSentences.size) {
                val (leadIdx, firstSpoken) = resolvedSentences[i]
                val leadRaw = rawSentences.getOrElse(leadIdx) { firstSpoken }.trim()
                val displaySb = StringBuilder(leadRaw)
                val sb = StringBuilder(firstSpoken.trim())
                var endIdx = i

                // Merge forward while current utterance is shorter than MIN_TURBO_CHUNK_CHARS
                while (sb.length < MIN_TURBO_CHUNK_CHARS && endIdx + 1 < resolvedSentences.size) {
                    val (nextIdx, nextSpokenRaw) = resolvedSentences[endIdx + 1]
                    val nextSpoken = nextSpokenRaw.trim()
                    val nextDisplay = rawSentences.getOrElse(nextIdx) { nextSpoken }.trim()
                    if (sb.length + 1 + nextSpoken.length > MAX_MERGED_CHUNK_CHARS) break
                    if (sb.isNotEmpty() && sb.last() !in setOf('.', '!', '?', ',', ';', ':')) {
                        sb.append(',')
                    }
                    sb.append(' ').append(nextSpoken)
                    if (nextDisplay.isNotEmpty()) {
                        displaySb.append(' ').append(nextDisplay)
                    }
                    endIdx++
                }

                val isLast = endIdx == resolvedSentences.lastIndex
                // If the trailing sentence in the paragraph is ultra-short, merge it onto the previous utterance
                if (isLast && sb.length < MIN_TURBO_CHUNK_CHARS && out.isNotEmpty()) {
                    val prev = out.last()
                    if (prev.spokenText.length + 1 + sb.length <= MAX_MERGED_CHUNK_CHARS) {
                        val merged = buildString {
                            append(prev.spokenText)
                            if (isNotEmpty() && last() !in setOf('.', '!', '?', ',', ';', ':')) {
                                append(',')
                            }
                            append(' ')
                            append(sb)
                        }
                        val mergedDisplay = buildString {
                            append(prev.displayText)
                            if (displaySb.isNotEmpty()) {
                                append(' ')
                                append(displaySb)
                            }
                        }
                        out[out.lastIndex] = prev.copy(
                            displayText = mergedDisplay,
                            spokenText = merged,
                            isLastInParagraph = true
                        )
                        break
                    }
                }

                out.add(
                    PlannedSentenceUtterance(
                        leadSentenceIndex = leadIdx,
                        leadSentenceText = leadRaw,
                        displayText = displaySb.toString(),
                        spokenText = sb.toString(),
                        isLastInParagraph = isLast
                    )
                )
                i = endIdx + 1
            }
            return out
        }
    }
}
