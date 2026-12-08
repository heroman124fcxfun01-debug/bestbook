package com.example.wde

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.media.MediaPlayer
import android.os.Bundle
import android.os.SystemClock
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.webkit.WebView
import com.example.audio.AmbientSoundEngine
import com.example.audio.AmbientSoundTrack
import com.example.audio.VietnameseTtsTextNormalizer
import com.example.audio.vieneu.VieNeuTurboModelManager
import com.example.audio.vieneu.VieNeuTurboOnnxEngine
import com.example.audio.vieneu.VieNeuTurboVoiceData
import com.example.audio.vieneu.VieNeuTurboVoiceRepository
import com.example.data.LibraryManager
import com.example.data.ReaderPreferences
import com.example.service.BookAudioPlaybackService
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.TextRecognizer
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import java.text.Normalizer
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlin.coroutines.resume
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Trạng thái của chế độ Đọc trực tiếp WebView (Live Reader + Vision OCR + 2-Page Lookahead TTS).
 */
data class WdeLiveReaderState(
    val isLiveReaderActive: Boolean = false,
    val areControlsVisible: Boolean = true,
    val pageTurnMode: WdeLivePageTurnMode = WdeLivePageTurnMode.HORIZONTAL_SWIPE,
    val isPickingNextButton: Boolean = false,
    val autoTurnTimerEnabled: Boolean = false,
    val autoTurnIntervalSec: Int = 15,
    val autoTurnCountdownSec: Int = 15,
    val isSpeaking: Boolean = false,
    val isPaused: Boolean = false,
    val isOcrBusy: Boolean = false,
    val currentReadingPageNumber: Int = 0,
    val bufferedPageNumber: Int = 0,
    val currentSubtitle: String = "",
    val statusMessage: String = "",
    val isBlackScreenSaver: Boolean = false
)

/**
 * Động cơ Đọc trực tiếp WebView (Live Reader + Vision OCR + TTS gối đầu 2 trang):
 * 1. Chụp khung hình WebView (cắt 10% lề trên/dưới, thu nhỏ rộng tối đa 800px) -> ML Kit OCR offline -> giải phóng Bitmap ngay.
 * 2. Gối đầu 2 trang (2-Page Lookahead):
 *    - Bước 1: OCR Trang 1 -> tách câu ngắn -> phát âm thanh Trang 1 ngay lập tức.
 *    - Bước 2: Ngay khi OCR xong Trang 1 (trong lúc Trang 1 đang phát tiếng), chuyển WebView sang Trang 2
 *      (Chế độ 1 vuốt ngang 250ms hoặc Chế độ 2 cuộn đáy bấm nút sang chương), đợi 500ms, chụp & OCR Trang 2,
 *      đồng thời tổng hợp trước âm thanh cho 2 câu đầu của Trang 2.
 *    - Bước 3: Câu cuối Trang 1 vừa dứt -> phát lập tức câu 1 & 2 của Trang 2 đã đệm sẵn, đồng thời gối đầu sang Trang 3.
 *    - Tự động dừng khi nội dung mới trùng trang trước 2 lần liên tiếp.
 * 3. Đồng bộ với cài đặt TTS của ứng dụng (VieNeu-TTS v3 Turbo 48 kHz hoặc Android TTS Hệ thống + nhạc nền EQ/Ducking).
 * 4. Hỗ trợ hẹn giờ tự chuyển trang khi đọc mắt thường (5–60 giây/trang).
 */
object WdeLiveReaderEngine {

    private const val MAX_OCR_WIDTH_PX = 800
    private const val CROP_MARGIN_FRACTION = 0.10f
    private const val PAGE_SETTLE_DELAY_MS = 500L
    private const val VIENEU_SAMPLE_RATE = 48_000
    private const val LOOKAHEAD_PRE_SYNTH_SENTENCES = 2

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val _state = MutableStateFlow(WdeLiveReaderState())
    val state: StateFlow<WdeLiveReaderState> = _state.asStateFlow()

    private val pauseFlag = AtomicBoolean(false)
    private val stopFlag = AtomicBoolean(false)
    private val utteranceSeq = AtomicInteger(1)

    private var readingJob: Job? = null
    private var autoTurnJob: Job? = null

    private var textRecognizer: TextRecognizer? = null
    private var systemTts: TextToSpeech? = null
    private var systemTtsReady = false
    private val ttsCompletionMap = ConcurrentHashMap<String, CompletableDeferred<Boolean>>()

    private var activeMediaPlayer: MediaPlayer? = null
    private var activeAudioTrack: AudioTrack? = null
    private var vieNeuEngine: VieNeuTurboOnnxEngine? = null
    private val ambientEngine = AmbientSoundEngine()

    private sealed class PreparedAudio {
        data class Pcm48k(val samples: ShortArray) : PreparedAudio()
        data class WavFile(val file: File) : PreparedAudio()
        data class DirectSpeak(val text: String) : PreparedAudio()
    }

    private data class PreparedSentence(
        val text: String,
        val audio: PreparedAudio? = null
    )

    private data class LookaheadPageResult(
        val pageNumber: Int,
        val normalizedFingerprint: String,
        val sentences: List<PreparedSentence>,
        val isDuplicate: Boolean,
        val reachedEndOfBook: Boolean,
        val isEmpty: Boolean
    )

    // =========================================================================
    // Public Controls (UI Actions)
    // =========================================================================

    fun setLiveReaderActive(active: Boolean) {
        if (active) {
            _state.update {
                it.copy(
                    isLiveReaderActive = true,
                    areControlsVisible = true,
                    isPickingNextButton = false
                )
            }
        } else {
            exitLiveReader()
        }
    }

