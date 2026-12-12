package com.example.wde

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.graphics.Rect
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.media.MediaPlayer
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Log
import android.view.PixelCopy
import android.webkit.WebView
import com.example.audio.AmbientSoundEngine
import com.example.audio.AmbientSoundTrack
import com.example.audio.TtsWordHighlightTracker
import com.example.audio.VietnameseTtsTextNormalizer
import com.example.audio.vieneu.PhrasePauseTier
import com.example.audio.vieneu.VieNeuPhonemizer
import com.example.audio.vieneu.VieNeuTurboModelManager
import com.example.audio.vieneu.VieNeuTurboOnnxEngine
import com.example.audio.vieneu.VieNeuTurboVoiceData
import com.example.audio.vieneu.VieNeuTurboVoiceRepository
import com.example.audio.vieneu.VietnameseSemanticPhraser
import com.example.data.LibraryManager
import com.example.data.ReaderPreferences
import com.example.pipeline.VietnameseCompoundDictionary
import com.example.service.BookAudioPlaybackService
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.TextRecognizer
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.lang.ref.WeakReference
import java.text.Normalizer
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlin.coroutines.resume
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Trạng thái của chế độ Đọc trực tiếp WebView (Live Reader + Vision OCR + VieNeu-TTS gối đầu 2 trang).
 */
data class WdeLiveReaderState(
    val isLiveReaderActive: Boolean = false,
    val areControlsVisible: Boolean = true,
    val pageTurnMode: WdeLivePageTurnMode = WdeLivePageTurnMode.HORIZONTAL_SWIPE,
    val isPickingNextButton: Boolean = false,
    val isSpeaking: Boolean = false,
    val isPaused: Boolean = false,
    val isOcrBusy: Boolean = false,
    val currentReadingPageNumber: Int = 0,
    val bufferedPageNumber: Int = 0,
    val currentSubtitle: String = "",
    val statusMessage: String = "",
    val activeVoiceLabel: String = "",
    val isBlackScreenSaver: Boolean = false,
    /** Nút "Gom EPUB": khi bật, mọi trang quét cho VieNeu đọc đều được gom lại để lưu thành EPUB mới. */
    val collectNewEpubEnabled: Boolean = false,
    /** Nút "Gom tiếp": sách EPUB đích đã chọn để nối tiếp các trang quét trong lúc nghe đọc OCR. */
    val appendTargetBookId: String? = null,
    val appendTargetBookTitle: String? = null,
    val appendExistingChapterCount: Int = 0,
    /** Tổng số trang/chương đã gom được trong phiên Live Reader hiện tại. */
    val collectedPageCount: Int = 0,
    /** Danh sách các dòng chữ OCR đã quét vào Hộp thoại ẩn để giọng VieNeu đọc trực tiếp. */
    val ocrDialogLines: List<String> = emptyList(),
    /** Số trang tương ứng với nội dung đang nằm trong Hộp thoại OCR ẩn. */
    val ocrDialogPageNumber: Int = 0,
    /** Chỉ số dòng đang được giọng VieNeu đọc bên trong Hộp thoại OCR ẩn. */
    val ocrDialogActiveLineIndex: Int = -1,
    /** Nguồn chữ trong hộp thoại ẩn ("OCR màn hình" / "Văn bản trang"). */
    val ocrDialogSourceLabel: String = "",
    /** Mặc định ẨN (false — "hộp thoại ẩn"); người dùng có thể bấm xem nhanh khi muốn kiểm tra chữ OCR. */
    val isOcrDialogVisible: Boolean = false,
    /** Tạm làm trong suốt lớp phủ nổi ~60ms lúc chụp PixelCopy để OCR chỉ quét thuần chữ trang web. */
    val isCapturingScreenshot: Boolean = false,
    /** Chế độ cuộn xuống (Roll): đang bật tấm chắn chạm để gom trọn chương trước khi đọc. */
    val isScanningChapter: Boolean = false,
    /** Số nhịp cuộn đã quét trong lúc gom chương (hiển thị tiến độ gọn trên tấm chắn). */
    val scanningStepCount: Int = 0,
    /** Tên chương hiện tại trong chế độ Roll OCR. */
    val currentChapterTitle: String = "",
    /** Chỉ số câu đang phát trong chương hiện tại (0..total-1). */
    val currentSentenceIndex: Int = -1,
    /** Tổng số câu trong chương hiện tại. */
    val totalSentencesInChapter: Int = 0,
    /** Người dùng đã tự kéo WebView -> tạm ngừng tự cuộn theo TTS và hiện nút "Về đoạn đang nghe". */
    val isUserManuallyScrolled: Boolean = false,
    /** Đã đọc xong câu cuối chương N và đang chờ tối đa 6s để chương N+1 tải xong. */
    val isWaitingNextChapter: Boolean = false,
    /** Người dùng đã bấm "Nghe ẩn" để nhảy ra giao diện chính của ứng dụng trong lúc TTS vẫn đọc nền. */
    val isHiddenBackgroundListening: Boolean = false
) {
    val isAppendCollectActive: Boolean
        get() = !appendTargetBookId.isNullOrBlank()

    val isCollectingEpub: Boolean
        get() = collectNewEpubEnabled || isAppendCollectActive

    val activeAppendTarget: WdeAppendTarget?
        get() = appendTargetBookId?.takeIf { it.isNotBlank() }?.let { id ->
            WdeAppendTarget(
                bookId = id,
                bookTitle = appendTargetBookTitle.orEmpty(),
                existingChapterCount = appendExistingChapterCount
            )
        }
}

/**
 * Kết quả chụp/trích xuất nội dung 1 trang WebView dùng chung cho cả Đọc sách (Live Reader) và Quét EPUB.
 */
data class WdeCapturedPageContent(
    val rawText: String,
    val paragraphs: List<String>,
    val pageUrl: String,
    val bookTitle: String,
    val chapterTitle: String,
    val detectedHeadings: List<String>,
    val usedOcr: Boolean
)

/**
 * Động cơ Đọc trực tiếp WebView (Live Reader + Vision OCR + Giọng VieNeu-TTS 48 kHz gối đầu đúng 1 trang chính + 1 trang đệm):
 * 1. Chụp khung hình WebView (cắt 10% lề trên/dưới, thu nhỏ rộng tối đa 800px) -> ML Kit OCR offline -> giải phóng Bitmap ngay.
 * 2. Gối đầu đúng 1 trang chính + 1 trang đệm:
 *    - Khởi tạo đầy đủ `VieNeuTurboOnnxEngine.ensureInitialized()` + từ điển từ ghép + `VietnameseSemanticPhraser`
 *      để đọc từng câu mượt mà ở đúng tốc độ đọc bình thường của ứng dụng (`ReaderPreferences.speechRate`).
 *    - Trong lúc Trang N đang phát bằng giọng VieNeu-TTS trên 1 `AudioTrack` 48 kHz liên tục, lật WebView đúng 1 lần
 *      sang Trang N+1 (Vuốt ngang hoặc Tìm nút chương), đợi 500ms + Smart Retry (>10s), chụp/OCR Trang N+1 và đệm sẵn
 *      2 câu đầu của Trang N+1.
 *    - Đợi loa phát xong hoàn toàn Trang N rồi mới chuyển Trang N+1 thành Trang chính và lật đệm sang Trang N+2.
 * 3. Hỗ trợ đồng thời "Gom EPUB" (tạo EPUB mới) và "Gom tiếp" (nối vào EPUB có sẵn) ngay trên các trang vừa quét cho VieNeu đọc.
 */
object WdeLiveReaderEngine {

    internal const val PAGE_SETTLE_DELAY_MS = 500L
    private const val MAX_OCR_WIDTH_PX = 1280
    private const val CROP_MARGIN_FRACTION = 0.02f
    private const val OCR_PROCESS_TIMEOUT_MS = 6_000L
    private const val VIENEU_SAMPLE_RATE = VieNeuTurboOnnxEngine.SAMPLE_RATE // 48_000 Hz
    private const val AUDIO_TRACK_BUFFER_MULTIPLIER = 4
    private const val PCM_FADE_IN_SAMPLES = (VIENEU_SAMPLE_RATE * 2) / 1000
    private const val PCM_FADE_OUT_SAMPLES = (VIENEU_SAMPLE_RATE * 4) / 1000
    private const val LOOKAHEAD_PRE_SYNTH_PHRASES = 2
    private const val SUBTITLE_TICK_MS = 40L

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val _state = MutableStateFlow(WdeLiveReaderState())
    val state: StateFlow<WdeLiveReaderState> = _state.asStateFlow()

    private val pauseFlag = AtomicBoolean(false)
    private val stopFlag = AtomicBoolean(false)
    private val utteranceSeq = AtomicInteger(1)
    private val vieNeuSynthMutex = Mutex()
    private val vieNeuInitLock = Any()

    private var readingJob: Job? = null

    private var textRecognizer: TextRecognizer? = null
    private var systemTts: TextToSpeech? = null
    private var systemTtsReady = false
    private val ttsCompletionMap = ConcurrentHashMap<String, CompletableDeferred<Boolean>>()

    private const val LIVE_READER_TAG = "WdeLiveReaderEngine"
    private var activeMediaPlayer: MediaPlayer? = null
    private var activeAudioTrack: AudioTrack? = null
    private var audioFocusRequest: AudioFocusRequest? = null
    @Volatile
    private var vieNeuEngine: VieNeuTurboOnnxEngine? = null
    private val ambientEngine = AmbientSoundEngine()

    @Volatile
    private var lastActiveCapturedPage: WdeCapturedPageContent? = null
    @Volatile
    private var lastTrackedAudioUrl: String = ""
    @Volatile
    private var lastTrackedDialogLineIndex: Int = 0
    @Volatile
    private var lastTrackedCharOffsetInLine: Int = 0
    @Volatile
    private var lastTrackedWordAnchor: String = ""
    @Volatile
    private var lastAudioPositionPersistAtMs: Long = 0L

    // Trạng thái riêng cho chế độ Cuộn xuống (Roll) tìm chương sau trên 1 WebView trực tiếp
    private val rollTransitionGuard = WdeChapterTransitionGuard()
    private val spokenRollChapterKeys = java.util.Collections.synchronizedSet(mutableSetOf<String>())
    @Volatile
    private var rollTransitionJob: Job? = null
    @Volatile
    private var activeRollChapterUrl: String = ""
    @Volatile
    private var currentRollSentenceScrollY: Int = 0
    @Volatile
    private var lastAutoRollScrolledY: Int = Int.MIN_VALUE
    @Volatile
    private var programmaticScrollGuardUntilMs: Long = 0L

    // Trạng thái riêng (tách biệt hoàn toàn với chế độ Roll) cho chế độ Vuốt ngang sang chương sau
    private val swipeTransitionGuard = WdeChapterTransitionGuard()
    private val spokenSwipeChapterKeys = java.util.Collections.synchronizedSet(mutableSetOf<String>())
    private val swipeHeaderCutCache = WdeSwipeHeaderCutCache()
    private val swipePageNavMutex = Mutex()
    @Volatile
    private var swipeTransitionJob: Job? = null
    @Volatile
    private var swipeAutoFlipJob: Job? = null
    @Volatile
    private var activeSwipeChapterUrl: String = ""
    @Volatile
    private var currentSwipeWebViewPageIndex: Int = 0
    @Volatile
    private var currentSwipeSentencePageIndex: Int = 0
    @Volatile
    private var programmaticSwipeGuardUntilMs: Long = 0L

    private data class VieNeuPagePlaybackResult(
        val totalWrittenFrames: Long,
        val spokenPhraseCount: Int
    )

    private sealed class PreparedAudio {
        data class Pcm48k(val samples: ShortArray) : PreparedAudio()
        data class WavFile(val file: File) : PreparedAudio()
        data class DirectSpeak(val text: String) : PreparedAudio()
    }

    private data class SpeechPhrase(
        val dialogLineIndex: Int,
        val displayText: String,
        val ttsInputText: String,
        val pauseTier: PhrasePauseTier,
        val startCharInLine: Int = 0,
        val preAudio: PreparedAudio? = null
    )

    private data class RenderedLivePhrase(
        val dialogLineIndex: Int,
        val displayText: String,
        val pcm16: ShortArray,
        val pauseTier: PhrasePauseTier,
        val startCharInLine: Int = 0
    )

    private data class ScheduledSubtitleSpan(
        val pageNumber: Int,
        val dialogLineIndex: Int,
        val startCharInLine: Int,
        val spokenStartFrame: Long,
        val spokenEndFrame: Long,
        val pauseEndFrame: Long,
        val subtitleText: String
    )

