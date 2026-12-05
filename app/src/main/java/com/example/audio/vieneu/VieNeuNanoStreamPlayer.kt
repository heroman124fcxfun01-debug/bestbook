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
        val voiceName: String,
        val speakerLabel: String,
        val speed: Float
    )

    internal data class PlannedSentenceUtterance(
        val leadSentenceIndex: Int,
        val leadSentenceText: String,
        val displayText: String,
        val spokenText: String,
        val isLastInParagraph: Boolean
    )

    private data class UtteranceSubChunk(
        val displayText: String,
        val spokenText: String,
        val pauseAfterMs: Int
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
        val paragraphCharOffset: Int,
        val sentencesOfParagraph: List<String>,
        val sentenceIndex: Int,
        val sentenceText: String,
        val displayChunkText: String,
        val speakerLabel: String,
        val isFirstChunkOfSentence: Boolean,
        val isLastChunkOfParagraph: Boolean,
        val pauseAfterMs: Int,
        val pcm16: ShortArray
    )

    private data class ScheduledPlaybackChunk(
        val startFrame: Long,
        val endFrame: Long,
        val paragraphIndex: Int,
        val paragraphCharOffset: Int,
        val sentencesOfParagraph: List<String>,
        val sentenceIndex: Int,
        val sentenceText: String,
        val displayChunkText: String,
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
                val effectiveSentencePauseMs = sentencePauseMs.coerceIn(140, 1200)
                val clausePauseMs = (effectiveSentencePauseMs * 0.55f).toInt().coerceIn(110, 260)
                val paragraphPauseMs = max(
                    effectiveSentencePauseMs,
                    interParagraphPauseMs.coerceIn(260, 1100)
                )
                val clauseSilenceBuffer = ShortArray((sampleRate * clausePauseMs) / 1000)
                val sentenceSilenceBuffer = ShortArray((sampleRate * effectiveSentencePauseMs) / 1000)
                val paragraphSilenceBuffer = ShortArray((sampleRate * paragraphPauseMs) / 1000)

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
                                if (item.sentences.isEmpty()) continue
                                val safeStart = item.startSentenceIndex.coerceIn(0, item.sentences.lastIndex)

                                val turboVoice = turboVoiceCache.getOrPut(item.voiceName) {
                                    VieNeuTurboVoiceRepository.loadVoiceData(appContext, item.voiceName)
                                        ?: throw IllegalStateException(
                                            "Không tìm thấy dữ liệu giọng Turbo \"${item.voiceName}\"."
                                        )
                                }

                                // Resolve pronunciation dictionary for every remaining sentence in the paragraph
                                val resolvedSentences = ArrayList<Pair<Int, String>>(item.sentences.size - safeStart)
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
                                    if (spokenSentence.isNotBlank()) {
                                        resolvedSentences.add(sentIdx to spokenSentence)
                                    }
                                }

                                val plannedUtterances = mergeShortParagraphSentences(
                                    rawSentences = item.sentences,
                                    resolvedSentences = resolvedSentences
                                )

                                for (planned in plannedUtterances) {
                                    if (!isActive || cancelFlag.get()) return@launch
                                    val naturalUtterances = buildNaturalUtterancesWithDisplay(
                                        rawDisplayText = planned.displayText,
                                        rawSpokenText = planned.spokenText
                                    )
                                    if (naturalUtterances.isEmpty()) continue

                                    naturalUtterances.forEachIndexed { subIdx, subChunk ->
                                        if (!isActive || cancelFlag.get()) return@launch

                                        // Thermal-aware pacing: apply brief cooldown ONLY at sentence boundaries (subIdx == 0)
                                        // when >= 2 chunks are safely queued ahead, NEVER mid-sentence between sub-chunks.
                                        if (subIdx == 0) {
                                            val queuedNow = bufferedChunks.get()
                                            if (queuedNow >= 3) {
                                                delay(THERMAL_COOLDOWN_HIGH_MS)
                                            } else if (queuedNow >= 2) {
                                                delay(THERMAL_COOLDOWN_MODERATE_MS)
                                            }
                                            if (!isActive || cancelFlag.get()) return@launch
                                        }

                                        val seed = 42L + (item.paragraphIndex * 131L) + (planned.leadSentenceIndex * 17L) + subIdx
                                        val pcm = readyTurbo.synthesizeTextChunkPcm16(
                                            rawChunkText = subChunk.spokenText,
                                            voice = turboVoice,
                                            speed = item.speed,
                                            seed = seed,
                                            alreadyNormalized = true,
                                            isCancelled = { !isActive || cancelFlag.get() }
                                        )
                                        if (!isActive || cancelFlag.get()) return@launch
                                        if (pcm.isNotEmpty()) {
                                            val isLastSub = subIdx == naturalUtterances.lastIndex
                                            val rendered = RenderedChapterChunk(
                                                paragraphIndex = item.paragraphIndex,
                                                paragraphCharOffset = item.paragraphCharOffset,
                                                sentencesOfParagraph = item.sentences,
                                                sentenceIndex = planned.leadSentenceIndex,
                                                sentenceText = planned.leadSentenceText,
                                                displayChunkText = subChunk.displayText,
                                                speakerLabel = item.speakerLabel,
                                                isFirstChunkOfSentence = subIdx == 0,
                                                isLastChunkOfParagraph = planned.isLastInParagraph && isLastSub,
                                                pauseAfterMs = subChunk.pauseAfterMs,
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

                    // Real-time speaker-synced highlight ticker driven by AudioTrack.playbackHeadPosition
                    val highlightTicker = launch(Dispatchers.Default) {
                        var lastAnnouncedKey = ""
                        while (isActive && !cancelFlag.get()) {
                            val headFrame = runCatching {
                                track.playbackHeadPosition.toLong() and 0xFFFFFFFFL
                            }.getOrDefault(0L)

                            // Drop chunks that have completely finished playing out of the speaker
                            while (true) {
                                val peek = scheduledChunks.peek() ?: break
                                if (headFrame >= peek.endFrame && scheduledChunks.size > 1) {
                                    scheduledChunks.poll()
                                } else {
                                    break
                                }
                            }

                            val active = scheduledChunks.peek()
                            if (active != null && headFrame >= active.startFrame) {
                                val chunkKey = "${active.paragraphIndex}_${active.sentenceIndex}_${active.startFrame}"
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
                                val spanFrames = (active.endFrame - active.startFrame).coerceAtLeast(1L)
                                val progress = ((headFrame - active.startFrame).toFloat() / spanFrames.toFloat())
                                    .coerceIn(0f, 1f)
                                onChunkPlaybackProgress(
                                    active.paragraphIndex,
                                    active.paragraphCharOffset,
                                    active.sentenceIndex,
                                    active.sentenceText,
                                    active.displayChunkText,
                                    progress
                                )
                            }
                            delay(WORD_SYNC_TICK_MS)
                        }
                    }

                    try {
                        // Receive the very first chunk; if it's very short (< 2.2s), wait briefly for chunk #2
                        // so playback begins with enough runway for seamless transition into sentence 2.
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

                            val startFrame = totalWrittenFrames
                            val endFrame = startFrame + chunk.pcm16.size.toLong()
                            scheduledChunks.add(
                                ScheduledPlaybackChunk(
                                    startFrame = startFrame,
                                    endFrame = endFrame,
                                    paragraphIndex = chunk.paragraphIndex,
                                    paragraphCharOffset = chunk.paragraphCharOffset,
                                    sentencesOfParagraph = chunk.sentencesOfParagraph,
                                    sentenceIndex = chunk.sentenceIndex,
                                    sentenceText = chunk.sentenceText,
                                    displayChunkText = chunk.displayChunkText,
                                    speakerLabel = chunk.speakerLabel
                                )
                            )

                            // Immediately seed highlight on the very first chunk before AudioTrack advances
                            if (startFrame == 0L) {
                                onItemStarted(
                                    chunk.paragraphIndex,
                                    chunk.sentencesOfParagraph,
                                    chunk.sentenceIndex,
                                    chunk.sentenceText,
                                    chunk.speakerLabel
                                )
                                onChunkPlaybackProgress(
                                    chunk.paragraphIndex,
                                    chunk.paragraphCharOffset,
                                    chunk.sentenceIndex,
                                    chunk.sentenceText,
                                    chunk.displayChunkText,
                                    0f
                                )
                            }

                            writePcmChunked(track, chunk.pcm16) { !isActive || cancelFlag.get() }
                            totalWrittenFrames += chunk.pcm16.size.toLong()

                            if (isActive && !cancelFlag.get()) {
                                val silence = when {
                                    chunk.isLastChunkOfParagraph -> paragraphSilenceBuffer
                                    chunk.pauseAfterMs <= VieNeuTextNormalizer.FORCED_SPLIT_PAUSE_MS -> null
                                    chunk.pauseAfterMs >= VieNeuTextNormalizer.SENTENCE_PAUSE_MS -> sentenceSilenceBuffer
                                    else -> clauseSilenceBuffer
                                }
                                if (silence != null && silence.isNotEmpty()) {
                                    writePcmChunked(track, silence) { !isActive || cancelFlag.get() }
                                    totalWrittenFrames += silence.size.toLong()
                                }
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

                        // Let the buffered tail of the final chunk finish playing out of the speaker
                        // so the last words aren't clipped and their word highlight completes cleanly.
                        var drainWaitedMs = 0L
                        while (isActive && !cancelFlag.get() && drainWaitedMs < 750L) {
                            val head = runCatching {
                                track.playbackHeadPosition.toLong() and 0xFFFFFFFFL
                            }.getOrDefault(totalWrittenFrames)
                            if (head >= (totalWrittenFrames - 1024L).coerceAtLeast(0L)) break
                            delay(35L)
                            drainWaitedMs += 35L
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
                val effectiveSentencePauseMs = sentencePauseMs.coerceIn(140, 1200)
                val clausePauseMs = (effectiveSentencePauseMs * 0.55f).toInt().coerceIn(110, 260)
                val clauseSilenceBuffer = ShortArray((sampleRate * clausePauseMs) / 1000)
                val sentenceSilenceBuffer = ShortArray((sampleRate * effectiveSentencePauseMs) / 1000)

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
                                    val pcm = readyTurbo.synthesizeTextChunkPcm16(
                                        rawChunkText = subChunk.text,
                                        voice = turboVoice,
                                        speed = speed,
                                        seed = seed,
                                        alreadyNormalized = true,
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
                                val silence = when {
                                    chunk.pauseAfterMs <= VieNeuTextNormalizer.FORCED_SPLIT_PAUSE_MS -> null
                                    chunk.pauseAfterMs >= VieNeuTextNormalizer.SENTENCE_PAUSE_MS -> sentenceSilenceBuffer
                                    else -> clauseSilenceBuffer
                                }
                                if (silence != null && silence.isNotEmpty()) {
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
     * Splits overly long sentences cleanly at natural commas/semicolons around [TURBO_MAX_CHUNK_WORDS]
     * words so each AR pass stays fast, low-memory, and low-heat without interrupting prosody.
     */
    private fun buildNaturalUtterancesWithDisplay(
        rawDisplayText: String,
        rawSpokenText: String
    ): List<UtteranceSubChunk> {
        val naturalSpoken = VieNeuTextNormalizer.splitIntoNaturalSentences(
            rawText = rawSpokenText,
            maxWords = TURBO_MAX_CHUNK_WORDS
        )
        if (naturalSpoken.isEmpty()) return emptyList()
        val naturalDisplay = VieNeuTextNormalizer.splitIntoNaturalSentences(
            rawText = rawDisplayText,
            maxWords = TURBO_MAX_CHUNK_WORDS
        )
        val out = ArrayList<UtteranceSubChunk>(naturalSpoken.size)
        naturalSpoken.forEachIndexed { idx, part ->
            val displayClause = naturalDisplay.getOrNull(idx)?.text?.takeIf { it.isNotBlank() } ?: part.text
            val normalized = VieNeuTextNormalizer.normalize(
                rawText = part.text,
                context = appContext,
                continuationClause = part.isForcedContinuation
            )
            if (normalized.isBlank()) return@forEachIndexed
            if (VieNeuTextNormalizer.countWords(normalized) > TURBO_MAX_CHUNK_WORDS) {
                val refined = VieNeuTextNormalizer.splitIntoNaturalSentences(
                    rawText = normalized,
                    maxWords = TURBO_MAX_CHUNK_WORDS,
                    finalPauseMs = part.pauseAfterMs
                )
                if (refined.isNotEmpty()) {
                    refined.forEach { r ->
                        val refinedText = if (r.isForcedContinuation) {
                            ensureContinuationPunctuation(r.text)
                        } else {
                            r.text
                        }
                        out.add(
                            UtteranceSubChunk(
                                displayText = displayClause,
                                spokenText = refinedText,
                                pauseAfterMs = r.pauseAfterMs
                            )
                        )
                    }
                    return@forEachIndexed
                }
            }
            out.add(
                UtteranceSubChunk(
                    displayText = displayClause,
                    spokenText = normalized,
                    pauseAfterMs = part.pauseAfterMs
                )
            )
        }
        return out
    }

    private fun buildNaturalUtterancesForSentence(
        rawSentence: String
    ): List<VieNeuTextNormalizer.SmartSubChunk> {
        val natural = VieNeuTextNormalizer.splitIntoNaturalSentences(
            rawText = rawSentence,
            maxWords = TURBO_MAX_CHUNK_WORDS
        )
        if (natural.isEmpty()) return emptyList()

        val finalUtterances = ArrayList<VieNeuTextNormalizer.SmartSubChunk>(natural.size)
        for (part in natural) {
            val normalized = VieNeuTextNormalizer.normalize(
                rawText = part.text,
                context = appContext,
                continuationClause = part.isForcedContinuation
            )
            if (normalized.isBlank()) continue
            if (VieNeuTextNormalizer.countWords(normalized) > TURBO_MAX_CHUNK_WORDS) {
                val refined = VieNeuTextNormalizer.splitIntoNaturalSentences(
                    rawText = normalized,
                    maxWords = TURBO_MAX_CHUNK_WORDS,
                    finalPauseMs = part.pauseAfterMs
                )
                if (refined.isNotEmpty()) {
                    refined.forEach { r ->
                        val refinedText = if (r.isForcedContinuation) {
                            ensureContinuationPunctuation(r.text)
                        } else {
                            r.text
                        }
                        finalUtterances.add(r.copy(text = refinedText))
                    }
                    continue
                }
            }
            finalUtterances.add(
                VieNeuTextNormalizer.SmartSubChunk(
                    text = normalized,
                    pauseAfterMs = part.pauseAfterMs,
                    isForcedContinuation = part.isForcedContinuation
                )
            )
        }
        return finalUtterances
    }

    private fun ensureContinuationPunctuation(text: String): String {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return trimmed
        return if (trimmed.last() in setOf('.', '!', '?', ',')) trimmed else "$trimmed,"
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

        // Lightweight speaker-head polling interval for smooth word-by-word highlight tracking
        private const val WORD_SYNC_TICK_MS = 35L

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