    fun setControlsVisible(visible: Boolean) {
        _state.update { it.copy(areControlsVisible = visible) }
    }

    fun setPageTurnMode(mode: WdeLivePageTurnMode) {
        _state.update {
            it.copy(
                pageTurnMode = mode,
                isPickingNextButton = if (mode == WdeLivePageTurnMode.HORIZONTAL_SWIPE) false else it.isPickingNextButton
            )
        }
    }

    fun setPickingNextButton(picking: Boolean) {
        _state.update {
            it.copy(
                isPickingNextButton = picking,
                pageTurnMode = if (picking) WdeLivePageTurnMode.VERTICAL_SCROLL_NEXT else it.pageTurnMode
            )
        }
    }

    fun setBlackScreenSaver(enabled: Boolean) {
        _state.update { it.copy(isBlackScreenSaver = enabled) }
    }

    fun setAutoTurnIntervalSec(seconds: Int) {
        val clamped = seconds.coerceIn(5, 60)
        _state.update {
            it.copy(
                autoTurnIntervalSec = clamped,
                autoTurnCountdownSec = if (it.autoTurnTimerEnabled) clamped.coerceAtMost(it.autoTurnCountdownSec) else clamped
            )
        }
    }

    fun toggleAutoTurnTimer(context: Context, enabled: Boolean) {
        autoTurnJob?.cancel()
        autoTurnJob = null
        if (!enabled) {
            _state.update {
                it.copy(
                    autoTurnTimerEnabled = false,
                    autoTurnCountdownSec = it.autoTurnIntervalSec
                )
            }
            return
        }
        // Nếu đang nghe đọc TTS, tạm dừng hẹn giờ mắt thường để tránh xung đột chuyển trang
        if (_state.value.isSpeaking) {
            stopSpeaking()
        }
        val interval = _state.value.autoTurnIntervalSec.coerceIn(5, 60)
        _state.update {
            it.copy(
                autoTurnTimerEnabled = true,
                autoTurnCountdownSec = interval,
                statusMessage = "Hẹn giờ lật trang mỗi ${interval}s"
            )
        }
        autoTurnJob = scope.launch {
            var remaining = _state.value.autoTurnIntervalSec.coerceIn(5, 60)
            while (isActive && _state.value.autoTurnTimerEnabled && _state.value.isLiveReaderActive) {
                _state.update { it.copy(autoTurnCountdownSec = remaining) }
                delay(1000L)
                remaining -= 1
                if (remaining <= 0) {
                    val wv = WdeScraperEngine.getActiveWebView()
                    if (wv != null) {
                        val mode = _state.value.pageTurnMode
                        val customTarget = WdeScraperEngine.state.value.savedNextTargetForHost
                        WdePageTurnController.performPageTurn(wv, mode, customTarget)
                    }
                    remaining = _state.value.autoTurnIntervalSec.coerceIn(5, 60)
                }
            }
        }
    }

    fun triggerManualNextPage() {
        scope.launch {
            val wv = WdeScraperEngine.getActiveWebView() ?: return@launch
            val mode = _state.value.pageTurnMode
            val customTarget = WdeScraperEngine.state.value.savedNextTargetForHost
            WdePageTurnController.performPageTurn(wv, mode, customTarget)
        }
    }

    fun togglePlayPauseSpeaking(context: Context) {
        val cur = _state.value
        when {
            cur.isSpeaking && !cur.isPaused -> pauseSpeaking()
            cur.isSpeaking && cur.isPaused -> resumeSpeaking()
            else -> startSpeaking(context)
        }
    }

    fun pauseSpeaking() {
        if (!_state.value.isSpeaking) return
        pauseFlag.set(true)
        runCatching { activeMediaPlayer?.pause() }
        runCatching { activeAudioTrack?.pause() }
        ambientEngine.setVoiceDucking(false)
        _state.update {
            it.copy(
                isPaused = true,
                statusMessage = "Đã tạm dừng đọc Trang ${it.currentReadingPageNumber.coerceAtLeast(1)}"
            )
        }
    }

    fun resumeSpeaking() {
        if (!_state.value.isSpeaking) return
        pauseFlag.set(false)
        runCatching { activeMediaPlayer?.start() }
        runCatching { activeAudioTrack?.play() }
        ambientEngine.setVoiceDucking(true)
        _state.update {
            it.copy(
                isPaused = false,
                statusMessage = buildProgressMessage(it.currentReadingPageNumber, it.bufferedPageNumber)
            )
        }
    }

    fun stopSpeaking() {
        stopFlag.set(true)
        pauseFlag.set(false)
        readingJob?.cancel()
        readingJob = null
        stopActiveAudioPlaybackOnly()
        ambientEngine.stop()
        _state.update {
            it.copy(
                isSpeaking = false,
                isPaused = false,
                isOcrBusy = false,
                currentSubtitle = "",
                bufferedPageNumber = 0,
                isBlackScreenSaver = false,
                statusMessage = ""
            )
        }
    }

    fun exitLiveReader() {
        autoTurnJob?.cancel()
        autoTurnJob = null
        stopSpeaking()
        cleanupCacheFiles()
        _state.value = WdeLiveReaderState()
    }

    // =========================================================================
    // Core 2-Page Lookahead OCR + TTS Pipeline
    // =========================================================================