    private data class LookaheadPageResult(
        val pageNumber: Int,
        val captured: WdeCapturedPageContent?,
        val dialogLines: List<String>,
        val normalizedFingerprint: String,
        val phrases: List<SpeechPhrase>,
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

    fun setOcrDialogVisible(visible: Boolean) {
        _state.update { it.copy(isOcrDialogVisible = visible) }
    }

    fun toggleOcrDialogVisible() {
        _state.update { it.copy(isOcrDialogVisible = !it.isOcrDialogVisible) }
    }

    /**
     * Nút "Hủy" trên tấm chắn chạm trong suốt khi đang gom trọn chương Roll OCR.
     */
    fun cancelChapterScan() {
        stopSpeaking()
    }

    /**
     * Nút "Nghe ẩn" bên cạnh nút OCR lúc đang nghe:
     * Đánh dấu phiên nghe đang thu nhỏ ra nền để khi thoát màn hình trình duyệt WDE về giao diện ứng dụng,
     * `WdeBrowserScreen` KHÔNG tắt giọng đọc TTS và giữ WebView tiếp tục chuyển chương ngầm.
     */
    fun enterHiddenBackgroundListening() {
        val cur = _state.value
        if (!cur.isSpeaking) return
        _state.update {
            it.copy(
                isHiddenBackgroundListening = true,
                isOcrDialogVisible = false,
                areControlsVisible = false,
                isBlackScreenSaver = false
            )
        }
    }

    /**
     * Gọi khi người dùng quay lại màn hình trình duyệt WDE từ giao diện ứng dụng.
     */
    fun returnFromHiddenBackgroundListening() {
        if (_state.value.isHiddenBackgroundListening) {
            _state.update { it.copy(isHiddenBackgroundListening = false) }
        }
    }

    /**
     * Đánh dấu cửa sổ thời gian cuộn tự động của app để không nhận nhầm là người dùng tự kéo WebView.
     */
    private fun markProgrammaticRollScroll(durationMs: Long = 900L) {
        programmaticScrollGuardUntilMs = SystemClock.elapsedRealtime() + durationMs
    }

    private fun markProgrammaticSwipeGesture(durationMs: Long = 950L) {
        programmaticSwipeGuardUntilMs = SystemClock.elapsedRealtime() + durationMs
    }

    /**
     * Gọi khi người dùng dùng tay kéo/cuộn dọc WebView trong lúc nghe chế độ Roll:
     * tạm ngừng tự cuộn theo TTS và hiện nút nhỏ "Về đoạn đang nghe". TTS vẫn đọc bình thường.
     */
    fun onUserManualWebViewScroll() {
        val st = _state.value
        if (!st.isSpeaking || st.isScanningChapter) return
        if (st.pageTurnMode != WdeLivePageTurnMode.VERTICAL_SCROLL_NEXT) return
        if (SystemClock.elapsedRealtime() < programmaticScrollGuardUntilMs) return
        if (!st.isUserManuallyScrolled) {
            _state.update { it.copy(isUserManuallyScrolled = true) }
        }
    }

    /**
     * Gọi khi người dùng tự vuốt ngang xem lại/lật trang trên WebView trong lúc nghe chế độ Vuốt ngang:
     * tạm ngừng tự lật theo TTS và hiện nút nhỏ "Về đoạn đang nghe". TTS vẫn chạy bình thường.
     */
    fun onUserManualWebViewHorizontalSwipe(deltaDirection: Int) {
        val st = _state.value
        if (!st.isSpeaking || st.isScanningChapter) return
        if (st.pageTurnMode != WdeLivePageTurnMode.HORIZONTAL_SWIPE) return
        if (SystemClock.elapsedRealtime() < programmaticSwipeGuardUntilMs) return
        if (deltaDirection != 0) {
            currentSwipeWebViewPageIndex = (currentSwipeWebViewPageIndex + deltaDirection).coerceAtLeast(0)
        }
        if (!st.isUserManuallyScrolled) {
            _state.update { it.copy(isUserManuallyScrolled = true) }
        }
    }

    /**
     * Nút nhỏ "Về đoạn đang nghe":
     * - Chế độ Roll: bật lại tự cuộn và nhảy WebView về `sourceScrollY` câu hiện tại.
     * - Chế độ Vuốt ngang: bật lại tự lật và đưa WebView về đúng `sourcePageIndex` câu hiện tại.
     */
    fun returnToCurrentListeningPosition() {
        val wv = WdeScraperEngine.getActiveWebView() ?: return
        val mode = _state.value.pageTurnMode
        _state.update { it.copy(isUserManuallyScrolled = false) }

        if (mode == WdeLivePageTurnMode.HORIZONTAL_SWIPE) {
            val targetPage = currentSwipeSentencePageIndex.coerceAtLeast(0)
            swipeAutoFlipJob?.cancel()
            swipeAutoFlipJob = scope.launch(Dispatchers.Default) {
                swipePageNavMutex.withLock {
                    if (stopFlag.get() || swipeTransitionGuard.isTransitioningToNextChapter) return@withLock
                    currentSwipeWebViewPageIndex = WdeSwipeOcrCollector.navigateToPageIndex(
                        webView = wv,
                        fromPageIndex = currentSwipeWebViewPageIndex,
                        toPageIndex = targetPage,
                        isCancelled = { stopFlag.get() },
                        onMarkProgrammaticGesture = { markProgrammaticSwipeGesture(950L) }
                    )
                }
            }
            return
        }

        val targetY = currentRollSentenceScrollY.coerceAtLeast(0)
        lastAutoRollScrolledY = targetY
        markProgrammaticRollScroll(1_100L)
        scope.launch(Dispatchers.Main) {
            WdePageTurnController.scrollVerticalToY(wv, targetY, smooth = true)
        }
    }

    /**
     * Gọi từ WebViewClient (`onPageStarted` / `doUpdateVisitedHistory`) khi trang web tải lại hoặc đổi URL:
     * Nếu KHÔNG phải do cờ chuyển chương chủ động `isTransitioningToNextChapter` của engine,
     * hủy ngay trạng thái chuyển chương cũ và dừng TTS chương N (hỗ trợ cả Roll và Vuốt ngang).
     */
    fun onExternalUrlOrPageNavigation(newUrl: String, isReloadOrStart: Boolean = true) {
        val st = _state.value
        if (!st.isSpeaking || st.isScanningChapter) return

        val isRoll = st.pageTurnMode == WdeLivePageTurnMode.VERTICAL_SCROLL_NEXT
        val isSwipe = st.pageTurnMode == WdeLivePageTurnMode.HORIZONTAL_SWIPE
        if (!isRoll && !isSwipe) return

        val isTransitioning = if (isRoll) {
            rollTransitionGuard.isTransitioningToNextChapter
        } else {
            swipeTransitionGuard.isTransitioningToNextChapter
        }
        if (isTransitioning) return

        val activeUrl = if (isRoll) activeRollChapterUrl else activeSwipeChapterUrl
        val normalizedNew = newUrl.trim().substringBefore('#').trimEnd('/')
        val normalizedActive = activeUrl.trim().substringBefore('#').trimEnd('/')
        val urlChanged = normalizedNew.isNotBlank() &&
            normalizedActive.isNotBlank() &&
            normalizedNew != normalizedActive

        if (urlChanged || isReloadOrStart) {
            Log.d(LIVE_READER_TAG, "External page navigation detected (mode=${st.pageTurnMode}, url=$newUrl) -> canceling transition & stopping chapter TTS")
            rollTransitionJob?.cancel()
            rollTransitionJob = null
            rollTransitionGuard.resetForNewChapter()
            swipeTransitionJob?.cancel()
            swipeTransitionJob = null
            swipeAutoFlipJob?.cancel()
            swipeAutoFlipJob = null
            swipeTransitionGuard.resetForNewChapter()
            stopSpeaking()
        }
    }

    fun rescanCurrentPageOcr(context: Context) {
        val currentUrl = lastActiveCapturedPage?.pageUrl?.takeIf { it.isNotBlank() }
            ?: WdeScraperEngine.state.value.currentUrl
        if (currentUrl.isNotBlank()) {
            WdeReadingPositionStore.clearAudioPosition(context, currentUrl)
        }
        lastTrackedWordAnchor = ""
        stopSpeaking()
        startSpeaking(context)
    }

    fun persistCurrentAudioPositionNow(context: Context? = lastAppContext) {
        val ctx = context ?: lastAppContext ?: return
        val url = lastTrackedAudioUrl.takeIf { it.isNotBlank() }
            ?: lastActiveCapturedPage?.pageUrl?.takeIf { it.isNotBlank() }
            ?: return
        val anchor = lastTrackedWordAnchor.trim()
        if (anchor.isEmpty() && lastTrackedDialogLineIndex <= 0 && lastTrackedCharOffsetInLine <= 0) return
        lastAudioPositionPersistAtMs = System.currentTimeMillis()
        runCatching {
            WdeReadingPositionStore.saveAudioPosition(
                context = ctx,
                rawUrl = url,
                dialogLineIndex = lastTrackedDialogLineIndex,
                charOffsetInLine = lastTrackedCharOffsetInLine,
                wordAnchorSnippet = anchor
            )
        }
    }

    private fun updateTrackedAudioPosition(
        url: String,
        dialogLineIndex: Int,
        charOffsetInLine: Int,
        wordAnchor: String,
        forcePersist: Boolean = false
    ) {
        if (url.isNotBlank()) {
            lastTrackedAudioUrl = url
        }
        lastTrackedDialogLineIndex = dialogLineIndex.coerceAtLeast(0)
        lastTrackedCharOffsetInLine = charOffsetInLine.coerceAtLeast(0)
        if (wordAnchor.isNotBlank()) {
            lastTrackedWordAnchor = wordAnchor.trim().take(96)
        }
        val now = System.currentTimeMillis()
        if (forcePersist || (now - lastAudioPositionPersistAtMs >= 2500L)) {
            persistCurrentAudioPositionNow()
        }
    }

    /**
     * Bật/tắt nút "Gom EPUB" (thay thế nút "Trang sau" trong Đọc sách OCR):
     * - Khi bật: kích hoạt phiên gom EPUB mới song song với VieNeu đọc; nếu đang có trang hiện tại vừa quét thì ghi nhận luôn.
     * - Khi tắt: giữ nguyên các trang đã gom trong `WdeScraperEngine` để UI hỏi lưu hay không.
     */
    fun toggleCollectNewEpub(context: Context): Boolean {
        val cur = _state.value
        val nextEnabled = !cur.collectNewEpubEnabled
        if (nextEnabled) {
            WdeScraperEngine.prepareLiveReaderCollectionSession(
                context = context,
                appendTarget = null
            )
            _state.update {
                it.copy(
                    collectNewEpubEnabled = true,
                    appendTargetBookId = null,
                    appendTargetBookTitle = null,
                    appendExistingChapterCount = 0,
                    collectedPageCount = WdeScraperEngine.state.value.scrapedChapterCount,
                    statusMessage = "Đã bật Gom EPUB — mỗi trang VieNeu đọc sẽ được lưu tự động"
                )
            }
            // Nếu đang đọc trang hiện tại -> ghi nhận ngay trang đang đọc để không bị sót
            lastActiveCapturedPage?.let { activePage ->
                recordPageIfCollecting(context.applicationContext, activePage)
            }
        } else {
            _state.update {
                it.copy(
                    collectNewEpubEnabled = false,
                    statusMessage = if (it.collectedPageCount > 0) {
                        "Đã tắt Gom EPUB (đang giữ ${it.collectedPageCount} trang chưa lưu)"
                    } else {
                        "Đã tắt Gom EPUB"
                    }
                )
            }
        }
        return nextEnabled
    }

    /**
     * Chọn tệp EPUB đích cho nút "Gom tiếp" bên cạnh nút "Gom EPUB":
     * Nút "Gom tiếp" sẽ sáng màu cam và mọi trang quét khi bấm "Nghe đọc (OCR)" sẽ nối tiếp vào tệp này.
     */
    fun selectAppendTargetBook(
        context: Context,
        bookId: String,
        bookTitle: String,
        existingChapterCount: Int
    ) {
        val target = WdeAppendTarget(
            bookId = bookId,
            bookTitle = bookTitle,
            existingChapterCount = existingChapterCount
        )
        WdeScraperEngine.prepareLiveReaderCollectionSession(
            context = context,
            appendTarget = target
        )
        _state.update {
            it.copy(
                collectNewEpubEnabled = false,
                appendTargetBookId = bookId,
                appendTargetBookTitle = bookTitle,
                appendExistingChapterCount = existingChapterCount,
                collectedPageCount = WdeScraperEngine.state.value.scrapedChapterCount,
                statusMessage = "Đã chọn Gom tiếp vào \"$bookTitle\" — bấm Nghe đọc (OCR) để bắt đầu"
            )
        }
        lastActiveCapturedPage?.let { activePage ->
            if (_state.value.isSpeaking) {
                recordPageIfCollecting(context.applicationContext, activePage)
            }
        }
    }

    fun clearAppendTargetBook() {
        _state.update {
            it.copy(
                appendTargetBookId = null,
                appendTargetBookTitle = null,
                appendExistingChapterCount = 0,
                statusMessage = if (it.collectedPageCount > 0) {
                    "Đã tắt Gom tiếp (đang giữ ${it.collectedPageCount} trang chưa lưu)"
                } else {
                    "Đã tắt Gom tiếp"
                }
            )
        }
    }

    /**
     * Đặt lại bộ đếm & cờ gom sau khi người dùng đã lưu hoặc hủy bản tạm EPUB.
     */
    fun resetCollectionState() {
        _state.update {
            it.copy(
                collectNewEpubEnabled = false,
                appendTargetBookId = null,
                appendTargetBookTitle = null,
                appendExistingChapterCount = 0,
                collectedPageCount = 0
            )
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

    @Volatile
    private var lastAppContext: Context? = null
    @Volatile
    private var hostActivityRef: WeakReference<Activity>? = null

    private fun requestSpeechAudioFocus(context: Context) {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                    .setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_MEDIA)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                            .build()
                    )
                    .setWillPauseWhenDucked(false)
                    .build()
                audioFocusRequest = req
                am.requestAudioFocus(req)
            } else {
                @Suppress("DEPRECATION")
                am.requestAudioFocus(null, AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN)
            }
        }
    }

    private fun abandonSpeechAudioFocus(context: Context?) {
        val ctx = context ?: return
        val am = ctx.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                audioFocusRequest?.let { am.abandonAudioFocusRequest(it) }
                audioFocusRequest = null
            } else {
                @Suppress("DEPRECATION")
                am.abandonAudioFocus(null)
            }
        }
    }

    fun pauseSpeaking() {
        if (!_state.value.isSpeaking) return
        persistCurrentAudioPositionNow()
        pauseFlag.set(true)
        runCatching { activeMediaPlayer?.pause() }
        runCatching { activeAudioTrack?.pause() }
        ambientEngine.stop()
        abandonSpeechAudioFocus(lastAppContext)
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
        lastAppContext?.let { requestSpeechAudioFocus(it) }
        runCatching { activeMediaPlayer?.start() }
        runCatching { activeAudioTrack?.play() }
        lastAppContext?.let { ctx ->
            runCatching {
                val lm = LibraryManager(ctx)
                startAmbientIfEnabled(ctx, lm, lm.getReaderPreferences())
            }
        }
        _state.update {
            it.copy(
                isPaused = false,
                statusMessage = buildProgressMessage(it.currentReadingPageNumber, it.bufferedPageNumber, it.activeVoiceLabel)
            )
        }
    }

    fun stopSpeaking() {
        persistCurrentAudioPositionNow()
        stopFlag.set(true)
        pauseFlag.set(false)
        rollTransitionJob?.cancel()
        rollTransitionJob = null
        rollTransitionGuard.resetForNewChapter()
        swipeTransitionJob?.cancel()
        swipeTransitionJob = null
        swipeAutoFlipJob?.cancel()
        swipeAutoFlipJob = null
        swipeTransitionGuard.resetForNewChapter()
        readingJob?.cancel()
        readingJob = null
        stopActiveAudioPlaybackOnly()
        ambientEngine.stop()
        abandonSpeechAudioFocus(lastAppContext)
        _state.update {
            it.copy(
                isSpeaking = false,
                isPaused = false,
                isOcrBusy = false,
                isCapturingScreenshot = false,
                isScanningChapter = false,
                scanningStepCount = 0,
                isUserManuallyScrolled = false,
                isWaitingNextChapter = false,
                isHiddenBackgroundListening = false,
                currentSentenceIndex = -1,
                totalSentencesInChapter = 0,
                areControlsVisible = true,
                currentSubtitle = "",
                bufferedPageNumber = 0,
                ocrDialogActiveLineIndex = -1,
                isBlackScreenSaver = false,
                statusMessage = if (it.collectedPageCount > 0) {
                    "Đã dừng nghe • Đã gom ${it.collectedPageCount} trang"
                } else {
                    ""
                }
            )
        }
    }

    fun exitLiveReader() {
        persistCurrentAudioPositionNow()
        stopSpeaking()
        spokenRollChapterKeys.clear()
        spokenSwipeChapterKeys.clear()
        swipeHeaderCutCache.clear()
        lastActiveCapturedPage = null
        _state.value = WdeLiveReaderState()
    }

    // =========================================================================
    // Core 2-Page Lookahead OCR + VieNeu-TTS 48 kHz Smooth Streaming Pipeline
    // =========================================================================

    fun startSpeaking(context: Context) {
        val appCtx = context.applicationContext
        lastAppContext = appCtx
        unwrapActivity(context)?.let { hostActivityRef = WeakReference(it) }
        val wv = WdeScraperEngine.getActiveWebView()
        if (wv == null) {
            _state.update { it.copy(statusMessage = "Chưa có trang web để đọc.") }
            return
        }

        // Dừng trình đọc EPUB / sách nói cũ nếu đang phát (KHÔNG gọi ngược WdeLiveReaderEngine.stopSpeaking!)
        runCatching { BookAudioPlaybackService.stopForWdeLiveReader(appCtx) }
        runCatching { com.example.audio.ExternalAudiobookPlayer.stopSilently() }

        stopFlag.set(false)
        pauseFlag.set(false)
        readingJob?.cancel()
        spokenRollChapterKeys.clear()
        spokenSwipeChapterKeys.clear()

        // Nếu đang bật Gom EPUB hoặc Gom tiếp mà bộ đệm chưa khởi tạo -> chuẩn bị phiên gom ngay
        val curState = _state.value
        if (curState.isCollectingEpub) {
            WdeScraperEngine.prepareLiveReaderCollectionSession(
                context = appCtx,
                appendTarget = curState.activeAppendTarget
            )
        }

        val libraryManager = LibraryManager(appCtx)
        val prefs = libraryManager.getReaderPreferences()
        val vieNeuModelsReady = VieNeuTurboModelManager.areAllModelsReady(appCtx)

        _state.update {
            it.copy(
                isLiveReaderActive = true,
                areControlsVisible = false,
                isSpeaking = true,
                isPaused = false,
                isOcrBusy = true,
                isHiddenBackgroundListening = false,
                currentReadingPageNumber = 1,
                bufferedPageNumber = 0,
                currentSubtitle = "",
                statusMessage = if (vieNeuModelsReady) {
                    "Đang khởi tạo giọng VieNeu-TTS & quét Trang 1..."
                } else {
                    "Đang quét nội dung (OCR) Trang 1..."
                }
            )
        }

        readingJob = scope.launch {
            val cacheDir = File(appCtx.cacheDir, "wde_live_tts").apply { mkdirs() }
            cleanupDirectory(cacheDir)
            requestSpeechAudioFocus(appCtx)

            // 1. Khởi tạo ĐẦY ĐỦ VieNeu-TTS v3 Turbo (48 kHz) — luôn ưu tiên giọng VieNeu của ứng dụng!
            var readyVieNeuEngine: VieNeuTurboOnnxEngine? = null
            var vieNeuVoice: VieNeuTurboVoiceData? = null
            var voiceLabel = ""

            if (vieNeuModelsReady) {
                withContext(Dispatchers.IO) {
                    runCatching { VietnameseCompoundDictionary.ensureLoaded(appCtx) }
                    runCatching { VieNeuPhonemizer.ensureLoaded(appCtx) }
                    val initResult = ensureVieNeuEngineInitialized(appCtx)
                    if (initResult != null) {
                        val loadedVoice = resolveVieNeuVoice(appCtx, prefs.activeVieNeuVoiceName)
                        if (loadedVoice != null) {
                            readyVieNeuEngine = initResult
                            vieNeuVoice = loadedVoice
                            voiceLabel = loadedVoice.meta.name
                        } else {
                            Log.w(LIVE_READER_TAG, "VieNeu voice could not be resolved for name=${prefs.activeVieNeuVoiceName}")
                        }
                    }
                }
            }

            var useVieNeu = readyVieNeuEngine != null && vieNeuVoice != null
            if (!useVieNeu) {
                // Chỉ dùng Android TTS Hệ thống khi thiết bị chưa tải xong gói mô hình VieNeu-TTS
                val sysOk = ensureSystemTtsInitialized(appCtx, prefs)
                if (!sysOk) {
                    _state.update {
                        it.copy(
                            isSpeaking = false,
                            isPaused = false,
                            isOcrBusy = false,
                            isCapturingScreenshot = false,
                            areControlsVisible = true,
                            statusMessage = "Chưa sẵn sàng giọng đọc VieNeu-TTS. Hãy kiểm tra mô hình trong mục Studio."
                        )
                    }
                    ambientEngine.stop()
                    abandonSpeechAudioFocus(appCtx)
                    return@launch
                }
                voiceLabel = "TTS Hệ thống"
            }

            if (stopFlag.get() || !isActive) return@launch

            _state.update {
                it.copy(
                    activeVoiceLabel = voiceLabel,
                    statusMessage = "Đang quét OCR vào hộp thoại ẩn (Trang 1) • $voiceLabel..."
                )
            }

            // Chờ 180ms để thanh điều khiển nổi thu gọn xong hoàn toàn trước khi chụp màn hình OCR
            delay(180L)
            if (stopFlag.get() || !isActive) return@launch

            try {
                // =============================================================
                // NHÁNH CHẾ ĐỘ CUỘN XUỐNG (ROLL) TÌM CHƯƠNG SAU TRÊN 1 WEBVIEW TRỰC TIẾP:
                // Gom trọn chương N -> Cắt 3 phần Trên/Giữa/Dưới -> Đọc tuần tự -> Chuyển chương sát đuôi
                // =============================================================
                if (_state.value.pageTurnMode == WdeLivePageTurnMode.VERTICAL_SCROLL_NEXT) {
                    runVerticalRollChapterSession(
                        appCtx = appCtx,
                        webView = wv,
                        libraryManager = libraryManager,
                        prefs = prefs,
                        cacheDir = cacheDir,
                        initialUseVieNeu = useVieNeu,
                        initialVieNeuEngine = readyVieNeuEngine,
                        initialVieNeuVoice = vieNeuVoice,
                        initialVoiceLabel = voiceLabel
                    )
                    return@launch
                }

                // =============================================================
                // NHÁNH CHẾ ĐỘ VUỐT NGANG SANG CHƯƠNG SAU (TÁCH BIỆT VỚI ROLL):
                // Gom trọn chương theo từng trang -> Cắt header lặp (headerCutY) & 3 phần ->
                // Đọc tuần tự -> Theo dõi sourcePageIndex -> Chuyển chương sát đuôi
                // =============================================================
                if (_state.value.pageTurnMode == WdeLivePageTurnMode.HORIZONTAL_SWIPE) {
                    runHorizontalSwipeChapterSession(
                        appCtx = appCtx,
                        webView = wv,
                        libraryManager = libraryManager,
                        prefs = prefs,
                        cacheDir = cacheDir,
                        initialUseVieNeu = useVieNeu,
                        initialVieNeuEngine = readyVieNeuEngine,
                        initialVieNeuVoice = vieNeuVoice,
                        initialVoiceLabel = voiceLabel
                    )
                    return@launch
                }

                // =============================================================
                // BƯỚC 1: OCR quét Trang 1 -> Đổ từng dòng vào Hộp thoại OCR ẩn -> VieNeu đọc trong hộp thoại
                // =============================================================
                val page1Captured = captureWebViewPageContent(
                    webView = wv,
                    mode = _state.value.pageTurnMode,
                    preferOcrFirst = true
                )
                if (stopFlag.get() || !isActive) return@launch

                val page1DialogLines = extractCleanDialogLines(page1Captured)
                val savedAudioPos = WdeReadingPositionStore.loadAudioPosition(appCtx, page1Captured.pageUrl)
                val resumeLoc = savedAudioPos?.let {
                    WdeReadingPositionStore.resolveAudioResumeLocation(page1DialogLines, it)
                }
                val startLineIdx = resumeLoc?.first ?: 0
                val startCharInLine = resumeLoc?.second ?: 0
                val page1Phrases = planDialogLinesToSpeechPhrases(
                    appCtx = appCtx,
                    dialogLines = page1DialogLines,
                    startLineIndex = startLineIdx,
                    startCharOffsetInFirstLine = startCharInLine
                ).ifEmpty {
                    planDialogLinesToSpeechPhrases(appCtx, page1DialogLines)
                }
                if (page1Phrases.isEmpty()) {
                    _state.update {
                        it.copy(
                            isSpeaking = false,
                            isOcrBusy = false,
                            isCapturingScreenshot = false,
                            areControlsVisible = true,
                            ocrDialogLines = emptyList(),
                            ocrDialogActiveLineIndex = -1,
                            statusMessage = "OCR không thấy chữ trên màn hình này. Hãy cuộn tới đoạn truyện rồi thử lại."
                        )
                    }
                    ambientEngine.stop()
                    return@launch
                }

                val initialLineForTrack = page1Phrases.first().dialogLineIndex
                val initialCharForTrack = page1Phrases.first().startCharInLine
                val initialAnchorForTrack = WdeReadingPositionStore.extractWordAnchorSnippet(
                    lineText = page1DialogLines.getOrNull(initialLineForTrack).orEmpty(),
                    charOffset = initialCharForTrack
                )
                updateTrackedAudioPosition(
                    url = page1Captured.pageUrl,
                    dialogLineIndex = initialLineForTrack,
                    charOffsetInLine = initialCharForTrack,
                    wordAnchor = initialAnchorForTrack,
                    forcePersist = true
                )

                // Nạp dòng chữ vừa quét OCR vào Hộp thoại ẩn để giọng VieNeu đọc trực tiếp từ đây
                _state.update {
                    it.copy(
                        ocrDialogLines = page1DialogLines,
                        ocrDialogPageNumber = 1,
                        ocrDialogActiveLineIndex = initialLineForTrack,
                        ocrDialogSourceLabel = if (page1Captured.usedOcr) "OCR màn hình" else "Văn bản trang"
                    )
                }

                lastActiveCapturedPage = page1Captured
                recordPageIfCollecting(appCtx, page1Captured)

                // Chỉ bật nhạc nền (EQ vocal-scoop + Audio Ducking) sau khi giọng đọc đã sẵn sàng cất tiếng
                startAmbientIfEnabled(appCtx, libraryManager, prefs)

                val readingSpeed = (if (prefs.advancedCustomEnabled) prefs.customSpeechRate else prefs.speechRate)
                    .coerceIn(0.70f, 1.80f)

                var currentPageNum = 1
                var currentFingerprint = buildNormalizedFingerprint(page1DialogLines.joinToString("\n"))
                var currentDialogLines: List<String> = page1DialogLines
                var currentPhrases: List<SpeechPhrase> = page1Phrases

                // Nếu dùng VieNeu-TTS: mở 1 AudioTrack 48 kHz xuyên suốt toàn bộ phiên để đọc từng câu mượt mà không khựng
                var sharedTrack: AudioTrack? = if (useVieNeu) {
                    createPersistentVieNeuTrack().also {
                        activeAudioTrack = it
                    }
                } else {
                    null
                }
                val scheduledSubtitles = ConcurrentLinkedQueue<ScheduledSubtitleSpan>()
                var totalWrittenFrames = 0L

                val subtitleTicker: Job? = if (sharedTrack != null) {
                    launch(Dispatchers.Default) {
                        var lastSubtitle = ""
                        var cachedSpanSubtitle = ""
                        var cachedWordSpans: List<TtsWordHighlightTracker.WordSpan> = emptyList()
                        while (isActive && !stopFlag.get()) {
                            val trackRef = sharedTrack ?: break
                            val headFrame = runCatching {
                                trackRef.playbackHeadPosition.toLong() and 0xFFFFFFFFL
                            }.getOrDefault(0L)

                            while (true) {
                                val peek = scheduledSubtitles.peek() ?: break
                                if (headFrame >= peek.pauseEndFrame && scheduledSubtitles.size > 1) {
                                    scheduledSubtitles.poll()
                                } else {
                                    break
                                }
                            }

                            val activeSpan = scheduledSubtitles.peek()
                            if (activeSpan != null && headFrame >= activeSpan.spokenStartFrame) {
                                if (activeSpan.subtitleText != lastSubtitle) {
                                    lastSubtitle = activeSpan.subtitleText
                                    _state.update {
                                        it.copy(
                                            currentReadingPageNumber = activeSpan.pageNumber,
                                            currentSubtitle = activeSpan.subtitleText,
                                            ocrDialogActiveLineIndex = activeSpan.dialogLineIndex
                                        )
                                    }
                                }
                                if (cachedSpanSubtitle != activeSpan.subtitleText) {
                                    cachedSpanSubtitle = activeSpan.subtitleText
                                    cachedWordSpans = TtsWordHighlightTracker.extractWordSpans(activeSpan.subtitleText)
                                }
                                val spanDurFrames = (activeSpan.spokenEndFrame - activeSpan.spokenStartFrame).coerceAtLeast(1L)
                                val frac = ((headFrame - activeSpan.spokenStartFrame).toFloat() / spanDurFrames.toFloat())
                                    .coerceIn(0f, 1f)
                                val activeWord = TtsWordHighlightTracker.resolveWordSpanAtProgress(
                                    spans = cachedWordSpans,
                                    progressFraction = frac
                                )
                                val exactCharInLine = activeSpan.startCharInLine + (activeWord?.startInParagraph ?: 0)
                                val wordAnchor = WdeReadingPositionStore.extractWordAnchorSnippet(
                                    lineText = activeSpan.subtitleText,
                                    charOffset = activeWord?.startInParagraph ?: 0
                                )
                                updateTrackedAudioPosition(
                                    url = lastActiveCapturedPage?.pageUrl.orEmpty(),
                                    dialogLineIndex = activeSpan.dialogLineIndex,
                                    charOffsetInLine = exactCharInLine,
                                    wordAnchor = wordAnchor,
                                    forcePersist = false
                                )
                            }
                            delay(SUBTITLE_TICK_MS)
                        }
                    }
                } else {
                    null
                }

                _state.update {
                    it.copy(
                        isOcrBusy = false,
                        currentReadingPageNumber = currentPageNum,
                        statusMessage = "Đang tổng hợp & đọc Trang $currentPageNum ($voiceLabel)..."
                    )
                }

                try {
                    while (isActive && !stopFlag.get()) {
                        val activePageNum = currentPageNum
                        val nextPageNum = activePageNum + 1
                        val prevFingerprintForNext = currentFingerprint

                        // Cổng đồng bộ: CHỈ lật sang Trang đệm sau khi Trang chính ĐÃ cất tiếng,
                        // và CHỈ tổng hợp trước Trang đệm sau khi Trang chính tổng hợp xong -> tuyệt đối không tranh CPU/mutex!
                        val firstPhraseStarted = CompletableDeferred<Unit>()
                        val pageSynthDone = CompletableDeferred<Unit>()

                        val prevLinesForNext = currentDialogLines
                        val lookaheadJob: Deferred<LookaheadPageResult> = async(Dispatchers.Default) {
                            prepareNextPageLookahead(
                                appCtx = appCtx,
                                webView = wv,
                                nextPageNumber = nextPageNum,
                                prevFingerprint = prevFingerprintForNext,
                                prevDialogLines = prevLinesForNext,
                                readingSpeed = readingSpeed,
                                useVieNeu = useVieNeu,
                                vieNeuEngineReady = readyVieNeuEngine,
                                vieNeuVoice = vieNeuVoice,
                                cacheDir = cacheDir,
                                firstPhraseStarted = firstPhraseStarted,
                                pageSynthDone = pageSynthDone
                            )
                        }

                        // Phát toàn bộ câu của Trang chính (Trang N) bằng giọng VieNeu-TTS ở tốc độ bình thường
                        if (useVieNeu && sharedTrack != null && readyVieNeuEngine != null && vieNeuVoice != null) {
                            val playRes = playPageWithVieNeuStreaming(
                                pageNumber = activePageNum,
                                phrases = currentPhrases,
                                engine = readyVieNeuEngine!!,
                                voice = vieNeuVoice!!,
                                speed = readingSpeed,
                                track = sharedTrack!!,
                                startTotalWrittenFrames = totalWrittenFrames,
                                scheduledSubtitles = scheduledSubtitles,
                                firstPhraseStarted = firstPhraseStarted,
                                pageSynthDone = pageSynthDone
                            )
                            totalWrittenFrames = playRes.totalWrittenFrames

                            // Nếu VieNeu không sinh được âm thanh nào cho trang hiện tại -> tự chuyển sang TTS hệ thống để không im lặng!
                            if (playRes.spokenPhraseCount == 0 && currentPhrases.isNotEmpty() && !stopFlag.get()) {
                                Log.w(LIVE_READER_TAG, "VieNeu produced 0 audio frames on page $activePageNum — falling back to System TTS")
                                val sysReady = ensureSystemTtsInitialized(appCtx, prefs)
                                if (sysReady) {
                                    useVieNeu = false
                                    voiceLabel = "TTS Hệ thống"
                                    _state.update {
                                        it.copy(
                                            activeVoiceLabel = voiceLabel,
                                            statusMessage = "Đang đọc Trang $activePageNum ($voiceLabel)..."
                                        )
                                    }
                                    playPageWithSystemTts(
                                        pageNumber = activePageNum,
                                        phrases = currentPhrases,
                                        prefs = prefs,
                                        cacheDir = cacheDir,
                                        firstPhraseStarted = firstPhraseStarted,
                                        pageSynthDone = pageSynthDone
                                    )
                                }
                            }
                        } else {
                            playPageWithSystemTts(
                                pageNumber = activePageNum,
                                phrases = currentPhrases,
                                prefs = prefs,
                                cacheDir = cacheDir,
                                firstPhraseStarted = firstPhraseStarted,
                                pageSynthDone = pageSynthDone
                            )
                        }

                        if (!firstPhraseStarted.isCompleted) firstPhraseStarted.complete(Unit)
                        if (!pageSynthDone.isCompleted) pageSynthDone.complete(Unit)

                        if (stopFlag.get() || !isActive) {
                            lookaheadJob.cancel()
                            break
                        }

                        // Đợi loa phát xong hoàn toàn các câu của Trang N TRƯỚC KHI chuyển sang Trang N+1
                        if (useVieNeu && sharedTrack != null) {
                            waitUntilTrackReachesFrame(
                                track = sharedTrack!!,
                                targetFrame = (totalWrittenFrames - (VIENEU_SAMPLE_RATE / 4L)).coerceAtLeast(0L)
                            )
                        }

                        if (stopFlag.get() || !isActive) {
                            lookaheadJob.cancel()
                            break
                        }

                        // =========================================================
                        // BƯỚC 3: Trang N vừa đọc xong -> Chuyển Trang N+1 đã đệm sẵn thành Trang chính!
                        // =========================================================
                        val nextResult = lookaheadJob.await()
                        if (stopFlag.get() || !isActive) break

                        if (nextResult.reachedEndOfBook) {
                            if (useVieNeu && sharedTrack != null) {
                                waitUntilTrackReachesFrame(sharedTrack!!, totalWrittenFrames)
                            }
                            _state.update {
                                it.copy(
                                    isSpeaking = false,
                                    isPaused = false,
                                    isOcrBusy = false,
                                    areControlsVisible = true,
                                    currentSubtitle = "",
                                    bufferedPageNumber = 0,
                                    statusMessage = if (it.collectedPageCount > 0) {
                                        "Đã đến cuối sách • Đã gom ${it.collectedPageCount} trang"
                                    } else {
                                        "Đã đến cuối sách."
                                    }
                                )
                            }
                            ambientEngine.stop()
                            break
                        }

                        if (nextResult.isEmpty || nextResult.phrases.isEmpty()) {
                            currentPageNum = nextPageNum
                            currentPhrases = emptyList()
                            continue
                        }

                        currentPageNum = nextResult.pageNumber
                        currentFingerprint = nextResult.normalizedFingerprint
                        currentDialogLines = nextResult.dialogLines
                        currentPhrases = nextResult.phrases
                        lastActiveCapturedPage = nextResult.captured

                        val nextFirstLineIdx = currentPhrases.firstOrNull()?.dialogLineIndex ?: 0
                        val nextFirstChar = currentPhrases.firstOrNull()?.startCharInLine ?: 0
                        updateTrackedAudioPosition(
                            url = nextResult.captured?.pageUrl.orEmpty(),
                            dialogLineIndex = nextFirstLineIdx,
                            charOffsetInLine = nextFirstChar,
                            wordAnchor = WdeReadingPositionStore.extractWordAnchorSnippet(
                                lineText = currentDialogLines.getOrNull(nextFirstLineIdx).orEmpty(),
                                charOffset = nextFirstChar
                            ),
                            forcePersist = true
                        )

                        // Nếu đang bật "Gom EPUB" hoặc "Gom tiếp" -> lưu trang mới này vào bộ đệm EPUB
                        nextResult.captured?.let { capturedPage ->
                            recordPageIfCollecting(appCtx, capturedPage)
                        }

                        // Cập nhật Hộp thoại OCR ẩn sang các dòng mới quét của Trang kế tiếp
                        _state.update {
                            it.copy(
                                currentReadingPageNumber = currentPageNum,
                                bufferedPageNumber = 0,
                                ocrDialogLines = currentDialogLines,
                                ocrDialogPageNumber = currentPageNum,
                                ocrDialogActiveLineIndex = 0,
                                ocrDialogSourceLabel = if (nextResult.captured?.usedOcr != false) {
                                    "OCR màn hình"
                                } else {
                                    "Văn bản trang"
                                },
                                statusMessage = buildProgressMessage(currentPageNum, 0, voiceLabel)
                            )
                        }
                    }
                } finally {
                    subtitleTicker?.cancel()
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                Log.e(LIVE_READER_TAG, "Live reader playback failed", t)
                if (!stopFlag.get()) {
                    _state.update {
                        it.copy(
                            isSpeaking = false,
                            isPaused = false,
                            isOcrBusy = false,
                            areControlsVisible = true,
                            statusMessage = "Tạm dừng đọc trực tiếp: ${t.message ?: "Lỗi xử lý"}"
                        )
                    }
                    ambientEngine.stop()
                }
            } finally {
                stopActiveAudioPlaybackOnly()
                abandonSpeechAudioFocus(appCtx)
                cleanupDirectory(cacheDir)
            }
        }
    }

    private fun recordPageIfCollecting(appCtx: Context, captured: WdeCapturedPageContent) {
        val st = _state.value
        if (!st.isCollectingEpub) return
        if (captured.paragraphs.isEmpty()) return
        val total = WdeScraperEngine.recordLiveReaderScannedPage(
            context = appCtx,
            captured = captured,
            appendTarget = st.activeAppendTarget
        )
        _state.update { it.copy(collectedPageCount = total) }
    }

    /**
     * Bước 2 (Lookahead 1 trang đệm + Smart Retry >10 giây qua 4 lần thử liên tiếp):
     * - Lật WebView sang Trang N+1 -> chờ 500ms -> gắn lại `<iframe>` -> quét chữ.
     * - Nếu nội dung trùng trang trước: thử lại tăng dần 1.5s -> 3s -> 4.5s -> >=2s (tổng > 10s).
     * - Sau khi OCR xong Trang N+1: đệm sẵn 2 cụm đầu của Trang N+1 (chờ `vieNeuSynthMutex` nên không tranh CPU với câu đang đọc!).
     */
    private suspend fun prepareNextPageLookahead(
        appCtx: Context,
        webView: WebView,
        nextPageNumber: Int,
        prevFingerprint: String,
        prevDialogLines: List<String>,
        readingSpeed: Float,
        useVieNeu: Boolean,
        vieNeuEngineReady: VieNeuTurboOnnxEngine?,
        vieNeuVoice: VieNeuTurboVoiceData?,
        cacheDir: File,
        firstPhraseStarted: CompletableDeferred<Unit>,
        pageSynthDone: CompletableDeferred<Unit>
    ): LookaheadPageResult {
        // BẮT BUỘC đợi Trang chính đã tổng hợp xong câu đầu tiên & bắt đầu phát ra loa
        // rồi mới lật WebView sang Trang đệm -> tuyệt đối không ảnh hưởng tới việc nghe!
        firstPhraseStarted.await()
        delay(600L)
        if (stopFlag.get()) {
            return LookaheadPageResult(nextPageNumber, null, emptyList(), prevFingerprint, emptyList(), false, false, true)
        }

        _state.update { it.copy(isOcrBusy = true) }

        val mode = _state.value.pageTurnMode
        val customTarget = WdeScraperEngine.state.value.savedNextTargetForHost
        val waitStartMs = SystemClock.elapsedRealtime()

        // Ở chế độ Cuộn dọc (Tìm nút chương): nếu trang hiện tại vẫn còn phần dưới chưa quét OCR,
        // cuộn xuống đúng 1 khung nhìn (~80%) và quét OCR tiếp (lọc trùng dòng giao nhau) trước khi bấm nút chương sau!
        var turnedViaViewportScroll = false
        if (mode == WdeLivePageTurnMode.VERTICAL_SCROLL_NEXT) {
            val scrolledDown = WdePageTurnController.scrollOneViewportDown(webView)
            if (scrolledDown) {
                turnedViaViewportScroll = true
                delay(420L)
            }
        }
        if (!turnedViaViewportScroll) {
            WdePageTurnController.performPageTurn(webView, mode, customTarget)
            delay(PAGE_SETTLE_DELAY_MS)
        }

        if (stopFlag.get()) {
            _state.update { it.copy(isOcrBusy = false) }
            return LookaheadPageResult(nextPageNumber, null, emptyList(), prevFingerprint, emptyList(), false, false, true)
        }

        var captured = captureWebViewPageContent(webView, _state.value.pageTurnMode, preferOcrFirst = true)
        var rawLines = extractCleanDialogLines(captured)
        var dialogLines = if (turnedViaViewportScroll) {
            deduplicateScrollOverlapLines(prevDialogLines, rawLines)
        } else {
            rawLines
        }
        var fp = buildNormalizedFingerprint(dialogLines.joinToString("\n"))
        var isDup = dialogLines.isEmpty() || isDuplicateTextContent(prevFingerprint, fp)

        // Nếu vừa cuộn xuống đáy mà toàn dòng trùng lặp -> chuyển sang bấm nút chuyển chương kế tiếp ngay!
        if (turnedViaViewportScroll && isDup && !stopFlag.get()) {
            turnedViaViewportScroll = false
            WdePageTurnController.performVerticalScrollNextChapter(webView, customTarget)
            delay(PAGE_SETTLE_DELAY_MS)
            if (!stopFlag.get()) {
                captured = captureWebViewPageContent(webView, _state.value.pageTurnMode, preferOcrFirst = true)
                dialogLines = extractCleanDialogLines(captured)
                fp = buildNormalizedFingerprint(dialogLines.joinToString("\n"))
                isDup = dialogLines.isEmpty() || isDuplicateTextContent(prevFingerprint, fp)
            }
        }

        // Cơ chế chờ thông minh (Smart Retry): 4 lần thử tăng dần >10 giây
        if (isDup) {
            data class RetryStep(
                val attemptIndex: Int,
                val shouldReTurn: Boolean,
                val waitMs: Long,
                val label: String
            )
            val retryPlan = listOf(
                RetryStep(1, shouldReTurn = false, waitMs = 1_500L, label = "1.5s"),
                RetryStep(2, shouldReTurn = true, waitMs = 3_000L, label = "3s"),
                RetryStep(3, shouldReTurn = true, waitMs = 4_500L, label = "4.5s"),
                RetryStep(4, shouldReTurn = true, waitMs = 2_000L, label = "2s")
            )

            for (step in retryPlan) {
                if (stopFlag.get()) {
                    _state.update { it.copy(isOcrBusy = false) }
                    return LookaheadPageResult(nextPageNumber, null, emptyList(), prevFingerprint, emptyList(), false, false, true)
                }

                _state.update {
                    it.copy(
                        statusMessage = if (step.shouldReTurn) {
                            "Đang thử lật lại & chờ trang mới (${step.attemptIndex}/4 • ${step.label})..."
                        } else {
                            "Đang chờ tải trang mới (${step.attemptIndex}/4 • ${step.label})..."
                        }
                    )
                }

                if (step.shouldReTurn) {
                    val activeMode = _state.value.pageTurnMode
                    val latestTarget = WdeScraperEngine.state.value.savedNextTargetForHost
                    WdePageTurnController.performPageTurn(webView, activeMode, latestTarget)
                }

                val effectiveWaitMs = if (step.attemptIndex == 4) {
                    val elapsed = SystemClock.elapsedRealtime() - waitStartMs
                    maxOf(step.waitMs, (10_500L - elapsed).coerceAtLeast(1_500L))
                } else {
                    step.waitMs
                }

                var remaining = effectiveWaitMs
                while (remaining > 0L && !stopFlag.get()) {
                    val chunk = min(250L, remaining)
                    delay(chunk)
                    remaining -= chunk
                }
                if (stopFlag.get()) {
                    _state.update { it.copy(isOcrBusy = false) }
                    return LookaheadPageResult(nextPageNumber, null, emptyList(), prevFingerprint, emptyList(), false, false, true)
                }

                captured = captureWebViewPageContent(webView, _state.value.pageTurnMode, preferOcrFirst = true)
                dialogLines = extractCleanDialogLines(captured)
                fp = buildNormalizedFingerprint(dialogLines.joinToString("\n"))
                isDup = dialogLines.isEmpty() || isDuplicateTextContent(prevFingerprint, fp)
                if (!isDup) break
            }
        }

        if (isDup) {
            _state.update { it.copy(isOcrBusy = false) }
            return LookaheadPageResult(
                pageNumber = nextPageNumber,
                captured = null,
                dialogLines = emptyList(),
                normalizedFingerprint = fp.ifBlank { prevFingerprint },
                phrases = emptyList(),
                isDuplicate = true,
                reachedEndOfBook = true,
                isEmpty = dialogLines.isEmpty()
            )
        }

        val normalizedCaptured = captured.copy(
            rawText = dialogLines.joinToString("\n"),
            paragraphs = dialogLines
        )
        val plannedPhrases = planDialogLinesToSpeechPhrases(appCtx, dialogLines)

        // Đợi Trang chính tổng hợp xong toàn bộ các câu (trong lúc loa vẫn đang phát phần cuối)
        // rồi mới tổng hợp trước 2 cụm đầu Trang đệm -> không tranh CPU/mutex gây giật tiếng!
        if (useVieNeu && !stopFlag.get()) {
            pageSynthDone.await()
        }

        val prepared = ArrayList<SpeechPhrase>(plannedPhrases.size)
        val preSynthLimit = min(LOOKAHEAD_PRE_SYNTH_PHRASES, plannedPhrases.size)

        for (idx in plannedPhrases.indices) {
            val phrase = plannedPhrases[idx]
            val preAudio = if (idx < preSynthLimit && !stopFlag.get()) {
                if (useVieNeu && vieNeuEngineReady != null && vieNeuVoice != null) {
                    val pcm = synthesizeVieNeuPhrasePcm(
                        engine = vieNeuEngineReady,
                        voice = vieNeuVoice,
                        ttsInputText = phrase.ttsInputText,
                        fallbackDisplayText = phrase.displayText,
                        speed = readingSpeed,
                        seed = 42L + (nextPageNumber * 131L) + (idx * 17L)
                    )
                    pcm?.let { PreparedAudio.Pcm48k(it) }
                } else {
                    synthesizeSystemTtsPhrase(phrase.displayText, cacheDir)
                }
            } else {
                null
            }
            prepared.add(phrase.copy(preAudio = preAudio))
        }

        _state.update {
            it.copy(
                isOcrBusy = false,
                bufferedPageNumber = nextPageNumber,
                statusMessage = buildProgressMessage(it.currentReadingPageNumber, nextPageNumber, it.activeVoiceLabel)
            )
        }

        return LookaheadPageResult(
            pageNumber = nextPageNumber,
            captured = normalizedCaptured,
            dialogLines = dialogLines,
            normalizedFingerprint = fp,
            phrases = prepared,
            isDuplicate = false,
            reachedEndOfBook = false,
            isEmpty = prepared.isEmpty()
        )
    }

    /**
     * Phát toàn bộ các cụm câu của 1 trang bằng VieNeu-TTS v3 Turbo (48 kHz) theo kiến trúc
     * Producer-Consumer có đệm 3 cụm -> đọc liền mạch, tự nhiên, đúng tốc độ đọc bình thường của app.
     */
    private suspend fun playPageWithVieNeuStreaming(
        pageNumber: Int,
        phrases: List<SpeechPhrase>,
        engine: VieNeuTurboOnnxEngine,
        voice: VieNeuTurboVoiceData,
        speed: Float,
        track: AudioTrack,
        startTotalWrittenFrames: Long,
        scheduledSubtitles: ConcurrentLinkedQueue<ScheduledSubtitleSpan>,
        firstPhraseStarted: CompletableDeferred<Unit>,
        pageSynthDone: CompletableDeferred<Unit>
    ): VieNeuPagePlaybackResult {
        if (phrases.isEmpty() || stopFlag.get()) {
            firstPhraseStarted.complete(Unit)
            pageSynthDone.complete(Unit)
            return VieNeuPagePlaybackResult(startTotalWrittenFrames, 0)
        }

        val speedPauseScale = (1.0f / speed.coerceIn(0.8f, 1.5f)).coerceIn(0.70f, 1.25f)
        val breathSilence = ShortArray(((VIENEU_SAMPLE_RATE * PhrasePauseTier.PHRASE_BREATH.pauseMs) / 1000 * speedPauseScale).roundToInt())
        val clauseSilence = ShortArray(((VIENEU_SAMPLE_RATE * PhrasePauseTier.CLAUSE_PAUSE.pauseMs) / 1000 * speedPauseScale).roundToInt())
        val sentenceSilence = ShortArray(((VIENEU_SAMPLE_RATE * PhrasePauseTier.SENTENCE_END.pauseMs) / 1000 * speedPauseScale).roundToInt())
        val paragraphSilence = ShortArray(((VIENEU_SAMPLE_RATE * PhrasePauseTier.PARAGRAPH_END.pauseMs) / 1000 * speedPauseScale).roundToInt())

        var totalWrittenFrames = startTotalWrittenFrames
        var spokenCount = 0
        val channel = Channel<RenderedLivePhrase>(capacity = 3)

        coroutineScope {
            val producer = launch(Dispatchers.IO) {
                try {
                    phrases.forEachIndexed { idx, phrase ->
                        if (!isActive || stopFlag.get()) return@launch
                        val pcm = when (val pre = phrase.preAudio) {
                            is PreparedAudio.Pcm48k -> pre.samples
                            else -> synthesizeVieNeuPhrasePcm(
                                engine = engine,
                                voice = voice,
                                ttsInputText = phrase.ttsInputText,
                                fallbackDisplayText = phrase.displayText,
                                speed = speed,
                                seed = 42L + (pageNumber * 131L) + (idx * 17L)
                            )
                        }
                        if (!isActive || stopFlag.get()) return@launch
                        if (pcm != null && pcm.isNotEmpty()) {
                            channel.send(
                                RenderedLivePhrase(
                                    dialogLineIndex = phrase.dialogLineIndex,
                                    displayText = phrase.displayText,
                                    pcm16 = pcm,
                                    pauseTier = phrase.pauseTier,
                                    startCharInLine = phrase.startCharInLine
                                )
                            )
                        }
                    }
                } finally {
                    pageSynthDone.complete(Unit)
                    channel.close()
                }
            }

            try {
                for (rendered in channel) {
                    if (!isActive || stopFlag.get()) break
                    waitWhilePaused()
                    if (!isActive || stopFlag.get()) break

                    val silence = when (rendered.pauseTier) {
                        PhrasePauseTier.PHRASE_BREATH -> breathSilence
                        PhrasePauseTier.CLAUSE_PAUSE -> clauseSilence
                        PhrasePauseTier.SENTENCE_END -> sentenceSilence
                        PhrasePauseTier.PARAGRAPH_END -> paragraphSilence
                    }

                    val spokenStartFrame = totalWrittenFrames
                    val spokenEndFrame = spokenStartFrame + rendered.pcm16.size.toLong()
                    val pauseEndFrame = spokenEndFrame + silence.size.toLong()

                    scheduledSubtitles.add(
                        ScheduledSubtitleSpan(
                            pageNumber = pageNumber,
                            dialogLineIndex = rendered.dialogLineIndex,
                            startCharInLine = rendered.startCharInLine,
                            spokenStartFrame = spokenStartFrame,
                            spokenEndFrame = spokenEndFrame,
                            pauseEndFrame = pauseEndFrame,
                            subtitleText = rendered.displayText
                        )
                    )

                    if (spokenCount == 0) {
                        _state.update {
                            it.copy(
                                currentReadingPageNumber = pageNumber,
                                currentSubtitle = rendered.displayText,
                                ocrDialogActiveLineIndex = rendered.dialogLineIndex,
                                statusMessage = buildProgressMessage(pageNumber, it.bufferedPageNumber, it.activeVoiceLabel)
                            )
                        }
                        if (track.playState != AudioTrack.PLAYSTATE_PLAYING) {
                            runCatching { track.play() }
                        }
                    }

                    writePcmChunkedWithPause(track, rendered.pcm16)
                    totalWrittenFrames += rendered.pcm16.size.toLong()
                    spokenCount++
                    if (!firstPhraseStarted.isCompleted) {
                        firstPhraseStarted.complete(Unit)
                    }

                    if (!stopFlag.get() && silence.isNotEmpty()) {
                        writePcmChunkedWithPause(track, silence)
                        totalWrittenFrames += silence.size.toLong()
                    }
                }
            } finally {
                producer.cancel()
                if (!pageSynthDone.isCompleted) pageSynthDone.complete(Unit)
                if (!firstPhraseStarted.isCompleted && spokenCount > 0) firstPhraseStarted.complete(Unit)
            }
        }

        return VieNeuPagePlaybackResult(
            totalWrittenFrames = totalWrittenFrames,
            spokenPhraseCount = spokenCount
        )
    }

    private suspend fun playPageWithSystemTts(
        pageNumber: Int,
        phrases: List<SpeechPhrase>,
        prefs: ReaderPreferences,
        cacheDir: File,
        firstPhraseStarted: CompletableDeferred<Unit>,
        pageSynthDone: CompletableDeferred<Unit>
    ) {
        val sentencePauseMs = prefs.sentencePauseMs.toLong().coerceIn(120L, 1200L)
        try {
            for (idx in phrases.indices) {
                if (stopFlag.get()) return
                waitWhilePaused()
                if (stopFlag.get()) return

                val item = phrases[idx]
                val sentenceText = item.displayText.trim()
                if (sentenceText.isEmpty()) continue

                _state.update {
                    it.copy(
                        currentReadingPageNumber = pageNumber,
                        currentSubtitle = sentenceText,
                        ocrDialogActiveLineIndex = item.dialogLineIndex
                    )
                }
                updateTrackedAudioPosition(
                    url = lastActiveCapturedPage?.pageUrl.orEmpty(),
                    dialogLineIndex = item.dialogLineIndex,
                    charOffsetInLine = item.startCharInLine,
                    wordAnchor = WdeReadingPositionStore.extractWordAnchorSnippet(sentenceText, 0),
                    forcePersist = false
                )

                val audio = item.preAudio ?: synthesizeSystemTtsPhrase(sentenceText, cacheDir)
                if (stopFlag.get()) {
                    if (audio is PreparedAudio.WavFile) runCatching { audio.file.delete() }
                    return
                }
                waitWhilePaused()
                if (stopFlag.get()) {
                    if (audio is PreparedAudio.WavFile) runCatching { audio.file.delete() }
                    return
                }

                if (!firstPhraseStarted.isCompleted) {
                    firstPhraseStarted.complete(Unit)
                }

                when (audio) {
                    is PreparedAudio.WavFile -> {
                        try {
                            playWavFileSuspend(audio.file)
                        } finally {
                            runCatching { audio.file.delete() }
                        }
                    }
                    is PreparedAudio.DirectSpeak -> speakSystemTtsDirectSuspend(audio.text)
                    is PreparedAudio.Pcm48k -> Unit
                    null -> Unit
                }

                if (idx < phrases.lastIndex && !stopFlag.get()) {
                    delay(sentencePauseMs)
                }
            }
        } finally {
            if (!firstPhraseStarted.isCompleted) firstPhraseStarted.complete(Unit)
            if (!pageSynthDone.isCompleted) pageSynthDone.complete(Unit)
        }
    }

    // =========================================================================
    // Shared Vision OCR & DOM Capture (Used by BOTH Live Reader & WDE Scan!)
    // =========================================================================

    /**
     * Chụp & trích xuất nội dung 1 trang WebView dùng chung cho Live Reader OCR và WDE Scan:
     * - Khi `preferOcrFirst = true` (Chế độ Nghe đọc OCR của WDE): LUÔN chụp GPU/WebView -> ML Kit OCR offline
     *   trước tiên để đổ từng dòng chữ sạch vào Hộp thoại OCR ẩn cho VieNeu đọc (tránh web khóa copy / canvas / ảnh),
     *   chỉ dự phòng DOM nếu màn hình không nhận được chữ (< 15 ký tự).
     * - Khi `preferOcrFirst = false` (Quét WDE hàng loạt): giữ tốc độ trích DOM cho chế độ cuộn dọc và dùng OCR cho lật trang ngang.
     */
    suspend fun captureWebViewPageContent(
        webView: WebView,
        mode: WdeLivePageTurnMode,
        preferOcrFirst: Boolean = false
    ): WdeCapturedPageContent {
        WdePageTurnController.rebindActiveIframe(webView)

        val currentUrl = withContext(Dispatchers.Main) { webView.url.orEmpty() }
        val pageTitleFallback = withContext(Dispatchers.Main) { webView.title.orEmpty() }
        val host = runCatching { Uri.parse(currentUrl).host.orEmpty() }.getOrDefault("")

        // Lấy siêu dữ liệu DOM nhẹ có giới hạn thời gian (không bao giờ treo nếu trang nặng / chặn JS)
        val rawAnalyze = WdePageTurnController.evaluateJsSuspend(
            webView = webView,
            script = WdeDomExtractorJs.ANALYZE_AND_EXTRACT_JS,
            timeoutMs = if (preferOcrFirst) 1_800L else 3_200L
        )
        val analyzeObj = WdePageTurnController.parseJsonObject(rawAnalyze)

        val resolvedUrl = analyzeObj?.optString("url")?.trim().orEmpty().ifBlank { currentUrl }
        val rawBookTitle = analyzeObj?.optString("bookTitle")?.trim().orEmpty().ifBlank { pageTitleFallback }
        val cleanBookTitle = WdeContentCleaner.cleanBookTitle(rawBookTitle, host)
        val rawChapTitle = analyzeObj?.optString("chapterTitle")?.trim().orEmpty()
        val headingArr = analyzeObj?.optJSONArray("detectedHeadings")
        val detectedHeadings = buildList {
            if (headingArr != null) {
                for (i in 0 until headingArr.length()) {
                    val s = headingArr.optString(i).trim()
                    if (s.isNotEmpty()) add(s)
                }
            }
        }

        if (!preferOcrFirst && mode == WdeLivePageTurnMode.VERTICAL_SCROLL_NEXT && analyzeObj != null) {
            val cleaned = extractCleanedDomFromAnalyze(analyzeObj, rawChapTitle, detectedHeadings)
            val domChars = cleaned.paragraphs.sumOf { it.length }
            if (cleaned.paragraphs.isNotEmpty() && domChars >= 60) {
                return WdeCapturedPageContent(
                    rawText = cleaned.paragraphs.joinToString("\n"),
                    paragraphs = cleaned.paragraphs,
                    pageUrl = resolvedUrl,
                    bookTitle = cleanBookTitle,
                    chapterTitle = rawChapTitle.ifBlank { cleaned.title },
                    detectedHeadings = cleaned.detectedHeadings.ifEmpty { detectedHeadings },
                    usedOcr = false
                )
            }
        }

        // Vision OCR offline ưu tiên: chụp ảnh khung nhìn WebView thực (PixelCopy GPU -> fallback WebView.draw)
        // Thử lại 1 lần sau 350ms nếu lần đầu trang đang vẽ dở.
        var ocrText = captureAndOcrWebViewPage(webView, allowDomFallback = false)
        if (ocrText.trim().length < 15 && !stopFlag.get()) {
            delay(350L)
            if (!stopFlag.get()) {
                val retryOcr = captureAndOcrWebViewPage(webView, allowDomFallback = false)
                if (retryOcr.trim().length > ocrText.trim().length) {
                    ocrText = retryOcr
                }
            }
        }

        val ocrParagraphs = ocrText
            .split('\n')
            .map { it.trim() }
            .filter { it.length >= 2 }

        if (ocrParagraphs.isNotEmpty() && ocrText.trim().length >= 15) {
            return WdeCapturedPageContent(
                rawText = ocrParagraphs.joinToString("\n"),
                paragraphs = ocrParagraphs,
                pageUrl = resolvedUrl,
                bookTitle = cleanBookTitle,
                chapterTitle = rawChapTitle,
                detectedHeadings = detectedHeadings,
                usedOcr = true
            )
        }

        // Dự phòng 1: văn bản DOM đang hiển thị trong khung nhìn (khi bật Màn hình đen hoặc bề mặt không chụp được)
        val viewportDomRaw = WdePageTurnController.evaluateJsSuspend(
            webView = webView,
            script = WdeDomExtractorJs.EXTRACT_VISIBLE_VIEWPORT_TEXT_JS,
            timeoutMs = 2_000L
        )
        val viewportDomText = decodeJsString(viewportDomRaw).trim()
        if (viewportDomText.length >= 15) {
            val viewportLines = viewportDomText
                .split('\n')
                .map { it.replace(Regex("\\s+"), " ").trim() }
                .filter { it.length >= 2 }
            if (viewportLines.isNotEmpty()) {
                return WdeCapturedPageContent(
                    rawText = viewportLines.joinToString("\n"),
                    paragraphs = viewportLines,
                    pageUrl = resolvedUrl,
                    bookTitle = cleanBookTitle,
                    chapterTitle = rawChapTitle,
                    detectedHeadings = detectedHeadings,
                    usedOcr = false
                )
            }
        }

        // Dự phòng 2: DOM sạch từ analyzeObj nếu cả OCR lẫn viewport DOM đều quá ngắn
        if (analyzeObj != null) {
            val cleaned = extractCleanedDomFromAnalyze(analyzeObj, rawChapTitle, detectedHeadings)
            if (cleaned.paragraphs.isNotEmpty()) {
                return WdeCapturedPageContent(
                    rawText = cleaned.paragraphs.joinToString("\n"),
                    paragraphs = cleaned.paragraphs,
                    pageUrl = resolvedUrl,
                    bookTitle = cleanBookTitle,
                    chapterTitle = rawChapTitle.ifBlank { cleaned.title },
                    detectedHeadings = cleaned.detectedHeadings.ifEmpty { detectedHeadings },
                    usedOcr = false
                )
            }
        }

        return WdeCapturedPageContent(
            rawText = ocrText,
            paragraphs = ocrParagraphs,
            pageUrl = resolvedUrl,
            bookTitle = cleanBookTitle,
            chapterTitle = rawChapTitle,
            detectedHeadings = detectedHeadings,
            usedOcr = true
        )
    }

    private suspend fun extractCleanedDomFromAnalyze(
        analyzeObj: org.json.JSONObject,
        rawChapTitle: String,
        detectedHeadings: List<String>
    ): CleanedWebChapter {
        val rawHtml = analyzeObj.optString("contentHtml")
        val fbArr = analyzeObj.optJSONArray("fallbackParagraphs")
        val fbList = buildList {
            if (fbArr != null) {
                for (i in 0 until fbArr.length()) {
                    val s = fbArr.optString(i).trim()
                    if (s.isNotEmpty()) add(s)
                }
            }
        }
        return withContext(Dispatchers.Default) {
            WdeContentCleaner.cleanExtractedChapter(
                rawChapterTitle = rawChapTitle,
                rawContentHtml = rawHtml,
                rawFallbackParagraphs = fbList,
                chapterIndex = 1,
                rawDetectedHeadings = detectedHeadings
            )
        }
    }

    suspend fun captureAndOcrWebViewPage(
        webView: WebView,
        allowDomFallback: Boolean = true
    ): String {
        val bitmap = captureCroppedScaledBitmap(webView)
        var ocrResult = ""
        if (bitmap != null) {
            try {
                ocrResult = runMlKitOcr(bitmap)
            } finally {
                if (!bitmap.isRecycled) {
                    bitmap.recycle()
                }
            }
        }

        // Dự phòng trích xuất văn bản DOM đang hiển thị nếu được yêu cầu và ảnh chụp ít chữ
        if (allowDomFallback && ocrResult.length < 18) {
            val domRaw = WdePageTurnController.evaluateJsSuspend(
                webView = webView,
                script = WdeDomExtractorJs.EXTRACT_VISIBLE_VIEWPORT_TEXT_JS,
                timeoutMs = 2_000L
            )
            val domText = decodeJsString(domRaw).trim()
            if (domText.length > ocrResult.length) {
                return domText
            }
        }
        return ocrResult
    }

    /**
     * Chụp khung nhìn thực của WebView cho ML Kit OCR:
     * 1. Ưu tiên `PixelCopy` (API 26+) khi WebView đang hiển thị trên màn hình & không bật Màn hình đen:
     *    - Tạm ẩn lớp phủ nổi trong ~60ms (`isCapturingScreenshot = true`) để không bao giờ quét nhầm nút/pill nổi.
     *    - Bắt chính xác 100% điểm ảnh GPU (Chromium compositor, HTML5 `<canvas>`, ảnh truyện, `<iframe>` cross-origin).
     * 2. Dự phòng `webView.draw(canvas)` ở tỷ lệ 1:1 KHÔNG dịch ngược `scrollX/scrollY` lần 2 (sửa triệt để lỗi ảnh trắng
     *    khi trang đã cuộn xuống), sau đó mới cắt lề nhẹ 2% và thu gọn tối đa 1280px giữ sắc nét dấu tiếng Việt.
     */
    private suspend fun captureCroppedScaledBitmap(webView: WebView): Bitmap? {
        val blackScreenOn = _state.value.isBlackScreenSaver
        val canTryPixelCopy = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !blackScreenOn

        if (canTryPixelCopy) {
            _state.update { it.copy(isCapturingScreenshot = true) }
            try {
                // Đợi 2 khung hình (~60ms) để Compose ẩn sạch lớp phủ trước khi PixelCopy chụp bề mặt GPU
                delay(65L)
                val gpuBmp = captureViaPixelCopy(webView)
                if (gpuBmp != null) {
                    if (hasMeaningfulVisualContent(gpuBmp)) {
                        return cropAndScaleForOcr(gpuBmp)
                    } else {
                        gpuBmp.recycle()
                    }
                }
            } finally {
                _state.update { it.copy(isCapturingScreenshot = false) }
            }
        }

        // Dự phòng phần mềm (khi bật Màn hình đen, API < 26, hoặc PixelCopy trả ảnh trống)
        val swBmp = captureViaSoftwareDraw(webView) ?: return null
        return cropAndScaleForOcr(swBmp)
    }

    private suspend fun captureViaPixelCopy(webView: WebView): Bitmap? = withContext(Dispatchers.Main) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return@withContext null
        if (!webView.isAttachedToWindow || webView.width < 64 || webView.height < 64) return@withContext null
        val activity = resolveHostActivityForWebView(webView) ?: return@withContext null
        val window = activity.window ?: return@withContext null
        val decor = window.decorView
        val decorW = decor.width
        val decorH = decor.height
        if (decorW < 64 || decorH < 64) return@withContext null

        val loc = IntArray(2)
        webView.getLocationInWindow(loc)
        val left = loc[0].coerceIn(0, decorW - 1)
        val top = loc[1].coerceIn(0, decorH - 1)
        val right = (loc[0] + webView.width).coerceIn(left + 1, decorW)
        val bottom = (loc[1] + webView.height).coerceIn(top + 1, decorH)
        val copyW = right - left
        val copyH = bottom - top
        if (copyW < 64 || copyH < 64) return@withContext null

        val rawBmp = runCatching {
            Bitmap.createBitmap(copyW, copyH, Bitmap.Config.ARGB_8888)
        }.getOrNull() ?: return@withContext null

        val copyOk = withTimeoutOrNull(1_600L) {
            suspendCancellableCoroutine<Boolean> { cont ->
                try {
                    PixelCopy.request(
                        window,
                        Rect(left, top, right, bottom),
                        rawBmp,
                        { resultCode ->
                            if (cont.isActive) cont.resume(resultCode == PixelCopy.SUCCESS)
                        },
                        Handler(Looper.getMainLooper())
                    )
                } catch (t: Throwable) {
                    Log.w(LIVE_READER_TAG, "PixelCopy request failed: ${t.message}")
                    if (cont.isActive) cont.resume(false)
                }
            }
        } ?: false

        if (copyOk) {
            rawBmp
        } else {
            if (!rawBmp.isRecycled) rawBmp.recycle()
            null
        }
    }

    private suspend fun captureViaSoftwareDraw(webView: WebView): Bitmap? = withContext(Dispatchers.Main) {
        val rawW = webView.width
        val rawH = webView.height
        if (rawW < 64 || rawH < 64) return@withContext null
        runCatching {
            val bmp = Bitmap.createBitmap(rawW, rawH, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bmp)
            canvas.drawColor(
                if (WdeScraperEngine.isActiveWebReaderDarkPaper()) Color.rgb(20, 20, 22)
                else Color.WHITE
            )
            // KHÔNG dịch ngược -scrollX/-scrollY vì Chromium WebView.draw() đã tự ánh xạ theo vị trí cuộn hiện tại
            webView.draw(canvas)
            bmp
        }.onFailure { err ->
            Log.w(LIVE_READER_TAG, "Software WebView capture failed: ${err.message}")
        }.getOrNull()
    }

    private fun cropAndScaleForOcr(source: Bitmap): Bitmap {
        val srcW = source.width
        val srcH = source.height
        val cropTop = (srcH * CROP_MARGIN_FRACTION).roundToInt().coerceIn(0, srcH / 6)
        val cropBottom = (srcH * CROP_MARGIN_FRACTION).roundToInt().coerceIn(0, srcH / 6)
        val croppedH = (srcH - cropTop - cropBottom).coerceAtLeast(64)

        val cropped = if (cropTop > 0 || croppedH < srcH) {
            runCatching { Bitmap.createBitmap(source, 0, cropTop, srcW, croppedH) }.getOrNull() ?: source
        } else {
            source
        }
        if (cropped !== source && !source.isRecycled) {
            source.recycle()
        }

        if (cropped.width <= MAX_OCR_WIDTH_PX) return cropped

        val scale = MAX_OCR_WIDTH_PX.toFloat() / cropped.width.toFloat()
        val outW = MAX_OCR_WIDTH_PX
        val outH = (cropped.height * scale).roundToInt().coerceAtLeast(64)
        val scaled = runCatching { Bitmap.createScaledBitmap(cropped, outW, outH, true) }.getOrNull() ?: cropped
        if (scaled !== cropped && !cropped.isRecycled) {
            cropped.recycle()
        }
        return scaled
    }

    /**
     * Tìm đúng `Activity` chủ quản của `WebView` để `PixelCopy` chụp trực tiếp bề mặt GPU.
     * `WdeScraperEngine` tạo `WebView` bằng `applicationContext`, nên phải ưu tiên leo lên `parent` / `rootView`
     * và fallback về `hostActivityRef` đã lưu lúc người dùng bấm nút nghe.
     */
    internal fun resolveHostActivityForWebView(webView: WebView): Activity? {
        unwrapActivity(webView.context)?.let { return it }
        var parentView = webView.parent as? android.view.View
        var guard = 0
        while (parentView != null && guard++ < 16) {
            unwrapActivity(parentView.context)?.let { return it }
            parentView = parentView.parent as? android.view.View
        }
        unwrapActivity(webView.rootView?.context)?.let { return it }
        return hostActivityRef?.get()?.takeIf { !it.isFinishing && !it.isDestroyed }
    }

    private fun unwrapActivity(context: Context?): Activity? {
        var cur: Context? = context ?: return null
        var guard = 0
        while (cur is ContextWrapper && guard++ < 12) {
            if (cur is Activity) return cur
            cur = cur.baseContext
        }
        return cur as? Activity
    }

    private fun hasMeaningfulVisualContent(bitmap: Bitmap): Boolean {
        val w = bitmap.width
        val h = bitmap.height
        if (w < 32 || h < 32) return false
        var minLum = 255
        var maxLum = 0
        val cols = 14
        val rows = 18
        for (r in 1..rows) {
            val y = (h * r) / (rows + 1)
            for (c in 1..cols) {
                val x = (w * c) / (cols + 1)
                val px = bitmap.getPixel(x, y)
                val lum = (Color.red(px) * 299 + Color.green(px) * 587 + Color.blue(px) * 114) / 1000
                if (lum < minLum) minLum = lum
                if (lum > maxLum) maxLum = lum
                if (maxLum - minLum >= 28) return true
            }
        }
        return (maxLum - minLum) >= 28
    }

    private fun isDarkBitmap(bitmap: Bitmap): Boolean {
        val w = bitmap.width
        val h = bitmap.height
        if (w < 16 || h < 16) return false
        var sum = 0L
        var count = 0
        val cols = 10
        val rows = 12
        for (r in 1..rows) {
            val y = (h * r) / (rows + 1)
            for (c in 1..cols) {
                val x = (w * c) / (cols + 1)
                val px = bitmap.getPixel(x, y)
                val lum = (Color.red(px) * 299 + Color.green(px) * 587 + Color.blue(px) * 114) / 1000
                sum += lum
                count++
            }
        }
        return count > 0 && (sum / count) < 110L
    }

    private fun createInvertedHighContrastBitmap(source: Bitmap): Bitmap? {
        return runCatching {
            val out = Bitmap.createBitmap(source.width, source.height, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(out)
            val paint = Paint(Paint.ANTI_ALIAS_FLAG)
            // Đảo nền tối thành giấy trắng chữ đen sắc nét để ML Kit nhận dấu tiếng Việt chuẩn hơn
            val cm = ColorMatrix(
                floatArrayOf(
                    -1.15f, 0f, 0f, 0f, 270f,
                    0f, -1.15f, 0f, 0f, 270f,
                    0f, 0f, -1.15f, 0f, 270f,
                    0f, 0f, 0f, 1f, 0f
                )
            )
            paint.colorFilter = ColorMatrixColorFilter(cm)
            canvas.drawBitmap(source, 0f, 0f, paint)
            out
        }.getOrNull()
    }

    private suspend fun runMlKitOcr(bitmap: Bitmap): String = withContext(Dispatchers.Default) {
        val darkPage = isDarkBitmap(bitmap)
        var bestResult = ""

        if (darkPage) {
            val inverted = createInvertedHighContrastBitmap(bitmap)
            if (inverted != null) {
                try {
                    bestResult = runMlKitOcrSinglePass(inverted)
                } finally {
                    if (!inverted.isRecycled) inverted.recycle()
                }
            }
        }

        if (bestResult.length < 30) {
            val rawResult = runMlKitOcrSinglePass(bitmap)
            if (rawResult.length > bestResult.length) {
                bestResult = rawResult
            }
        }
        bestResult
    }

    private suspend fun runMlKitOcrSinglePass(bitmap: Bitmap): String {
        return try {
            val recognizer = textRecognizer ?: TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS).also {
                textRecognizer = it
            }
            val image = InputImage.fromBitmap(bitmap, 0)
            withTimeoutOrNull(OCR_PROCESS_TIMEOUT_MS) {
                suspendCancellableCoroutine<String> { cont ->
                    recognizer.process(image)
                        .addOnSuccessListener { visionText ->
                            val extractedLines = formatVisionTextToReadableLines(visionText)
                            if (cont.isActive) cont.resume(extractedLines.joinToString("\n"))
                        }
                        .addOnFailureListener { err ->
                            Log.w(LIVE_READER_TAG, "ML Kit OCR failed: ${err.message}")
                            if (cont.isActive) cont.resume("")
                        }
                }
            }.orEmpty()
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            Log.w(LIVE_READER_TAG, "ML Kit OCR threw exception: ${t.message}")
            ""
        }
    }

    /**
     * Sắp xếp khối và dòng chữ OCR đúng thứ tự đọc từ trên xuống dưới, giữ ranh giới đoạn tự nhiên
     * để đổ sạch vào Hộp thoại OCR ẩn cho giọng VieNeu đọc trôi chảy.
     */
    private fun formatVisionTextToReadableLines(
        visionText: com.google.mlkit.vision.text.Text
    ): List<String> {
        val sortedBlocks = visionText.textBlocks
            .sortedWith(
                compareBy<com.google.mlkit.vision.text.Text.TextBlock> { it.boundingBox?.top ?: 0 }
                    .thenBy { it.boundingBox?.left ?: 0 }
            )

        val paragraphs = ArrayList<String>(sortedBlocks.size * 2)
        for (block in sortedBlocks) {
            val sortedLines = block.lines
                .sortedWith(
                    compareBy<com.google.mlkit.vision.text.Text.Line> { it.boundingBox?.top ?: 0 }
                        .thenBy { it.boundingBox?.left ?: 0 }
                )
            if (sortedLines.isEmpty()) continue

            val heights = sortedLines.mapNotNull { it.boundingBox?.height()?.takeIf { h -> h > 4 } }
            val avgLineH = if (heights.isNotEmpty()) heights.average().toFloat() else 28f

            val currentBuf = StringBuilder()
            var prevBottom: Int? = null
            var prevText = ""

            fun flushCurrent() {
                val cleaned = currentBuf.toString()
                    .replace(Regex("-\\s+"), "")
                    .replace(Regex("\\s+"), " ")
                    .trim()
                if (cleaned.isNotEmpty() && !isNoiseOcrLine(cleaned)) {
                    paragraphs.add(cleaned)
                }
                currentBuf.setLength(0)
            }

            for (line in sortedLines) {
                val text = line.text.replace(Regex("\\s+"), " ").trim()
                if (text.isEmpty() || isNoiseOcrLine(text)) continue

                val box = line.boundingBox
                val verticalGap = if (prevBottom != null && box != null) (box.top - prevBottom!!) else 0
                val startsNewParagraph = currentBuf.isNotEmpty() && (
                    verticalGap > (avgLineH * 0.72f) ||
                        (prevText.lastOrNull() in setOf('.', '!', '?', '…', ':') &&
                            text.firstOrNull()?.isUpperCase() == true &&
                            currentBuf.length >= 42)
                    )

                if (startsNewParagraph) {
                    flushCurrent()
                }
                if (currentBuf.isNotEmpty()) currentBuf.append(' ')
                currentBuf.append(text)
                prevBottom = box?.bottom ?: prevBottom
                prevText = text
            }
            flushCurrent()
        }
        return paragraphs
    }

    private fun extractCleanDialogLines(captured: WdeCapturedPageContent): List<String> {
        val base = if (captured.paragraphs.isNotEmpty()) {
            captured.paragraphs
        } else {
            captured.rawText.split('\n')
        }
        return base
            .map { it.replace(Regex("\\s+"), " ").trim() }
            .filter { it.length >= 2 && !isNoiseOcrLine(it) }
    }

    /**
     * Khi cuộn dọc ~80% khung nhìn để OCR phần tiếp theo, loại bỏ các dòng ở đỉnh khung mới
     * trùng khớp với các dòng ở đáy khung trước đó để giọng VieNeu không đọc lặp lại.
     */
    private fun deduplicateScrollOverlapLines(
        prevLines: List<String>,
        newLines: List<String>
    ): List<String> {
        if (prevLines.isEmpty() || newLines.isEmpty()) return newLines
        val prevTailFps = prevLines.takeLast(8).map { buildNormalizedFingerprint(it) }.filter { it.length >= 8 }
        if (prevTailFps.isEmpty()) return newLines

        var dropCount = 0
        val maxCheck = min(newLines.size, 8)
        for (i in 0 until maxCheck) {
            val candFp = buildNormalizedFingerprint(newLines[i])
            if (candFp.length < 8) {
                dropCount = i + 1
                continue
            }
            val matchedPrev = prevTailFps.any { prevFp ->
                prevFp == candFp ||
                    (candFp.length >= 16 && prevFp.contains(candFp)) ||
                    (prevFp.length >= 16 && candFp.contains(prevFp)) ||
                    isDuplicateTextContent(prevFp, candFp)
            }
            if (matchedPrev) {
                dropCount = i + 1
            } else {
                break
            }
        }
        return if (dropCount in 1 until newLines.size) {
            newLines.drop(dropCount)
        } else if (dropCount >= newLines.size) {
            emptyList()
        } else {
            newLines
        }
    }

    private fun isNoiseOcrLine(line: String): Boolean {
        if (line.length < 2) return true
        if (Regex("^\\d{1,4}\\s*[/|:]\\s*\\d{1,4}$").matches(line)) return true
        if (Regex("^\\d{1,3}%$").matches(line)) return true
        if (Regex("^\\d{1,2}:\\d{2}$").matches(line)) return true
        if (Regex("^[\\p{Punct}\\s]+$").matches(line)) return true
        return false
    }

    // =========================================================================
    // VieNeu-TTS v3 Turbo (48 kHz) Synthesis & AudioTrack Streaming
    // =========================================================================

    private fun ensureVieNeuEngineInitialized(appCtx: Context): VieNeuTurboOnnxEngine? {
        synchronized(vieNeuInitLock) {
            val existing = vieNeuEngine
            if (existing != null) {
                val res = existing.ensureInitialized()
                if (res.isSuccess) return existing
                Log.w(LIVE_READER_TAG, "Existing VieNeu engine re-init failed: ${res.exceptionOrNull()?.message}")
            }
            val created = VieNeuTurboOnnxEngine(appCtx)
            val initRes = created.ensureInitialized()
            return if (initRes.isSuccess) {
                vieNeuEngine = created
                created
            } else {
                Log.e(LIVE_READER_TAG, "VieNeu engine initialization failed", initRes.exceptionOrNull())
                runCatching { created.close() }
                null
            }
        }
    }

    private fun resolveVieNeuVoice(appCtx: Context, preferredVoiceName: String): VieNeuTurboVoiceData? {
        val trimmed = preferredVoiceName.trim()
        if (trimmed.isNotEmpty()) {
            VieNeuTurboVoiceRepository.loadVoiceData(appCtx, trimmed)?.let { return it }
        }
        VieNeuTurboVoiceRepository.loadVoiceData(appCtx, VieNeuTurboVoiceRepository.DEFAULT_VOICE_NAME)
            ?.let { return it }
        val firstCatalogName = runCatching {
            VieNeuTurboVoiceRepository.loadVoiceCatalog(appCtx).firstOrNull()?.name
        }.getOrNull()
        if (!firstCatalogName.isNullOrBlank()) {
            VieNeuTurboVoiceRepository.loadVoiceData(appCtx, firstCatalogName)?.let { return it }
        }
        return null
    }

    private suspend fun synthesizeVieNeuPhrasePcm(
        engine: VieNeuTurboOnnxEngine,
        voice: VieNeuTurboVoiceData,
        ttsInputText: String,
        fallbackDisplayText: String = ttsInputText,
        speed: Float,
        seed: Long
    ): ShortArray? = withContext(Dispatchers.IO) {
        if (ttsInputText.isBlank() || stopFlag.get()) return@withContext null
        vieNeuSynthMutex.withLock {
            if (stopFlag.get()) return@withLock null
            var pcm = runCatching {
                engine.synthesizeTextChunkPcm16(
                    rawChunkText = ttsInputText,
                    voice = voice,
                    speed = speed.coerceIn(0.70f, 1.80f),
                    seed = seed,
                    alreadyNormalized = true,
                    isCancelled = { stopFlag.get() }
                )
            }.onFailure { err ->
                Log.e(LIVE_READER_TAG, "VieNeu synth failed (normalized) for '${ttsInputText.take(48)}'", err)
            }.getOrNull()

            if ((pcm == null || pcm.isEmpty()) && !stopFlag.get() && fallbackDisplayText.isNotBlank()) {
                pcm = runCatching {
                    engine.synthesizeTextChunkPcm16(
                        rawChunkText = fallbackDisplayText,
                        voice = voice,
                        speed = speed.coerceIn(0.70f, 1.80f),
                        seed = seed + 7L,
                        alreadyNormalized = false,
                        isCancelled = { stopFlag.get() }
                    )
                }.onFailure { err ->
                    Log.e(LIVE_READER_TAG, "VieNeu synth retry failed for '${fallbackDisplayText.take(48)}'", err)
                }.getOrNull()
            }

            if (pcm != null && pcm.isNotEmpty()) {
                applyEdgeFadeInOut(pcm)
                pcm
            } else {
                null
            }
        }
    }

    /**
     * Lập lịch từng cụm câu cho giọng VieNeu đọc TRỰC TIẾP từ danh sách dòng trong Hộp thoại OCR ẩn,
     * gắn kèm `dialogLineIndex` để đồng bộ sáng dòng đang đọc.
     */
    private fun planDialogLinesToSpeechPhrases(
        appCtx: Context,
        dialogLines: List<String>,
        startLineIndex: Int = 0,
        startCharOffsetInFirstLine: Int = 0
    ): List<SpeechPhrase> {
        if (dialogLines.isEmpty()) return emptyList()
        val safeStartLine = startLineIndex.coerceIn(0, dialogLines.lastIndex)

        val result = ArrayList<SpeechPhrase>(dialogLines.size * 2)
        dialogLines.forEachIndexed { lineIndex, rawLine ->
            if (lineIndex < safeStartLine) return@forEachIndexed
            val paragraph = rawLine.replace(Regex("\\s+"), " ").trim()
            if (paragraph.length < 2) return@forEachIndexed

            val effectiveStartOffset = if (lineIndex == safeStartLine && startCharOffsetInFirstLine > 0) {
                val sliced = TtsWordHighlightTracker.extractSuffixFromTappedCharOffset(
                    paragraph = paragraph,
                    tappedCharOffset = startCharOffsetInFirstLine.coerceIn(0, (paragraph.length - 1).coerceAtLeast(0))
                )
                if (sliced.remainingText.isNotBlank()) sliced.snappedCharOffset else 0
            } else {
                0
            }

            val semanticPlan = runCatching {
                VietnameseSemanticPhraser.planParagraph(
                    fullParagraphText = paragraph,
                    startCharOffset = effectiveStartOffset
                )
            }.getOrNull()

            if (semanticPlan != null && semanticPlan.phrases.isNotEmpty()) {
                for (phrase in semanticPlan.phrases) {
                    val display = phrase.displayText.trim()
                    if (display.length < 2) continue
                    val ttsInput = VietnameseSemanticPhraser.buildVieNeuTtsInput(
                        spokenBeforeNormalize = display,
                        pauseTier = phrase.pauseTier,
                        context = appCtx
                    ).trim()
                    if (ttsInput.isNotEmpty()) {
                        result.add(
                            SpeechPhrase(
                                dialogLineIndex = lineIndex,
                                displayText = display,
                                ttsInputText = ttsInput,
                                pauseTier = phrase.pauseTier,
                                startCharInLine = phrase.startCharInParagraph.coerceAtLeast(0)
                            )
                        )
                    }
                }
            } else {
                // Dự phòng tách câu ngắn nếu phraser trả rỗng
                val textForFallback = if (effectiveStartOffset in 1 until paragraph.length) {
                    paragraph.substring(effectiveStartOffset).trim()
                } else {
                    paragraph
                }
                val sentences = VietnameseTtsTextNormalizer.splitIntoSmartSentences(textForFallback)
                var searchCursor = effectiveStartOffset
                for (s in sentences) {
                    val trimmed = s.trim()
                    if (trimmed.length < 2) continue
                    val foundAt = paragraph.indexOf(trimmed, startIndex = searchCursor.coerceIn(0, paragraph.length))
                    val startInLine = if (foundAt >= 0) foundAt else searchCursor
                    searchCursor = (startInLine + trimmed.length).coerceAtMost(paragraph.length)
                    val ttsInput = VietnameseSemanticPhraser.buildVieNeuTtsInput(
                        spokenBeforeNormalize = trimmed,
                        pauseTier = PhrasePauseTier.SENTENCE_END,
                        context = appCtx
                    ).trim()
                    if (ttsInput.isNotEmpty()) {
                        result.add(
                            SpeechPhrase(
                                dialogLineIndex = lineIndex,
                                displayText = trimmed,
                                ttsInputText = ttsInput,
                                pauseTier = PhrasePauseTier.SENTENCE_END,
                                startCharInLine = startInLine.coerceAtLeast(0)
                            )
                        )
                    }
                }
            }
        }
        return result
    }

    private fun buildDirectFallbackSpeechPhrases(chapterLines: List<String>): List<SpeechPhrase> {
        val out = ArrayList<SpeechPhrase>(chapterLines.size)
        chapterLines.forEachIndexed { idx, raw ->
            val cleaned = raw.replace(Regex("\\s+"), " ").trim()
            if (cleaned.isNotEmpty()) {
                out.add(
                    SpeechPhrase(
                        dialogLineIndex = idx,
                        displayText = cleaned,
                        ttsInputText = cleaned,
                        pauseTier = PhrasePauseTier.SENTENCE_END,
                        startCharInLine = 0
                    )
                )
            }
        }
        return out
    }

    private fun createPersistentVieNeuTrack(): AudioTrack {
        val minBuf = AudioTrack.getMinBufferSize(
            VIENEU_SAMPLE_RATE,
            AudioFormat.CHANNEL_OUT_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        ).coerceAtLeast(8192)
        return AudioTrack.Builder()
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
            .setBufferSizeInBytes(minBuf * AUDIO_TRACK_BUFFER_MULTIPLIER)
            .setTransferMode(AudioTrack.MODE_STREAM)
            .build()
    }

    private suspend fun writePcmChunkedWithPause(track: AudioTrack, samples: ShortArray) = withContext(Dispatchers.IO) {
        if (samples.isEmpty() || stopFlag.get()) return@withContext
        val chunkSize = 2048
        var offset = 0
        while (offset < samples.size && !stopFlag.get()) {
            waitWhilePaused()
            if (stopFlag.get()) break
            if (track.playState != AudioTrack.PLAYSTATE_PLAYING) {
                runCatching { track.play() }
            }
            val count = min(chunkSize, samples.size - offset)
            val written = runCatching {
                track.write(samples, offset, count, AudioTrack.WRITE_BLOCKING)
            }.getOrDefault(-1)
            if (written <= 0) break
            offset += written
        }
    }

    private suspend fun waitUntilTrackReachesFrame(track: AudioTrack, targetFrame: Long) {
        if (targetFrame <= 0L) return
        var stagnantTicks = 0
        var lastHead = -1L
        while (!stopFlag.get()) {
            if (pauseFlag.get()) {
                delay(80L)
                continue
            }
            val head = runCatching {
                track.playbackHeadPosition.toLong() and 0xFFFFFFFFL
            }.getOrDefault(targetFrame)
            if (head >= targetFrame) break
            if (head == lastHead) {
                stagnantTicks++
                if (stagnantTicks > 40) break // ~1.6s không tiến thêm -> tránh treo vô hạn nếu AudioTrack dừng bất ngờ
            } else {
                stagnantTicks = 0
                lastHead = head
            }
            delay(40L)
        }
    }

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

    // =========================================================================
    // Fallback Android System TTS (Only when VieNeu-TTS models are absent)
    // =========================================================================

    private suspend fun synthesizeSystemTtsPhrase(
        sentence: String,
        cacheDir: File
    ): PreparedAudio? = withContext(Dispatchers.IO) {
        val clean = VietnameseTtsTextNormalizer.normalizeForTts(sentence).trim()
        if (clean.isEmpty()) return@withContext null
        val tts = systemTts
        if (tts != null && systemTtsReady) {
            val outFile = File(cacheDir, "live_${utteranceSeq.incrementAndGet()}.wav")
            val ok = synthesizeSystemTtsToFile(tts, clean, outFile)
            if (ok && outFile.exists() && outFile.length() > 64L) {
                return@withContext PreparedAudio.WavFile(outFile)
            } else {
                runCatching { outFile.delete() }
            }
            return@withContext PreparedAudio.DirectSpeak(clean)
        }
        null
    }

    private suspend fun ensureSystemTtsInitialized(context: Context, prefs: ReaderPreferences): Boolean {
        if (systemTts != null && systemTtsReady) {
            applySystemTtsParams(systemTts!!, prefs)
            return true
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
        return readyDeferred.await()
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
        runCatching { tts.setSpeechRate(rate.coerceIn(0.6f, 2.0f)) }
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
            runCatching { if (mp?.isPlaying == true) mp.stop() }
            runCatching { mp?.release() }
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

    private fun startAmbientIfEnabled(context: Context, libraryManager: LibraryManager, prefs: ReaderPreferences) {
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
            prefs.ambientSound != AmbientSoundTrack.NONE -> ambientEngine.start(context, prefs.ambientSound, prefs.ambientVolume, voiceSpeaking = true)
            else -> ambientEngine.stop()
        }
    }

    // =========================================================================
    // Shared Text Normalization & Duplicate Detection
    // =========================================================================

    fun buildNormalizedFingerprint(text: String): String {
        return Normalizer.normalize(text.lowercase(Locale.ROOT), Normalizer.Form.NFD)
            .replace(Regex("\\p{InCombiningDiacriticalMarks}+"), "")
            .replace(Regex("[^a-z0-9]+"), "")
    }

    fun isDuplicateTextContent(prevFp: String, curFp: String): Boolean {
        if (prevFp.isBlank() || curFp.isBlank()) return false
        if (prevFp == curFp) return true
        val minLen = min(prevFp.length, curFp.length)
        val maxLen = maxOf(prevFp.length, curFp.length)
        if (minLen < 20) return prevFp == curFp
        if (minLen.toFloat() / maxLen.toFloat() < 0.80f) return false
        val prefixLen = min(40, minLen)
        val suffixLen = min(40, minLen)
        val samePrefix = prevFp.take(prefixLen) == curFp.take(prefixLen)
        val sameSuffix = prevFp.takeLast(suffixLen) == curFp.takeLast(suffixLen)
        return samePrefix || sameSuffix
    }

    private fun buildProgressMessage(readingPage: Int, bufferedPage: Int, voiceLabel: String): String {
        val voiceSuffix = if (voiceLabel.isNotBlank()) " • $voiceLabel" else ""
        return if (bufferedPage > readingPage) {
            "Đang đọc Trang $readingPage • Đã đệm T$bufferedPage$voiceSuffix"
        } else {
            "Đang đọc Trang ${readingPage.coerceAtLeast(1)}$voiceSuffix"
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

    // =========================================================================
    // Chế độ Cuộn xuống (Roll) Tìm Chương Sau: Gom trọn chương -> Đọc -> Chuyển chương sát đuôi
    // =========================================================================

    private suspend fun runVerticalRollChapterSession(
        appCtx: Context,
        webView: WebView,
        libraryManager: LibraryManager,
        prefs: ReaderPreferences,
        cacheDir: File,
        initialUseVieNeu: Boolean,
        initialVieNeuEngine: VieNeuTurboOnnxEngine?,
        initialVieNeuVoice: VieNeuTurboVoiceData?,
        initialVoiceLabel: String
    ) {
        var useVieNeu = initialUseVieNeu
        val readyVieNeuEngine = initialVieNeuEngine
        val vieNeuVoice = initialVieNeuVoice
        var voiceLabel = initialVoiceLabel

        val readingSpeed = (if (prefs.advancedCustomEnabled) prefs.customSpeechRate else prefs.speechRate)
            .coerceIn(0.70f, 1.80f)

        var sharedTrack: AudioTrack? = if (useVieNeu) {
            createPersistentVieNeuTrack().also { activeAudioTrack = it }
        } else {
            null
        }
        val scheduledSubtitles = ConcurrentLinkedQueue<ScheduledSubtitleSpan>()
        var totalWrittenFrames = 0L

        var currentChapterNumber = 1
        var prefetchedChapter: WdeAssembledRollChapter? = null
        var ambientStarted = false

        var activeChapterRef: WdeAssembledRollChapter? = null
        var activeChapterSentencesRef: List<WdeRollSentence> = emptyList()
        var activeNextChapterDeferred: CompletableDeferred<WdeAssembledRollChapter?>? = null
        var lastHandledSentenceIdx = -1

        fun triggerSentenceStart(sentenceIdx: Int) {
            val chapter = activeChapterRef ?: return
            val sentences = activeChapterSentencesRef
            if (sentenceIdx !in sentences.indices) return
            if (sentenceIdx == lastHandledSentenceIdx) return
            lastHandledSentenceIdx = sentenceIdx

            val sentence = sentences[sentenceIdx]
            currentRollSentenceScrollY = sentence.sourceScrollY

            val titleLabel = chapter.chapterTitle.ifBlank { "Chương $currentChapterNumber" }
            _state.update {
                it.copy(
                    currentReadingPageNumber = currentChapterNumber,
                    currentChapterTitle = titleLabel,
                    currentSentenceIndex = sentenceIdx,
                    totalSentencesInChapter = sentences.size,
                    currentSubtitle = sentence.text,
                    ocrDialogActiveLineIndex = sentenceIdx,
                    statusMessage = "$titleLabel • ${sentenceIdx + 1}/${sentences.size}"
                )
            }

            updateTrackedAudioPosition(
                url = activeRollChapterUrl,
                dialogLineIndex = sentenceIdx,
                charOffsetInLine = 0,
                wordAnchor = WdeReadingPositionStore.extractWordAnchorSnippet(sentence.text, 0),
                forcePersist = false
            )

            // Nếu người dùng chưa tự kéo WebView và chưa trong pha chuyển chương -> cuộn nhẹ về sourceScrollY của câu i
            if (!_state.value.isUserManuallyScrolled && !rollTransitionGuard.isTransitioningToNextChapter) {
                if (kotlin.math.abs(lastAutoRollScrolledY - sentence.sourceScrollY) >= 24) {
                    lastAutoRollScrolledY = sentence.sourceScrollY
                    markProgrammaticRollScroll(900L)
                    scope.launch(Dispatchers.Main) {
                        WdePageTurnController.scrollVerticalToY(webView, sentence.sourceScrollY, smooth = true)
                    }
                }
            }

            // Kiểm tra điều kiện chuyển chương sát đuôi (đủ 3 điều kiện & khóa nguyên tử chống bấm đúp)
            if (rollTransitionGuard.tryAcquireTransition(sentenceIdx, sentences)) {
                val deferred = CompletableDeferred<WdeAssembledRollChapter?>()
                activeNextChapterDeferred = deferred
                val capturedUrl = activeRollChapterUrl
                val customTarget = WdeScraperEngine.state.value.savedNextTargetForHost
                rollTransitionJob?.cancel()
                rollTransitionJob = scope.launch(Dispatchers.Default) {
                    val assembledNext = try {
                        WdeRollOcrCollector.transitionAndGatherNextChapter(
                            webView = webView,
                            currentChapter = chapter,
                            currentChapterUrl = capturedUrl,
                            customFallbackTarget = customTarget,
                            resolveActivity = { w -> resolveHostActivityForWebView(w) },
                            spokenChapterKeys = spokenRollChapterKeys,
                            isCancelled = { stopFlag.get() },
                            onMarkProgrammaticScroll = { markProgrammaticRollScroll(1_000L) },
                            onCapturingScreenshotChanged = { cap ->
                                _state.update { it.copy(isCapturingScreenshot = cap) }
                            },
                            onScanningChanged = { scanning, stepCount ->
                                _state.update {
                                    it.copy(
                                        isScanningChapter = scanning,
                                        scanningStepCount = stepCount,
                                        isOcrBusy = scanning
                                    )
                                }
                            }
                        )
                    } catch (ce: CancellationException) {
                        deferred.complete(null)
                        throw ce
                    } catch (t: Throwable) {
                        Log.w(LIVE_READER_TAG, "Roll next-chapter transition failed: ${t.message}")
                        null
                    }
                    deferred.complete(assembledNext)
                }
            }
        }

        val subtitleTicker: Job? = if (sharedTrack != null) {
            scope.launch(Dispatchers.Default) {
                while (isActive && !stopFlag.get()) {
                    val trackRef = sharedTrack ?: break
                    val headFrame = runCatching {
                        trackRef.playbackHeadPosition.toLong() and 0xFFFFFFFFL
                    }.getOrDefault(0L)

                    while (true) {
                        val peek = scheduledSubtitles.peek() ?: break
                        if (headFrame >= peek.pauseEndFrame && scheduledSubtitles.size > 1) {
                            scheduledSubtitles.poll()
                        } else {
                            break
                        }
                    }

                    val activeSpan = scheduledSubtitles.peek()
                    if (activeSpan != null && headFrame >= activeSpan.spokenStartFrame) {
                        triggerSentenceStart(activeSpan.dialogLineIndex)
                    }
                    delay(SUBTITLE_TICK_MS)
                }
            }
        } else {
            null
        }

        try {
            while (!stopFlag.get()) {
                // Đặt lại khóa ở đầu mỗi chương
                rollTransitionGuard.resetForNewChapter()
                rollTransitionJob?.cancel()
                rollTransitionJob = null
                activeNextChapterDeferred = null
                lastHandledSentenceIdx = -1
                lastAutoRollScrolledY = Int.MIN_VALUE

                // Cập nhật sẵn URL hiện tại trước khi quét để tránh race với onExternalUrlOrPageNavigation khi kết thúc quét
                val initialUrl = withContext(Dispatchers.Main) { webView.url.orEmpty() }
                if (initialUrl.isNotBlank()) {
                    activeRollChapterUrl = initialUrl
                }
                var usedDomFallbackForChapter = false

                val chapter: WdeAssembledRollChapter? = if (prefetchedChapter != null) {
                    val ready = prefetchedChapter
                    prefetchedChapter = null
                    ready
                } else {
                    WdeRollOcrCollector.gatherFullChapter(
                        webView = webView,
                        resolveActivity = { w -> resolveHostActivityForWebView(w) },
                        spokenChapterKeys = spokenRollChapterKeys,
                        isCancelled = { stopFlag.get() },
                        onMarkProgrammaticScroll = { markProgrammaticRollScroll(1_000L) },
                        onCapturingScreenshotChanged = { cap ->
                            _state.update { it.copy(isCapturingScreenshot = cap) }
                        },
                        onScanningChanged = { scanning, stepCount ->
                            _state.update {
                                it.copy(
                                    isScanningChapter = scanning,
                                    scanningStepCount = stepCount,
                                    isOcrBusy = scanning,
                                    statusMessage = if (scanning) "Đang quét chương…" else it.statusMessage
                                )
                            }
                        },
                        onLiveBlocksPreview = { previewLines, usedDom ->
                            if (usedDom) usedDomFallbackForChapter = true
                            _state.update {
                                it.copy(
                                    ocrDialogLines = previewLines,
                                    ocrDialogPageNumber = currentChapterNumber,
                                    ocrDialogSourceLabel = if (usedDom) "OCR + DOM cuộn trọn chương" else "OCR cuộn trọn chương"
                                )
                            }
                        }
                    )
                }

                if (stopFlag.get()) break

                if (chapter == null || chapter.sentences.isEmpty()) {
                    _state.update {
                        it.copy(
                            isSpeaking = false,
                            isPaused = false,
                            isOcrBusy = false,
                            isScanningChapter = false,
                            isWaitingNextChapter = false,
                            isHiddenBackgroundListening = false,
                            areControlsVisible = true,
                            currentSubtitle = "",
                            statusMessage = "Không quét được nội dung chương trên màn hình này."
                        )
                    }
                    ambientEngine.stop()
                    break
                }

                val currentUrl = withContext(Dispatchers.Main) { webView.url.orEmpty() }
                activeRollChapterUrl = currentUrl
                activeChapterRef = chapter
                activeChapterSentencesRef = chapter.sentences

                val chapterLines = chapter.sentences.map { it.text }
                val chapterTitleDisplay = chapter.chapterTitle.ifBlank { "Chương $currentChapterNumber" }
                val epubCleanParagraphs = WdeEpubChapterScanFilter.stripLeadingDuplicateTitle(
                    paragraphs = chapterLines,
                    chapterTitle = chapterTitleDisplay,
                    chapterKey = chapter.chapterKey
                )

                val capturedForCollection = WdeCapturedPageContent(
                    rawText = epubCleanParagraphs.joinToString("\n"),
                    paragraphs = epubCleanParagraphs,
                    pageUrl = currentUrl,
                    bookTitle = WdeScraperEngine.state.value.bookTitle.ifBlank { chapterTitleDisplay },
                    chapterTitle = chapterTitleDisplay,
                    detectedHeadings = listOfNotNull(chapter.chapterTitle.takeIf { it.isNotBlank() }),
                    usedOcr = !usedDomFallbackForChapter
                )
                lastActiveCapturedPage = capturedForCollection
                recordPageIfCollecting(appCtx, capturedForCollection)

                val phrases = planDialogLinesToSpeechPhrases(appCtx, chapterLines)
                    .ifEmpty { buildDirectFallbackSpeechPhrases(chapterLines) }
                if (phrases.isEmpty()) {
                    _state.update {
                        it.copy(
                            isSpeaking = false,
                            isPaused = false,
                            isOcrBusy = false,
                            isScanningChapter = false,
                            isWaitingNextChapter = false,
                            isHiddenBackgroundListening = false,
                            areControlsVisible = true,
                            ocrDialogLines = chapterLines,
                            currentSubtitle = "",
                            statusMessage = "Không tìm thấy câu hợp lệ để đọc trên trang này."
                        )
                    }
                    ambientEngine.stop()
                    break
                }

                // Gỡ tấm chắn chạm ngay và đưa chương N vào hàng đợi TTS
                _state.update {
                    it.copy(
                        isScanningChapter = false,
                        scanningStepCount = 0,
                        isOcrBusy = false,
                        isUserManuallyScrolled = false,
                        isWaitingNextChapter = false,
                        currentReadingPageNumber = currentChapterNumber,
                        currentChapterTitle = chapterTitleDisplay,
                        currentSentenceIndex = 0,
                        totalSentencesInChapter = chapter.sentences.size,
                        ocrDialogLines = chapterLines,
                        ocrDialogPageNumber = currentChapterNumber,
                        ocrDialogActiveLineIndex = 0,
                        ocrDialogSourceLabel = if (usedDomFallbackForChapter) {
                            "OCR + DOM cuộn trọn chương"
                        } else {
                            "OCR cuộn trọn chương"
                        },
                        statusMessage = "$chapterTitleDisplay • 1/${chapter.sentences.size}"
                    )
                }

                if (!ambientStarted) {
                    ambientStarted = true
                    startAmbientIfEnabled(appCtx, libraryManager, prefs)
                }

                // Khởi chạy câu đầu tiên ngay (cuộn nhẹ về sourceScrollY câu 0 & cập nhật tiến độ)
                triggerSentenceStart(0)

                val firstPhraseStarted = CompletableDeferred<Unit>()
                val pageSynthDone = CompletableDeferred<Unit>()

                if (useVieNeu && sharedTrack != null && readyVieNeuEngine != null && vieNeuVoice != null) {
                    val playRes = playPageWithVieNeuStreaming(
                        pageNumber = currentChapterNumber,
                        phrases = phrases,
                        engine = readyVieNeuEngine,
                        voice = vieNeuVoice,
                        speed = readingSpeed,
                        track = sharedTrack,
                        startTotalWrittenFrames = totalWrittenFrames,
                        scheduledSubtitles = scheduledSubtitles,
                        firstPhraseStarted = firstPhraseStarted,
                        pageSynthDone = pageSynthDone
                    )
                    totalWrittenFrames = playRes.totalWrittenFrames

                    if (playRes.spokenPhraseCount == 0 && !stopFlag.get()) {
                        val sysReady = ensureSystemTtsInitialized(appCtx, prefs)
                        if (sysReady) {
                            useVieNeu = false
                            voiceLabel = "TTS Hệ thống"
                            _state.update { it.copy(activeVoiceLabel = voiceLabel) }
                            playRollChapterWithSystemTts(
                                phrases = phrases,
                                prefs = prefs,
                                cacheDir = cacheDir,
                                onSentenceStarted = ::triggerSentenceStart
                            )
                        }
                    } else if (!stopFlag.get()) {
                        // Đợi loa phát xong hoàn toàn câu cuối của chương N
                        waitUntilTrackReachesFrame(
                            track = sharedTrack,
                            targetFrame = (totalWrittenFrames - (VIENEU_SAMPLE_RATE / 8L)).coerceAtLeast(0L)
                        )
                    }
                } else {
                    playRollChapterWithSystemTts(
                        phrases = phrases,
                        prefs = prefs,
                        cacheDir = cacheDir,
                        onSentenceStarted = ::triggerSentenceStart
                    )
                }

                if (stopFlag.get()) break

                // Đảm bảo trường hợp chương cực ngắn vẫn được kiểm tra chuyển chương tại câu cuối
                if (activeNextChapterDeferred == null) {
                    triggerSentenceStart(chapter.sentences.lastIndex)
                }

                val pendingNext = activeNextChapterDeferred
                if (pendingNext == null) {
                    rollTransitionGuard.unlock()
                    _state.update {
                        it.copy(
                            isSpeaking = false,
                            isPaused = false,
                            isScanningChapter = false,
                            isWaitingNextChapter = false,
                            areControlsVisible = true,
                            currentSubtitle = "",
                            statusMessage = "Đã đọc xong $chapterTitleDisplay."
                        )
                    }
                    ambientEngine.stop()
                    break
                }

                // Khi TTS đọc xong câu cuối của N:
                // - Nếu N+1 đã gom xong -> phát nối tiếp ngay.
                // - Nếu N+1 chưa xong -> chờ tối đa 6 giây kèm trạng thái "Đang tải chương tiếp…";
                //   quá hạn thì mở khóa isTransitioningToNextChapter và dừng để người dùng tự xử lý.
                val nextChapter: WdeAssembledRollChapter? = if (pendingNext.isCompleted) {
                    pendingNext.await()
                } else {
                    _state.update {
                        it.copy(
                            isWaitingNextChapter = true,
                            statusMessage = "Đang tải chương tiếp…"
                        )
                    }
                    withTimeoutOrNull(6_000L) {
                        pendingNext.await()
                    }
                }

                _state.update { it.copy(isWaitingNextChapter = false) }
                if (stopFlag.get()) break

                if (nextChapter != null && nextChapter.sentences.isNotEmpty()) {
                    prefetchedChapter = nextChapter
                    currentChapterNumber++
                } else {
                    rollTransitionJob?.cancel()
                    rollTransitionJob = null
                    rollTransitionGuard.unlock()
                    _state.update {
                        it.copy(
                            isSpeaking = false,
                            isPaused = false,
                            isOcrBusy = false,
                            isScanningChapter = false,
                            isWaitingNextChapter = false,
                            areControlsVisible = true,
                            currentSubtitle = "",
                            statusMessage = "Không tải kịp chương tiếp (quá 6 giây). Bạn có thể tự chuyển chương."
                        )
                    }
                    ambientEngine.stop()
                    break
                }
            }
        } finally {
            subtitleTicker?.cancel()
            rollTransitionJob?.cancel()
            rollTransitionJob = null
            rollTransitionGuard.resetForNewChapter()
            _state.update {
                it.copy(
                    isScanningChapter = false,
                    isWaitingNextChapter = false,
                    isCapturingScreenshot = false
                )
            }
        }
    }

    private suspend fun playRollChapterWithSystemTts(
        phrases: List<SpeechPhrase>,
        prefs: ReaderPreferences,
        cacheDir: File,
        onSentenceStarted: (Int) -> Unit
    ) {
        val sentencePauseMs = prefs.sentencePauseMs.toLong().coerceIn(120L, 1200L)
        for (idx in phrases.indices) {
            if (stopFlag.get()) return
            waitWhilePaused()
            if (stopFlag.get()) return

            val item = phrases[idx]
            val sentenceText = item.displayText.trim()
            if (sentenceText.isEmpty()) continue

            onSentenceStarted(item.dialogLineIndex)

            val audio = item.preAudio ?: synthesizeSystemTtsPhrase(sentenceText, cacheDir)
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
                is PreparedAudio.WavFile -> {
                    try {
                        playWavFileSuspend(audio.file)
                    } finally {
                        runCatching { audio.file.delete() }
                    }
                }
                is PreparedAudio.DirectSpeak -> speakSystemTtsDirectSuspend(audio.text)
                is PreparedAudio.Pcm48k -> Unit
                null -> Unit
            }

            if (idx < phrases.lastIndex && !stopFlag.get()) {
                delay(sentencePauseMs)
            }
        }
    }

    // =========================================================================
    // Chế độ Vuốt Ngang Sang Chương Sau (Tách biệt hoàn toàn với Roll):
    // Gom trọn chương theo trang -> headerCutY -> Đọc -> Theo dõi sourcePageIndex -> Chuyển sát đuôi
    // =========================================================================

    private suspend fun runHorizontalSwipeChapterSession(
        appCtx: Context,
        webView: WebView,
        libraryManager: LibraryManager,
        prefs: ReaderPreferences,
        cacheDir: File,
        initialUseVieNeu: Boolean,
        initialVieNeuEngine: VieNeuTurboOnnxEngine?,
        initialVieNeuVoice: VieNeuTurboVoiceData?,
        initialVoiceLabel: String
    ) {
        var useVieNeu = initialUseVieNeu
        val readyVieNeuEngine = initialVieNeuEngine
        val vieNeuVoice = initialVieNeuVoice
        var voiceLabel = initialVoiceLabel

        val readingSpeed = (if (prefs.advancedCustomEnabled) prefs.customSpeechRate else prefs.speechRate)
            .coerceIn(0.70f, 1.80f)

        val sharedTrack: AudioTrack? = if (useVieNeu) {
            createPersistentVieNeuTrack().also { activeAudioTrack = it }
        } else {
            null
        }
        val scheduledSubtitles = ConcurrentLinkedQueue<ScheduledSubtitleSpan>()
        var totalWrittenFrames = 0L

        var currentChapterNumber = 1
        var prefetchedResult: WdeSwipeOcrCollector.GatheredSwipeChapterResult? = null
        var ambientStarted = false

        var activeChapterRef: WdeAssembledSwipeChapter? = null
        var activeChapterSentencesRef: List<WdeSwipeSentence> = emptyList()
        var activeNextChapterDeferred: CompletableDeferred<WdeSwipeOcrCollector.GatheredSwipeChapterResult?>? = null
        var lastHandledSentenceIdx = -1

        suspend fun resolveCurrentFontSignature(): String {
            val latestPrefs = runCatching { libraryManager.getReaderPreferences() }.getOrDefault(prefs)
            val textZoom = withContext(Dispatchers.Main) { runCatching { webView.settings.textZoom }.getOrDefault(100) }
            return "${latestPrefs.fontId}|${latestPrefs.fontSizeSp}|${latestPrefs.lineHeightMultiplier}|$textZoom"
        }

        fun triggerSwipeSentenceStart(sentenceIdx: Int) {
            val chapter = activeChapterRef ?: return
            val sentences = activeChapterSentencesRef
            if (sentenceIdx !in sentences.indices) return
            if (sentenceIdx == lastHandledSentenceIdx) return
            lastHandledSentenceIdx = sentenceIdx

            val sentence = sentences[sentenceIdx]
            currentSwipeSentencePageIndex = sentence.sourcePageIndex

            val titleLabel = chapter.chapterTitle.ifBlank { "Chương $currentChapterNumber" }
            _state.update {
                it.copy(
                    currentReadingPageNumber = currentChapterNumber,
                    currentChapterTitle = titleLabel,
                    currentSentenceIndex = sentenceIdx,
                    totalSentencesInChapter = sentences.size,
                    currentSubtitle = sentence.text,
                    ocrDialogActiveLineIndex = sentenceIdx,
                    statusMessage = "$titleLabel • ${sentenceIdx + 1}/${sentences.size}"
                )
            }

            updateTrackedAudioPosition(
                url = activeSwipeChapterUrl,
                dialogLineIndex = sentenceIdx,
                charOffsetInLine = 0,
                wordAnchor = WdeReadingPositionStore.extractWordAnchorSnippet(sentence.text, 0),
                forcePersist = false
            )

            // Nếu người dùng chưa tự lật trang và chưa vào pha chuyển chương -> đưa WebView về đúng sourcePageIndex của câu i
            if (!_state.value.isUserManuallyScrolled &&
                !swipeTransitionGuard.isTransitioningToNextChapter &&
                currentSwipeWebViewPageIndex != sentence.sourcePageIndex
            ) {
                val targetPage = sentence.sourcePageIndex
                swipeAutoFlipJob?.cancel()
                swipeAutoFlipJob = scope.launch(Dispatchers.Default) {
                    swipePageNavMutex.withLock {
                        if (stopFlag.get() || _state.value.isUserManuallyScrolled || swipeTransitionGuard.isTransitioningToNextChapter) {
                            return@withLock
                        }
                        currentSwipeWebViewPageIndex = WdeSwipeOcrCollector.navigateToPageIndex(
                            webView = webView,
                            fromPageIndex = currentSwipeWebViewPageIndex,
                            toPageIndex = targetPage,
                            isCancelled = { stopFlag.get() || _state.value.isUserManuallyScrolled || swipeTransitionGuard.isTransitioningToNextChapter },
                            onMarkProgrammaticGesture = { markProgrammaticSwipeGesture(950L) }
                        )
                    }
                }
            }

            // Kiểm tra điều kiện chuyển chương sát đuôi (đủ 3 điều kiện & khóa nguyên tử chống bấm/vuốt đúp)
            if (swipeTransitionGuard.tryAcquireTransitionForSwipe(sentenceIdx, sentences)) {
                val deferred = CompletableDeferred<WdeSwipeOcrCollector.GatheredSwipeChapterResult?>()
                activeNextChapterDeferred = deferred
                val capturedUrl = activeSwipeChapterUrl
                swipeAutoFlipJob?.cancel()
                swipeTransitionJob?.cancel()
                swipeTransitionJob = scope.launch(Dispatchers.Default) {
                    val nextGathered = try {
                        swipePageNavMutex.withLock {
                            val fontSig = resolveCurrentFontSignature()
                            WdeSwipeOcrCollector.transitionAndGatherNextChapter(
                                webView = webView,
                                currentChapter = chapter,
                                currentChapterUrl = capturedUrl,
                                currentWebViewPageIndex = currentSwipeWebViewPageIndex,
                                resolveActivity = { w -> resolveHostActivityForWebView(w) },
                                spokenChapterKeys = spokenSwipeChapterKeys,
                                headerCutCache = swipeHeaderCutCache,
                                fontSignature = fontSig,
                                isCancelled = { stopFlag.get() },
                                onMarkProgrammaticGesture = { markProgrammaticSwipeGesture(950L) },
                                onCapturingScreenshotChanged = { cap ->
                                    _state.update { it.copy(isCapturingScreenshot = cap) }
                                },
                                onScanningChanged = { scanning, pageCount ->
                                    _state.update {
                                        it.copy(
                                            isScanningChapter = scanning,
                                            scanningStepCount = pageCount,
                                            isOcrBusy = scanning
                                        )
                                    }
                                }
                            )
                        }
                    } catch (ce: CancellationException) {
                        deferred.complete(null)
                        throw ce
                    } catch (t: Throwable) {
                        Log.w(LIVE_READER_TAG, "Horizontal swipe next-chapter transition failed: ${t.message}")
                        null
                    }
                    deferred.complete(nextGathered)
                }
            }
        }

        val subtitleTicker: Job? = if (sharedTrack != null) {
            scope.launch(Dispatchers.Default) {
                while (isActive && !stopFlag.get()) {
                    val headFrame = runCatching {
                        sharedTrack.playbackHeadPosition.toLong() and 0xFFFFFFFFL
                    }.getOrDefault(0L)

                    while (true) {
                        val peek = scheduledSubtitles.peek() ?: break
                        if (headFrame >= peek.pauseEndFrame && scheduledSubtitles.size > 1) {
                            scheduledSubtitles.poll()
                        } else {
                            break
                        }
                    }

                    val activeSpan = scheduledSubtitles.peek()
                    if (activeSpan != null && headFrame >= activeSpan.spokenStartFrame) {
                        triggerSwipeSentenceStart(activeSpan.dialogLineIndex)
                    }
                    delay(SUBTITLE_TICK_MS)
                }
            }
        } else {
            null
        }

        try {
            while (!stopFlag.get()) {
                // Đặt lại khóa ở đầu mỗi chương
                swipeTransitionGuard.resetForNewChapter()
                swipeTransitionJob?.cancel()
                swipeTransitionJob = null
                swipeAutoFlipJob?.cancel()
                swipeAutoFlipJob = null
                activeNextChapterDeferred = null
                lastHandledSentenceIdx = -1

                val initialSwipeUrl = withContext(Dispatchers.Main) { webView.url.orEmpty() }
                if (initialSwipeUrl.isNotBlank()) {
                    activeSwipeChapterUrl = initialSwipeUrl
                }
                var usedDomFallbackForSwipe = false

                val gathered: WdeSwipeOcrCollector.GatheredSwipeChapterResult? = if (prefetchedResult != null) {
                    val ready = prefetchedResult
                    prefetchedResult = null
                    ready
                } else {
                    val fontSig = resolveCurrentFontSignature()
                    WdeSwipeOcrCollector.gatherFullChapter(
                        webView = webView,
                        resolveActivity = { w -> resolveHostActivityForWebView(w) },
                        spokenChapterKeys = spokenSwipeChapterKeys,
                        headerCutCache = swipeHeaderCutCache,
                        fontSignature = fontSig,
                        isCancelled = { stopFlag.get() },
                        onMarkProgrammaticGesture = { markProgrammaticSwipeGesture(950L) },
                        onCapturingScreenshotChanged = { cap ->
                            _state.update { it.copy(isCapturingScreenshot = cap) }
                        },
                        onScanningChanged = { scanning, pageCount ->
                            _state.update {
                                it.copy(
                                    isScanningChapter = scanning,
                                    scanningStepCount = pageCount,
                                    isOcrBusy = scanning,
                                    statusMessage = if (scanning) "Đang quét chương…" else it.statusMessage
                                )
                            }
                        },
                        onLiveBlocksPreview = { previewLines, usedDom ->
                            if (usedDom) usedDomFallbackForSwipe = true
                            _state.update {
                                it.copy(
                                    ocrDialogLines = previewLines,
                                    ocrDialogPageNumber = currentChapterNumber,
                                    ocrDialogSourceLabel = if (usedDom) "OCR + DOM vuốt ngang trọn chương" else "OCR vuốt ngang trọn chương"
                                )
                            }
                        }
                    )
                }

                if (stopFlag.get()) break

                val chapter = gathered?.chapter
                if (chapter == null || chapter.sentences.isEmpty()) {
                    _state.update {
                        it.copy(
                            isSpeaking = false,
                            isPaused = false,
                            isOcrBusy = false,
                            isScanningChapter = false,
                            isWaitingNextChapter = false,
                            isHiddenBackgroundListening = false,
                            areControlsVisible = true,
                            currentSubtitle = "",
                            statusMessage = "Không quét được nội dung chương trên màn hình này."
                        )
                    }
                    ambientEngine.stop()
                    break
                }

                val currentUrl = withContext(Dispatchers.Main) { webView.url.orEmpty() }
                activeSwipeChapterUrl = currentUrl
                activeChapterRef = chapter
                activeChapterSentencesRef = chapter.sentences
                currentSwipeWebViewPageIndex = gathered.currentWebViewPageIndex
                currentSwipeSentencePageIndex = chapter.sentences.first().sourcePageIndex

                val chapterLines = chapter.sentences.map { it.text }
                val chapterTitleDisplay = chapter.chapterTitle.ifBlank { "Chương $currentChapterNumber" }
                val epubCleanParagraphs = WdeEpubChapterScanFilter.stripLeadingDuplicateTitle(
                    paragraphs = chapterLines,
                    chapterTitle = chapterTitleDisplay,
                    chapterKey = chapter.chapterKey
                )

                val capturedForCollection = WdeCapturedPageContent(
                    rawText = epubCleanParagraphs.joinToString("\n"),
                    paragraphs = epubCleanParagraphs,
                    pageUrl = currentUrl,
                    bookTitle = WdeScraperEngine.state.value.bookTitle.ifBlank { chapterTitleDisplay },
                    chapterTitle = chapterTitleDisplay,
                    detectedHeadings = listOfNotNull(chapter.chapterTitle.takeIf { it.isNotBlank() }),
                    usedOcr = !usedDomFallbackForSwipe
                )
                lastActiveCapturedPage = capturedForCollection
                recordPageIfCollecting(appCtx, capturedForCollection)

                val phrases = planDialogLinesToSpeechPhrases(appCtx, chapterLines)
                    .ifEmpty { buildDirectFallbackSpeechPhrases(chapterLines) }
                if (phrases.isEmpty()) {
                    _state.update {
                        it.copy(
                            isSpeaking = false,
                            isPaused = false,
                            isOcrBusy = false,
                            isScanningChapter = false,
                            isWaitingNextChapter = false,
                            isHiddenBackgroundListening = false,
                            areControlsVisible = true,
                            ocrDialogLines = chapterLines,
                            currentSubtitle = "",
                            statusMessage = "Không tìm thấy câu hợp lệ để đọc trên trang này."
                        )
                    }
                    ambientEngine.stop()
                    break
                }

                // Gỡ tấm chắn chạm ngay và đưa chương N vào hàng đợi TTS
                _state.update {
                    it.copy(
                        isScanningChapter = false,
                        scanningStepCount = 0,
                        isOcrBusy = false,
                        isUserManuallyScrolled = false,
                        isWaitingNextChapter = false,
                        currentReadingPageNumber = currentChapterNumber,
                        currentChapterTitle = chapterTitleDisplay,
                        currentSentenceIndex = 0,
                        totalSentencesInChapter = chapter.sentences.size,
                        ocrDialogLines = chapterLines,
                        ocrDialogPageNumber = currentChapterNumber,
                        ocrDialogActiveLineIndex = 0,
                        ocrDialogSourceLabel = if (usedDomFallbackForSwipe) {
                            "OCR + DOM vuốt ngang trọn chương"
                        } else {
                            "OCR vuốt ngang trọn chương"
                        },
                        statusMessage = "$chapterTitleDisplay • 1/${chapter.sentences.size}"
                    )
                }

                if (!ambientStarted) {
                    ambientStarted = true
                    startAmbientIfEnabled(appCtx, libraryManager, prefs)
                }

                // Khởi chạy câu 0 ngay (đưa WebView về sourcePageIndex của câu 0 & cập nhật tiến độ)
                triggerSwipeSentenceStart(0)

                val firstPhraseStarted = CompletableDeferred<Unit>()
                val pageSynthDone = CompletableDeferred<Unit>()

                if (useVieNeu && sharedTrack != null && readyVieNeuEngine != null && vieNeuVoice != null) {
                    val playRes = playPageWithVieNeuStreaming(
                        pageNumber = currentChapterNumber,
                        phrases = phrases,
                        engine = readyVieNeuEngine,
                        voice = vieNeuVoice,
                        speed = readingSpeed,
                        track = sharedTrack,
                        startTotalWrittenFrames = totalWrittenFrames,
                        scheduledSubtitles = scheduledSubtitles,
                        firstPhraseStarted = firstPhraseStarted,
                        pageSynthDone = pageSynthDone
                    )
                    totalWrittenFrames = playRes.totalWrittenFrames

                    if (playRes.spokenPhraseCount == 0 && !stopFlag.get()) {
                        val sysReady = ensureSystemTtsInitialized(appCtx, prefs)
                        if (sysReady) {
                            useVieNeu = false
                            voiceLabel = "TTS Hệ thống"
                            _state.update { it.copy(activeVoiceLabel = voiceLabel) }
                            playRollChapterWithSystemTts(
                                phrases = phrases,
                                prefs = prefs,
                                cacheDir = cacheDir,
                                onSentenceStarted = ::triggerSwipeSentenceStart
                            )
                        }
                    } else if (!stopFlag.get()) {
                        waitUntilTrackReachesFrame(
                            track = sharedTrack,
                            targetFrame = (totalWrittenFrames - (VIENEU_SAMPLE_RATE / 8L)).coerceAtLeast(0L)
                        )
                    }
                } else {
                    playRollChapterWithSystemTts(
                        phrases = phrases,
                        prefs = prefs,
                        cacheDir = cacheDir,
                        onSentenceStarted = ::triggerSwipeSentenceStart
                    )
                }

                if (stopFlag.get()) break

                if (activeNextChapterDeferred == null) {
                    triggerSwipeSentenceStart(chapter.sentences.lastIndex)
                }

                val pendingNext = activeNextChapterDeferred
                if (pendingNext == null) {
                    swipeTransitionGuard.unlock()
                    _state.update {
                        it.copy(
                            isSpeaking = false,
                            isPaused = false,
                            isScanningChapter = false,
                            isWaitingNextChapter = false,
                            areControlsVisible = true,
                            currentSubtitle = "",
                            statusMessage = "Đã đọc xong $chapterTitleDisplay."
                        )
                    }
                    ambientEngine.stop()
                    break
                }

                // Khi TTS đọc xong câu cuối của N:
                // - Nếu N+1 đã gom xong: phát nối tiếp ngay.
                // - Nếu N+1 chưa xong: chờ tối đa 6 giây kèm trạng thái "Đang tải chương tiếp…";
                //   quá hạn thì mở khóa isTransitioningToNextChapter và dừng để người dùng tự xử lý.
                val nextGathered: WdeSwipeOcrCollector.GatheredSwipeChapterResult? = if (pendingNext.isCompleted) {
                    pendingNext.await()
                } else {
                    _state.update {
                        it.copy(
                            isWaitingNextChapter = true,
                            statusMessage = "Đang tải chương tiếp…"
                        )
                    }
                    withTimeoutOrNull(6_000L) {
                        pendingNext.await()
                    }
                }

                _state.update { it.copy(isWaitingNextChapter = false) }
                if (stopFlag.get()) break

                if (nextGathered != null && nextGathered.chapter.sentences.isNotEmpty()) {
                    prefetchedResult = nextGathered
                    currentChapterNumber++
                } else {
                    swipeTransitionJob?.cancel()
                    swipeTransitionJob = null
                    swipeTransitionGuard.unlock()
                    _state.update {
                        it.copy(
                            isSpeaking = false,
                            isPaused = false,
                            isOcrBusy = false,
                            isScanningChapter = false,
                            isWaitingNextChapter = false,
                            areControlsVisible = true,
                            currentSubtitle = "",
                            statusMessage = "Không tải kịp chương tiếp (quá 6 giây). Bạn có thể tự chuyển chương."
                        )
                    }
                    ambientEngine.stop()
                    break
                }
            }
        } finally {
            subtitleTicker?.cancel()
            swipeTransitionJob?.cancel()
            swipeTransitionJob = null
            swipeAutoFlipJob?.cancel()
            swipeAutoFlipJob = null
            swipeTransitionGuard.resetForNewChapter()
            _state.update {
                it.copy(
                    isScanningChapter = false,
                    isWaitingNextChapter = false,
                    isCapturingScreenshot = false
                )
            }
        }
    }

    private fun cleanupDirectory(dir: File) {
        runCatching {
            dir.listFiles()?.forEach { it.delete() }
        }
    }
}