    fun startSpeaking(context: Context) {
        val appCtx = context.applicationContext
        val wv = WdeScraperEngine.getActiveWebView()
        if (wv == null) {
            _state.update { it.copy(statusMessage = "Chưa có trang web để đọc.") }
            return
        }

        // Tắt hẹn giờ mắt thường & dừng trình đọc EPUB cũ nếu đang chạy để tránh 2 giọng nói đè nhau
        autoTurnJob?.cancel()
        autoTurnJob = null
        runCatching { BookAudioPlaybackService.stop(appCtx) }

        stopFlag.set(false)
        pauseFlag.set(false)
        readingJob?.cancel()

        val libraryManager = LibraryManager(appCtx)
        val prefs = libraryManager.getReaderPreferences()
        val useVieNeu = prefs.ttsEngineType.isVieNeu && VieNeuTurboModelManager.areAllModelsReady(appCtx)

        _state.update {
            it.copy(
                isLiveReaderActive = true,
                autoTurnTimerEnabled = false,
                isSpeaking = true,
                isPaused = false,
                isOcrBusy = true,
                currentReadingPageNumber = 1,
                bufferedPageNumber = 0,
                currentSubtitle = "",
                statusMessage = "Đang chụp & nhận diện chữ (OCR) Trang 1..."
            )
        }

        // Bật nhạc nền (có EQ vocal-scoop & 300ms Audio Ducking) nếu người dùng đã bật trong Studio
        startAmbientIfEnabled(libraryManager, prefs)

        readingJob = scope.launch {
            val cacheDir = File(appCtx.cacheDir, "wde_live_tts").apply { mkdirs() }
            cleanupDirectory(cacheDir)

            var vieNeuVoice: VieNeuTurboVoiceData? = null
            if (useVieNeu) {
                vieNeuVoice = VieNeuTurboVoiceRepository.loadVoiceData(appCtx, prefs.activeVieNeuVoiceName)
                if (vieNeuVoice != null && vieNeuEngine == null) {
                    vieNeuEngine = runCatching { VieNeuTurboOnnxEngine(appCtx) }.getOrNull()
                }
            }
            val effectiveVieNeu = useVieNeu && vieNeuVoice != null && vieNeuEngine != null
            if (!effectiveVieNeu) {
                ensureSystemTtsInitialized(appCtx, prefs)
            }

            try {
                // =============================================================
                // BƯỚC 1: Chụp + OCR Trang 1 -> Tách câu -> Phát ngay Trang 1
                // =============================================================
                // Quét và gắn tham chiếu iframe đang hiển thị mới nhất trước khi OCR Trang 1
                WdePageTurnController.rebindActiveIframe(wv)
                val page1Raw = captureAndOcrCurrentWebViewPage(wv)
                if (stopFlag.get() || !isActive) return@launch

                val page1Sentences = splitOcrTextToShortSentences(page1Raw)
                if (page1Sentences.isEmpty()) {
                    _state.update {
                        it.copy(
                            isSpeaking = false,
                            isOcrBusy = false,
                            statusMessage = "Không nhận diện được văn bản trên trang hiện tại."
                        )
                    }
                    ambientEngine.stop()
                    return@launch
                }

                var currentPageNum = 1
                var currentFingerprint = normalizeFingerprint(page1Raw)
                var currentPreparedSentences: List<PreparedSentence> =
                    page1Sentences.map { PreparedSentence(text = it, audio = null) }

                _state.update {
                    it.copy(
                        isOcrBusy = false,
                        currentReadingPageNumber = currentPageNum,
                        statusMessage = "Đang đọc Trang $currentPageNum • Đang chuẩn bị Trang ${currentPageNum + 1}..."
                    )
                }

                while (isActive && !stopFlag.get()) {
                    val activePageNum = currentPageNum
                    val nextPageNum = activePageNum + 1
                    val prevFingerprintForNext = currentFingerprint

                    // =========================================================
                    // BƯỚC 2: Gối đầu trước 1 trang (2-Page Lookahead) SONG SONG
                    // Ngay sau khi OCR xong Trang N (trong lúc Trang N đang phát tiếng):
                    // -> Chuyển WebView sang Trang N+1 (Native Touch Swipe / Mode 2)
                    // -> Quét gắn lại <iframe> hiển thị mới nhất + Smart Retry (>10s, 4 lần thử)
                    // -> Tổng hợp trước âm thanh cho 2 câu đầu của Trang N+1!
                    // =========================================================
                    val lookaheadJob: Deferred<LookaheadPageResult> = async(Dispatchers.Default) {
                        prepareNextPageLookahead(
                            webView = wv,
                            nextPageNumber = nextPageNum,
                            prevFingerprint = prevFingerprintForNext,
                            prefs = prefs,
                            useVieNeu = effectiveVieNeu,
                            vieNeuVoice = vieNeuVoice,
                            cacheDir = cacheDir
                        )
                    }

                    // Phát toàn bộ các câu của Trang hiện tại (câu đã tổng hợp trước phát tức thì!)
                    playPageSentences(
                        pageNumber = activePageNum,
                        sentences = currentPreparedSentences,
                        prefs = prefs,
                        useVieNeu = effectiveVieNeu,
                        vieNeuVoice = vieNeuVoice,
                        cacheDir = cacheDir
                    )

                    if (stopFlag.get() || !isActive) {
                        lookaheadJob.cancel()
                        break
                    }

                    // =========================================================
                    // BƯỚC 3: Câu cuối Trang N vừa dứt -> Chuyển lập tức sang
                    // Trang N+1 đã OCR + tổng hợp sẵn 2 câu đầu (không bị khựng!)
                    // =========================================================
                    val nextResult = lookaheadJob.await()
                    if (stopFlag.get() || !isActive) break

                    if (nextResult.reachedEndOfBook) {
                        _state.update {
                            it.copy(
                                isSpeaking = false,
                                isPaused = false,
                                isOcrBusy = false,
                                currentSubtitle = "",
                                bufferedPageNumber = 0,
                                statusMessage = "Đã đến cuối sách."
                            )
                        }
                        ambientEngine.stop()
                        break
                    }

                    if (nextResult.isEmpty || nextResult.sentences.isEmpty()) {
                        // Trang minh họa/trắng ngắn: thử lật tiếp sang trang sau
                        currentPageNum = nextPageNum
                        currentPreparedSentences = emptyList()
                        continue
                    }

                    currentPageNum = nextResult.pageNumber
                    currentFingerprint = nextResult.normalizedFingerprint
                    currentPreparedSentences = nextResult.sentences

                    _state.update {
                        it.copy(
                            currentReadingPageNumber = currentPageNum,
                            statusMessage = buildProgressMessage(currentPageNum, 0)
                        )
                    }
                }
            } catch (t: Throwable) {
                if (!stopFlag.get()) {
                    _state.update {
                        it.copy(
                            isSpeaking = false,
                            isPaused = false,
                            isOcrBusy = false,
                            statusMessage = "Tạm dừng đọc trực tiếp: ${t.message ?: "Lỗi xử lý"}"
                        )
                    }
                    ambientEngine.stop()
                }
            } finally {
                stopActiveAudioPlaybackOnly()
                cleanupDirectory(cacheDir)
            }
        }
    }

    /**
     * Bước 2 (Lookahead + Smart Retry tăng dần >10 giây qua 4 lần thử liên tiếp):
     * - Lật trang đầu tiên bằng Native Android Touch (hoặc Chế độ 2) -> chờ 500ms -> gắn lại `<iframe>` -> OCR.
     * - Nếu nội dung trùng trang trước (chương mới đang tải chậm):
     *   + Thử lại 1/4: đợi thêm 1.5s -> quét lại (không vuốt vội).
     *   + Thử lại 2/4: vuốt/chuyển trang lại -> đợi 3.0s -> quét lại.
     *   + Thử lại 3/4: vuốt/chuyển trang lại + dự phòng ArrowRight -> đợi 4.5s -> quét lại.
     *   + Thử lại 4/4: vuốt/chuyển trang lại + dự phòng ArrowRight -> đợi tối thiểu 2.0s (tổng > 10s) -> quét lại.
     * - Chỉ báo "Đã đến cuối sách" khi cả 4 lần thử liên tiếp (>10s) nội dung vẫn không đổi.
     */
    private suspend fun prepareNextPageLookahead(
        webView: WebView,
        nextPageNumber: Int,
        prevFingerprint: String,
        prefs: ReaderPreferences,
        useVieNeu: Boolean,
        vieNeuVoice: VieNeuTurboVoiceData?,
        cacheDir: File
    ): LookaheadPageResult {
        // Nhường một nhịp siêu ngắn để câu 1 của Trang hiện tại kịp bắt đầu phát ngay lập tức
        delay(220L)
        if (stopFlag.get()) {
            return LookaheadPageResult(nextPageNumber, prevFingerprint, emptyList(), false, false, true)
        }

        _state.update { it.copy(isOcrBusy = true) }

        val mode = _state.value.pageTurnMode
        val customTarget = WdeScraperEngine.state.value.savedNextTargetForHost
        val waitStartMs = SystemClock.elapsedRealtime()

        WdePageTurnController.performPageTurn(webView, mode, customTarget)
        delay(PAGE_SETTLE_DELAY_MS)
        if (stopFlag.get()) {
            _state.update { it.copy(isOcrBusy = false) }
            return LookaheadPageResult(nextPageNumber, prevFingerprint, emptyList(), false, false, true)
        }

        WdePageTurnController.rebindActiveIframe(webView)
        var ocrText = captureAndOcrCurrentWebViewPage(webView)
        var fp = normalizeFingerprint(ocrText)
        var isDup = ocrText.isBlank() || isDuplicatePageContent(prevFingerprint, fp)

        // Cơ chế chờ thông minh (Smart Retry): 4 lần thử tăng dần thời gian chờ (1.5s -> 3s -> 4.5s -> 2s, tổng >10s)
        if (isDup) {
            data class RetryStep(
                val attemptIndex: Int,
                val shouldReTurn: Boolean,
                val forceArrowRightFallback: Boolean,
                val waitMs: Long,
                val label: String
            )
            val retryPlan = listOf(
                RetryStep(1, shouldReTurn = false, forceArrowRightFallback = false, waitMs = 1_500L, label = "1.5s"),
                RetryStep(2, shouldReTurn = true, forceArrowRightFallback = false, waitMs = 3_000L, label = "3s"),
                RetryStep(3, shouldReTurn = true, forceArrowRightFallback = true, waitMs = 4_500L, label = "4.5s"),
                RetryStep(4, shouldReTurn = true, forceArrowRightFallback = true, waitMs = 2_000L, label = "2s")
            )

            for (step in retryPlan) {
                if (stopFlag.get()) {
                    _state.update { it.copy(isOcrBusy = false) }
                    return LookaheadPageResult(nextPageNumber, prevFingerprint, emptyList(), false, false, true)
                }

                _state.update {
                    it.copy(
                        statusMessage = if (step.shouldReTurn) {
                            "Đang thử lật lại & chờ chương mới (${step.attemptIndex}/4 • ${step.label})..."
                        } else {
                            "Đang chờ tải chương mới (${step.attemptIndex}/4 • ${step.label})..."
                        }
                    )
                }

                if (step.shouldReTurn) {
                    val activeMode = _state.value.pageTurnMode
                    val latestTarget = WdeScraperEngine.state.value.savedNextTargetForHost
                    WdePageTurnController.performPageTurn(webView, activeMode, latestTarget)
                    if (step.forceArrowRightFallback && activeMode == WdeLivePageTurnMode.HORIZONTAL_SWIPE) {
                        WdePageTurnController.dispatchArrowRightFallback(webView)
                    }
                }

                // Ở lần thử thứ 4, đảm bảo tổng thời gian chờ luôn vượt 10 giây trước khi kết luận cuối sách
                val effectiveWaitMs = if (step.attemptIndex == 4) {
                    val elapsed = SystemClock.elapsedRealtime() - waitStartMs
                    maxOf(step.waitMs, (10_500L - elapsed).coerceAtLeast(1_500L))
                } else {
                    step.waitMs
                }

                // Chia nhỏ sleep để phản hồi ngay lập tức nếu người dùng bấm Dừng
                var remaining = effectiveWaitMs
                while (remaining > 0L && !stopFlag.get()) {
                    val chunk = min(250L, remaining)
                    delay(chunk)
                    remaining -= chunk
                }
                if (stopFlag.get()) {
                    _state.update { it.copy(isOcrBusy = false) }
                    return LookaheadPageResult(nextPageNumber, prevFingerprint, emptyList(), false, false, true)
                }

                WdePageTurnController.rebindActiveIframe(webView)
                ocrText = captureAndOcrCurrentWebViewPage(webView)
                fp = normalizeFingerprint(ocrText)
                isDup = ocrText.isBlank() || isDuplicatePageContent(prevFingerprint, fp)
                if (!isDup) {
                    break
                }
            }
        }

        if (isDup) {
            _state.update { it.copy(isOcrBusy = false) }
            return LookaheadPageResult(
                pageNumber = nextPageNumber,
                normalizedFingerprint = fp.ifBlank { prevFingerprint },
                sentences = emptyList(),
                isDuplicate = true,
                reachedEndOfBook = true,
                isEmpty = ocrText.isBlank()
            )
        }

        val rawSentences = splitOcrTextToShortSentences(ocrText)
        val prepared = ArrayList<PreparedSentence>(rawSentences.size)
        val preSynthLimit = min(LOOKAHEAD_PRE_SYNTH_SENTENCES, rawSentences.size)

        for (idx in rawSentences.indices) {
            val sentence = rawSentences[idx]
            val preAudio = if (idx < preSynthLimit && !stopFlag.get()) {
                synthesizeSingleSentence(
                    sentence = sentence,
                    prefs = prefs,
                    useVieNeu = useVieNeu,
                    vieNeuVoice = vieNeuVoice,
                    cacheDir = cacheDir
                )
            } else {
                null
            }
            prepared.add(PreparedSentence(text = sentence, audio = preAudio))
        }

        _state.update {
            it.copy(
                isOcrBusy = false,
                bufferedPageNumber = nextPageNumber,
                statusMessage = buildProgressMessage(it.currentReadingPageNumber, nextPageNumber)
            )
        }

        return LookaheadPageResult(
            pageNumber = nextPageNumber,
            normalizedFingerprint = fp,
            sentences = prepared,
            isDuplicate = false,
            reachedEndOfBook = false,
            isEmpty = prepared.isEmpty()
        )
    }

    private suspend fun playPageSentences(
        pageNumber: Int,
        sentences: List<PreparedSentence>,
        prefs: ReaderPreferences,
        useVieNeu: Boolean,
        vieNeuVoice: VieNeuTurboVoiceData?,
        cacheDir: File
    ) {
        val sentencePauseMs = prefs.sentencePauseMs.toLong().coerceIn(80L, 1200L)
        for (idx in sentences.indices) {
            if (stopFlag.get()) return
            waitWhilePaused()
            if (stopFlag.get()) return

            val item = sentences[idx]
            val sentenceText = item.text.trim()
            if (sentenceText.isEmpty()) continue

            _state.update {
                it.copy(
                    currentReadingPageNumber = pageNumber,
                    currentSubtitle = sentenceText
                )
            }

            val audio = item.audio ?: synthesizeSingleSentence(
                sentence = sentenceText,
                prefs = prefs,
                useVieNeu = useVieNeu,
                vieNeuVoice = vieNeuVoice,
                cacheDir = cacheDir
            )

            if (stopFlag.get()) {
                if (audio is PreparedAudio.WavFile) runCatching { audio.file.delete() }
                return
            }
            waitWhilePaused()
            if (stopFlag.get()) {
                if (audio is PreparedAudio.WavFile) runCatching { audio.file.delete() }
                return
            }

            when (audio) {
                is PreparedAudio.Pcm48k -> playPcm48kBlocking(audio.samples)
                is PreparedAudio.WavFile -> {
                    try {
                        playWavFileSuspend(audio.file)
                    } finally {
                        runCatching { audio.file.delete() }
                    }
                }
                is PreparedAudio.DirectSpeak -> speakSystemTtsDirectSuspend(audio.text)
                null -> Unit
            }

            if (idx < sentences.lastIndex && !stopFlag.get()) {
                delay(sentencePauseMs)
            }
        }
    }

    // =========================================================================
    // Vision OCR Capture (Crop Top/Bottom 10%, Max Width 800px, Recycle ASAP)
    // =========================================================================

    private suspend fun captureAndOcrCurrentWebViewPage(webView: WebView): String {
        val bitmap = captureCroppedScaledBitmap(webView)
        var ocrResult = ""
        if (bitmap != null) {
            try {
                ocrResult = runMlKitOcr(bitmap)
            } finally {
                // Giải phóng bộ nhớ ảnh chụp ngay sau khi OCR xong từng trang để chống nóng máy & tràn RAM
                if (!bitmap.isRecycled) {
                    bitmap.recycle()
                }
            }
        }

        // Dự phòng trích xuất văn bản DOM hiển thị nếu trang thuần HTML mà ảnh chụp không thu được chữ
        if (ocrResult.length < 18) {
            val domRaw = WdePageTurnController.evaluateJsSuspend(
                webView,
                WdeDomExtractorJs.EXTRACT_VISIBLE_VIEWPORT_TEXT_JS
            )
            val domText = decodeJsString(domRaw).trim()
            if (domText.length > ocrResult.length) {
                return domText
            }
        }
        return ocrResult
    }

    private suspend fun captureCroppedScaledBitmap(webView: WebView): Bitmap? = withContext(Dispatchers.Main) {
        val rawW = webView.width
        val rawH = webView.height
        if (rawW < 64 || rawH < 64) return@withContext null

        val cropTop = rawH * CROP_MARGIN_FRACTION
        val cropHeight = (rawH * (1f - 2f * CROP_MARGIN_FRACTION)).coerceAtLeast(32f)
        val scale = if (rawW > MAX_OCR_WIDTH_PX) MAX_OCR_WIDTH_PX.toFloat() / rawW.toFloat() else 1f
        val outW = (rawW * scale).roundToInt().coerceAtLeast(64)
        val outH = (cropHeight * scale).roundToInt().coerceAtLeast(64)

        runCatching {
            val bmp = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bmp)
            canvas.drawColor(Color.WHITE)
            canvas.scale(scale, scale)
            canvas.translate(-webView.scrollX.toFloat(), -webView.scrollY.toFloat() - cropTop)
            webView.draw(canvas)
            bmp
        }.getOrNull()
    }

    private suspend fun runMlKitOcr(bitmap: Bitmap): String = withContext(Dispatchers.Default) {
        try {
            val recognizer = textRecognizer ?: TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS).also {
                textRecognizer = it
            }
            val image = InputImage.fromBitmap(bitmap, 0)
            suspendCancellableCoroutine { cont ->
                recognizer.process(image)
                    .addOnSuccessListener { visionText ->
                        val sortedBlocks = visionText.textBlocks
                            .sortedWith(
                                compareBy<com.google.mlkit.vision.text.Text.TextBlock> { it.boundingBox?.top ?: 0 }
                                    .thenBy { it.boundingBox?.left ?: 0 }
                            )
                        val cleanedParagraphs = sortedBlocks.mapNotNull { block ->
                            val merged = block.lines
                                .map { it.text.trim() }
                                .filter { it.isNotEmpty() }
                                .joinToString(" ")
                                .replace(Regex("-\\s+"), "")
                                .replace(Regex("\\s+"), " ")
                                .trim()
                            if (isNoiseOcrLine(merged)) null else merged
                        }
                        if (cont.isActive) cont.resume(cleanedParagraphs.joinToString("\n"))
                    }
                    .addOnFailureListener {
                        if (cont.isActive) cont.resume("")
                    }
            }
        } catch (_: Throwable) {
            ""
        }
    }

    private fun isNoiseOcrLine(line: String): Boolean {
        if (line.length < 2) return true
        // Bỏ qua chỉ số trang kiểu "12 / 340", "45%", "12:30"
        if (Regex("^\\d{1,4}\\s*[/|:]\\s*\\d{1,4}$").matches(line)) return true
        if (Regex("^\\d{1,3}%$").matches(line)) return true
        if (Regex("^[\\p{Punct}\\s]+$").matches(line)) return true
        return false
    }

    // =========================================================================
    // TTS Synthesis & Audio Queue Playback (VieNeu-TTS + Android System TTS)
    // =========================================================================

    private suspend fun synthesizeSingleSentence(
        sentence: String,
        prefs: ReaderPreferences,
        useVieNeu: Boolean,
        vieNeuVoice: VieNeuTurboVoiceData?,
        cacheDir: File
    ): PreparedAudio? = withContext(Dispatchers.IO) {
        val clean = VietnameseTtsTextNormalizer.normalizeForTts(sentence).trim()
        if (clean.isEmpty()) return@withContext null

        val speed = if (prefs.advancedCustomEnabled) prefs.customSpeechRate else prefs.speechRate
        if (useVieNeu && vieNeuVoice != null && vieNeuEngine != null) {
            val pcm = runCatching {
                vieNeuEngine?.synthesizeTextChunkPcm16(
                    rawChunkText = clean,
                    voice = vieNeuVoice,
                    speed = speed.coerceIn(0.6f, 2.0f),
                    isCancelled = { stopFlag.get() }
                )
            }.getOrNull()
            if (pcm != null && pcm.isNotEmpty()) {
                return@withContext PreparedAudio.Pcm48k(pcm)
            }
        }

        // Android System TTS Offline: tổng hợp sẵn ra tệp WAV tạm để đệm 2 câu đầu của Trang kế tiếp
        val tts = systemTts
        if (tts != null && systemTtsReady) {
            val outFile = File(cacheDir, "live_${utteranceSeq.incrementAndGet()}.wav")
            val ok = synthesizeSystemTtsToFile(tts, clean, outFile)
            if (ok && outFile.exists() && outFile.length() > 64L) {
                return@withContext PreparedAudio.WavFile(outFile)
            } else {
                runCatching { outFile.delete() }
            }
        }
        PreparedAudio.DirectSpeak(clean)
    }

    private suspend fun ensureSystemTtsInitialized(context: Context, prefs: ReaderPreferences) {
        if (systemTts != null && systemTtsReady) {
            applySystemTtsParams(systemTts!!, prefs)
            return
        }
        val readyDeferred = CompletableDeferred<Boolean>()
        withContext(Dispatchers.Main) {
            runCatching { systemTts?.shutdown() }
            systemTtsReady = false
            lateinit var engine: TextToSpeech
            engine = TextToSpeech(context) { status ->
                if (status == TextToSpeech.SUCCESS) {
                    systemTtsReady = true
                    applySystemTtsParams(engine, prefs)
                    engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                        override fun onStart(utteranceId: String?) = Unit
                        override fun onDone(utteranceId: String?) {
                            if (utteranceId != null) ttsCompletionMap.remove(utteranceId)?.complete(true)
                        }
                        @Deprecated("Deprecated in Java")
                        override fun onError(utteranceId: String?) {
                            if (utteranceId != null) ttsCompletionMap.remove(utteranceId)?.complete(false)
                        }
                        override fun onError(utteranceId: String?, errorCode: Int) {
                            if (utteranceId != null) ttsCompletionMap.remove(utteranceId)?.complete(false)
                        }
                    })
                    readyDeferred.complete(true)
                } else {
                    readyDeferred.complete(false)
                }
            }
            systemTts = engine
        }
        readyDeferred.await()
    }

    private fun applySystemTtsParams(tts: TextToSpeech, prefs: ReaderPreferences) {
        val viLocale = Locale("vi", "VN")
        runCatching { tts.setLanguage(viLocale) }
        val targetVoiceName = prefs.selectedSystemVoiceName
        if (!targetVoiceName.isNullOrBlank()) {
            val match = runCatching {
                tts.voices?.firstOrNull { it.name == targetVoiceName }
            }.getOrNull()
            if (match != null) {
                runCatching { tts.voice = match }
            }
        }
        val rate = if (prefs.advancedCustomEnabled) prefs.customSpeechRate else prefs.speechRate
        val pitch = if (prefs.advancedCustomEnabled) prefs.customPitch else prefs.effectivePitchFor(prefs.voiceProfile)
        runCatching { tts.setSpeechRate(rate.coerceIn(0.5f, 2.5f)) }
        runCatching { tts.setPitch(pitch.coerceIn(0.6f, 1.6f)) }
    }

    private suspend fun synthesizeSystemTtsToFile(
        tts: TextToSpeech,
        text: String,
        outFile: File
    ): Boolean {
        val uttId = "wde_live_synth_${utteranceSeq.incrementAndGet()}"
        val deferred = CompletableDeferred<Boolean>()
        ttsCompletionMap[uttId] = deferred
        val res = runCatching {
            tts.synthesizeToFile(text, Bundle(), outFile, uttId)
        }.getOrDefault(TextToSpeech.ERROR)
        if (res != TextToSpeech.SUCCESS) {
            ttsCompletionMap.remove(uttId)
            return false
        }
        return deferred.await()
    }

    private suspend fun speakSystemTtsDirectSuspend(text: String) {
        val tts = systemTts ?: return
        if (!systemTtsReady) return
        val uttId = "wde_live_speak_${utteranceSeq.incrementAndGet()}"
        val deferred = CompletableDeferred<Boolean>()
        ttsCompletionMap[uttId] = deferred
        val res = runCatching {
            tts.speak(text, TextToSpeech.QUEUE_FLUSH, Bundle(), uttId)
        }.getOrDefault(TextToSpeech.ERROR)
        if (res != TextToSpeech.SUCCESS) {
            ttsCompletionMap.remove(uttId)
            return
        }
        deferred.await()
    }

    private suspend fun playWavFileSuspend(file: File) = withContext(Dispatchers.IO) {
        if (!file.exists() || stopFlag.get()) return@withContext
        val done = CompletableDeferred<Unit>()
        var mp: MediaPlayer? = null
        try {
            mp = MediaPlayer().apply {
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build()
                )
                setDataSource(file.absolutePath)
                setOnCompletionListener { done.complete(Unit) }
                setOnErrorListener { _, _, _ ->
                    done.complete(Unit)
                    true
                }
                prepare()
                start()
            }
            activeMediaPlayer = mp
            done.await()
        } catch (_: Throwable) {
            done.complete(Unit)
        } finally {
            activeMediaPlayer = null
            runCatching {
                if (mp?.isPlaying == true) mp.stop()
            }
            runCatching { mp?.release() }
        }
    }

    private suspend fun playPcm48kBlocking(samples: ShortArray) = withContext(Dispatchers.IO) {
        if (samples.isEmpty() || stopFlag.get()) return@withContext
        val track = activeAudioTrack ?: run {
            val minBuf = AudioTrack.getMinBufferSize(
                VIENEU_SAMPLE_RATE,
                AudioFormat.CHANNEL_OUT_MONO,
                AudioFormat.ENCODING_PCM_16BIT
            ).coerceAtLeast(8192)
            AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build()
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setSampleRate(VIENEU_SAMPLE_RATE)
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build()
                )
                .setBufferSizeInBytes(minBuf * 2)
                .setTransferMode(AudioTrack.MODE_STREAM)
                .build()
                .also { activeAudioTrack = it }
        }
        runCatching {
            if (track.playState != AudioTrack.PLAYSTATE_PLAYING) {
                track.play()
            }
            val chunkSize = 2400
            var offset = 0
            while (offset < samples.size && !stopFlag.get()) {
                waitWhilePaused()
                if (stopFlag.get()) break
                val count = min(chunkSize, samples.size - offset)
                val written = track.write(samples, offset, count)
                if (written <= 0) break
                offset += written
            }
        }
    }

    private suspend fun waitWhilePaused() {
        while (pauseFlag.get() && !stopFlag.get()) {
            delay(80L)
        }
    }

    private fun stopActiveAudioPlaybackOnly() {
        ttsCompletionMap.values.forEach { it.complete(false) }
        ttsCompletionMap.clear()
        runCatching { systemTts?.stop() }
        val mp = activeMediaPlayer
        activeMediaPlayer = null
        if (mp != null) {
            runCatching { if (mp.isPlaying) mp.stop() }
            runCatching { mp.release() }
        }
        val track = activeAudioTrack
        activeAudioTrack = null
        if (track != null) {
            runCatching {
                track.pause()
                track.flush()
                track.stop()
                track.release()
            }
        }
    }

    private fun startAmbientIfEnabled(libraryManager: LibraryManager, prefs: ReaderPreferences) {
        if (!prefs.autoPlayAmbientWithAudio || !prefs.isAnyAmbientActive) {
            ambientEngine.stop()
            return
        }
        val customId = prefs.selectedCustomAmbientId
        val customPath = if (!customId.isNullOrBlank()) {
            libraryManager.findCustomAmbientFilePath(customId)
        } else {
            null
        }
        when {
            !customPath.isNullOrBlank() -> ambientEngine.startCustomFile(customPath, prefs.ambientVolume, voiceSpeaking = true)
            prefs.ambientSound != AmbientSoundTrack.NONE -> ambientEngine.start(prefs.ambientSound, prefs.ambientVolume, voiceSpeaking = true)
            else -> ambientEngine.stop()
        }
    }

    // =========================================================================
    // Text Utilities & Duplicate Detection
    // =========================================================================

    private fun splitOcrTextToShortSentences(rawText: String): List<String> {
        val cleaned = rawText.replace(Regex("\\s+"), " ").trim()
        if (cleaned.isEmpty()) return emptyList()
        val rawSentences = VietnameseTtsTextNormalizer.splitIntoSmartSentences(cleaned)
        val result = ArrayList<String>(rawSentences.size)
        for (s in rawSentences) {
            val trimmed = s.trim()
            if (trimmed.length < 2) continue
            if (trimmed.length <= 150) {
                result.add(trimmed)
            } else {
                // Cắt thêm theo dấu phẩy/chấm phẩy cho các câu dài để phụ đề gọn & phản hồi nhanh
                val parts = trimmed.split(Regex("(?<=[,;:])\\s+"))
                val buf = StringBuilder()
                for (p in parts) {
                    if (buf.isNotEmpty() && buf.length + p.length + 1 > 140) {
                        result.add(buf.toString().trim())
                        buf.clear()
                    }
                    if (buf.isNotEmpty()) buf.append(' ')
                    buf.append(p)
                }
                if (buf.isNotEmpty()) result.add(buf.toString().trim())
            }
        }
        return result
    }

    private fun normalizeFingerprint(text: String): String {
        val lower = Normalizer.normalize(text.lowercase(Locale.ROOT), Normalizer.Form.NFD)
            .replace(Regex("\\p{InCombiningDiacriticalMarks}+"), "")
            .replace(Regex("[^a-z0-9]+"), "")
        return lower
    }

    private fun isDuplicatePageContent(prevFp: String, curFp: String): Boolean {
        if (prevFp.isBlank() || curFp.isBlank()) return false
        if (prevFp == curFp) return true
        val minLen = min(prevFp.length, curFp.length)
        val maxLen = maxOf(prevFp.length, curFp.length)
        if (minLen < 20) return prevFp == curFp
        if (minLen.toFloat() / maxLen.toFloat() < 0.80f) return false
        // So sánh đầu và cuối chuỗi để phát hiện OCR lệch nhẹ 1-2 ký tự trên cùng 1 trang
        val prefixLen = min(40, minLen)
        val suffixLen = min(40, minLen)
        val samePrefix = prevFp.take(prefixLen) == curFp.take(prefixLen)
        val sameSuffix = prevFp.takeLast(suffixLen) == curFp.takeLast(suffixLen)
        return samePrefix || sameSuffix
    }

    private fun buildProgressMessage(readingPage: Int, bufferedPage: Int): String {
        return if (bufferedPage > readingPage) {
            "Đang đọc Trang $readingPage • Đã đệm sẵn Trang $bufferedPage"
        } else {
            "Đang đọc Trang ${readingPage.coerceAtLeast(1)}"
        }
    }

    private fun decodeJsString(raw: String): String {
        val trimmed = raw.trim()
        if (trimmed.isEmpty() || trimmed == "null" || trimmed == "undefined") return ""
        return runCatching {
            val tok = org.json.JSONTokener(trimmed).nextValue()
            tok?.toString().orEmpty()
        }.getOrDefault(trimmed.trim('"'))
    }

    private fun cleanupDirectory(dir: File) {
        runCatching {
            dir.listFiles()?.forEach { it.delete() }
        }
    }

    private fun cleanupCacheFiles() {
        // Được dọn tự động sau mỗi phiên trong startSpeaking finally
    }
}
