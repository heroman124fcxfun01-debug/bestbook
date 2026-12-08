package com.example.wde

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.net.http.SslError
import android.os.Build
import android.os.Message
import android.os.SystemClock
import android.util.Log
import android.view.InputDevice
import android.view.MotionEvent
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.DownloadListener
import android.webkit.GeolocationPermissions
import android.webkit.JavascriptInterface
import android.webkit.JsPromptResult
import android.webkit.JsResult
import android.webkit.PermissionRequest
import android.webkit.RenderProcessGoneDetail
import android.webkit.SafeBrowsingResponse
import android.webkit.SslErrorHandler
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import java.io.ByteArrayInputStream
import com.example.data.CustomImportedFont
import com.example.data.LibraryManager
import com.example.data.ReaderPreferences
import com.example.service.WebScanForegroundService
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener
import java.io.File
import java.text.Normalizer
import kotlin.coroutines.resume

// ==================== PHẦN 7: TRÌNH DUYỆT WEB QUÉT TRUYỆN & ĐỒNG BỘ (WebView, chạy ngầm, WebDAV, Google Drive, Dropbox) ====================

private const val TAG = "WdeScraperEngine"
private const val PREFS_WDE = "wde_scraper_prefs_v1"
private const val KEY_RECENT_BOOKS = "recent_books_json"
private const val KEY_LAST_URL = "last_url"
private const val KEY_CUSTOM_NEXT_TARGETS = "custom_next_targets_json"
private const val KEY_AUTO_NEXT_CHAPTER = "auto_next_chapter_enabled"
private const val KEY_MAX_BG_MINUTES = "max_background_minutes"
private const val KEY_MIN_PAGE_DELAY_MS = "min_page_delay_ms"
private const val KEY_TURBO_MODE_ENABLED = "turbo_mode_enabled"
private const val MAX_CHAPTERS_SAFETY = 2000
private const val CHECKPOINT_EVERY_N_CHAPTERS = 3
private const val SMART_DOM_POLL_INTERVAL_MS = 150L
private const val MIN_READABLE_DOM_TEXT_LEN = 80

/**
 * Động cơ trung tâm quản lý:
 * 1. Trình duyệt Android WebView gốc dùng chung xuyên suốt vòng đời ứng dụng (giữ nguyên Cookie, phiên đăng nhập, JS).
 * 2. Chu trình Tự động Quét chương -> Làm sạch DOM/văn bản -> Tự động bấm chuyển chương tiếp theo.
 * 3. Chế độ chạy ẩn dưới nền gắn với `WdeScraperForegroundService` & giữ WebView sống khi thu nhỏ.
 * 4. Cơ chế Human-in-the-Loop: tự động tạm dừng ngay khi gặp quảng cáo che màn hình / Captcha / lỗi tải trang,
 *    bắn thông báo kèm nút "Tiếp tục", và cho phép người dùng xử lý thủ công rồi bấm "Tiếp tục quét".
 * 5. Đóng gói tệp EPUB chuẩn kèm Mục lục và tự động nhập thẳng vào `LibraryManager`.
 */
object WdeScraperEngine {

    private val engineScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val _state = MutableStateFlow(WdeSessionState())
    val state: StateFlow<WdeSessionState> = _state.asStateFlow()

    private val _navigationEvents = MutableSharedFlow<WdeNavigationEvent>(extraBufferCapacity = 8)
    val navigationEvents: SharedFlow<WdeNavigationEvent> = _navigationEvents.asSharedFlow()

    private val _libraryUpdatedEvents = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val libraryUpdatedEvents: SharedFlow<String> = _libraryUpdatedEvents.asSharedFlow()

    @Volatile
    private var appContext: Context? = null

    private var webView: WebView? = null
    private var scrapeJob: Job? = null

    private val collectedChapters = mutableListOf<WdeScrapedChapter>()
    private val visitedUrls = LinkedHashSet<String>()
    private val seenContentFingerprints = HashSet<Int>()
    private val customNextTargetsByHost = LinkedHashMap<String, WdeCustomNextTarget>()
    private val activeRemainingSourceLinks = mutableListOf<WdeChapterLink>()

    @Volatile
    private var activeSourceNextChainUrl: String = ""

    @Volatile
    private var pageLoadSequence: Long = 0L

    @Volatile
    private var isPageCurrentlyLoading: Boolean = false

    @Volatile
    private var lastMainFrameError: String? = null

    @Volatile
    private var lastAnalyzedUrlScraped: String? = null

    @Volatile
    private var activeWebReaderConfig: WdeWebReaderConfig = WdeWebReaderConfig()

    @Volatile
    private var activeScanConfig: WdeScanConfig = WdeScanConfig()

    @Volatile
    private var isTurboScanActive: Boolean = false

    private var checkpointSaveJob: Job? = null

    // ==================== LỚP BẢO MẬT 1: CẦU NỐI JAVASCRIPT GIỚI HẠN CHỈ NHẬN CHỮ TRUYỆN ====================
    // Tuyệt đối không cấp quyền truy cập hệ thống tệp, bộ nhớ, Context hay cấu hình ứng dụng cho mã JS từ trang web.
    private const val JS_BRIDGE_NAME = "BookFluxTextBridge"
    private const val MAX_BRIDGE_TITLE_CHARS = 240
    private const val MAX_BRIDGE_CONTENT_CHARS = 250_000

    @Volatile
    private var lastBridgedChapterTitle: String? = null

    @Volatile
    private var lastBridgedChapterContent: String? = null

    private var realtimeDetectJob: Job? = null
    private var autoNextNoticeJob: Job? = null

    @Volatile
    private var lastAutoNextTriggerMs: Long = 0L

    private class WdeRestrictedTextBridge {
        @JavascriptInterface
        fun submitExtractedChapter(title: String?, content: String?) {
            val safeTitle = title?.trim()?.take(MAX_BRIDGE_TITLE_CHARS).orEmpty()
            val safeContent = content?.trim()?.take(MAX_BRIDGE_CONTENT_CHARS).orEmpty()
            if (safeTitle.isNotEmpty()) {
                lastBridgedChapterTitle = safeTitle
            }
            if (safeContent.isNotEmpty()) {
                lastBridgedChapterContent = safeContent
            }
        }

        @JavascriptInterface
        fun onDomMutated(url: String?) {
            engineScope.launch {
                val wv = webView ?: return@launch
                val safeUrl = url?.trim().orEmpty()
                if (safeUrl.startsWith("http://") || safeUrl.startsWith("https://")) {
                    val hostKey = normalizeHost(safeUrl)
                    _state.update {
                        if (it.currentUrl != safeUrl) {
                            it.copy(
                                currentUrl = safeUrl,
                                currentHost = hostKey,
                                savedNextTargetForHost = customNextTargetsByHost[hostKey],
                                canGoBack = wv.canGoBack(),
                                canGoForward = wv.canGoForward()
                            )
                        } else {
                            it
                        }
                    }
                }
            }
        }

        @JavascriptInterface
        fun onAutoNextBottomReached(url: String?) {
            val now = System.currentTimeMillis()
            if (now - lastAutoNextTriggerMs < 2500L) return
            lastAutoNextTriggerMs = now
            engineScope.launch {
                val ctx = appContext ?: return@launch
                if (!_state.value.autoNextChapterEnabled) return@launch
                if (_state.value.phase == WdeScrapePhase.RUNNING || _state.value.phase == WdeScrapePhase.BUILDING_EPUB) return@launch
                goToNextChapter(ctx, fromAutoNext = true)
            }
        }
    }

    private val restrictedTextBridge = WdeRestrictedTextBridge()

    // Danh sách tên miền quảng cáo / bật tab ngầm / chuyển hướng độc hại phổ biến (không chặn Cloudflare/Captcha)
    private val blockedAdRedirectDomains = setOf(
        "doubleclick.net",
        "googlesyndication.com",
        "googleadservices.com",
        "adservice.google.com",
        "popads.net",
        "popcash.net",
        "propellerads.com",
        "adsterra.com",
        "exoclick.com",
        "juicyads.com",
        "mgid.com",
        "taboola.com",
        "outbrain.com",
        "adnxs.com",
        "clickadu.com",
        "hilltopads.net",
        "monetag.com",
        "tsyndicate.com",
        "trafficjunky.net",
        "adtng.com",
        "bidgear.com",
        "revcontent.com",
        "zergnet.com",
        "pushame.com",
        "onclickalgo.com",
        "highcpmgate.com",
        "profitablegatecpm.com",
        "effectivegatecpm.com",
        "topcreativeformat.com",
        "highrevenuegate.com",
        "adskeeper.com",
        "admaven.com",
        "popunder.net",
        "shorte.st",
        "adf.ly"
    )

    private val blockedDownloadExtensions = listOf(
        ".apk", ".xapk", ".apks", ".exe", ".msi", ".bat", ".sh", ".scr", ".jar"
    )

    // Tài nguyên nặng bị chặn hoàn toàn khi bật Quét siêu tốc (tăng tốc độ tải trang gấp 3–5 lần).
    // Giữ lại .css để không làm lộ các popup/modal ẩn (display:none) và không vỡ bố cục chạm lật trang.
    private val turboBlockedExtensions = listOf(
        ".jpg", ".jpeg", ".png", ".webp", ".gif", ".svg", ".ico", ".bmp", ".avif",
        ".woff", ".woff2", ".ttf", ".otf", ".eot",
        ".mp4", ".webm", ".m3u8", ".mp3", ".wav", ".ogg", ".avi", ".mov"
    )

    private val turboAdPathKeywords = listOf(
        "/ads/", "/advert", "/adserver", "/banner", "/popunder", "/popup",
        "googlesyndication", "doubleclick", "google-analytics", "googletagmanager",
        "facebook.net/en_us/fbevents", "connect.facebook.net", "analytics.js",
        "gtag/js", "prebid", "taboola", "outbrain", "mgid", "adsterra"
    )

    private val turboEssentialChallengeKeywords = listOf(
        "cloudflare", "turnstile", "recaptcha", "hcaptcha", "cdn-cgi/challenge"
    )

    private fun isBlockedAdRedirectHost(rawHost: String?): Boolean {
        val host = rawHost?.trim()?.lowercase().orEmpty().removePrefix("www.")
        if (host.isEmpty()) return false
        return blockedAdRedirectDomains.any { blocked ->
            host == blocked || host.endsWith(".$blocked")
        }
    }

    private fun isBlockedDownloadUrl(uri: Uri): Boolean {
        val path = uri.path?.lowercase().orEmpty()
        return blockedDownloadExtensions.any { ext -> path.endsWith(ext) }
    }

    /**
     * Chặn tài nguyên nặng (.jpg, .png, .webp, .gif, .woff, .mp4, khung quảng cáo)
     * trong chế độ Quét siêu tốc mà không đụng tới khung HTML/CSS, API chữ hay thách thức bảo mật.
     */
    private fun shouldBlockTurboSubresource(request: WebResourceRequest): Boolean {
        if (request.isForMainFrame) return false
        val uri = request.url ?: return false
        val fullUrl = uri.toString().lowercase()
        val host = uri.host?.lowercase().orEmpty()
        val path = uri.path?.lowercase().orEmpty()

        // Luôn cho phép script bảo mật/xác minh để tránh hỏng phiên truy cập
        if (turboEssentialChallengeKeywords.any { fullUrl.contains(it) }) {
            return false
        }
        // Chặn theo phần mở rộng tệp nặng (.jpg, .png, .webp, .gif, .woff, .mp4...)
        if (turboBlockedExtensions.any { ext -> path.endsWith(ext) }) {
            return true
        }
        // Chặn theo Accept header cho ảnh / video / audio (giữ lại text/css)
        val accept = request.requestHeaders?.entries
            ?.firstOrNull { it.key.equals("Accept", ignoreCase = true) }
            ?.value?.lowercase().orEmpty()
        if (accept.startsWith("image/") || accept.startsWith("video/") || accept.startsWith("audio/")) {
            return true
        }
        // Chặn khung/script quảng cáo & bộ theo dõi
        if (isBlockedAdRedirectHost(host) || turboAdPathKeywords.any { fullUrl.contains(it) }) {
            return true
        }
        return false
    }

    fun ensureInitialized(context: Context) {
        if (appContext == null) {
            appContext = context.applicationContext
            loadPersistedMetadata(context.applicationContext)
        }
    }

    fun emitNavigationEvent(event: WdeNavigationEvent) {
        _navigationEvents.tryEmit(event)
    }

    /**
     * Khởi tạo (nếu chưa có) và trả về đối tượng WebView gốc duy nhất,
     * hỗ trợ đầy đủ JavaScript, Cookie, phiên đăng nhập và hiển thị chuẩn di động.
     */
    @SuppressLint("SetJavaScriptEnabled")
    fun obtainWebView(context: Context): WebView {
        ensureInitialized(context)
        val existing = webView
        if (existing != null) return existing

        val ctx = context.applicationContext
        val wv = WebView(ctx).apply {
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
            settings.apply {
                javaScriptEnabled = true
                domStorageEnabled = true
                databaseEnabled = true
                useWideViewPort = true
                loadWithOverviewMode = true
                builtInZoomControls = true
                displayZoomControls = false
                setSupportZoom(true)

                // Lớp bảo mật 1: Khóa hoàn toàn quyền truy cập tệp cục bộ & content URI từ WebView
                allowFileAccess = false
                allowContentAccess = false
                @Suppress("DEPRECATION")
                allowFileAccessFromFileURLs = false
                @Suppress("DEPRECATION")
                allowUniversalAccessFromFileURLs = false
                @Suppress("DEPRECATION")
                saveFormData = false
                setGeolocationEnabled(false)

                // Lớp bảo mật 2: Chặn tự mở cửa sổ bật lên (Popup) & đa cửa sổ quảng cáo
                javaScriptCanOpenWindowsAutomatically = false
                setSupportMultipleWindows(false)

                // Lớp bảo mật 3: Kích hoạt Google Safe Browsing trên WebView (Android 8.0+)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    safeBrowsingEnabled = true
                }

                mediaPlaybackRequiresUserGesture = true
                mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
                cacheMode = WebSettings.LOAD_DEFAULT
                // Clean mobile Chrome user-agent for responsive mobile web novel layouts
                userAgentString =
                    "Mozilla/5.0 (Linux; Android 14; Mobile) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36"
            }

            // Lớp bảo mật 1: Chỉ gắn duy nhất cầu nối văn bản bị khóa chặt quyền (không có quyền đọc tệp/cấu hình)
            addJavascriptInterface(restrictedTextBridge, JS_BRIDGE_NAME)

            // Lớp bảo mật 2: Chặn và hủy mọi yêu cầu tải tệp ngầm (.apk, tệp rác quảng cáo...)
            setDownloadListener(DownloadListener { url, _, _, mimetype, _ ->
                Log.w(TAG, "Đã chặn tải tệp ngầm từ WebView (mime=${mimetype.orEmpty()}, host=${normalizeHost(url.orEmpty())})")
                stopLoading()
            })

            val cookieManager = CookieManager.getInstance()
            cookieManager.setAcceptCookie(true)
            cookieManager.setAcceptThirdPartyCookies(this, true)

            webChromeClient = object : WebChromeClient() {
                override fun onProgressChanged(view: WebView?, newProgress: Int) {
                    _state.update {
                        it.copy(
                            loadProgress = newProgress.coerceIn(0, 100),
                            isPageLoading = newProgress < 100
                        )
                    }
                }

                override fun onReceivedTitle(view: WebView?, title: String?) {
                    val safeTitle = title?.trim().orEmpty()
                    if (safeTitle.isNotEmpty()) {
                        _state.update { it.copy(pageTitle = safeTitle) }
                    }
                }

                // Lớp bảo mật 2: Chặn triệt để mọi cửa sổ bật lên (Popup / target="_blank" quảng cáo)
                override fun onCreateWindow(
                    view: WebView?,
                    isDialog: Boolean,
                    isUserGesture: Boolean,
                    resultMsg: Message?
                ): Boolean {
                    return false
                }

                override fun onJsAlert(
                    view: WebView?,
                    url: String?,
                    message: String?,
                    result: JsResult?
                ): Boolean {
                    result?.confirm()
                    return true
                }

                override fun onJsConfirm(
                    view: WebView?,
                    url: String?,
                    message: String?,
                    result: JsResult?
                ): Boolean {
                    result?.cancel()
                    return true
                }

                override fun onJsPrompt(
                    view: WebView?,
                    url: String?,
                    message: String?,
                    defaultValue: String?,
                    result: JsPromptResult?
                ): Boolean {
                    result?.cancel()
                    return true
                }

                override fun onGeolocationPermissionsShowPrompt(
                    origin: String?,
                    callback: GeolocationPermissions.Callback?
                ) {
                    callback?.invoke(origin, false, false)
                }

                override fun onPermissionRequest(request: PermissionRequest?) {
                    request?.deny()
                }
            }

            webViewClient = object : WebViewClient() {
                override fun shouldInterceptRequest(
                    view: WebView?,
                    request: WebResourceRequest?
                ): WebResourceResponse? {
                    val reqUri = request?.url
                    val localAsset = WdeWebReaderStyleHelper.interceptLocalAsset(ctx, reqUri)
                    if (localAsset != null) return localAsset
                    // Chế độ Quét siêu tốc: chặn toàn bộ hình ảnh, CSS, font, video & khung quảng cáo
                    if (isTurboScanActive && request != null && shouldBlockTurboSubresource(request)) {
                        return WebResourceResponse(
                            "text/plain",
                            "utf-8",
                            204,
                            "No Content",
                            emptyMap(),
                            ByteArrayInputStream(ByteArray(0))
                        )
                    }
                    // Chặn tài nguyên phụ từ tên miền quảng cáo/popunder phổ biến
                    if (request?.isForMainFrame == false && isBlockedAdRedirectHost(reqUri?.host)) {
                        return WebResourceResponse(
                            "text/plain",
                            "utf-8",
                            204,
                            "No Content",
                            emptyMap(),
                            ByteArrayInputStream(ByteArray(0))
                        )
                    }
                    return super.shouldInterceptRequest(view, request)
                }

                override fun shouldOverrideUrlLoading(
                    view: WebView?,
                    request: WebResourceRequest?
                ): Boolean {
                    val uri = request?.url ?: return true
                    val scheme = uri.scheme?.lowercase().orEmpty()
                    // Lớp bảo mật 2: Chỉ cho phép đường dẫn chuẩn http:// và https://;
                    // chặn đứng mọi liên kết mở app ngoài hoặc chuyển hướng nguy hiểm (intent://, market://, tel://, sms://, file://...)
                    if (scheme != "http" && scheme != "https") {
                        Log.w(TAG, "Đã chặn điều hướng scheme không hợp lệ: $scheme")
                        return true
                    }
                    // Chặn tải file cài đặt (.apk, .exe...) thông qua chuyển hướng trực tiếp
                    if (isBlockedDownloadUrl(uri)) {
                        Log.w(TAG, "Đã chặn liên kết tải tệp nguy hiểm trên host: ${uri.host.orEmpty()}")
                        return true
                    }
                    // Lọc bỏ các tên miền quảng cáo / chuyển hướng độc hại phổ biến
                    if (isBlockedAdRedirectHost(uri.host)) {
                        Log.w(TAG, "Đã chặn chuyển hướng sang tên miền quảng cáo: ${uri.host.orEmpty()}")
                        return true
                    }
                    return false
                }

                override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                    isPageCurrentlyLoading = true
                    lastMainFrameError = null
                    val safeUrl = url.orEmpty()
                    if (safeUrl.startsWith("http://") || safeUrl.startsWith("https://")) {
                        persistLastUrl(safeUrl)
                    }
                    val hostKey = normalizeHost(safeUrl.ifBlank { _state.value.currentUrl })
                    _state.update {
                        it.copy(
                            currentUrl = safeUrl.ifBlank { it.currentUrl },
                            currentHost = hostKey,
                            savedNextTargetForHost = customNextTargetsByHost[hostKey],
                            isPageLoading = true,
                            loadProgress = 12,
                            canGoBack = view?.canGoBack() == true,
                            canGoForward = view?.canGoForward() == true
                        )
                    }
                }

                override fun onPageCommitVisible(view: WebView?, url: String?) {
                    super.onPageCommitVisible(view, url)
                    if (view != null) {
                        if (isTurboScanActive) {
                            view.evaluateJavascript(WdeDomExtractorJs.INJECT_TURBO_NO_ANIM_CSS_JS, null)
                        }
                        if (activeWebReaderConfig.enabled) {
                            view.evaluateJavascript(
                                WdeWebReaderStyleHelper.buildApplyReaderModeJs(activeWebReaderConfig),
                                null
                            )
                        }
                        if (!isTurboScanActive) {
                            injectRealtimeObserverAndAutoNext(view)
                        }
                    }
                }

                override fun onPageFinished(view: WebView?, url: String?) {
                    isPageCurrentlyLoading = false
                    pageLoadSequence++
                    runCatching { CookieManager.getInstance().flush() }
                    val safeUrl = url.orEmpty()
                    val safeTitle = view?.title?.trim().orEmpty()
                    if (view != null) {
                        if (isTurboScanActive) {
                            view.evaluateJavascript(WdeDomExtractorJs.INJECT_TURBO_NO_ANIM_CSS_JS, null)
                        }
                        if (activeWebReaderConfig.enabled) {
                            view.evaluateJavascript(
                                WdeWebReaderStyleHelper.buildApplyReaderModeJs(activeWebReaderConfig),
                                null
                            )
                        }
                        view.evaluateJavascript(WdeDomExtractorJs.REBIND_ACTIVE_IFRAME_JS, null)
                        if (!isTurboScanActive) {
                            injectRealtimeObserverAndAutoNext(view)
                        }
                    }
                    val hostKey = normalizeHost(safeUrl.ifBlank { _state.value.currentUrl })
                    _state.update {
                        it.copy(
                            currentUrl = safeUrl.ifBlank { it.currentUrl },
                            currentHost = hostKey,
                            savedNextTargetForHost = customNextTargetsByHost[hostKey],
                            pageTitle = safeTitle.ifBlank { it.pageTitle },
                            isPageLoading = false,
                            loadProgress = 100,
                            canGoBack = view?.canGoBack() == true,
                            canGoForward = view?.canGoForward() == true
                        )
                    }
                }

                override fun onReceivedError(
                    view: WebView?,
                    request: WebResourceRequest?,
                    error: WebResourceError?
                ) {
                    if (request?.isForMainFrame == true) {
                        val reqHost = request.url?.host
                        if (isBlockedAdRedirectHost(reqHost)) {
                            // Hủy điều hướng quảng cáo popunder — không coi là lỗi trang truyện
                            return
                        }
                        val desc = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                            error?.description?.toString().orEmpty()
                        } else {
                            ""
                        }
                        val upperDesc = desc.uppercase()
                        // Bỏ qua các lỗi hủy tải tạm thời do chuyển trang nhanh hoặc chặn quảng cáo
                        if (upperDesc.contains("ERR_ABORTED") ||
                            upperDesc.contains("ERR_BLOCKED_BY_RESPONSE") ||
                            upperDesc.contains("ERR_BLOCKED_BY_CLIENT") ||
                            upperDesc.contains("ERR_CACHE_MISS")
                        ) {
                            return
                        }
                        lastMainFrameError = "Không thể tải trang web (${desc.ifBlank { "Lỗi kết nối" }})."
                    }
                }

                override fun onReceivedHttpError(
                    view: WebView?,
                    request: WebResourceRequest?,
                    errorResponse: WebResourceResponse?
                ) {
                    if (request?.isForMainFrame == true) {
                        if (isBlockedAdRedirectHost(request.url?.host)) return
                        val code = errorResponse?.statusCode ?: 0
                        if (code >= 400) {
                            lastMainFrameError = "Trang web trả về mã lỗi HTTP $code."
                        }
                    }
                }

                // Lớp bảo mật 3: Tuyệt đối không bỏ qua lỗi chứng chỉ SSL/TLS
                override fun onReceivedSslError(
                    view: WebView?,
                    handler: SslErrorHandler?,
                    error: SslError?
                ) {
                    handler?.cancel()
                    lastMainFrameError = "Kết nối bị chặn: Chứng chỉ bảo mật SSL/TLS của trang web không hợp lệ."
                    Log.w(TAG, "Đã hủy kết nối do lỗi SSL (primaryError=${error?.primaryError})")
                }

                // Lớp bảo mật 3: Phản hồi cảnh báo Google Safe Browsing bằng cách quay về trạng thái an toàn
                override fun onSafeBrowsingHit(
                    view: WebView?,
                    request: WebResourceRequest?,
                    threatType: Int,
                    callback: SafeBrowsingResponse?
                ) {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
                        callback?.backToSafety(true)
                    }
                    lastMainFrameError = "Đã chặn trang web không an toàn bởi Google Safe Browsing."
                }

                // Khôi phục an toàn nếu tiến trình render đồ họa (GPU/rendernode) của WebView gặp sự cố
                override fun onRenderProcessGone(
                    view: WebView?,
                    detail: RenderProcessGoneDetail?
                ): Boolean {
                    val crashed = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                        detail?.didCrash() == true
                    } else {
                        true
                    }
                    Log.w(TAG, "WebView render process gone (didCrash=$crashed); recovering cleanly.")
                    val host = (view?.parent as? FrameLayout)
                    val lastUrl = _state.value.currentUrl
                    runCatching { (view?.parent as? ViewGroup)?.removeView(view) }
                    runCatching { view?.destroy() }
                    if (webView === view) {
                        webView = null
                    }
                    if (host != null && host.isAttachedToWindow) {
                        val recreated = obtainWebView(host.context)
                        attachWebView(host.context, host)
                        if (lastUrl.startsWith("http://") || lastUrl.startsWith("https://")) {
                            recreated.loadUrl(lastUrl)
                        }
                    }
                    return true
                }
            }

            val initialUrl = _state.value.currentUrl.ifBlank { WdeSessionState.DEFAULT_HOME_URL }
            loadUrl(initialUrl)
        }

        webView = wv
        return wv
    }

    /**
     * Gắn WebView sống vào một FrameLayout hiển thị (hoặc khung giữ nền 1dp khi thu nhỏ).
     */
    fun getActiveWebView(): WebView? = webView

    fun attachWebView(context: Context, container: FrameLayout) {
        val wv = obtainWebView(context)
        val currentParent = wv.parent as? ViewGroup
        if (currentParent !== container) {
            currentParent?.removeView(wv)
            container.removeAllViews()
            container.addView(
                wv,
                FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
                )
            )
        }
        wv.onResume()
        wv.resumeTimers()
    }

    fun detachWebViewIfHostedBy(container: FrameLayout) {
        val wv = webView ?: return
        if (wv.parent === container) {
            container.removeView(wv)
            // Nếu đang quét chạy nền mà Activity/Composable vừa rời đi -> bàn giao ngay WebView cho Service giữ sống
            val ctx = appContext
            if (ctx != null && _state.value.isActiveJob) {
                WebScanForegroundService.attachServiceWebViewHost(ctx)
            }
        }
    }

    /**
     * Gắn WebView chạy ẩn trực tiếp vào khung quản lý của `WebScanForegroundService`
     * để quá trình quét tiếp tục chạy ngầm kể cả khi người dùng thoát app hoặc vuốt tắt app khỏi đa nhiệm.
     */
    fun attachWebViewToServiceHost(context: Context, serviceHost: FrameLayout) {
        val wv = obtainWebView(context)
        val currentParent = wv.parent as? ViewGroup
        if (currentParent !== serviceHost) {
            currentParent?.removeView(wv)
            serviceHost.removeAllViews()
            serviceHost.addView(
                wv,
                FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
                )
            )
            // Đảm bảo WebView có kích thước layout thực để chạm cạnh phải & DOM render hoạt động bình thường
            val w = serviceHost.width.coerceAtLeast(720)
            val h = serviceHost.height.coerceAtLeast(1280)
            wv.measure(
                android.view.View.MeasureSpec.makeMeasureSpec(w, android.view.View.MeasureSpec.EXACTLY),
                android.view.View.MeasureSpec.makeMeasureSpec(h, android.view.View.MeasureSpec.EXACTLY)
            )
            wv.layout(0, 0, w, h)
        }
        wv.onResume()
        wv.resumeTimers()
    }

    /**
     * Bật/tắt chế độ Quét siêu tốc trên WebView:
     * - Tắt tải hình ảnh (`loadsImagesAutomatically = false`, `blockNetworkImage = true`)
     * - Chặn tài nguyên nặng trong `shouldInterceptRequest`
     * - Tiêm CSS `* { transition: none !important; animation: none !important; }`
     */
    private fun setWebViewTurboMode(wv: WebView?, enabled: Boolean) {
        isTurboScanActive = enabled
        val view = wv ?: return
        view.post {
            runCatching {
                view.settings.loadsImagesAutomatically = !enabled
                view.settings.blockNetworkImage = enabled
                view.evaluateJavascript(
                    if (enabled) WdeDomExtractorJs.INJECT_TURBO_NO_ANIM_CSS_JS
                    else WdeDomExtractorJs.REMOVE_TURBO_NO_ANIM_CSS_JS,
                    null
                )
            }
        }
    }

    fun updateRemainingBackgroundSeconds(remainingSeconds: Long) {
        _state.update { it.copy(remainingBackgroundSeconds = remainingSeconds) }
    }

    fun loadUrlOrSearch(context: Context, rawInput: String) {
        val wv = obtainWebView(context)
        val trimmed = rawInput.trim()
        if (trimmed.isEmpty()) return
        val normalized = normalizeUserUrl(trimmed)
        lastMainFrameError = null
        wv.loadUrl(normalized)
        val hostKey = normalizeHost(normalized)
        _state.update {
            it.copy(
                currentUrl = normalized,
                currentHost = hostKey,
                savedNextTargetForHost = customNextTargetsByHost[hostKey],
                errorMessage = null
            )
        }
    }

    fun reload(context: Context) {
        lastMainFrameError = null
        obtainWebView(context).reload()
    }

    fun goBack(context: Context): Boolean {
        val wv = obtainWebView(context)
        if (wv.canGoBack()) {
            wv.goBack()
            return true
        }
        return false
    }

    /**
     * Bật hoặc tắt Chế độ Đọc Sách trực tiếp trên trang web đang mở trong WebView.
     */
    fun setWebReaderEnabled(
        context: Context,
        enabled: Boolean,
        readerPrefs: ReaderPreferences,
        customFonts: List<CustomImportedFont>
    ) {
        ensureInitialized(context)
        val wv = obtainWebView(context)
        activeWebReaderConfig = WdeWebReaderStyleHelper.fromReaderPreferences(
            enabled = enabled,
            prefs = readerPrefs,
            customFonts = customFonts
        )
        _state.update { it.copy(webReaderEnabled = enabled) }
        val script = if (enabled) {
            WdeWebReaderStyleHelper.buildApplyReaderModeJs(activeWebReaderConfig)
        } else {
            WdeWebReaderStyleHelper.REMOVE_READER_MODE_JS
        }
        wv.post { wv.evaluateJavascript(script, null) }
    }

    /**
     * Cập nhật ngay nền giấy, cỡ chữ & font chữ trực tiếp lên trang web khi Chế độ Đọc Sách đang bật.
     */
    fun updateWebReaderStyle(
        context: Context,
        readerPrefs: ReaderPreferences,
        customFonts: List<CustomImportedFont>
    ) {
        ensureInitialized(context)
        val isEnabled = _state.value.webReaderEnabled
        activeWebReaderConfig = WdeWebReaderStyleHelper.fromReaderPreferences(
            enabled = isEnabled,
            prefs = readerPrefs,
            customFonts = customFonts
        )
        if (!isEnabled) return
        val wv = webView ?: return
        val script = WdeWebReaderStyleHelper.buildApplyReaderModeJs(activeWebReaderConfig)
        wv.post { wv.evaluateJavascript(script, null) }
    }

    /**
     * Lấy nhanh gợi ý tên truyện từ trang WebView hiện tại để điền sẵn vào hộp thoại xác nhận "Quét".
     */
    fun inspectCurrentBookTitle(context: Context, onResult: (String) -> Unit) {
        val wv = obtainWebView(context)
        engineScope.launch {
            val rawJson = evaluateJsSuspend(wv, WdeDomExtractorJs.QUICK_PAGE_META_JS)
            val fallbackHost = runCatching { Uri.parse(wv.url.orEmpty()).host.orEmpty() }.getOrDefault("")
            val rawBookTitle = parseJsonObject(rawJson)?.optString("bookTitle").orEmpty()
                .ifBlank { wv.title.orEmpty() }
            val cleaned = WdeContentCleaner.cleanBookTitle(rawBookTitle, fallbackHost)
            onResult(cleaned)
        }
    }

    /**
     * Phân tích phần tử DOM nằm tại tọa độ tương đối (relX, relY) khi người dùng chọn vị trí nút sang trang trên web.
     */
    fun inspectPointForNextTarget(
        context: Context,
        relX: Float,
        relY: Float,
        onResult: (WdeCustomNextTarget) -> Unit
    ) {
        ensureInitialized(context)
        val wv = obtainWebView(context)
        engineScope.launch {
            val hostKey = normalizeHost(wv.url.orEmpty().ifBlank { _state.value.currentUrl })
            val rawJson = evaluateJsSuspend(wv, WdeDomExtractorJs.inspectElementAtPointJs(relX, relY))
            val obj = parseJsonObject(rawJson)
            val target = if (obj != null && obj.optBoolean("ok", false)) {
                WdeCustomNextTarget(
                    host = hostKey,
                    cssSelector = obj.optString("selector").trim(),
                    elementId = obj.optString("id").trim(),
                    tagName = obj.optString("tagName").trim().lowercase(),
                    className = obj.optString("className").trim(),
                    textLabel = obj.optString("text").trim(),
                    hrefSample = obj.optString("href").trim(),
                    relX = obj.optDouble("relX", relX.toDouble()).toFloat().coerceIn(0.02f, 0.98f),
                    relY = obj.optDouble("relY", relY.toDouble()).toFloat().coerceIn(0.02f, 0.98f)
                )
            } else {
                WdeCustomNextTarget(
                    host = hostKey,
                    relX = relX.coerceIn(0.02f, 0.98f),
                    relY = relY.coerceIn(0.02f, 0.98f)
                )
            }
            onResult(target)
        }
    }

    /**
     * Lưu bền vững điểm sang trang theo tên miền để mọi lần quét sau tự nhận diện và bấm nút này.
     */
    fun saveCustomNextTarget(context: Context, target: WdeCustomNextTarget) {
        ensureInitialized(context)
        val ctx = context.applicationContext
        val hostKey = normalizeHost(target.host.ifBlank { _state.value.currentUrl })
        if (hostKey.isBlank()) return
        val normalizedTarget = target.copy(host = hostKey, savedAtMillis = System.currentTimeMillis())
        customNextTargetsByHost[hostKey] = normalizedTarget
        persistCustomNextTargets(ctx)
        _state.update {
            it.copy(
                currentHost = hostKey,
                savedNextTargetForHost = normalizedTarget,
                statusMessage = "Đã ghi nhớ điểm sang trang (${normalizedTarget.displayLabel}) cho $hostKey"
            )
        }
    }

    /**
     * Xóa điểm sang trang đã lưu của trang web hiện tại (nếu người dùng muốn chọn lại từ đầu).
     */
    fun clearCustomNextTarget(context: Context, host: String = _state.value.currentHost) {
        ensureInitialized(context)
        val hostKey = normalizeHost(host)
        if (hostKey.isBlank()) return
        customNextTargetsByHost.remove(hostKey)
        persistCustomNextTargets(context.applicationContext)
        _state.update {
            if (it.currentHost == hostKey) {
                it.copy(savedNextTargetForHost = null)
            } else {
                it
            }
        }
    }

    /**
     * Đặt lại toàn bộ kết quả đã quét về 0 chương (dừng quét nếu đang chạy, xóa sạch danh sách tạm & checkpoint).
     */
    fun resetScrapedResults(context: Context) {
        ensureInitialized(context)
        val ctx = context.applicationContext
        scrapeJob?.cancel()
        scrapeJob = null
        setWebViewTurboMode(webView, false)
        collectedChapters.clear()
        visitedUrls.clear()
        seenContentFingerprints.clear()
        activeRemainingSourceLinks.clear()
        activeSourceNextChainUrl = ""
        lastAnalyzedUrlScraped = null
        lastMainFrameError = null
        activeScanConfig = WdeScanConfig()
        WdeCheckpointManager.clearCheckpoint(ctx)
        WebScanForegroundService.stop(ctx)
        _state.update {
            it.copy(
                phase = WdeScrapePhase.IDLE,
                isRunningInBackground = false,
                scrapedChapterCount = 0,
                collectTotalTarget = 0,
                scrapedChaptersPreview = emptyList(),
                autoTocPreview = emptyList(),
                lastChapterTitle = "",
                statusMessage = "Đã đặt lại danh sách quét về 0.",
                obstacleReason = null,
                errorMessage = null,
                appendTargetBookId = null,
                appendTargetBookTitle = null,
                appendExistingChapterCount = 0,
                completedAddedChapterCount = 0,
                isAppendCompleted = false,
                remainingBackgroundSeconds = -1L,
                pendingCheckpoint = null
            )
        }
    }

    /**
     * Lưu điểm dừng ngay lập tức xuống `wde_scan_checkpoint.json` (khi hết giờ, tạm dừng, vuốt tắt app hoặc đóng hộp thoại).
     */
    fun saveImmediateCheckpoint(context: Context, stopReason: String = "") {
        val ctx = context.applicationContext
        val snapshotChapters = collectedChapters.toList()
        if (snapshotChapters.isEmpty()) return
        val remainingLinksSnapshot = activeRemainingSourceLinks.toList()
        val st = _state.value
        val resumeUrl = when (activeScanConfig.engineMode) {
            WdeScanEngineMode.SOURCE_TOC_FAST -> {
                remainingLinksSnapshot.firstOrNull()?.url
                    ?: activeSourceNextChainUrl.ifBlank { null }
                    ?: snapshotChapters.lastOrNull()?.sourceUrl.orEmpty()
            }
            WdeScanEngineMode.WEBVIEW_DIRECT_TURN -> {
                runCatching { webView?.url.orEmpty() }.getOrDefault("")
                    .ifBlank { st.currentUrl }
                    .ifBlank { snapshotChapters.lastOrNull()?.sourceUrl.orEmpty() }
            }
        }
        val resolvedTitle = st.bookTitle.ifBlank { "Truyện Web EPUB" }
        val autoToc = WdeAutoTocBuilder.buildPreviewToc(snapshotChapters, resolvedTitle)
        val checkpoint = WdeScanCheckpoint(
            bookTitle = resolvedTitle,
            bookAuthor = st.bookAuthor.ifBlank { "Sưu tầm Web" },
            bookGenre = st.bookGenre,
            bookCoverUrl = st.bookCoverUrl,
            resumeUrl = resumeUrl,
            lastChapterTitle = st.lastChapterTitle.ifBlank { snapshotChapters.lastOrNull()?.title.orEmpty() },
            chapters = snapshotChapters,
            visitedUrls = visitedUrls.toList(),
            config = activeScanConfig,
            savedAtMillis = System.currentTimeMillis(),
            stopReason = stopReason,
            remainingChapterLinks = remainingLinksSnapshot,
            autoTocEntries = autoToc
        )
        WdeCheckpointManager.saveCheckpoint(ctx, checkpoint)
    }

    /**
     * Chuẩn bị điểm dừng quét dở ngay khi người dùng bấm thoát chế độ WDE:
     * - Nếu đang có chương đã gom chưa lưu (đang chạy / tạm dừng / sẵn sàng lưu) -> tạm dừng an toàn,
     *   lưu ngay xuống `wde_scan_checkpoint.json` và trả về `WdeScanCheckpoint` để hiện hộp thoại
     *   "Phát hiện phiên quét dở" với 3 lựa chọn: Quét tiếp / Lưu / Để sau.
     * - Nếu đã có sẵn `pendingCheckpoint` trên đĩa -> trả về luôn.
     */
    fun prepareExitCheckpointForPrompt(context: Context): WdeScanCheckpoint? {
        ensureInitialized(context)
        val ctx = context.applicationContext
        val st = _state.value
        val hasUnsavedCollected = collectedChapters.isNotEmpty() && st.phase != WdeScrapePhase.COMPLETED
        if (hasUnsavedCollected) {
            scrapeJob?.cancel()
            scrapeJob = null
            setWebViewTurboMode(webView, false)
            WebScanForegroundService.stop(ctx)
            val reason = "Tạm dừng khi thoát WDE (${collectedChapters.size} ${activeScanConfig.unit.label})"
            saveImmediateCheckpoint(ctx, stopReason = reason)
            val saved = WdeCheckpointManager.loadCheckpoint(ctx)
            _state.update {
                it.copy(
                    phase = WdeScrapePhase.IDLE,
                    isRunningInBackground = false,
                    remainingBackgroundSeconds = -1L,
                    obstacleReason = null,
                    pendingCheckpoint = saved
                )
            }
            return saved
        }
        val existing = st.pendingCheckpoint?.takeIf { it.chapterCount > 0 }
            ?: WdeCheckpointManager.loadCheckpoint(ctx)?.takeIf { it.chapterCount > 0 }
        if (existing != null && st.pendingCheckpoint != existing) {
            _state.update { it.copy(pendingCheckpoint = existing) }
        }
        return existing
    }

    private fun saveCheckpointAsync(context: Context, stopReason: String = "") {
        val ctx = context.applicationContext
        val snapshotChapters = collectedChapters.toList()
        if (snapshotChapters.isEmpty()) return
        val remainingLinksSnapshot = activeRemainingSourceLinks.toList()
        val st = _state.value
        val resumeUrl = when (activeScanConfig.engineMode) {
            WdeScanEngineMode.SOURCE_TOC_FAST -> {
                remainingLinksSnapshot.firstOrNull()?.url
                    ?: activeSourceNextChainUrl.ifBlank { null }
                    ?: snapshotChapters.lastOrNull()?.sourceUrl.orEmpty()
            }
            WdeScanEngineMode.WEBVIEW_DIRECT_TURN -> {
                runCatching { webView?.url.orEmpty() }.getOrDefault("")
                    .ifBlank { st.currentUrl }
                    .ifBlank { snapshotChapters.lastOrNull()?.sourceUrl.orEmpty() }
            }
        }
        val resolvedTitle = st.bookTitle.ifBlank { "Truyện Web EPUB" }
        val autoToc = WdeAutoTocBuilder.buildPreviewToc(snapshotChapters, resolvedTitle)
        val checkpoint = WdeScanCheckpoint(
            bookTitle = resolvedTitle,
            bookAuthor = st.bookAuthor.ifBlank { "Sưu tầm Web" },
            bookGenre = st.bookGenre,
            bookCoverUrl = st.bookCoverUrl,
            resumeUrl = resumeUrl,
            lastChapterTitle = st.lastChapterTitle.ifBlank { snapshotChapters.lastOrNull()?.title.orEmpty() },
            chapters = snapshotChapters,
            visitedUrls = visitedUrls.toList(),
            config = activeScanConfig,
            savedAtMillis = System.currentTimeMillis(),
            stopReason = stopReason,
            remainingChapterLinks = remainingLinksSnapshot,
            autoTocEntries = autoToc
        )
        checkpointSaveJob?.cancel()
        checkpointSaveJob = engineScope.launch(Dispatchers.IO) {
            WdeCheckpointManager.saveCheckpoint(ctx, checkpoint)
        }
    }

    /**
     * Kiểm tra tệp `wde_scan_checkpoint.json` khi người dùng mở lại tab WDE (Web)
     * để lập tức hiện hộp thoại hỏi "Quét tiếp" hay "Lưu luôn" nếu có dữ liệu quét dở chưa lưu.
     */
    fun refreshPendingCheckpoint(context: Context) {
        ensureInitialized(context)
        val ctx = context.applicationContext
        if (_state.value.isActiveJob || _state.value.phase == WdeScrapePhase.READY_TO_SAVE) return
        engineScope.launch {
            val loaded = withContext(Dispatchers.IO) {
                WdeCheckpointManager.loadCheckpoint(ctx)
            }
            if (!_state.value.isActiveJob && _state.value.phase != WdeScrapePhase.READY_TO_SAVE) {
                _state.update { it.copy(pendingCheckpoint = loaded) }
            }
        }
    }

    /**
     * Xử lý khi hết thời gian chạy ẩn tối đa đã cài trong Service:
     * - Dừng vòng lặp quét an toàn, trả lại tải ảnh bình thường cho WebView
     * - Ghi ngay điểm dừng `wde_scan_checkpoint.json`
     * - Cập nhật `pendingCheckpoint` để lần mở lại tab WDE hiện hộp thoại Quét tiếp / Lưu luôn
     * - Gửi thông báo hoàn tất hẹn giờ & dừng Service
     */
    fun handleBackgroundTimerExpired(context: Context) {
        ensureInitialized(context)
        val ctx = context.applicationContext
        scrapeJob?.cancel()
        scrapeJob = null
        setWebViewTurboMode(webView, false)

        val st = _state.value
        val unitLabel = activeScanConfig.unit.label
        val count = collectedChapters.size
        val stopMsg = "Đã hết thời gian chạy ẩn (${activeScanConfig.maxBackgroundMinutes} phút)"

        if (count > 0) {
            saveImmediateCheckpoint(ctx, stopReason = stopMsg)
        }
        val savedCheckpoint = if (count > 0) WdeCheckpointManager.loadCheckpoint(ctx) else null

        _state.update {
            it.copy(
                phase = WdeScrapePhase.IDLE,
                isRunningInBackground = false,
                remainingBackgroundSeconds = -1L,
                statusMessage = if (count > 0) {
                    "$stopMsg • Đã lưu điểm dừng ($count $unitLabel). Chọn Quét tiếp hoặc Lưu luôn."
                } else {
                    "$stopMsg • Đã dừng quét an toàn."
                },
                obstacleReason = null,
                pendingCheckpoint = savedCheckpoint
            )
        }
        WebScanForegroundService.notifyTimerExpired(
            context = ctx,
            bookTitle = st.bookTitle.ifBlank { "Truyện Web" },
            chapterCount = count,
            unitLabel = unitLabel
        )
    }

    /**
     * Người dùng chọn "Quét tiếp" từ hộp thoại khôi phục điểm dừng (`wde_scan_checkpoint.json`):
     * Dùng chung cho cả Chế độ 1 (Trang nguồn/Mục lục siêu tốc) và Chế độ 2 (Lật trang trực tiếp trên WebView).
     */
    fun resumeFromCheckpoint(context: Context) {
        ensureInitialized(context)
        val ctx = context.applicationContext
        val checkpoint = _state.value.pendingCheckpoint
            ?: WdeCheckpointManager.loadCheckpoint(ctx)
            ?: return

        scrapeJob?.cancel()
        collectedChapters.clear()
        visitedUrls.clear()
        seenContentFingerprints.clear()
        activeRemainingSourceLinks.clear()
        activeSourceNextChainUrl = ""
        lastAnalyzedUrlScraped = null
        lastMainFrameError = null

        collectedChapters.addAll(checkpoint.chapters)
        visitedUrls.addAll(checkpoint.visitedUrls)
        checkpoint.chapters.forEach { ch ->
            val fp = buildContentFingerprint(ch.paragraphs)
            if (fp != 0) seenContentFingerprints.add(fp)
            val norm = normalizeUrlKey(ch.sourceUrl)
            if (norm.isNotEmpty()) visitedUrls.add(norm)
        }

        val baseCfg = checkpoint.config
        val appendTarget = baseCfg.appendTarget

        // Chế độ 1: Quét theo trang nguồn (Mục lục siêu tốc) — tiếp tục từ danh sách chương còn lại hoặc link kế tiếp
        if (baseCfg.engineMode == WdeScanEngineMode.SOURCE_TOC_FAST) {
            val pendingLinks = checkpoint.remainingChapterLinks
                .filter { normalizeUrlKey(it.url) !in visitedUrls }
            val totalPlanned = if (pendingLinks.isNotEmpty()) {
                (collectedChapters.size + pendingLinks.size).coerceAtMost(MAX_CHAPTERS_SAFETY)
            } else {
                val baseTarget = baseCfg.targetCount.coerceAtLeast(collectedChapters.size + 50)
                baseTarget.coerceAtMost(MAX_CHAPTERS_SAFETY)
            }
            val effectiveConfig = baseCfg.copy(targetCount = totalPlanned)
            activeScanConfig = effectiveConfig
            activeRemainingSourceLinks.addAll(pendingLinks)
            activeSourceNextChainUrl = checkpoint.resumeUrl

            _state.update {
                it.copy(
                    phase = WdeScrapePhase.RUNNING,
                    isRunningInBackground = effectiveConfig.runInBackground,
                    currentUrl = checkpoint.resumeUrl.ifBlank { it.currentUrl },
                    currentHost = normalizeHost(checkpoint.resumeUrl.ifBlank { it.currentUrl }),
                    bookTitle = checkpoint.bookTitle,
                    bookAuthor = checkpoint.bookAuthor,
                    bookGenre = checkpoint.bookGenre,
                    bookCoverUrl = checkpoint.bookCoverUrl,
                    scrapedChapterCount = collectedChapters.size,
                    collectTotalTarget = totalPlanned,
                    scrapedChaptersPreview = buildChapterSummaries(),
                    autoTocPreview = checkpoint.autoTocEntries.ifEmpty { buildAutoTocPreview(checkpoint.bookTitle) },
                    lastChapterTitle = checkpoint.lastChapterTitle,
                    statusMessage = "Đang tiếp tục quét trang nguồn (${collectedChapters.size}/$totalPlanned chương)…",
                    obstacleReason = null,
                    errorMessage = null,
                    scanTurnMode = effectiveConfig.turnMode,
                    scanUnit = WdeScanUnit.CHAPTERS,
                    scanTargetCount = totalPlanned,
                    appendTargetBookId = appendTarget?.bookId,
                    appendTargetBookTitle = appendTarget?.bookTitle,
                    appendExistingChapterCount = appendTarget?.existingChapterCount ?: 0,
                    maxBackgroundMinutes = effectiveConfig.maxBackgroundMinutes,
                    remainingBackgroundSeconds = if (effectiveConfig.maxBackgroundMinutes > 0) {
                        effectiveConfig.maxBackgroundMinutes.toLong() * 60L
                    } else -1L,
                    turboModeEnabled = effectiveConfig.turboModeEnabled,
                    minPageDelayMs = effectiveConfig.minPageDelayMs,
                    pendingCheckpoint = null
                )
            }

            WebScanForegroundService.startOrUpdate(
                context = ctx,
                bookTitle = checkpoint.bookTitle,
                detail = "Tiếp tục quét Mục lục (${collectedChapters.size}/$totalPlanned chương)…",
                chapterCount = collectedChapters.size,
                targetCount = totalPlanned,
                unitLabel = "chương",
                configureTimer = true,
                maxBackgroundMinutes = effectiveConfig.maxBackgroundMinutes,
                attachWebViewToService = effectiveConfig.runInBackground
            )

            launchSourceTocFastLoop(
                ctx = ctx,
                config = effectiveConfig,
                resumeLinks = pendingLinks.takeIf { it.isNotEmpty() },
                resumeChainUrl = checkpoint.resumeUrl.takeIf { pendingLinks.isEmpty() && it.startsWith("http") }
            )
            return
        }

        // Chế độ 2: Quét lật trang trực tiếp (WebView)
        val nextLimit = if (collectedChapters.size >= baseCfg.targetCount) {
            (collectedChapters.size + 50).coerceAtMost(MAX_CHAPTERS_SAFETY)
        } else {
            baseCfg.targetCount.coerceIn(1, MAX_CHAPTERS_SAFETY)
        }
        val effectiveConfig = baseCfg.copy(targetCount = nextLimit)
        activeScanConfig = effectiveConfig

        val wv = obtainWebView(ctx)
        setWebViewTurboMode(wv, effectiveConfig.turboModeEnabled)
        if (checkpoint.resumeUrl.startsWith("http://") || checkpoint.resumeUrl.startsWith("https://")) {
            val curNorm = normalizeUrlKey(wv.url.orEmpty())
            val targetNorm = normalizeUrlKey(checkpoint.resumeUrl)
            if (curNorm != targetNorm) {
                isPageCurrentlyLoading = true
                wv.loadUrl(checkpoint.resumeUrl)
            }
        }

        val unitLabel = effectiveConfig.unit.label
        _state.update {
            it.copy(
                phase = WdeScrapePhase.RUNNING,
                isRunningInBackground = effectiveConfig.runInBackground,
                currentUrl = checkpoint.resumeUrl.ifBlank { it.currentUrl },
                currentHost = normalizeHost(checkpoint.resumeUrl.ifBlank { it.currentUrl }),
                bookTitle = checkpoint.bookTitle,
                bookAuthor = checkpoint.bookAuthor,
                bookGenre = checkpoint.bookGenre,
                bookCoverUrl = checkpoint.bookCoverUrl,
                scrapedChapterCount = collectedChapters.size,
                collectTotalTarget = nextLimit,
                scrapedChaptersPreview = buildChapterSummaries(),
                autoTocPreview = checkpoint.autoTocEntries.ifEmpty { buildAutoTocPreview(checkpoint.bookTitle) },
                lastChapterTitle = checkpoint.lastChapterTitle,
                statusMessage = "Đang quét tiếp từ điểm dừng (${collectedChapters.size}/$nextLimit $unitLabel)…",
                obstacleReason = null,
                errorMessage = null,
                scanTurnMode = effectiveConfig.turnMode,
                scanUnit = effectiveConfig.unit,
                scanTargetCount = nextLimit,
                appendTargetBookId = appendTarget?.bookId,
                appendTargetBookTitle = appendTarget?.bookTitle,
                appendExistingChapterCount = appendTarget?.existingChapterCount ?: 0,
                maxBackgroundMinutes = effectiveConfig.maxBackgroundMinutes,
                remainingBackgroundSeconds = if (effectiveConfig.maxBackgroundMinutes > 0) {
                    effectiveConfig.maxBackgroundMinutes.toLong() * 60L
                } else -1L,
                turboModeEnabled = effectiveConfig.turboModeEnabled,
                minPageDelayMs = effectiveConfig.minPageDelayMs,
                pendingCheckpoint = null
            )
        }

        WebScanForegroundService.startOrUpdate(
            context = ctx,
            bookTitle = checkpoint.bookTitle,
            detail = "Đang quét tiếp từ điểm dừng (${collectedChapters.size}/$nextLimit $unitLabel)…",
            chapterCount = collectedChapters.size,
            targetCount = nextLimit,
            unitLabel = unitLabel,
            configureTimer = true,
            maxBackgroundMinutes = effectiveConfig.maxBackgroundMinutes,
            attachWebViewToService = effectiveConfig.runInBackground
        )

        launchScrapeLoop(
            ctx = ctx,
            maxChapterLimit = nextLimit,
            openSaveDialogWhenDone = (appendTarget == null)
        )
    }

    /**
     * Người dùng chọn "Lưu luôn" từ hộp thoại điểm dừng (`wde_scan_checkpoint.json`):
     * - Nếu điểm dừng thuộc phiên "Quét tiếp" nối vào sách cũ -> tự động giải nén, nối chương và cập nhật EPUB vào sách đích.
     * - Nếu là sách mới -> mở ngay bảng đặt Tên sách, Tên tác giả, Thể loại & Chọn bìa (PHẦN 4 + PHẦN 1).
     */
    fun openSaveDialogFromCheckpoint(context: Context) {
        ensureInitialized(context)
        val ctx = context.applicationContext
        val checkpoint = _state.value.pendingCheckpoint
            ?: WdeCheckpointManager.loadCheckpoint(ctx)
            ?: return

        scrapeJob?.cancel()
        scrapeJob = null
        setWebViewTurboMode(webView, false)

        collectedChapters.clear()
        visitedUrls.clear()
        seenContentFingerprints.clear()
        activeRemainingSourceLinks.clear()
        activeSourceNextChainUrl = ""
        collectedChapters.addAll(checkpoint.chapters)
        visitedUrls.addAll(checkpoint.visitedUrls)
        checkpoint.chapters.forEach { ch ->
            val fp = buildContentFingerprint(ch.paragraphs)
            if (fp != 0) seenContentFingerprints.add(fp)
        }
        activeScanConfig = checkpoint.config

        val appendTarget = checkpoint.config.appendTarget
        if (appendTarget != null) {
            _state.update {
                it.copy(
                    bookTitle = checkpoint.bookTitle,
                    bookAuthor = checkpoint.bookAuthor,
                    bookGenre = checkpoint.bookGenre,
                    bookCoverUrl = checkpoint.bookCoverUrl,
                    scrapedChapterCount = collectedChapters.size,
                    scrapedChaptersPreview = buildChapterSummaries(),
                    autoTocPreview = checkpoint.autoTocEntries.ifEmpty { buildAutoTocPreview(checkpoint.bookTitle) },
                    appendTargetBookId = appendTarget.bookId,
                    appendTargetBookTitle = appendTarget.bookTitle,
                    appendExistingChapterCount = appendTarget.existingChapterCount,
                    pendingCheckpoint = null
                )
            }
            engineScope.launch {
                finalizeAppendToExistingBook(ctx = ctx, target = appendTarget, stoppedEarly = true)
            }
            return
        }

        val unitLabel = checkpoint.config.unit.label
        _state.update {
            it.copy(
                phase = WdeScrapePhase.READY_TO_SAVE,
                isRunningInBackground = false,
                bookTitle = checkpoint.bookTitle,
                bookAuthor = checkpoint.bookAuthor,
                bookGenre = checkpoint.bookGenre,
                bookCoverUrl = checkpoint.bookCoverUrl,
                scrapedChapterCount = collectedChapters.size,
                collectTotalTarget = collectedChapters.size,
                scrapedChaptersPreview = buildChapterSummaries(),
                autoTocPreview = checkpoint.autoTocEntries.ifEmpty { buildAutoTocPreview(checkpoint.bookTitle) },
                lastChapterTitle = checkpoint.lastChapterTitle,
                scanUnit = checkpoint.config.unit,
                scanTargetCount = checkpoint.config.targetCount,
                appendTargetBookId = null,
                appendTargetBookTitle = null,
                appendExistingChapterCount = 0,
                statusMessage = "Đã nạp ${collectedChapters.size} $unitLabel từ điểm dừng — đặt tên & chọn bìa để lưu EPUB.",
                obstacleReason = null,
                errorMessage = null,
                pendingCheckpoint = null
            )
        }
    }

    /**
     * Xóa bỏ điểm dừng tạm chưa lưu khi người dùng không cần nữa.
     */
    fun discardPendingCheckpoint(context: Context) {
        ensureInitialized(context)
        WdeCheckpointManager.clearCheckpoint(context.applicationContext)
        _state.update { it.copy(pendingCheckpoint = null) }
    }

    /**
     * Bắt đầu phiên Quét trực tiếp trên màn hình WebView theo cấu hình đầy đủ:
     * - Kiểu lật trang (`AUTO`, `TAP_RIGHT_EDGE`, `CLICK_NEXT_CHAPTER`)
     * - Giới hạn số Chương hoặc số Trang muốn quét (`targetCount`)
     * - Thời gian chạy ẩn tối đa theo phút (`maxBackgroundMinutes`, 0 = Không giới hạn)
     * - Chế độ Quét siêu tốc & Độ trễ tối thiểu (`minPageDelayMs`: 200ms–3000ms)
     * - Quét tại chỗ hoặc Chạy ẩn dưới nền (`runInBackground`)
     * - Tùy chọn nối chương vào một cuốn sách có sẵn (`appendTarget` từ nút "Quét tiếp")
     * Tuyệt đối KHÔNG chạy CleanBook (PHẦN 3).
     */
    fun startConfiguredScrapingSession(
        context: Context,
        config: WdeScanConfig,
        customBookTitle: String = ""
    ) {
        ensureInitialized(context)
        val ctx = context.applicationContext
        val wv = obtainWebView(ctx)

        scrapeJob?.cancel()
        collectedChapters.clear()
        visitedUrls.clear()
        seenContentFingerprints.clear()
        activeRemainingSourceLinks.clear()
        activeSourceNextChainUrl = ""
        lastAnalyzedUrlScraped = null
        lastMainFrameError = null
        WdeCheckpointManager.clearCheckpoint(ctx)

        val safeTargetCount = config.targetCount.coerceIn(1, MAX_CHAPTERS_SAFETY)
        val safeBgMinutes = config.maxBackgroundMinutes.coerceAtLeast(0)
        val safeMinDelayMs = config.minPageDelayMs.coerceIn(200L, 3000L)
        val normalizedConfig = config.copy(
            targetCount = safeTargetCount,
            maxBackgroundMinutes = safeBgMinutes,
            minPageDelayMs = safeMinDelayMs
        )
        activeScanConfig = normalizedConfig
        persistScanPreferences(ctx, normalizedConfig)

        val host = runCatching { Uri.parse(wv.url.orEmpty()).host.orEmpty() }.getOrDefault("")
        val detected = _state.value.detectedStory
        val appendTarget = normalizedConfig.appendTarget
        val resolvedBookTitle = appendTarget?.bookTitle?.ifBlank { null }
            ?: customBookTitle.trim().ifBlank { null }
            ?: detected?.bookTitle?.ifBlank { null }
            ?: WdeContentCleaner.cleanBookTitle(wv.title.orEmpty(), host)
        val resolvedAuthor = detected?.author?.ifBlank { null }
            ?: if (host.isNotBlank()) "Web • ${host.removePrefix("www.")}" else "Sưu tầm Web"

        // CHẾ ĐỘ 1: Quét theo trang nguồn (Mục lục siêu tốc) — dùng chung Service chạy ẩn, Hẹn giờ, Checkpoint & Lưu/Gộp EPUB
        if (normalizedConfig.engineMode == WdeScanEngineMode.SOURCE_TOC_FAST) {
            setWebViewTurboMode(wv, false)
            _state.update {
                it.copy(
                    phase = WdeScrapePhase.RUNNING,
                    isRunningInBackground = normalizedConfig.runInBackground,
                    bookTitle = resolvedBookTitle,
                    bookAuthor = resolvedAuthor,
                    bookGenre = detected?.genre?.ifBlank { it.bookGenre } ?: it.bookGenre,
                    bookCoverUrl = detected?.coverUrl?.ifBlank { it.bookCoverUrl } ?: it.bookCoverUrl,
                    scrapedChapterCount = 0,
                    collectTotalTarget = 0,
                    scrapedChaptersPreview = emptyList(),
                    autoTocPreview = emptyList(),
                    lastChapterTitle = "",
                    statusMessage = if (appendTarget != null) {
                        "Đang chuẩn bị quét Mục lục & nối vào \"${appendTarget.bookTitle}\"…"
                    } else {
                        "Đang chuẩn bị quét trang nguồn (Mục lục siêu tốc)…"
                    },
                    obstacleReason = null,
                    completedBookId = null,
                    completedBookTitle = null,
                    completedChapterCount = 0,
                    completedAddedChapterCount = 0,
                    isAppendCompleted = false,
                    errorMessage = null,
                    scanTurnMode = normalizedConfig.turnMode,
                    scanUnit = WdeScanUnit.CHAPTERS,
                    scanTargetCount = 0,
                    appendTargetBookId = appendTarget?.bookId,
                    appendTargetBookTitle = appendTarget?.bookTitle,
                    appendExistingChapterCount = appendTarget?.existingChapterCount ?: 0,
                    maxBackgroundMinutes = safeBgMinutes,
                    remainingBackgroundSeconds = if (safeBgMinutes > 0) safeBgMinutes.toLong() * 60L else -1L,
                    turboModeEnabled = true,
                    minPageDelayMs = safeMinDelayMs,
                    pendingCheckpoint = null
                )
            }

            WebScanForegroundService.startOrUpdate(
                context = ctx,
                bookTitle = resolvedBookTitle,
                detail = if (appendTarget != null) {
                    "Quét Mục lục & gộp vào \"${appendTarget.bookTitle}\"…"
                } else {
                    "Đang quét trang nguồn (Mục lục siêu tốc)…"
                },
                chapterCount = 0,
                targetCount = 0,
                unitLabel = "chương",
                configureTimer = true,
                maxBackgroundMinutes = safeBgMinutes,
                attachWebViewToService = normalizedConfig.runInBackground
            )

            launchSourceTocFastLoop(
                ctx = ctx,
                config = normalizedConfig,
                resumeLinks = null,
                resumeChainUrl = null
            )
            return
        }

        // CHẾ ĐỘ 2: Quét lật trang trực tiếp trên màn hình WebView
        setWebViewTurboMode(wv, normalizedConfig.turboModeEnabled)

        val unitLabel = normalizedConfig.unit.label
        val modeLabel = normalizedConfig.turnMode.shortLabel
        val speedTag = if (normalizedConfig.turboModeEnabled) "Siêu tốc" else "Chuẩn"

        _state.update {
            it.copy(
                phase = WdeScrapePhase.RUNNING,
                isRunningInBackground = normalizedConfig.runInBackground,
                bookTitle = resolvedBookTitle,
                bookAuthor = resolvedAuthor,
                bookGenre = detected?.genre?.ifBlank { it.bookGenre } ?: it.bookGenre,
                bookCoverUrl = detected?.coverUrl?.ifBlank { it.bookCoverUrl } ?: it.bookCoverUrl,
                scrapedChapterCount = 0,
                collectTotalTarget = safeTargetCount,
                scrapedChaptersPreview = emptyList(),
                autoTocPreview = emptyList(),
                lastChapterTitle = "",
                statusMessage = if (appendTarget != null) {
                    "Quét tiếp ($speedTag) 0/$safeTargetCount $unitLabel ($modeLabel) vào \"${appendTarget.bookTitle}\"…"
                } else {
                    "Quét $speedTag 0/$safeTargetCount $unitLabel ($modeLabel)…"
                },
                obstacleReason = null,
                completedBookId = null,
                completedBookTitle = null,
                completedChapterCount = 0,
                completedAddedChapterCount = 0,
                isAppendCompleted = false,
                errorMessage = null,
                scanTurnMode = normalizedConfig.turnMode,
                scanUnit = normalizedConfig.unit,
                scanTargetCount = safeTargetCount,
                appendTargetBookId = appendTarget?.bookId,
                appendTargetBookTitle = appendTarget?.bookTitle,
                appendExistingChapterCount = appendTarget?.existingChapterCount ?: 0,
                maxBackgroundMinutes = safeBgMinutes,
                remainingBackgroundSeconds = if (safeBgMinutes > 0) safeBgMinutes.toLong() * 60L else -1L,
                turboModeEnabled = normalizedConfig.turboModeEnabled,
                minPageDelayMs = safeMinDelayMs,
                pendingCheckpoint = null
            )
        }

        WebScanForegroundService.startOrUpdate(
            context = ctx,
            bookTitle = resolvedBookTitle,
            detail = if (appendTarget != null) {
                "Quét tiếp vào \"${appendTarget.bookTitle}\" ($modeLabel • $speedTag)…"
            } else {
                "Đang quét $unitLabel đầu tiên ($modeLabel • $speedTag)…"
            },
            chapterCount = 0,
            targetCount = safeTargetCount,
            unitLabel = unitLabel,
            configureTimer = true,
            maxBackgroundMinutes = safeBgMinutes,
            attachWebViewToService = normalizedConfig.runInBackground
        )

        launchScrapeLoop(
            ctx = ctx,
            maxChapterLimit = safeTargetCount,
            openSaveDialogWhenDone = (appendTarget == null)
        )
    }

    /**
     * Bắt đầu một phiên Tự động Quét & Chuyển chương mới từ trang chương hiện tại trên WebView.
     */
    fun startNewScrapingSession(
        context: Context,
        customBookTitle: String,
        runInBackground: Boolean
    ) {
        val st = _state.value
        startConfiguredScrapingSession(
            context = context,
            config = WdeScanConfig(
                turnMode = WdePageTurnMode.AUTO,
                unit = WdeScanUnit.CHAPTERS,
                targetCount = 50,
                runInBackground = runInBackground,
                appendTarget = null,
                maxBackgroundMinutes = st.maxBackgroundMinutes,
                minPageDelayMs = st.minPageDelayMs,
                turboModeEnabled = st.turboModeEnabled
            ),
            customBookTitle = customBookTitle
        )
    }

    /**
     * Thu nhỏ phiên đang chạy xuống nền (nếu ban đầu người dùng chọn tại chỗ nhưng sau đó muốn thu nhỏ).
     */
    fun switchToBackgroundMode(context: Context) {
        ensureInitialized(context)
        activeScanConfig = activeScanConfig.copy(runInBackground = true)
        _state.update { it.copy(isRunningInBackground = true) }
        val st = _state.value
        if (st.phase == WdeScrapePhase.RUNNING) {
            WebScanForegroundService.startOrUpdate(
                context = context.applicationContext,
                bookTitle = st.bookTitle,
                detail = st.statusMessage.ifBlank { "Đang quét ${st.scanUnit.label} tiếp theo…" },
                chapterCount = st.scrapedChapterCount,
                targetCount = st.scanTargetCount,
                unitLabel = st.scanUnit.label,
                configureTimer = false,
                maxBackgroundMinutes = activeScanConfig.maxBackgroundMinutes,
                attachWebViewToService = true
            )
        }
    }

    /**
     * Gọi khi người dùng đã tự xử lý quảng cáo / Captcha xong trên WebView và bấm nút nổi "Tiếp tục quét".
     */
    fun resumeAfterObstacle(context: Context) {
        ensureInitialized(context)
        val ctx = context.applicationContext
        if (_state.value.phase != WdeScrapePhase.PAUSED_OBSTACLE) return

        lastMainFrameError = null
        val cfg = activeScanConfig
        setWebViewTurboMode(webView, cfg.turboModeEnabled)
        _state.update {
            it.copy(
                phase = WdeScrapePhase.RUNNING,
                obstacleReason = null,
                statusMessage = "Đang tiếp tục quét (${collectedChapters.size}/${cfg.targetCount} ${cfg.unit.label})…"
            )
        }
        val st = _state.value
        WebScanForegroundService.startOrUpdate(
            context = ctx,
            bookTitle = st.bookTitle,
            detail = "Đã tiếp tục quét sau khi xử lý sự cố…",
            chapterCount = st.scrapedChapterCount,
            targetCount = cfg.targetCount,
            unitLabel = cfg.unit.label,
            configureTimer = false,
            maxBackgroundMinutes = cfg.maxBackgroundMinutes,
            attachWebViewToService = cfg.runInBackground
        )
        launchScrapeLoop(
            ctx = ctx,
            maxChapterLimit = cfg.targetCount,
            openSaveDialogWhenDone = (cfg.appendTarget == null)
        )
    }

    /**
     * Bật/tắt chế độ "Tự sang chương" khi cuộn xuống cách đáy < 60px và dừng 1.5 giây.
     */
    fun setAutoNextChapterEnabled(context: Context, enabled: Boolean) {
        ensureInitialized(context)
        val ctx = context.applicationContext
        ctx.getSharedPreferences(PREFS_WDE, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_AUTO_NEXT_CHAPTER, enabled)
            .apply()
        _state.update {
            it.copy(
                autoNextChapterEnabled = enabled,
                autoNextStatusNotice = if (enabled) "Đã bật Tự sang chương (dừng cuối trang 1.5s)" else null
            )
        }
        val wv = webView
        if (wv != null) {
            wv.post {
                wv.evaluateJavascript(WdeRealtimeDetectorJs.INSTALL_REALTIME_OBSERVER_JS, null)
                wv.evaluateJavascript(WdeRealtimeDetectorJs.setAutoNextEnabledJs(enabled), null)
            }
        }
        if (enabled) {
            autoNextNoticeJob?.cancel()
            autoNextNoticeJob = engineScope.launch {
                delay(2200L)
                _state.update { it.copy(autoNextStatusNotice = null) }
            }
        }
    }

    /**
     * Chuyển sang chương tiếp theo (nút Chương sau trên thanh công cụ hoặc từ chế độ Tự sang chương),
     * bắt chính xác `a[rel="next"]`, `#next_chap`, `.btn-next`, "Chương sau", "Chương tiếp", "Next", "»"
     * rồi tự động quét lại trang mới.
     */
    fun goToNextChapter(context: Context, fromAutoNext: Boolean = false) {
        stepToolbarChapter(context = context, isNext = true, fromAutoNext = fromAutoNext)
    }

    /**
     * Quay lại chương trước trên thanh công cụ trình duyệt rồi tự quét lại trang mới.
     */
    fun goToPrevChapter(context: Context) {
        stepToolbarChapter(context = context, isNext = false, fromAutoNext = false)
    }

    private fun stepToolbarChapter(context: Context, isNext: Boolean, fromAutoNext: Boolean) {
        ensureInitialized(context)
        val wv = obtainWebView(context)
        engineScope.launch {
            val prevSeq = pageLoadSequence
            val prevUrl = wv.url.orEmpty()
            val prevProbeHash = probeSmartDomText(wv).textHash.toInt()

            if (fromAutoNext) {
                _state.update { it.copy(autoNextStatusNotice = "Đang tự sang chương tiếp theo…") }
            }

            var navigated = false
            var resolvedHref = ""

            // 1. Nếu là Chương sau và người dùng đã chấm điểm sang trang cho tên miền này -> ưu tiên bấm trước
            val savedTarget = if (isNext) customNextTargetsByHost[normalizeHost(prevUrl)] else null
            if (savedTarget != null) {
                val customRaw = evaluateJsSuspend(wv, WdeDomExtractorJs.buildClickCustomNextTargetJs(savedTarget))
                val customObj = parseJsonObject(customRaw)
                if (customObj?.optString("status") == "CLICKED") {
                    resolvedHref = customObj.optString("href").trim()
                    navigated = waitForNavigationOrDomChange(
                        wv = wv,
                        prevSeq = prevSeq,
                        prevUrl = prevUrl,
                        prevProbeHash = prevProbeHash,
                        timeoutMs = 2_600L
                    )
                }
            }

            // 2. Bắt chính xác a[rel="next"], #next_chap, .btn-next, "Chương sau", "Chương tiếp", "Next", "»"
            if (!navigated) {
                val raw = evaluateJsSuspend(wv, WdeRealtimeDetectorJs.buildToolbarStepChapterJs(isNext))
                val obj = parseJsonObject(raw)
                val status = obj?.optString("status").orEmpty()
                val href = obj?.optString("href").orEmpty().trim()
                if (href.isNotEmpty()) resolvedHref = href

                if (status == "CLICKED") {
                    navigated = waitForNavigationOrDomChange(
                        wv = wv,
                        prevSeq = prevSeq,
                        prevUrl = prevUrl,
                        prevProbeHash = prevProbeHash,
                        timeoutMs = if (resolvedHref.isNotEmpty()) 2_200L else 5_500L
                    )
                }
            }

            // 3. Dự phòng mở trực tiếp href kèm Referer (hoặc link đã nhận diện trong detectedStory)
            if (!navigated) {
                val fallbackHref = resolvedHref.ifBlank {
                    val det = _state.value.detectedStory
                    if (isNext) det?.nextChapterUrl.orEmpty() else det?.prevChapterUrl.orEmpty()
                }
                if (fallbackHref.startsWith("http://") || fallbackHref.startsWith("https://")) {
                    val headers = if (prevUrl.startsWith("http")) mapOf("Referer" to prevUrl) else emptyMap()
                    if (headers.isNotEmpty()) wv.loadUrl(fallbackHref, headers) else wv.loadUrl(fallbackHref)
                    navigated = waitForNavigationOrDomChange(
                        wv = wv,
                        prevSeq = prevSeq,
                        prevUrl = prevUrl,
                        prevProbeHash = prevProbeHash,
                        timeoutMs = 8_000L
                    )
                }
            }

            if (navigated) {
                // Cuộn lên đầu chương mới
                wv.evaluateJavascript("window.scrollTo(0, 0);", null)
                injectRealtimeObserverAndAutoNext(wv)
                if (fromAutoNext) {
                    autoNextNoticeJob?.cancel()
                    autoNextNoticeJob = engineScope.launch {
                        delay(1600L)
                        _state.update { it.copy(autoNextStatusNotice = null) }
                    }
                }
            } else {
                val msg = if (isNext) "Không tìm thấy nút Chương sau trên trang này." else "Không tìm thấy nút Chương trước."
                _state.update { it.copy(autoNextStatusNotice = msg) }
                autoNextNoticeJob?.cancel()
                autoNextNoticeJob = engineScope.launch {
                    delay(2200L)
                    _state.update { it.copy(autoNextStatusNotice = null) }
                }
            }
        }
    }

    private fun injectRealtimeObserverAndAutoNext(wv: WebView) {
        val autoNext = _state.value.autoNextChapterEnabled
        wv.evaluateJavascript(WdeRealtimeDetectorJs.INSTALL_REALTIME_OBSERVER_JS, null)
        wv.evaluateJavascript(WdeRealtimeDetectorJs.setAutoNextEnabledJs(autoNext), null)
    }

    /**
     * Phân tích DOM/HTML trang nguồn theo yêu cầu (CHỈ chạy khi người dùng chủ động bấm "Quét" hoặc "Quét tiếp"):
     * - Trích xuất tên truyện, tác giả, thể loại, ảnh bìa và danh sách liên kết chương trên trang hiện tại.
     * - Nếu đang đứng ở trang Đọc chương mà phát hiện link quay về trang Mục lục chính (`tocUrl`),
     *   tự động tải nhanh trang Mục lục bằng Cookie & User-Agent của WebView để lấy trọn danh sách chương!
     */
    fun inspectCurrentSourcePage(context: Context) {
        ensureInitialized(context)
        val wv = obtainWebView(context.applicationContext)
        realtimeDetectJob?.cancel()
        _state.update { it.copy(isInspectingSourcePage = true) }

        realtimeDetectJob = engineScope.launch {
            try {
                val ua = wv.settings.userAgentString
                    ?: "Mozilla/5.0 (Linux; Android 14; Mobile) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36"
                val rawJson = evaluateJsSuspend(wv, WdeRealtimeDetectorJs.DETECT_STORY_AND_CHAPTERS_JS)
                val obj = parseJsonObject(rawJson)
                val curUrl = obj?.optString("pageUrl")?.trim()?.ifBlank { null } ?: wv.url.orEmpty()
                val host = normalizeHost(curUrl)

                if (obj == null) {
                    val fallbackTitle = WdeContentCleaner.cleanBookTitle(wv.title.orEmpty(), host)
                    _state.update { st ->
                        st.copy(
                            isInspectingSourcePage = false,
                            detectedStory = WdeDetectedStory(
                                pageType = WdeDetectedPageType.UNKNOWN,
                                pageUrl = curUrl,
                                bookTitle = fallbackTitle
                            )
                        )
                    }
                    return@launch
                }

                val typeStr = obj.optString("pageType", "UNKNOWN")
                val pageType = when (typeStr) {
                    "TOC" -> WdeDetectedPageType.TOC
                    "CHAPTER" -> WdeDetectedPageType.CHAPTER
                    else -> WdeDetectedPageType.UNKNOWN
                }
                val cleanTitle = WdeContentCleaner.cleanBookTitle(
                    obj.optString("bookTitle").ifBlank { wv.title.orEmpty() },
                    host
                )
                var author = obj.optString("author").trim()
                var genre = obj.optString("genre").trim()
                var coverUrl = obj.optString("coverUrl").trim()
                val tocUrl = obj.optString("tocUrl").trim()
                val curChapTitle = obj.optString("currentChapterTitle").trim()
                val nextUrl = obj.optString("nextChapterUrl").trim()
                val prevUrl = obj.optString("prevChapterUrl").trim()
                val hasNextBtn = obj.optBoolean("hasNextButton", nextUrl.isNotEmpty())
                val hasPrevBtn = obj.optBoolean("hasPrevButton", prevUrl.isNotEmpty())

                val chapArr = obj.optJSONArray("chapters")
                var chapters = buildList {
                    if (chapArr != null) {
                        for (i in 0 until chapArr.length()) {
                            val c = chapArr.optJSONObject(i) ?: continue
                            val u = c.optString("url").trim()
                            val t = c.optString("title").trim()
                            if (u.startsWith("http://") || u.startsWith("https://")) {
                                add(WdeChapterLink(index = size + 1, title = t.ifBlank { "Chương ${size + 1}" }, url = u))
                            }
                        }
                    }
                }

                var finalTitle = cleanTitle
                // Nếu đang ở trang đọc chương chưa có danh sách mục lục nhưng có link quay về trang Mục lục chính -> tự dò trang Mục lục!
                if (chapters.isEmpty() && tocUrl.startsWith("http")) {
                    val tocRes = WdeFastChapterFetcher.fetchTocStoryFast(
                        tocUrl = tocUrl,
                        userAgent = ua,
                        referer = curUrl
                    )
                    tocRes.onSuccess { fetchedToc ->
                        if (fetchedToc.chapters.isNotEmpty()) {
                            chapters = fetchedToc.chapters
                        }
                        if (fetchedToc.bookTitle.isNotBlank()) finalTitle = fetchedToc.bookTitle
                        if (fetchedToc.author.isNotBlank()) author = fetchedToc.author
                        if (fetchedToc.genre.isNotBlank()) genre = fetchedToc.genre
                        if (fetchedToc.coverUrl.isNotBlank()) coverUrl = fetchedToc.coverUrl
                    }
                }

                val effectivePageType = when {
                    chapters.isNotEmpty() -> if (pageType == WdeDetectedPageType.CHAPTER) WdeDetectedPageType.CHAPTER else WdeDetectedPageType.TOC
                    else -> pageType
                }

                val merged = WdeDetectedStory(
                    pageType = effectivePageType,
                    pageUrl = curUrl,
                    bookTitle = finalTitle,
                    author = author,
                    genre = genre,
                    coverUrl = coverUrl,
                    tocUrl = tocUrl,
                    chapters = chapters,
                    currentChapterTitle = curChapTitle,
                    nextChapterUrl = nextUrl,
                    prevChapterUrl = prevUrl,
                    hasNextButton = hasNextBtn,
                    hasPrevButton = hasPrevBtn
                )

                _state.update { st ->
                    st.copy(
                        isInspectingSourcePage = false,
                        detectedStory = merged,
                        bookTitle = if (st.phase == WdeScrapePhase.IDLE && merged.bookTitle.isNotBlank()) merged.bookTitle else st.bookTitle,
                        bookAuthor = if (st.phase == WdeScrapePhase.IDLE && merged.author.isNotBlank()) merged.author else st.bookAuthor,
                        bookGenre = if (st.phase == WdeScrapePhase.IDLE && merged.genre.isNotBlank()) merged.genre else st.bookGenre,
                        bookCoverUrl = if (st.phase == WdeScrapePhase.IDLE && merged.coverUrl.isNotBlank()) merged.coverUrl else st.bookCoverUrl
                    )
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                Log.w(TAG, "inspectCurrentSourcePage failed", t)
                _state.update { it.copy(isInspectingSourcePage = false) }
            }
        }
    }

    /**
     * Tải ảnh bìa gốc từ URL web dùng chung User-Agent, Cookie và Referer của WebView để xem trước & lưu.
     */
    suspend fun fetchWebCoverBytes(coverUrl: String): ByteArray? {
        if (coverUrl.isBlank()) return null
        val ua = webView?.settings?.userAgentString
            ?: "Mozilla/5.0 (Linux; Android 14; Mobile) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36"
        val referer = _state.value.detectedStory?.pageUrl?.ifBlank { _state.value.currentUrl }.orEmpty()
        return WdeFastChapterFetcher.downloadCoverBytes(
            coverUrl = coverUrl,
            userAgent = ua,
            referer = referer
        )
    }

    /**
     * Wrapper giữ tương thích ngược — điều hướng vào `startConfiguredScrapingSession` với Chế độ 1 (Trang nguồn / Mục lục siêu tốc).
     */
    fun startFastBatchCollect(
        context: Context,
        rangeConfig: WdeCollectRangeConfig
    ) {
        val st = _state.value
        startConfiguredScrapingSession(
            context = context,
            config = WdeScanConfig(
                engineMode = WdeScanEngineMode.SOURCE_TOC_FAST,
                sourceRangeConfig = rangeConfig,
                unit = WdeScanUnit.CHAPTERS,
                targetCount = when (rangeConfig.mode) {
                    WdeCollectRangeMode.NEXT_N -> rangeConfig.nextCount
                    WdeCollectRangeMode.NEXT_50 -> 50
                    WdeCollectRangeMode.NEXT_100 -> 100
                    WdeCollectRangeMode.CUSTOM_RANGE -> (rangeConfig.toChapter - rangeConfig.fromChapter + 1).coerceAtLeast(1)
                    WdeCollectRangeMode.ALL -> MAX_CHAPTERS_SAFETY
                },
                runInBackground = false,
                maxBackgroundMinutes = st.maxBackgroundMinutes,
                minPageDelayMs = st.minPageDelayMs,
                turboModeEnabled = st.turboModeEnabled
            )
        )
    }

    /**
     * CHẾ ĐỘ 1 — Quét theo trang nguồn (Mục lục siêu tốc):
     * - Tải tuần tự HTML trên luồng nền bằng `Cookie` & `User-Agent` của WebView (KHÔNG chạy CleanBook PHẦN 3).
     * - Hỗ trợ đầy đủ Chạy ẩn qua `WebScanForegroundService`, Hẹn giờ chạy ẩn, Lưu điểm dừng `wde_scan_checkpoint.json`
     *   mỗi 3 chương, và tự động Lưu vào Thư viện (mở bảng Đặt tên/Tác giả/Thể loại/Bìa) hoặc Gộp nối tiếp EPUB (Quét tiếp).
     */
    private fun launchSourceTocFastLoop(
        ctx: Context,
        config: WdeScanConfig,
        resumeLinks: List<WdeChapterLink>? = null,
        resumeChainUrl: String? = null
    ) {
        val wv = obtainWebView(ctx)
        val ua = wv.settings.userAgentString
            ?: "Mozilla/5.0 (Linux; Android 14; Mobile) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36"
        val curUrl = wv.url.orEmpty().ifBlank { _state.value.currentUrl }
        val rangeConfig = config.sourceRangeConfig
        val appendTarget = config.appendTarget

        scrapeJob?.cancel()
        scrapeJob = engineScope.launch {
            try {
                var effectiveStory = _state.value.detectedStory
                var targetLinks: List<WdeChapterLink> = resumeLinks.orEmpty()

                if (targetLinks.isEmpty() && resumeChainUrl.isNullOrBlank()) {
                    var tocLinks: List<WdeChapterLink> = effectiveStory?.chapters.orEmpty()

                    // Nếu chưa phân tích hoặc trang vừa đổi, quét nhanh DOM hiện tại trước
                    if (effectiveStory == null || normalizeUrlKey(effectiveStory.pageUrl) != normalizeUrlKey(curUrl)) {
                        val rawJson = evaluateJsSuspend(wv, WdeRealtimeDetectorJs.DETECT_STORY_AND_CHAPTERS_JS)
                        val obj = parseJsonObject(rawJson)
                        if (obj != null) {
                            val chapArr = obj.optJSONArray("chapters")
                            val freshLinks = buildList {
                                if (chapArr != null) {
                                    for (i in 0 until chapArr.length()) {
                                        val c = chapArr.optJSONObject(i) ?: continue
                                        val u = c.optString("url").trim()
                                        val t = c.optString("title").trim()
                                        if (u.startsWith("http://") || u.startsWith("https://")) {
                                            add(WdeChapterLink(index = size + 1, title = t.ifBlank { "Chương ${size + 1}" }, url = u))
                                        }
                                    }
                                }
                            }
                            if (freshLinks.isNotEmpty()) tocLinks = freshLinks
                            val freshTocUrl = obj.optString("tocUrl").trim()
                            val freshNextUrl = obj.optString("nextChapterUrl").trim()
                            effectiveStory = WdeDetectedStory(
                                pageType = if (freshLinks.isNotEmpty()) WdeDetectedPageType.TOC else WdeDetectedPageType.CHAPTER,
                                pageUrl = curUrl,
                                bookTitle = WdeContentCleaner.cleanBookTitle(obj.optString("bookTitle"), normalizeHost(curUrl)),
                                author = obj.optString("author").trim(),
                                genre = obj.optString("genre").trim(),
                                coverUrl = obj.optString("coverUrl").trim(),
                                tocUrl = freshTocUrl,
                                chapters = freshLinks,
                                nextChapterUrl = freshNextUrl
                            )
                        }
                    }

                    // Nếu đang đứng ở trang chương nhưng có link quay về Mục lục chính -> tải nhanh trang Mục lục
                    if (tocLinks.isEmpty() && !effectiveStory?.tocUrl.isNullOrBlank()) {
                        _state.update { it.copy(statusMessage = "Đang đọc danh sách chương từ trang Mục lục…") }
                        val tocRes = WdeFastChapterFetcher.fetchTocStoryFast(
                            tocUrl = effectiveStory!!.tocUrl,
                            userAgent = ua,
                            referer = curUrl
                        )
                        tocRes.onSuccess { fetchedToc ->
                            if (fetchedToc.chapters.isNotEmpty()) {
                                tocLinks = fetchedToc.chapters
                            }
                            _state.update { st ->
                                st.copy(
                                    bookTitle = if (appendTarget != null) st.bookTitle else fetchedToc.bookTitle.ifBlank { st.bookTitle },
                                    bookAuthor = fetchedToc.author.ifBlank { st.bookAuthor },
                                    bookGenre = fetchedToc.genre.ifBlank { st.bookGenre },
                                    bookCoverUrl = fetchedToc.coverUrl.ifBlank { st.bookCoverUrl }
                                )
                            }
                        }
                    }

                    if (tocLinks.isNotEmpty()) {
                        val curNorm = normalizeUrlKey(curUrl)
                        val currentChapterIdxInToc = tocLinks.indexOfFirst { normalizeUrlKey(it.url) == curNorm }.let { found ->
                            when {
                                found >= 0 -> found
                                appendTarget != null && appendTarget.existingChapterCount > 0 ->
                                    appendTarget.existingChapterCount.coerceIn(0, tocLinks.lastIndex)
                                else -> 0
                            }
                        }
                        targetLinks = WdeCollectRangeConfig.sliceChapterLinks(
                            links = tocLinks,
                            config = rangeConfig,
                            startOffsetIndex = currentChapterIdxInToc
                        ).take(MAX_CHAPTERS_SAFETY)
                    }
                }

                if (targetLinks.isNotEmpty()) {
                    val alreadyDone = collectedChapters.size
                    val plannedTotal = (alreadyDone + targetLinks.size).coerceAtMost(MAX_CHAPTERS_SAFETY)
                    activeRemainingSourceLinks.clear()
                    activeRemainingSourceLinks.addAll(targetLinks)
                    activeSourceNextChainUrl = targetLinks.firstOrNull()?.url.orEmpty()
                    activeScanConfig = config.copy(targetCount = plannedTotal)

                    _state.update {
                        it.copy(
                            collectTotalTarget = plannedTotal,
                            scanTargetCount = plannedTotal,
                            statusMessage = "Đang quét Mục lục $alreadyDone/$plannedTotal chương gốc…"
                        )
                    }

                    var refererUrl = effectiveStory?.pageUrl?.ifBlank { curUrl } ?: curUrl
                    var consecutiveHttpFailures = 0

                    for (link in targetLinks) {
                        activeSourceNextChainUrl = link.url
                        val normLink = normalizeUrlKey(link.url)
                        if (normLink in visitedUrls) {
                            activeRemainingSourceLinks.removeFirstOrNull()
                            continue
                        }
                        val chapNum = collectedChapters.size + 1
                        val res = WdeFastChapterFetcher.fetchRawChapterFast(
                            url = link.url,
                            fallbackTitle = link.title,
                            chapterIndex = chapNum,
                            userAgent = ua,
                            referer = refererUrl
                        )
                        val extracted = res.getOrNull()
                        if (extracted != null && extracted.paragraphs.isNotEmpty()) {
                            consecutiveHttpFailures = 0
                            refererUrl = link.url
                            activeRemainingSourceLinks.removeFirstOrNull()
                            activeSourceNextChainUrl = activeRemainingSourceLinks.firstOrNull()?.url.orEmpty()
                            appendCollectedChapter(
                                ctx = ctx,
                                sourceUrl = link.url,
                                title = extracted.title.ifBlank { link.title },
                                paragraphs = extracted.paragraphs,
                                detectedHeadings = extracted.detectedHeadings,
                                totalTarget = plannedTotal
                            )
                        } else {
                            consecutiveHttpFailures++
                            val errMsg = res.exceptionOrNull()?.message.orEmpty()
                            // Nếu trang web chặn HTTP (Cloudflare / JS-only) ngay từ đầu -> tự bàn giao mượt sang WebView
                            if (consecutiveHttpFailures >= 2 && collectedChapters.isEmpty()) {
                                _state.update {
                                    it.copy(statusMessage = "Trang yêu cầu chạy JS trình duyệt, đang chuyển sang quét qua WebView…")
                                }
                                activeRemainingSourceLinks.clear()
                                activeScanConfig = config.copy(
                                    engineMode = WdeScanEngineMode.WEBVIEW_DIRECT_TURN,
                                    targetCount = plannedTotal
                                )
                                setWebViewTurboMode(wv, config.turboModeEnabled)
                                wv.loadUrl(link.url)
                                launchScrapeLoop(
                                    ctx = ctx,
                                    maxChapterLimit = plannedTotal,
                                    openSaveDialogWhenDone = (appendTarget == null)
                                )
                                return@launch
                            }
                            if (errMsg == "CLOUDFLARE_CHALLENGE") {
                                pauseForObstacle(ctx, "Trang web yêu cầu xác minh trình duyệt (Cloudflare). Vui lòng xác minh rồi bấm Tiếp tục hoặc Lưu lại.")
                                return@launch
                            }
                            activeRemainingSourceLinks.removeFirstOrNull()
                        }
                        delay(90L)
                    }
                    activeRemainingSourceLinks.clear()
                    activeSourceNextChainUrl = ""
                } else {
                    // Dự phòng khi trang hiện tại là trang Đọc chương không có link Mục lục -> bám chuỗi link "Chương sau" qua HTTP bằng Cookie & UA WebView
                    val maxCount = when (rangeConfig.mode) {
                        WdeCollectRangeMode.NEXT_N -> rangeConfig.nextCount.coerceIn(1, MAX_CHAPTERS_SAFETY)
                        WdeCollectRangeMode.NEXT_50 -> 50
                        WdeCollectRangeMode.NEXT_100 -> 100
                        WdeCollectRangeMode.CUSTOM_RANGE -> (rangeConfig.toChapter - rangeConfig.fromChapter + 1).coerceIn(1, MAX_CHAPTERS_SAFETY)
                        WdeCollectRangeMode.ALL -> MAX_CHAPTERS_SAFETY
                    }
                    val plannedTotal = if (resumeChainUrl != null) {
                        maxOf(maxCount, collectedChapters.size + 50).coerceAtMost(MAX_CHAPTERS_SAFETY)
                    } else {
                        maxCount
                    }
                    activeScanConfig = config.copy(targetCount = plannedTotal)
                    _state.update {
                        it.copy(
                            collectTotalTarget = if (rangeConfig.mode == WdeCollectRangeMode.ALL && resumeChainUrl == null) 0 else plannedTotal,
                            scanTargetCount = if (rangeConfig.mode == WdeCollectRangeMode.ALL && resumeChainUrl == null) 0 else plannedTotal,
                            statusMessage = "Đang quét chương hiện tại & bám chuỗi Chương sau siêu tốc…"
                        )
                    }

                    var nextUrlToFetch = resumeChainUrl.orEmpty()
                    if (nextUrlToFetch.isBlank()) {
                        val domRaw = evaluateJsSuspend(wv, WdeDomExtractorJs.ANALYZE_AND_EXTRACT_JS)
                        val domObj = parseJsonObject(domRaw)
                        if (domObj != null && domObj.optBoolean("ok", false)) {
                            val fallbackArr = domObj.optJSONArray("fallbackParagraphs")
                            val fallbackList = buildList {
                                if (fallbackArr != null) {
                                    for (i in 0 until fallbackArr.length()) {
                                        val s = fallbackArr.optString(i).trim()
                                        if (s.isNotEmpty()) add(s)
                                    }
                                }
                            }
                            val headingArr = domObj.optJSONArray("detectedHeadings")
                            val headingList = buildList {
                                if (headingArr != null) {
                                    for (i in 0 until headingArr.length()) {
                                        val s = headingArr.optString(i).trim()
                                        if (s.isNotEmpty()) add(s)
                                    }
                                }
                            }
                            val firstChap = withContext(Dispatchers.Default) {
                                WdeContentCleaner.cleanExtractedChapter(
                                    rawChapterTitle = domObj.optString("chapterTitle"),
                                    rawContentHtml = domObj.optString("contentHtml"),
                                    rawFallbackParagraphs = fallbackList,
                                    chapterIndex = collectedChapters.size + 1,
                                    rawDetectedHeadings = headingList
                                )
                            }
                            if (firstChap.paragraphs.isNotEmpty()) {
                                appendCollectedChapter(
                                    ctx = ctx,
                                    sourceUrl = curUrl,
                                    title = firstChap.title,
                                    paragraphs = firstChap.paragraphs,
                                    detectedHeadings = firstChap.detectedHeadings,
                                    totalTarget = if (rangeConfig.mode == WdeCollectRangeMode.ALL) 0 else plannedTotal
                                )
                            }
                            nextUrlToFetch = domObj.optString("nextHref").trim()
                                .ifBlank { effectiveStory?.nextChapterUrl.orEmpty() }
                        } else {
                            nextUrlToFetch = curUrl
                        }
                    }

                    var refererUrl = curUrl
                    var guardSteps = 0
                    while (collectedChapters.size < plannedTotal && nextUrlToFetch.startsWith("http") && guardSteps < MAX_CHAPTERS_SAFETY) {
                        guardSteps++
                        activeSourceNextChainUrl = nextUrlToFetch
                        val normNext = normalizeUrlKey(nextUrlToFetch)
                        if (normNext in visitedUrls) break
                        val res = WdeFastChapterFetcher.fetchRawChapterFast(
                            url = nextUrlToFetch,
                            fallbackTitle = "Chương ${collectedChapters.size + 1}",
                            chapterIndex = collectedChapters.size + 1,
                            userAgent = ua,
                            referer = refererUrl
                        )
                        val extracted = res.getOrNull()
                        if (extracted != null && extracted.paragraphs.isNotEmpty()) {
                            appendCollectedChapter(
                                ctx = ctx,
                                sourceUrl = nextUrlToFetch,
                                title = extracted.title,
                                paragraphs = extracted.paragraphs,
                                detectedHeadings = extracted.detectedHeadings,
                                totalTarget = if (rangeConfig.mode == WdeCollectRangeMode.ALL) 0 else plannedTotal
                            )
                            refererUrl = nextUrlToFetch
                            nextUrlToFetch = extracted.nextChapterUrl
                            activeSourceNextChainUrl = nextUrlToFetch
                        } else {
                            if (collectedChapters.size < plannedTotal && collectedChapters.size <= 1) {
                                activeScanConfig = config.copy(
                                    engineMode = WdeScanEngineMode.WEBVIEW_DIRECT_TURN,
                                    targetCount = plannedTotal
                                )
                                setWebViewTurboMode(wv, config.turboModeEnabled)
                                wv.loadUrl(nextUrlToFetch)
                                launchScrapeLoop(
                                    ctx = ctx,
                                    maxChapterLimit = plannedTotal,
                                    openSaveDialogWhenDone = (appendTarget == null)
                                )
                                return@launch
                            }
                            break
                        }
                        delay(90L)
                    }
                    activeSourceNextChainUrl = ""
                }

                // Hoàn tất: dùng chung luồng Gộp nối tiếp (Quét tiếp) hoặc mở hộp thoại Đặt tên/Bìa Lưu vào Thư viện (Quét mới)
                if (collectedChapters.isEmpty()) {
                    WebScanForegroundService.stop(ctx)
                    _state.update {
                        it.copy(
                            phase = WdeScrapePhase.ERROR,
                            isRunningInBackground = false,
                            remainingBackgroundSeconds = -1L,
                            errorMessage = "Không quét được nội dung chương nào từ trang nguồn này. Bạn có thể chuyển sang Chế độ 2 (Lật trang trực tiếp)."
                        )
                    }
                } else if (appendTarget != null) {
                    finalizeAppendToExistingBook(
                        ctx = ctx,
                        target = appendTarget,
                        stoppedEarly = false
                    )
                } else {
                    WebScanForegroundService.stop(ctx)
                    saveCheckpointAsync(ctx, stopReason = "Đã quét xong — chờ lưu")
                    _state.update {
                        it.copy(
                            phase = WdeScrapePhase.READY_TO_SAVE,
                            isRunningInBackground = false,
                            remainingBackgroundSeconds = -1L,
                            statusMessage = "Đã quét xong ${collectedChapters.size} chương gốc — sẵn sàng đặt tên, chọn bìa & lưu vào Thư viện."
                        )
                    }
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                Log.e(TAG, "Source TOC fast scan failed", t)
                WebScanForegroundService.stop(ctx)
                if (collectedChapters.isNotEmpty()) {
                    saveCheckpointAsync(ctx, stopReason = "Dừng quét trang nguồn do lỗi mạng")
                    if (appendTarget != null) {
                        finalizeAppendToExistingBook(ctx = ctx, target = appendTarget, stoppedEarly = true)
                    } else {
                        _state.update {
                            it.copy(
                                phase = WdeScrapePhase.READY_TO_SAVE,
                                isRunningInBackground = false,
                                remainingBackgroundSeconds = -1L,
                                statusMessage = "Đã thu được ${collectedChapters.size} chương — sẵn sàng lưu vào Thư viện."
                            )
                        }
                    }
                } else {
                    _state.update {
                        it.copy(
                            phase = WdeScrapePhase.ERROR,
                            isRunningInBackground = false,
                            remainingBackgroundSeconds = -1L,
                            errorMessage = "Lỗi quét trang nguồn: ${t.localizedMessage ?: "Không xác định"}"
                        )
                    }
                }
            }
        }
    }

    private fun appendCollectedChapter(
        ctx: Context,
        sourceUrl: String,
        title: String,
        paragraphs: List<String>,
        detectedHeadings: List<String> = emptyList(),
        totalTarget: Int
    ) {
        val fp = buildContentFingerprint(paragraphs)
        if (fp != 0 && fp in seenContentFingerprints) return
        if (fp != 0) seenContentFingerprints.add(fp)
        val norm = normalizeUrlKey(sourceUrl)
        if (norm.isNotEmpty()) visitedUrls.add(norm)

        val num = collectedChapters.size + 1
        val cleanTitle = title.ifBlank { "Chương $num" }
        collectedChapters.add(
            WdeScrapedChapter(
                index = num - 1,
                sourceUrl = sourceUrl,
                title = cleanTitle,
                paragraphs = paragraphs,
                detectedHeadings = detectedHeadings
            )
        )
        val count = collectedChapters.size
        val progressLabel = if (totalTarget > 0) "Đã gom $count/$totalTarget chương • $cleanTitle" else "Đã gom $count chương • $cleanTitle"
        val tocSnapshot = buildAutoTocPreview(_state.value.bookTitle)
        _state.update {
            it.copy(
                scrapedChapterCount = count,
                scrapedChaptersPreview = buildChapterSummaries(),
                autoTocPreview = tocSnapshot,
                lastChapterTitle = cleanTitle,
                statusMessage = progressLabel
            )
        }
        if (count % CHECKPOINT_EVERY_N_CHAPTERS == 0) {
            saveCheckpointAsync(ctx, stopReason = "Tự động lưu điểm dừng ($count chương)")
        }
        WebScanForegroundService.startOrUpdate(
            context = ctx,
            bookTitle = _state.value.bookTitle,
            detail = progressLabel,
            chapterCount = count,
            targetCount = totalTarget,
            unitLabel = "chương"
        )
    }

    /**
     * Dừng quá trình gom/quét hiện tại:
     * - Nếu đang ở phiên "Quét tiếp" nối vào sách cũ -> tự động giải nén, nối chương và lưu luôn vào sách đích.
     * - Nếu là sách mới -> mở bảng đặt Tên sách, Tác giả, Thể loại & Chọn bìa (PHẦN 1 + PHẦN 4).
     */
    fun openSaveDialogForCollectedChapters(context: Context) {
        ensureInitialized(context)
        val ctx = context.applicationContext
        scrapeJob?.cancel()
        scrapeJob = null
        setWebViewTurboMode(webView, false)

        if (collectedChapters.isEmpty()) {
            WebScanForegroundService.stop(ctx)
            _state.update {
                it.copy(
                    phase = WdeScrapePhase.IDLE,
                    isRunningInBackground = false,
                    remainingBackgroundSeconds = -1L,
                    statusMessage = "Chưa có chương nào để lưu.",
                    obstacleReason = null,
                    errorMessage = null
                )
            }
            return
        }

        saveCheckpointAsync(ctx, stopReason = "Tạm dừng để lưu sách")

        val appendTarget = activeScanConfig.appendTarget
        if (appendTarget != null) {
            engineScope.launch {
                finalizeAppendToExistingBook(ctx = ctx, target = appendTarget, stoppedEarly = true)
            }
            return
        }

        WebScanForegroundService.stop(ctx)
        _state.update {
            it.copy(
                phase = WdeScrapePhase.READY_TO_SAVE,
                isRunningInBackground = false,
                remainingBackgroundSeconds = -1L,
                obstacleReason = null,
                errorMessage = null,
                statusMessage = "Đã gom ${collectedChapters.size} ${it.scanUnit.label} — đặt tên, chọn bìa và lưu vào Thư viện."
            )
        }
    }

    /**
     * Đóng bảng Lưu (giữ nguyên các chương đã gom & lưu điểm dừng để người dùng mở lại có thể Quét tiếp hoặc Lưu luôn).
     */
    fun dismissReadyToSaveDialog() {
        appContext?.let { ctx ->
            if (collectedChapters.isNotEmpty()) {
                saveCheckpointAsync(ctx, stopReason = "Chưa lưu — đã giữ điểm dừng")
            }
        }
        _state.update { st ->
            if (st.phase == WdeScrapePhase.READY_TO_SAVE) {
                st.copy(phase = WdeScrapePhase.IDLE)
            } else {
                st
            }
        }
    }

    /**
     * Đóng gói tệp EPUB chuẩn (PHẦN 4) kèm Tên sách, Tác giả, Thể loại & Ảnh bìa (từ Web / 5 mẫu PHẦN 1 / Thư viện ảnh)
     * và lưu thẳng vào Thư viện sách (PHẦN 1) — tuyệt đối KHÔNG chạy CleanBook (PHẦN 3).
     */
    fun saveCollectedBookToLibrary(
        context: Context,
        title: String,
        author: String,
        genre: String,
        coverChoice: WdeCoverChoice,
        webCoverBytes: ByteArray? = null,
        customCoverUri: Uri? = null
    ) {
        ensureInitialized(context)
        val ctx = context.applicationContext
        scrapeJob?.cancel()
        scrapeJob = null

        engineScope.launch {
            val cleanTitle = title.trim().ifBlank { _state.value.bookTitle.ifBlank { "Truyện Web EPUB" } }
            val cleanAuthor = author.trim().ifBlank { _state.value.bookAuthor.ifBlank { "Sưu tầm Web" } }
            val cleanGenre = genre.trim()

            _state.update {
                it.copy(
                    bookTitle = cleanTitle,
                    bookAuthor = cleanAuthor,
                    bookGenre = cleanGenre
                )
            }

            finalizeAndPackageEpub(
                ctx = ctx,
                stoppedEarly = false,
                overrideTitle = cleanTitle,
                overrideAuthor = cleanAuthor,
                overrideGenre = cleanGenre,
                coverChoice = coverChoice,
                webCoverBytes = webCoverBytes,
                customCoverUri = customCoverUri
            )
        }
    }

    /**
     * Dừng quét ngay lập tức:
     * - Nếu đang ở chế độ "Quét tiếp" -> tự động gộp nối chương mới vào tệp EPUB sách cũ.
     * - Nếu là sách mới -> đóng gói tệp EPUB lưu vào Thư viện hoặc mở hộp thoại lưu.
     */
    fun stopAndBuildEpub(context: Context) {
        ensureInitialized(context)
        val ctx = context.applicationContext
        scrapeJob?.cancel()
        scrapeJob = null
        setWebViewTurboMode(webView, false)

        if (collectedChapters.isEmpty()) {
            WebScanForegroundService.stop(ctx)
            activeScanConfig = WdeScanConfig()
            _state.update {
                it.copy(
                    phase = WdeScrapePhase.IDLE,
                    isRunningInBackground = false,
                    remainingBackgroundSeconds = -1L,
                    statusMessage = "Đã thoát chế độ quét (chưa có chương nào được lưu).",
                    obstacleReason = null,
                    errorMessage = null,
                    appendTargetBookId = null,
                    appendTargetBookTitle = null,
                    appendExistingChapterCount = 0
                )
            }
            return
        }

        val appendTarget = activeScanConfig.appendTarget
        engineScope.launch {
            if (appendTarget != null) {
                finalizeAppendToExistingBook(ctx = ctx, target = appendTarget, stoppedEarly = true)
            } else {
                finalizeAndPackageEpub(ctx, stoppedEarly = true)
            }
        }
    }

    /**
     * Hủy bỏ phiên quét và thoát hoàn toàn khỏi chế độ quét (không đóng gói EPUB).
     */
    fun cancelAndExitScraping(context: Context) {
        ensureInitialized(context)
        val ctx = context.applicationContext
        scrapeJob?.cancel()
        scrapeJob = null
        setWebViewTurboMode(webView, false)
        collectedChapters.clear()
        visitedUrls.clear()
        seenContentFingerprints.clear()
        activeRemainingSourceLinks.clear()
        activeSourceNextChainUrl = ""
        lastAnalyzedUrlScraped = null
        lastMainFrameError = null
        activeScanConfig = WdeScanConfig()
        WdeCheckpointManager.clearCheckpoint(ctx)
        WebScanForegroundService.stop(ctx)
        _state.update {
            it.copy(
                phase = WdeScrapePhase.IDLE,
                isRunningInBackground = false,
                remainingBackgroundSeconds = -1L,
                scrapedChapterCount = 0,
                collectTotalTarget = 0,
                scrapedChaptersPreview = emptyList(),
                autoTocPreview = emptyList(),
                lastChapterTitle = "",
                statusMessage = "",
                obstacleReason = null,
                errorMessage = null,
                appendTargetBookId = null,
                appendTargetBookTitle = null,
                appendExistingChapterCount = 0,
                completedAddedChapterCount = 0,
                isAppendCompleted = false,
                pendingCheckpoint = null
            )
        }
    }

    fun dismissBannerOrCompleted() {
        _state.update { st ->
            if (st.phase == WdeScrapePhase.COMPLETED || st.phase == WdeScrapePhase.ERROR) {
                st.copy(
                    phase = WdeScrapePhase.IDLE,
                    isRunningInBackground = false,
                    statusMessage = "",
                    obstacleReason = null,
                    errorMessage = null
                )
            } else {
                st
            }
        }
    }

    private fun launchScrapeLoop(
        ctx: Context,
        maxChapterLimit: Int = MAX_CHAPTERS_SAFETY,
        openSaveDialogWhenDone: Boolean = true
    ) {
        scrapeJob?.cancel()
        scrapeJob = engineScope.launch {
            val wv = obtainWebView(ctx)
            val cfg = activeScanConfig
            val effectiveLimit = maxChapterLimit.coerceIn(1, MAX_CHAPTERS_SAFETY)
            val turnMode = cfg.turnMode
            val unitLabel = cfg.unit.label
            val appendTarget = cfg.appendTarget
            val turboEnabled = cfg.turboModeEnabled
            val minPageDelayMs = cfg.minPageDelayMs.coerceIn(200L, 3000L)

            // Đảm bảo Quét siêu tốc đang được bật đúng cấu hình ngay từ vòng đầu
            // Riêng chế độ chạm cạnh phải (TAP_RIGHT_EDGE): không ép triệt tiêu CSS transition để tránh kẹt khóa lật trang của trình đọc web!
            setWebViewTurboMode(wv, turboEnabled && turnMode != WdePageTurnMode.TAP_RIGHT_EDGE)

            try {
                var consecutiveSameContentWithAdvanceCount = 0
                var consecutiveSameContentStuckCount = 0
                var consecutiveNoAdvanceCount = 0
                var lastTurnAdvanced = true

                while (collectedChapters.size < effectiveLimit) {
                    val pageCycleStartMs = SystemClock.elapsedRealtime()

                    // 1. Bắt chữ tức thì ngay khi DOM có đủ chữ (Smart DOM Polling 150ms thay vì ngủ cứng)
                    if (turboEnabled) {
                        waitForTurboDomReady(wv, maxWaitMs = 8_000L)
                        if (turnMode != WdePageTurnMode.TAP_RIGHT_EDGE) {
                            evaluateJsSuspend(wv, WdeDomExtractorJs.INJECT_TURBO_NO_ANIM_CSS_JS)
                        }
                    } else {
                        waitForPageSettled(maxWaitMs = 12_000L)
                    }

                    val mainErr = lastMainFrameError
                    if (!mainErr.isNullOrBlank()) {
                        // Kiểm tra lại DOM: nếu trang truyện vẫn còn nội dung đọc được (ví dụ chỉ bị hủy chuyển hướng quảng cáo ngầm)
                        // thì xóa cờ lỗi giả và tiếp tục quét thay vì dừng oan!
                        val recoveryProbe = probeSmartDomText(wv)
                        if (recoveryProbe.textLen >= 160) {
                            lastMainFrameError = null
                        } else {
                            pauseForObstacle(ctx, "$mainErr Vui lòng tải lại hoặc kiểm tra trang web rồi tiếp tục.")
                            return@launch
                        }
                    }

                    // 1b. Cuộn xuống cuối trang để lộ nút chuyển chương / Next / Trang cuối trang
                    if (turnMode != WdePageTurnMode.TAP_RIGHT_EDGE) {
                        _state.update {
                            it.copy(statusMessage = "Đang trích xuất $unitLabel ${collectedChapters.size + 1}/$effectiveLimit…")
                        }
                        if (turboEnabled) {
                            evaluateJsSuspend(wv, WdeDomExtractorJs.INSTANT_SCROLL_BOTTOM_JS)
                            // Chờ nhẹ để thanh điều hướng / nút chuyển trang cuối trang render xong
                            delay(240L)
                        } else {
                            scrollPageToBottomSmoothly(wv)
                        }
                    } else {
                        _state.update {
                            it.copy(statusMessage = "Đang đọc nội dung $unitLabel ${collectedChapters.size + 1}/$effectiveLimit…")
                        }
                        // Nghỉ ngắn để trình đọc web (SPA/JS) ổn định khung nhìn trước khi quét & chạm cạnh phải
                        delay(if (turboEnabled) 220L else 320L)
                    }

                    // 2. Chạy bộ phân tích toàn bộ trang kèm tự động đóng quảng cáo mềm & thử lại tối đa 3 lần
                    var parsed: JSONObject? = null
                    var cleaned: CleanedWebChapter? = null
                    var lastObstacleReason = ""
                    var isHardCaptchaObstacle = false

                    for (extractAttempt in 0..2) {
                        val rawJson = evaluateJsSuspend(wv, WdeDomExtractorJs.ANALYZE_AND_EXTRACT_JS)
                        val candidateObj = parseJsonObject(rawJson)
                        if (candidateObj == null) {
                            if (extractAttempt < 2) {
                                delay(450L)
                                continue
                            }
                            lastObstacleReason = "Không đọc được cấu trúc trang web hiện tại."
                            break
                        }

                        val ok = candidateObj.optBoolean("ok", false)
                        val obstacle = candidateObj.optString("obstacle").trim()
                        val isSoftAd = candidateObj.optBoolean("isSoftAd", false)

                        if (!ok || obstacle.isNotEmpty()) {
                            lastObstacleReason = obstacle.ifBlank { "Trang web gặp sự cố cản trở quá trình quét." }
                            if (!isSoftAd) {
                                // Captcha / Cloudflare thật -> dừng để người dùng xác minh
                                isHardCaptchaObstacle = true
                                break
                            }
                            // Quảng cáo mềm / lớp phủ tạm -> tự đóng hoặc ẩn rồi thử trích xuất lại (không chạm lung tung)
                            evaluateJsSuspend(wv, WdeDomExtractorJs.DISMISS_SOFT_ADS_JS)
                            delay(if (extractAttempt == 0) 450L else 700L)
                            continue
                        }

                        val rawChapTitle = candidateObj.optString("chapterTitle")
                        val rawHtml = candidateObj.optString("contentHtml")
                        val fbArr = candidateObj.optJSONArray("fallbackParagraphs")
                        val fbList = buildList {
                            if (fbArr != null) {
                                for (i in 0 until fbArr.length()) {
                                    val s = fbArr.optString(i).trim()
                                    if (s.isNotEmpty()) add(s)
                                }
                            }
                        }
                        val headingArr = candidateObj.optJSONArray("detectedHeadings")
                        val headingList = buildList {
                            if (headingArr != null) {
                                for (i in 0 until headingArr.length()) {
                                    val s = headingArr.optString(i).trim()
                                    if (s.isNotEmpty()) add(s)
                                }
                            }
                        }
                        val nextSeqNumProbe = (appendTarget?.existingChapterCount ?: 0) + collectedChapters.size + 1
                        val cleanedCandidate = withContext(Dispatchers.Default) {
                            WdeContentCleaner.cleanExtractedChapter(
                                rawChapterTitle = rawChapTitle,
                                rawContentHtml = rawHtml,
                                rawFallbackParagraphs = fbList,
                                chapterIndex = nextSeqNumProbe,
                                rawDetectedHeadings = headingList
                            )
                        }
                        val charsCount = cleanedCandidate.paragraphs.sumOf { it.length }

                        parsed = candidateObj
                        cleaned = cleanedCandidate

                        if (cleanedCandidate.paragraphs.isNotEmpty() && charsCount >= 60) {
                            // Nếu có lớp phủ quảng cáo mềm đang nổi bên trên (chỉ dọn khi không ở chế độ chạm cạnh phải để tránh click nhầm nút đóng/UI)
                            if (turnMode != WdePageTurnMode.TAP_RIGHT_EDGE && candidateObj.optBoolean("hasSoftOverlay", false)) {
                                evaluateJsSuspend(wv, WdeDomExtractorJs.DISMISS_SOFT_ADS_JS)
                            }
                            break
                        }

                        // Chữ chưa kịp hiển thị (SPA đang chuyển trang hoặc bị lớp phủ che tạm) -> dọn quảng cáo & đợi thêm
                        if (extractAttempt < 2) {
                            evaluateJsSuspend(wv, WdeDomExtractorJs.DISMISS_SOFT_ADS_JS)
                            delay(if (extractAttempt == 0) 500L else 800L)
                        }
                    }

                    if (isHardCaptchaObstacle || parsed == null) {
                        pauseForObstacle(
                            ctx,
                            lastObstacleReason.ifBlank { "Trang web gặp sự cố cản trở quá trình quét." }
                        )
                        return@launch
                    }

                    val parsedObj = parsed!!
                    val cleanedChap = cleaned!!
                    val pageUrl = parsedObj.optString("url").trim().ifBlank { wv.url.orEmpty() }
                    val normalizedUrlKey = normalizeUrlKey(pageUrl)
                    val rawChapterTitle = parsedObj.optString("chapterTitle")

                    val hasNextElement = parsedObj.optBoolean("hasNextElement", false)
                    val hasNextSelect = parsedObj.optBoolean("hasNextSelect", false)
                    val nextHref = parsedObj.optString("nextHref").trim()
                    val nextStrategy = parsedObj.optString("nextStrategy", "none")
                    val nextDisabled = parsedObj.optBoolean("nextDisabled", false)
                    val rightEdgeSafe = parsedObj.optBoolean("rightEdgeSafe", true)

                    val nextSeqNum = (appendTarget?.existingChapterCount ?: 0) + collectedChapters.size + 1
                    val totalChars = cleanedChap.paragraphs.sumOf { it.length }
                    val fingerprint = if (cleanedChap.paragraphs.isNotEmpty()) {
                        buildContentFingerprint(cleanedChap.paragraphs)
                    } else {
                        0
                    }
                    val alreadyScrapedSameContent = fingerprint != 0 && fingerprint in seenContentFingerprints

                    if (!alreadyScrapedSameContent) {
                        if (cleanedChap.paragraphs.isEmpty() || totalChars < 60) {
                            pauseForObstacle(
                                ctx,
                                lastObstacleReason.ifBlank {
                                    "Không trích xuất được nội dung truyện sạch trên trang này (có thể đang bị che quảng cáo, yêu cầu đăng nhập hoặc tải lỗi)."
                                }
                            )
                            return@launch
                        }

                        consecutiveSameContentWithAdvanceCount = 0
                        consecutiveSameContentStuckCount = 0
                        consecutiveNoAdvanceCount = 0

                        seenContentFingerprints.add(fingerprint)
                        if (normalizedUrlKey.isNotEmpty()) {
                            visitedUrls.add(normalizedUrlKey)
                        }
                        lastAnalyzedUrlScraped = normalizedUrlKey

                        val currentBookTitle = _state.value.bookTitle
                        val detectedBookTitle = parsedObj.optString("bookTitle").trim()
                        val host = runCatching { Uri.parse(pageUrl).host.orEmpty() }.getOrDefault("")
                        val updatedBookTitle = if (appendTarget == null && collectedChapters.isEmpty() && currentBookTitle.startsWith("Truyện từ") && detectedBookTitle.isNotBlank()) {
                            WdeContentCleaner.cleanBookTitle(detectedBookTitle, host)
                        } else {
                            currentBookTitle
                        }

                        val resolvedChapterTitle = when {
                            collectedChapters.isNotEmpty() &&
                                collectedChapters.last().title.equals(cleanedChap.title, ignoreCase = true) ->
                                "${cleanedChap.title} (Trang ${collectedChapters.size + 1})"
                            cfg.unit == WdeScanUnit.PAGES && cleanedChap.title.startsWith("Chương ") && rawChapterTitle.isBlank() ->
                                "Trang $nextSeqNum"
                            else -> cleanedChap.title
                        }

                        collectedChapters.add(
                            WdeScrapedChapter(
                                index = collectedChapters.size,
                                sourceUrl = pageUrl,
                                title = resolvedChapterTitle,
                                paragraphs = cleanedChap.paragraphs,
                                detectedHeadings = cleanedChap.detectedHeadings
                            )
                        )

                        val count = collectedChapters.size
                        val statusMsg = "Đã quét $count/$effectiveLimit $unitLabel • $resolvedChapterTitle"
                        val summariesSnapshot = buildChapterSummaries()
                        val tocSnapshot = buildAutoTocPreview(updatedBookTitle)
                        _state.update {
                            it.copy(
                                bookTitle = updatedBookTitle,
                                scrapedChapterCount = count,
                                scrapedChaptersPreview = summariesSnapshot,
                                autoTocPreview = tocSnapshot,
                                lastChapterTitle = resolvedChapterTitle,
                                statusMessage = statusMsg
                            )
                        }
                        WebScanForegroundService.startOrUpdate(
                            context = ctx,
                            bookTitle = updatedBookTitle,
                            detail = resolvedChapterTitle,
                            chapterCount = count,
                            targetCount = effectiveLimit,
                            unitLabel = unitLabel
                        )

                        // Tự động lưu điểm dừng sau mỗi 3 trang/chương quét được vào wde_scan_checkpoint.json
                        if (count % CHECKPOINT_EVERY_N_CHAPTERS == 0) {
                            saveCheckpointAsync(
                                ctx,
                                stopReason = "Tự động lưu điểm dừng ($count/$effectiveLimit $unitLabel)"
                            )
                        }
                    } else {
                        if (lastTurnAdvanced) {
                            // Màn hình/khung nhìn VẪN đang lật tiếp (ví dụ trình đọc ngang chia 1 chương dài thành nhiều trang trong cùng 1 DOM)
                            // -> không dừng sớm ở 5 trang và không chạy DISMISS_SOFT_ADS_JS phá trình đọc!
                            consecutiveSameContentWithAdvanceCount++
                            if (consecutiveSameContentWithAdvanceCount >= 45) {
                                pauseForObstacle(
                                    ctx,
                                    "Đã lật 45 trang liên tiếp trong cùng nội dung mà chưa thấy chương mới. Bạn kiểm tra màn hình web rồi bấm Tiếp tục hoặc Dừng & Lưu."
                                )
                                return@launch
                            }
                        } else {
                            consecutiveSameContentStuckCount++
                            // Cơ chế chờ thông minh (Smart Retry) khi tải chương mới chậm:
                            // Lần 1: đợi thêm 1.5s rồi quét lại; Lần 2: vuốt/lật lại & đợi 3s;
                            // Lần 3: vuốt/lật lại + ArrowRight & đợi 4.5s; Lần 4: vuốt/lật lại & đợi 2s (tổng > 10s).
                            // Chỉ kết luận "Đã đến cuối sách" và dừng sau 4 lần thử liên tiếp (>10s) mà nội dung không đổi!
                            if (turnMode != WdePageTurnMode.TAP_RIGHT_EDGE && consecutiveSameContentStuckCount == 2) {
                                evaluateJsSuspend(wv, WdeDomExtractorJs.DISMISS_SOFT_ADS_JS)
                            }
                            when (consecutiveSameContentStuckCount) {
                                1 -> {
                                    _state.update {
                                        it.copy(statusMessage = "Nội dung trùng — chờ tải chương mới (thử lại 1/4 • 1.5s)…")
                                    }
                                    delay(1_500L)
                                    WdePageTurnController.rebindActiveIframe(wv)
                                    continue
                                }
                                2 -> {
                                    _state.update {
                                        it.copy(statusMessage = "Thử lật lại & chờ tải chương mới (thử lại 2/4 • 3s)…")
                                    }
                                    if (turnMode == WdePageTurnMode.TAP_RIGHT_EDGE) {
                                        WdePageTurnController.performHorizontalSwipePageTurn(wv)
                                    } else {
                                        WdePageTurnController.performVerticalScrollNextChapter(
                                            wv,
                                            customNextTargetsByHost[normalizeHost(pageUrl)]
                                        )
                                    }
                                    delay(3_000L)
                                    WdePageTurnController.rebindActiveIframe(wv)
                                    continue
                                }
                                3 -> {
                                    _state.update {
                                        it.copy(statusMessage = "Thử lật lại & chờ tải chương mới (thử lại 3/4 • 4.5s)…")
                                    }
                                    if (turnMode == WdePageTurnMode.TAP_RIGHT_EDGE) {
                                        WdePageTurnController.performHorizontalSwipePageTurn(wv)
                                    } else {
                                        WdePageTurnController.performVerticalScrollNextChapter(
                                            wv,
                                            customNextTargetsByHost[normalizeHost(pageUrl)]
                                        )
                                    }
                                    delay(4_500L)
                                    WdePageTurnController.rebindActiveIframe(wv)
                                    continue
                                }
                                4 -> {
                                    _state.update {
                                        it.copy(statusMessage = "Kiểm tra lần cuối trước khi kết thúc (thử lại 4/4 • 2s)…")
                                    }
                                    if (turnMode == WdePageTurnMode.TAP_RIGHT_EDGE) {
                                        WdePageTurnController.performHorizontalSwipePageTurn(wv)
                                    } else {
                                        WdePageTurnController.performVerticalScrollNextChapter(
                                            wv,
                                            customNextTargetsByHost[normalizeHost(pageUrl)]
                                        )
                                    }
                                    delay(2_000L)
                                    WdePageTurnController.rebindActiveIframe(wv)
                                    continue
                                }
                                else -> {
                                    _state.update {
                                        it.copy(statusMessage = "Đã đến cuối sách (đã gom ${collectedChapters.size} $unitLabel).")
                                    }
                                    break
                                }
                            }
                        }
                    }

                    // Đạt đúng giới hạn số Chương / số Trang người dùng nhập -> dừng ngay lập tức không lật dư!
                    if (collectedChapters.size >= effectiveLimit) {
                        break
                    }

                    // 3. Chuyển sang chương/trang tiếp theo đúng theo Kiểu lật trang đã chọn
                    val prevSeq = pageLoadSequence
                    val prevUrl = pageUrl
                    val prevDomProbe = probeSmartDomText(wv)
                    val prevProbeHash = prevDomProbe.textHash.toInt()

                    val hasValidNextHref = nextHref.isNotBlank() &&
                        normalizeUrlKey(nextHref) != normalizedUrlKey &&
                        normalizeUrlKey(nextHref) !in visitedUrls

                    var advanced = false
                    var customTargetDisabled = false
                    lastMainFrameError = null

                    when (turnMode) {
                        WdePageTurnMode.TAP_RIGHT_EDGE -> {
                            _state.update {
                                it.copy(statusMessage = "Chuyển sang $unitLabel ${collectedChapters.size + 1}/$effectiveLimit (ưu tiên phím mũi tên phải → vuốt an toàn)…")
                            }
                            // Chế độ 1: Luôn ưu tiên phím ArrowRight (Zero-Touch) trước -> chờ 600ms -> chưa đổi mới vuốt an toàn 72% -> 28% (tuyệt đối không chạm mép phải dễ trúng icon!)
                            advanced = performRightToLeftSwipeAndWait(
                                wv = wv,
                                prevSeq = prevSeq,
                                prevUrl = prevUrl,
                                prevProbeHash = prevProbeHash
                            )
                            if (advanced) {
                                // Gắn lại tham chiếu <iframe> hiển thị mới nhất sau mỗi lần chuyển chương/DOM thay đổi lớn
                                WdePageTurnController.rebindActiveIframe(wv)
                                delay(240L)
                            }
                        }

                        WdePageTurnMode.CLICK_NEXT_CHAPTER,
                        WdePageTurnMode.AUTO -> {
                            // 3.0. Ưu tiên điểm sang trang đã lưu của người dùng cho tên miền này (nếu có)
                            val savedCustomTarget = customNextTargetsByHost[normalizeHost(pageUrl)]
                            if (savedCustomTarget != null) {
                                _state.update {
                                    it.copy(
                                        statusMessage = "Đang tự ấn điểm sang trang đã chọn (${savedCustomTarget.displayLabel})…"
                                    )
                                }
                                val customRaw = evaluateJsSuspend(
                                    wv,
                                    WdeDomExtractorJs.buildClickCustomNextTargetJs(savedCustomTarget)
                                )
                                val customObj = parseJsonObject(customRaw)
                                val customStatus = customObj?.optString("status").orEmpty()
                                when (customStatus) {
                                    "DISABLED" -> {
                                        customTargetDisabled = true
                                    }
                                    "CLICKED" -> {
                                        val customHref = customObj?.optString("href").orEmpty().trim()
                                        val hasValidCustomHref = customHref.isNotBlank() &&
                                            normalizeUrlKey(customHref) != normalizedUrlKey &&
                                            normalizeUrlKey(customHref) !in visitedUrls
                                        val rectRelX = customObj?.optDouble("rectRelX", savedCustomTarget.relX.toDouble())
                                            ?.toFloat() ?: savedCustomTarget.relX
                                        val rectRelY = customObj?.optDouble("rectRelY", savedCustomTarget.relY.toDouble())
                                            ?.toFloat() ?: savedCustomTarget.relY

                                        advanced = waitForNavigationOrDomChange(
                                            wv = wv,
                                            prevSeq = prevSeq,
                                            prevUrl = prevUrl,
                                            prevProbeHash = prevProbeHash,
                                            timeoutMs = if (hasValidCustomHref) 4_800L else 7_000L
                                        )

                                        if (!advanced) {
                                            lastMainFrameError = null
                                            evaluateJsSuspend(wv, WdeDomExtractorJs.DISMISS_SOFT_ADS_JS)
                                            delay(150L)
                                            performPointTap(wv, rectRelX, rectRelY)
                                            advanced = waitForNavigationOrDomChange(
                                                wv = wv,
                                                prevSeq = prevSeq,
                                                prevUrl = prevUrl,
                                                prevProbeHash = prevProbeHash,
                                                timeoutMs = 3_800L
                                            )
                                        }

                                        if (!advanced && hasValidCustomHref && lastMainFrameError.isNullOrBlank()) {
                                            val refererHeaders = if (prevUrl.startsWith("http")) {
                                                mapOf("Referer" to prevUrl)
                                            } else {
                                                emptyMap()
                                            }
                                            if (refererHeaders.isNotEmpty()) {
                                                wv.loadUrl(customHref, refererHeaders)
                                            } else {
                                                wv.loadUrl(customHref)
                                            }
                                            advanced = waitForNavigationOrDomChange(
                                                wv = wv,
                                                prevSeq = prevSeq,
                                                prevUrl = prevUrl,
                                                prevProbeHash = prevProbeHash,
                                                timeoutMs = 14_000L
                                            )
                                        }
                                    }
                                    else -> {
                                        performPointTap(wv, savedCustomTarget.relX, savedCustomTarget.relY)
                                        advanced = waitForNavigationOrDomChange(
                                            wv = wv,
                                            prevSeq = prevSeq,
                                            prevUrl = prevUrl,
                                            prevProbeHash = prevProbeHash,
                                            timeoutMs = 3_500L
                                        )
                                        if (!advanced) {
                                            lastMainFrameError = null
                                            evaluateJsSuspend(wv, WdeDomExtractorJs.DISMISS_SOFT_ADS_JS)
                                            delay(160L)
                                            performPointTap(wv, savedCustomTarget.relX, savedCustomTarget.relY)
                                            advanced = waitForNavigationOrDomChange(
                                                wv = wv,
                                                prevSeq = prevSeq,
                                                prevUrl = prevUrl,
                                                prevProbeHash = prevProbeHash,
                                                timeoutMs = 3_500L
                                            )
                                        }
                                    }
                                }
                            }

                            // 3a. Bấm nút/liên kết Chương sau hoặc tải nextHref
                            if (!advanced && !customTargetDisabled && (hasValidNextHref || hasNextElement || hasNextSelect)) {
                                val methodLabel = when (nextStrategy) {
                                    "pagination" -> "chuyển trang kế tiếp"
                                    "select_dropdown" -> "chọn chương tiếp trong danh sách"
                                    "url_increment" -> "mở đường dẫn chương kế tiếp"
                                    "script_json" -> "tải chương tiếp theo"
                                    else -> "bấm nút chương sau"
                                }
                                _state.update {
                                    it.copy(statusMessage = "Đang $methodLabel (${collectedChapters.size + 1}/$effectiveLimit $unitLabel)…")
                                }

                                var effectiveNextHref = nextHref
                                if (hasNextElement || hasNextSelect) {
                                    val clickRaw = evaluateJsSuspend(wv, WdeDomExtractorJs.CLICK_NEXT_CHAPTER_JS)
                                    val clickObj = parseJsonObject(clickRaw)
                                    val clickStatus = clickObj?.optString("status").orEmpty()
                                    val clickedHref = clickObj?.optString("href").orEmpty().trim()
                                    if (effectiveNextHref.isBlank() && clickedHref.startsWith("http") && clickedHref != prevUrl) {
                                        effectiveNextHref = clickedHref
                                    }
                                    val rectRelX = clickObj?.optDouble("rectRelX", -1.0)?.toFloat() ?: -1f
                                    val rectRelY = clickObj?.optDouble("rectRelY", -1.0)?.toFloat() ?: -1f

                                    val clickSucceeded = clickStatus == "CLICKED_EL" ||
                                        clickStatus == "CHANGED_SELECT" ||
                                        (clickObj == null && !clickRaw.contains("NOT_FOUND") && !clickRaw.contains("ERROR"))
                                    if (clickSucceeded) {
                                        advanced = waitForNavigationOrDomChange(
                                            wv = wv,
                                            prevSeq = prevSeq,
                                            prevUrl = prevUrl,
                                            prevProbeHash = prevProbeHash,
                                            timeoutMs = 3_800L
                                        )
                                    }

                                    // Nếu click JS chưa kích hoạt được SPA/trình đọc di động -> chạm thật bằng MotionEvent đúng tâm nút đã cuộn vào màn hình
                                    if (!advanced && clickStatus == "CLICKED_EL" &&
                                        rectRelX in 0.02f..0.98f && rectRelY in 0.02f..0.98f
                                    ) {
                                        delay(160L)
                                        performPointTap(wv, rectRelX, rectRelY)
                                        advanced = waitForNavigationOrDomChange(
                                            wv = wv,
                                            prevSeq = prevSeq,
                                            prevUrl = prevUrl,
                                            prevProbeHash = prevProbeHash,
                                            timeoutMs = if (effectiveNextHref.isNotBlank()) 4_200L else 8_000L
                                        )
                                    }
                                }

                                val canLoadNextHref = effectiveNextHref.startsWith("http") && effectiveNextHref != prevUrl
                                if (!advanced && canLoadNextHref) {
                                    lastMainFrameError = null
                                    val refererHeaders = if (prevUrl.startsWith("http")) {
                                        mapOf("Referer" to prevUrl)
                                    } else {
                                        emptyMap()
                                    }
                                    if (refererHeaders.isNotEmpty()) {
                                        wv.loadUrl(effectiveNextHref, refererHeaders)
                                    } else {
                                        wv.loadUrl(effectiveNextHref)
                                    }
                                    advanced = waitForNavigationOrDomChange(
                                        wv = wv,
                                        prevSeq = prevSeq,
                                        prevUrl = prevUrl,
                                        prevProbeHash = prevProbeHash,
                                        timeoutMs = 15_000L
                                    )
                                }
                            }

                            // 3b. Ở chế độ AUTO: dự phòng lướt từ phải qua trái màn hình để hạn chế bấm nhầm liên kết/quảng cáo
                            if (turnMode == WdePageTurnMode.AUTO &&
                                !advanced && !nextDisabled && !customTargetDisabled && rightEdgeSafe && lastMainFrameError.isNullOrBlank()
                            ) {
                                _state.update {
                                    it.copy(statusMessage = "Đang lướt phải → trái để chuyển trang…")
                                }
                                advanced = performRightToLeftSwipeAndWait(
                                    wv = wv,
                                    prevSeq = prevSeq,
                                    prevUrl = prevUrl,
                                    prevProbeHash = prevProbeHash
                                )
                            }
                        }
                    }

                    lastTurnAdvanced = advanced
                    if (!advanced) {
                        if (!lastMainFrameError.isNullOrBlank()) {
                            pauseForObstacle(ctx, lastMainFrameError!!)
                            return@launch
                        }
                        consecutiveNoAdvanceCount++
                        val hadNoNextAtAll = !hasValidNextHref && !hasNextElement && !hasNextSelect
                        val hasCustomTarget = customNextTargetsByHost[normalizeHost(pageUrl)] != null
                        val isTapRightMode = turnMode == WdePageTurnMode.TAP_RIGHT_EDGE

                        if (isTapRightMode) {
                            // Ở chế độ chạm cạnh phải: KHÔNG dừng sớm vì nextDisabled ẩn hay hadNoNextAtAll!
                            // Thử tối đa 5 chu kỳ (kèm ArrowRight & vuốt trái dự phòng) trước khi tạm dừng để người dùng chọn Tiếp tục hoặc Lưu
                            if (consecutiveNoAdvanceCount < 5) {
                                delay(650L)
                                continue
                            }
                            pauseForObstacle(
                                ctx,
                                "Đã thử lật tiếp 5 lần nhưng trang không đổi (đã gom ${collectedChapters.size}/$effectiveLimit $unitLabel). Bạn có thể lật tay qua đoạn bị kẹt rồi bấm Tiếp tục, hoặc bấm Dừng & Lưu."
                            )
                            return@launch
                        }

                        if (hasCustomTarget && !customTargetDisabled && consecutiveNoAdvanceCount < 3) {
                            delay(550L)
                            continue
                        }
                        if (nextDisabled || customTargetDisabled || (hadNoNextAtAll && collectedChapters.size >= 2)) {
                            break
                        } else {
                            pauseForObstacle(
                                ctx,
                                "Chưa tự chuyển được sang $unitLabel tiếp theo. Bạn có thể chọn lại kiểu lật trang hoặc chỉ định điểm sang trang rồi tiếp tục."
                            )
                            return@launch
                        }
                    } else {
                        consecutiveNoAdvanceCount = 0
                    }

                    // Độ trễ tối thiểu tùy chỉnh (0.2s–3.0s) thay thế cho lệnh chờ cứng 650ms–3000ms trước đây
                    val elapsedPageMs = SystemClock.elapsedRealtime() - pageCycleStartMs
                    val remainingFloorMs = (minPageDelayMs - elapsedPageMs).coerceAtLeast(0L)
                    if (remainingFloorMs > 0L) {
                        delay(remainingFloorMs)
                    }
                }

                // Tắt Quét siêu tốc khi hoàn thành vòng lặp để WebView hiển thị lại hình ảnh bình thường
                setWebViewTurboMode(wv, false)

                // Kết thúc vòng lặp thành công:
                // - Nếu là phiên "Quét tiếp" -> tự động giải nén EPUB cũ, nối chương mới và lưu thẳng vào Thư viện!
                // - Nếu là phiên "Quét" mới -> mở hộp thoại đặt Tên sách, Tác giả, Thể loại & Chọn bìa!
                if (appendTarget != null) {
                    finalizeAppendToExistingBook(ctx = ctx, target = appendTarget, stoppedEarly = false)
                } else if (openSaveDialogWhenDone) {
                    saveCheckpointAsync(ctx, stopReason = "Đã quét xong ${collectedChapters.size} $unitLabel — chờ lưu")
                    WebScanForegroundService.stop(ctx)
                    _state.update {
                        it.copy(
                            phase = WdeScrapePhase.READY_TO_SAVE,
                            isRunningInBackground = false,
                            remainingBackgroundSeconds = -1L,
                            statusMessage = "Đã quét xong ${collectedChapters.size} $unitLabel — đặt tên & chọn bìa để lưu vào Thư viện."
                        )
                    }
                } else {
                    finalizeAndPackageEpub(ctx)
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                Log.e(TAG, "Auto-scrape loop failed", t)
                pauseForObstacle(
                    ctx,
                    "Lỗi trong lúc quét: ${t.localizedMessage ?: "Không xác định"}."
                )
            }
        }
    }

    private fun pauseForObstacle(ctx: Context, reason: String) {
        scrapeJob?.cancel()
        scrapeJob = null
        // Trả lại hình ảnh bình thường để người dùng có thể nhìn rõ Captcha/quảng cáo khi xử lý thủ công
        setWebViewTurboMode(webView, false)
        val count = collectedChapters.size
        if (count > 0) {
            saveCheckpointAsync(ctx, stopReason = "Tạm dừng: $reason")
        }
        _state.update {
            it.copy(
                phase = WdeScrapePhase.PAUSED_OBSTACLE,
                obstacleReason = reason,
                statusMessage = "Tạm dừng: $reason"
            )
        }
        WebScanForegroundService.notifyObstacle(
            context = ctx,
            reason = reason,
            chapterCount = count
        )
    }

    private suspend fun finalizeAndPackageEpub(
        ctx: Context,
        stoppedEarly: Boolean = false,
        overrideTitle: String? = null,
        overrideAuthor: String? = null,
        overrideGenre: String? = null,
        coverChoice: WdeCoverChoice? = null,
        webCoverBytes: ByteArray? = null,
        customCoverUri: Uri? = null
    ) {
        val chaptersSnapshot = collectedChapters.toList()
        setWebViewTurboMode(webView, false)
        if (chaptersSnapshot.isEmpty()) {
            WebScanForegroundService.stop(ctx)
            _state.update {
                it.copy(
                    phase = WdeScrapePhase.IDLE,
                    isRunningInBackground = false,
                    remainingBackgroundSeconds = -1L,
                    statusMessage = "Đã thoát chế độ quét (chưa có chương nào).",
                    obstacleReason = null,
                    errorMessage = null
                )
            }
            return
        }

        val currentTitle = (overrideTitle ?: _state.value.bookTitle).trim().ifBlank { "Truyện Web EPUB" }
        val currentAuthor = (overrideAuthor ?: _state.value.bookAuthor).trim().ifBlank { "Sưu tầm Web" }
        val currentGenre = (overrideGenre ?: _state.value.bookGenre).trim()

        _state.update {
            it.copy(
                phase = WdeScrapePhase.BUILDING_EPUB,
                statusMessage = "Đang đóng gói ${chaptersSnapshot.size} chương thành tệp EPUB chuẩn…",
                obstacleReason = null
            )
        }
        WebScanForegroundService.startOrUpdate(
            context = ctx,
            bookTitle = currentTitle,
            detail = "Đang đóng gói ${chaptersSnapshot.size} chương thành EPUB…",
            chapterCount = chaptersSnapshot.size
        )

        val result = withContext(Dispatchers.IO) {
            runCatching {
                // Chuẩn bị ảnh bìa (từ Web gốc / 5 mẫu Canvas của PHẦN 1 / Thư viện máy)
                var generatedBitmap: Bitmap? = null
                var epubCoverBytes: ByteArray? = null

                when (coverChoice) {
                    is WdeCoverChoice.BuiltInTemplate -> {
                        val baseBitmap: Bitmap? = if (coverChoice.template.preservesBaseCover) {
                            val fromGallery = customCoverUri?.let { uri ->
                                runCatching {
                                    ctx.contentResolver.openInputStream(uri)?.use { stream ->
                                        android.graphics.BitmapFactory.decodeStream(stream)
                                    }
                                }.getOrNull()
                            }
                            fromGallery ?: run {
                                val rawBytes = webCoverBytes ?: _state.value.bookCoverUrl.takeIf { it.isNotBlank() }?.let { url ->
                                    fetchWebCoverBytes(url)
                                }
                                if (rawBytes != null && rawBytes.isNotEmpty()) {
                                    runCatching {
                                        android.graphics.BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size)
                                    }.getOrNull()
                                } else {
                                    null
                                }
                            }
                        } else {
                            null
                        }
                        val bmp = com.example.ui.components.BookCoverGenerator.renderCoverBitmap(
                            template = coverChoice.template,
                            title = currentTitle,
                            author = currentAuthor,
                            genre = currentGenre,
                            widthPx = 480,
                            heightPx = 700,
                            baseCoverBitmap = baseBitmap
                        )
                        generatedBitmap = bmp
                        val baos = java.io.ByteArrayOutputStream()
                        bmp.compress(Bitmap.CompressFormat.JPEG, 92, baos)
                        epubCoverBytes = baos.toByteArray()
                    }
                    is WdeCoverChoice.DeviceGallery -> {
                        if (customCoverUri != null) {
                            epubCoverBytes = runCatching {
                                ctx.contentResolver.openInputStream(customCoverUri)?.use { it.readBytes() }
                            }.getOrNull()
                        }
                    }
                    is WdeCoverChoice.WebOriginal -> {
                        val rawBytes = webCoverBytes ?: _state.value.bookCoverUrl.takeIf { it.isNotBlank() }?.let { url ->
                            fetchWebCoverBytes(url)
                        }
                        if (rawBytes != null && rawBytes.isNotEmpty()) {
                            epubCoverBytes = rawBytes
                            generatedBitmap = runCatching {
                                android.graphics.BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size)
                            }.getOrNull()
                        }
                    }
                    null -> {
                        // Lưu nhanh không qua hộp thoại (ví dụ từ banner nền): ưu tiên ảnh web nếu có
                        val url = _state.value.bookCoverUrl
                        if (url.isNotBlank()) {
                            val rawBytes = fetchWebCoverBytes(url)
                            if (rawBytes != null && rawBytes.isNotEmpty()) {
                                epubCoverBytes = rawBytes
                                generatedBitmap = runCatching {
                                    android.graphics.BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size)
                                }.getOrNull()
                            }
                        }
                    }
                }

                // Tự động tạo Mục lục chuẩn từ mốc Chương / Phần / chữ to mục đề đầu trước khi đóng gói EPUB
                val organized = WdeAutoTocBuilder.organizeChaptersWithAutoToc(
                    rawChapters = chaptersSnapshot,
                    bookTitle = currentTitle
                )
                val finalChapters = organized.chapters.ifEmpty { chaptersSnapshot }

                val epubDir = File(ctx.filesDir, "wde_epubs").apply { mkdirs() }
                val safeSlug = currentTitle
                    .replace(Regex("""[^\p{L}\d]+"""), "_")
                    .trim('_')
                    .take(48)
                    .ifBlank { "wde_book" }
                val epubFile = File(epubDir, "${safeSlug}_${System.currentTimeMillis()}.epub")

                // PHẦN 4: Đóng gói thành tệp .epub chuẩn (không qua CleanBook PHẦN 3) kèm mục lục tự động
                WdeEpubBuilder.buildEpub(
                    outputFile = epubFile,
                    bookTitle = currentTitle,
                    author = currentAuthor,
                    chapters = finalChapters,
                    genre = currentGenre,
                    coverImageBytes = epubCoverBytes
                )

                // PHẦN 1 + PHẦN 4: Lưu thẳng vào Thư viện sách kèm Tên, Tác giả, Thể loại & Bìa
                val libraryManager = LibraryManager(ctx)
                val imported = libraryManager.importCleanedEpubFromFile(
                    context = ctx,
                    cleanedEpubFile = epubFile,
                    fallbackTitle = currentTitle
                ).getOrThrow()

                val (_, updatedBook) = libraryManager.updateBookMetadataAndCover(
                    context = ctx,
                    bookId = imported.id,
                    newTitle = currentTitle,
                    newAuthor = currentAuthor,
                    newGenre = currentGenre,
                    generatedCoverBitmap = generatedBitmap,
                    customCoverUri = if (coverChoice is WdeCoverChoice.DeviceGallery) customCoverUri else null
                )

                val markedBook = libraryManager.markBookAsWebScraped(
                    bookId = imported.id,
                    timestampMillis = System.currentTimeMillis()
                )
                markedBook ?: updatedBook ?: imported
            }
        }

        result.onSuccess { book ->
            val host = runCatching {
                Uri.parse(chaptersSnapshot.firstOrNull()?.sourceUrl.orEmpty()).host.orEmpty()
                    .removePrefix("www.")
            }.getOrDefault("Web")
            val record = WdeRecentBookRecord(
                bookId = book.id,
                title = book.title,
                sourceHost = host.ifBlank { "Web" },
                chapterCount = book.chapterCount,
                createdAtMillis = System.currentTimeMillis()
            )
            saveRecentBookRecord(ctx, record)
            WdeCheckpointManager.clearCheckpoint(ctx)
            activeScanConfig = WdeScanConfig()

            val doneMsg = if (stoppedEarly) {
                "Đã dừng & lưu \"${book.title}\" (${book.chapterCount} mục lục) vào Thư viện."
            } else {
                "Đã lưu \"${book.title}\" (${book.chapterCount} mục lục) vào Thư viện sách."
            }
            _state.update {
                it.copy(
                    phase = WdeScrapePhase.COMPLETED,
                    isRunningInBackground = false,
                    remainingBackgroundSeconds = -1L,
                    completedBookId = book.id,
                    completedBookTitle = book.title,
                    completedChapterCount = book.chapterCount,
                    completedAddedChapterCount = 0,
                    isAppendCompleted = false,
                    appendTargetBookId = null,
                    appendTargetBookTitle = null,
                    appendExistingChapterCount = 0,
                    statusMessage = doneMsg,
                    obstacleReason = null,
                    errorMessage = null,
                    pendingCheckpoint = null
                )
            }
            _libraryUpdatedEvents.tryEmit(book.id)

            WebScanForegroundService.notifyCompleted(
                context = ctx,
                bookId = book.id,
                bookTitle = book.title,
                chapterCount = book.chapterCount,
                isAppend = false
            )
        }.onFailure { err ->
            Log.e(TAG, "Failed to package WDE EPUB", err)
            WebScanForegroundService.stop(ctx)
            _state.update {
                it.copy(
                    phase = WdeScrapePhase.ERROR,
                    isRunningInBackground = false,
                    remainingBackgroundSeconds = -1L,
                    errorMessage = "Không thể đóng gói EPUB: ${err.localizedMessage ?: "Lỗi không xác định"}"
                )
            }
        }
    }

    /**
     * PHẦN 7 + PHẦN 4 + PHẦN 1: Tự động giải nén tệp `.epub` của cuốn sách đã chọn trong "Quét tiếp",
     * chèn nối tiếp các chương mới vào cuối sách (giữ nguyên toàn bộ chương cũ, ảnh bìa & vị trí đang đọc),
     * cập nhật `content.opf`, `toc.ncx`, `nav.xhtml` và báo hoàn tất.
     */
    private suspend fun finalizeAppendToExistingBook(
        ctx: Context,
        target: WdeAppendTarget,
        stoppedEarly: Boolean = false
    ) {
        val chaptersSnapshot = collectedChapters.toList()
        val unitLabel = activeScanConfig.unit.label
        setWebViewTurboMode(webView, false)
        if (chaptersSnapshot.isEmpty()) {
            WebScanForegroundService.stop(ctx)
            activeScanConfig = WdeScanConfig()
            _state.update {
                it.copy(
                    phase = WdeScrapePhase.IDLE,
                    isRunningInBackground = false,
                    remainingBackgroundSeconds = -1L,
                    statusMessage = "Đã thoát chế độ quét tiếp (chưa có chương mới nào).",
                    obstacleReason = null,
                    errorMessage = null,
                    appendTargetBookId = null,
                    appendTargetBookTitle = null,
                    appendExistingChapterCount = 0
                )
            }
            return
        }

        _state.update {
            it.copy(
                phase = WdeScrapePhase.BUILDING_EPUB,
                statusMessage = "Đang gộp thêm ${chaptersSnapshot.size} $unitLabel mới vào \"${target.bookTitle}\"…",
                obstacleReason = null
            )
        }
        WebScanForegroundService.startOrUpdate(
            context = ctx,
            bookTitle = target.bookTitle,
            detail = "Đang gộp ${chaptersSnapshot.size} $unitLabel mới vào tệp EPUB…",
            chapterCount = chaptersSnapshot.size,
            targetCount = chaptersSnapshot.size,
            unitLabel = unitLabel
        )

        val result = withContext(Dispatchers.IO) {
            val organized = WdeAutoTocBuilder.organizeChaptersWithAutoToc(
                rawChapters = chaptersSnapshot,
                bookTitle = target.bookTitle
            )
            val finalChapters = organized.chapters.ifEmpty { chaptersSnapshot }
            LibraryManager(ctx).appendScrapedChaptersToExistingBook(
                bookId = target.bookId,
                newChapters = finalChapters
            )
        }

        result.onSuccess { updatedBook ->
            val host = runCatching {
                Uri.parse(chaptersSnapshot.firstOrNull()?.sourceUrl.orEmpty()).host.orEmpty()
                    .removePrefix("www.")
            }.getOrDefault("Web")
            val record = WdeRecentBookRecord(
                bookId = updatedBook.id,
                title = updatedBook.title,
                sourceHost = host.ifBlank { "Web" },
                chapterCount = updatedBook.chapterCount,
                createdAtMillis = System.currentTimeMillis()
            )
            saveRecentBookRecord(
                ctx = ctx,
                record = record,
                replacedBookId = target.bookId,
                replacedTitle = target.bookTitle
            )
            WdeCheckpointManager.clearCheckpoint(ctx)
            activeScanConfig = WdeScanConfig()

            val added = chaptersSnapshot.size
            val doneMsg = "Đã gộp thêm $added $unitLabel mới vào \"${updatedBook.title}\" (tổng ${updatedBook.chapterCount} chương)."
            _state.update {
                it.copy(
                    phase = WdeScrapePhase.COMPLETED,
                    isRunningInBackground = false,
                    remainingBackgroundSeconds = -1L,
                    completedBookId = updatedBook.id,
                    completedBookTitle = updatedBook.title,
                    completedChapterCount = updatedBook.chapterCount,
                    completedAddedChapterCount = added,
                    isAppendCompleted = true,
                    appendTargetBookId = null,
                    appendTargetBookTitle = null,
                    appendExistingChapterCount = 0,
                    statusMessage = doneMsg,
                    obstacleReason = null,
                    errorMessage = null,
                    pendingCheckpoint = null
                )
            }
            _libraryUpdatedEvents.tryEmit(updatedBook.id)

            WebScanForegroundService.notifyCompleted(
                context = ctx,
                bookId = updatedBook.id,
                bookTitle = updatedBook.title,
                chapterCount = updatedBook.chapterCount,
                isAppend = true,
                addedCount = added,
                unitLabel = unitLabel
            )
        }.onFailure { err ->
            Log.e(TAG, "Failed to append chapters to existing EPUB", err)
            WebScanForegroundService.stop(ctx)
            _state.update {
                it.copy(
                    phase = WdeScrapePhase.ERROR,
                    isRunningInBackground = false,
                    remainingBackgroundSeconds = -1L,
                    errorMessage = "Không thể gộp chương vào \"${target.bookTitle}\": ${err.localizedMessage ?: "Lỗi không xác định"}"
                )
            }
        }
    }

    private suspend fun scrollPageToBottomSmoothly(wv: WebView) {
        // Lướt 3 nhịp (45% -> 85% -> 100%) để kích hoạt nội dung lazy-load và làm hiện nút chuyển chương ở cuối trang
        val steps = floatArrayOf(0.45f, 0.85f, 1.0f)
        for (ratio in steps) {
            evaluateJsSuspend(wv, WdeDomExtractorJs.scrollToFractionJs(ratio))
            delay(220L)
        }
        // Nghỉ nhẹ cho thanh điều hướng cuối trang hoàn tất render
        delay(260L)
    }

    /**
     * Thực hiện chạm ĐÚNG 1 điểm cố định ngang từ giữa màn hình sang gần sát mép cạnh phải (0.90, 0.50):
     * - Bước 1: Chạm thật `MotionEvent` chuẩn `SOURCE_TOUCHSCREEN` đúng 1 nhịp tại (0.90, 0.50).
     * - Bước 2 (chỉ khi Bước 1 chưa đổi trang — ví dụ WebView đang ẩn): Chạm JS sạch 1 nhịp tại CÙNG điểm (0.90, 0.50).
     * Tuyệt đối không bấm quảng cáo hay chạm điểm thứ 3 lung tung.
     */
    private suspend fun performRightEdgeTapAndWait(
        wv: WebView,
        prevSeq: Long,
        prevUrl: String,
        prevProbeHash: Int
    ): Boolean {
        performRightEdgeTap(wv)
        if (waitForNavigationOrDomChange(
                wv = wv,
                prevSeq = prevSeq,
                prevUrl = prevUrl,
                prevProbeHash = prevProbeHash,
                timeoutMs = 3_200L
            )
        ) {
            return true
        }

        // Bước 2 dự phòng khi WebView đang chạy ẩn hoặc không nhận MotionEvent: 1 nhịp JS sạch tại đúng (0.90, 0.50)
        lastMainFrameError = null
        evaluateJsSuspend(wv, WdeDomExtractorJs.tapAtPointJs(0.90f, 0.50f))
        return waitForNavigationOrDomChange(
            wv = wv,
            prevSeq = prevSeq,
            prevUrl = prevUrl,
            prevProbeHash = prevProbeHash,
            timeoutMs = 3_200L
        )
    }

    /**
     * Thực hiện chạm thật vào đúng điểm ngang từ giữa màn hình sang gần sát mép phải WebView (90% chiều rộng, 50% chiều cao)
     * bằng Android MotionEvent chuẩn cảm ứng (khi đang hiển thị) hoặc JS chạm sạch (khi chạy ẩn).
     */
    private suspend fun performRightEdgeTap(wv: WebView) {
        performPointTap(wv, 0.90f, 0.50f)
    }

    /**
     * Thực hiện chạm vào tọa độ tương đối (relX, relY) trên WebView bằng MotionEvent chuẩn `SOURCE_TOUCHSCREEN`
     * khi đang mở hoặc JS click sạch khi WebView đang thu nhỏ chạy ẩn dưới nền.
     */
    private suspend fun performPointTap(wv: WebView, relX: Float, relY: Float) {
        val cx = relX.coerceIn(0.02f, 0.98f)
        val cy = relY.coerceIn(0.02f, 0.98f)
        val w = wv.width
        val h = wv.height
        if (w >= 48 && h >= 48 && wv.isAttachedToWindow) {
            val tapX = w * cx
            val tapY = h * cy
            val downTime = SystemClock.uptimeMillis()
            val downEv = MotionEvent.obtain(downTime, downTime, MotionEvent.ACTION_DOWN, tapX, tapY, 0).apply {
                source = InputDevice.SOURCE_TOUCHSCREEN
            }
            wv.dispatchTouchEvent(downEv)
            downEv.recycle()

            // Giữ nhịp chạm 55ms gọn, giống ngón tay thật chạm 1 điểm cố định
            delay(55L)

            val upTime = SystemClock.uptimeMillis()
            val upEv = MotionEvent.obtain(downTime, upTime, MotionEvent.ACTION_UP, tapX, tapY, 0).apply {
                source = InputDevice.SOURCE_TOUCHSCREEN
            }
            wv.dispatchTouchEvent(upEv)
            upEv.recycle()
        } else {
            evaluateJsSuspend(wv, WdeDomExtractorJs.tapAtPointJs(cx, cy))
        }
    }

    /**
     * Chế độ 1 (Ưu tiên Zero-Touch ArrowRight trước khi vuốt):
     * 1. Gửi CHỈ sự kiện bàn phím `ArrowRight` (vào `window`, `document` và `<iframe>` đang hiển thị), chờ 600ms.
     * 2. Chỉ khi sau 600ms nội dung trang vẫn chưa đổi -> mới thực hiện vuốt cảm ứng an toàn (72% -> 28% tại 55% chiều cao,
     *    kiểm tra `elementFromPoint`, quãng đường >=160px trong 300ms, 8 bước, không phát `click`).
     */
    private suspend fun performRightToLeftSwipeAndWait(
        wv: WebView,
        prevSeq: Long,
        prevUrl: String,
        prevProbeHash: Int
    ): Boolean {
        val activeIframe = WdePageTurnController.rebindActiveIframe(wv)
        lastMainFrameError = null

        // Bước 1: Ưu tiên phím mũi tên phải (Zero-Touch) -> chờ 600ms
        WdePageTurnController.dispatchZeroTouchArrowRight(wv, activeIframe)
        if (waitForNavigationOrDomChange(
                wv = wv,
                prevSeq = prevSeq,
                prevUrl = prevUrl,
                prevProbeHash = prevProbeHash,
                timeoutMs = 600L
            )
        ) {
            WdePageTurnController.rebindActiveIframe(wv)
            return true
        }

        // Bước 2: Sau 600ms nội dung trang chưa đổi -> mới vuốt an toàn 72% -> 28% tại 55% (300ms, >=160px)
        performLeftSwipe(wv)
        val changed = waitForNavigationOrDomChange(
            wv = wv,
            prevSeq = prevSeq,
            prevUrl = prevUrl,
            prevProbeHash = prevProbeHash,
            timeoutMs = 3_200L
        )
        WdePageTurnController.rebindActiveIframe(wv)
        return changed
    }

    private suspend fun performLeftSwipe(wv: WebView) {
        val activeIframe = WdePageTurnController.rebindActiveIframe(wv)
        WdePageTurnController.dispatchSmoothHorizontalSwipe(
            webView = wv,
            alsoDispatchJsTouch = false,
            iframeBounds = activeIframe
        )
    }

    private data class SmartDomProbe(
        val url: String = "",
        val ready: Boolean = false,
        val textHash: Long = 0L,
        val textLen: Int = 0
    )

    private suspend fun probeSmartDomText(wv: WebView): SmartDomProbe {
        val raw = evaluateJsSuspend(wv, WdeDomExtractorJs.SMART_DOM_TEXT_PROBE_JS)
        val obj = parseJsonObject(raw) ?: return SmartDomProbe()
        return SmartDomProbe(
            url = obj.optString("url").trim(),
            ready = obj.optBoolean("ready", false),
            textHash = obj.optLong("textHash", 0L),
            textLen = obj.optInt("textLen", 0)
        )
    }

    /**
     * Chờ siêu nhẹ (mỗi 150ms) cho đến khi DOM có đủ chữ đọc được — không chờ cứng 500ms/2000ms.
     */
    private suspend fun waitForTurboDomReady(wv: WebView, maxWaitMs: Long) {
        val start = SystemClock.elapsedRealtime()
        while (SystemClock.elapsedRealtime() - start < maxWaitMs) {
            if (!lastMainFrameError.isNullOrBlank()) return
            val probe = probeSmartDomText(wv)
            if (probe.textLen >= MIN_READABLE_DOM_TEXT_LEN && (probe.ready || !isPageCurrentlyLoading)) {
                return
            }
            delay(SMART_DOM_POLL_INTERVAL_MS)
        }
    }

    private suspend fun waitForPageSettled(maxWaitMs: Long) {
        val start = SystemClock.elapsedRealtime()
        while (isPageCurrentlyLoading && SystemClock.elapsedRealtime() - start < maxWaitMs) {
            delay(SMART_DOM_POLL_INTERVAL_MS)
        }
        delay(220L)
    }

    /**
     * Smart DOM Polling siêu nhẹ chạy mỗi 150ms:
     * Ngay khoảnh khắc `textHash` khác trang trước và đủ độ dài văn bản (`textLen >= 80`),
     * trả về `true` ngay lập tức để trích xuất chữ và lật trang tiếp theo (0.3s–0.6s/trang).
     */
    private suspend fun waitForNavigationOrDomChange(
        wv: WebView,
        prevSeq: Long,
        prevUrl: String,
        prevProbeHash: Int,
        timeoutMs: Long
    ): Boolean {
        val start = SystemClock.elapsedRealtime()
        val prevHashUnsigned = prevProbeHash.toLong() and 0xFFFFFFFFL
        while (SystemClock.elapsedRealtime() - start < timeoutMs) {
            if (!lastMainFrameError.isNullOrBlank()) return false

            val probe = probeSmartDomText(wv)
            val hashChanged = probe.textHash != 0L &&
                probe.textHash != prevHashUnsigned &&
                probe.textHash.toInt() != prevProbeHash
            val hasEnoughText = probe.textLen >= MIN_READABLE_DOM_TEXT_LEN

            // 1. Bắt chữ ngay lập tức khi nội dung DOM thay đổi và đã đủ độ dài văn bản!
            if (hashChanged && hasEnoughText && (probe.ready || !isPageCurrentlyLoading)) {
                return true
            }

            // 2. Nếu WebView đã chuyển sang trang mới hoàn toàn & đã có đủ văn bản
            val nowUrl = probe.url.ifBlank { wv.url.orEmpty() }
            if ((pageLoadSequence > prevSeq || (nowUrl.isNotBlank() && nowUrl != prevUrl)) &&
                !isPageCurrentlyLoading &&
                hasEnoughText
            ) {
                return true
            }

            delay(SMART_DOM_POLL_INTERVAL_MS)
        }

        if (pageLoadSequence > prevSeq || (wv.url.orEmpty().isNotBlank() && wv.url.orEmpty() != prevUrl)) {
            return true
        }
        val finalProbe = probeSmartDomText(wv)
        return finalProbe.textLen >= MIN_READABLE_DOM_TEXT_LEN &&
            finalProbe.textHash != 0L &&
            finalProbe.textHash != prevHashUnsigned &&
            finalProbe.textHash.toInt() != prevProbeHash
    }

    private suspend fun evaluateJsSuspend(wv: WebView, script: String): String {
        return suspendCancellableCoroutine { cont ->
            try {
                wv.evaluateJavascript(script) { raw ->
                    if (cont.isActive) {
                        cont.resume(raw.orEmpty())
                    }
                }
            } catch (t: Throwable) {
                if (cont.isActive) cont.resume("")
            }
        }
    }

    /**
     * `WebView.evaluateJavascript` trả về chuỗi JSON được bọc trong dấu ngoặc kép (VD: `"{\"ok\":true}"`).
     */
    private fun parseJsonObject(jsResult: String): JSONObject? {
        val trimmed = jsResult.trim()
        if (trimmed.isEmpty() || trimmed == "null" || trimmed == "undefined") return null
        return runCatching {
            val tok = JSONTokener(trimmed).nextValue()
            when (tok) {
                is JSONObject -> tok
                is String -> JSONObject(tok)
                else -> null
            }
        }.getOrNull()
    }

    private fun normalizeUserUrl(input: String): String {
        val trimmed = input.trim()
        if (trimmed.startsWith("http://", ignoreCase = true) ||
            trimmed.startsWith("https://", ignoreCase = true)
        ) {
            return trimmed
        }
        // Chặn mọi scheme không chuẩn (file://, content://, javascript:, intent://, market://, tel:, sms:...)
        val lower = trimmed.lowercase()
        val hasDisallowedScheme = lower.contains("://") ||
            lower.startsWith("javascript:") ||
            lower.startsWith("data:") ||
            lower.startsWith("file:") ||
            lower.startsWith("content:") ||
            lower.startsWith("intent:") ||
            lower.startsWith("market:") ||
            lower.startsWith("tel:") ||
            lower.startsWith("sms:")
        if (hasDisallowedScheme) {
            return "https://www.google.com/search?q=${Uri.encode(trimmed)}"
        }
        // Looks like a domain (contains a dot and no spaces)
        if (!trimmed.contains(' ') && trimmed.contains('.')) {
            return "https://$trimmed"
        }
        return "https://www.google.com/search?q=${Uri.encode(trimmed)}"
    }

    private fun normalizeUrlKey(url: String): String {
        return url.trim()
            .substringBefore('#')
            .trimEnd('/')
            .lowercase()
    }

    private fun buildContentFingerprint(paragraphs: List<String>): Int {
        if (paragraphs.isEmpty()) return 0
        val joined = paragraphs.joinToString("\n")
        val len = joined.length
        val sample = if (len > 720) {
            val mid = len / 2
            joined.substring(0, 240) + "|" +
                joined.substring((mid - 120).coerceAtLeast(0), (mid + 120).coerceAtMost(len)) + "|" +
                joined.substring((len - 240).coerceAtLeast(0)) + "|len=$len"
        } else {
            "$joined|len=$len"
        }
        return sample.hashCode()
    }

    private fun buildChapterSummaries(): List<WdeScrapedChapterSummary> {
        return collectedChapters.map { ch ->
            val snippet = ch.paragraphs.firstOrNull { it.length > 15 }
                ?: ch.paragraphs.firstOrNull().orEmpty()
            WdeScrapedChapterSummary(
                index = ch.index,
                title = ch.title,
                paragraphCount = ch.paragraphs.size,
                previewSnippet = snippet.take(90)
            )
        }
    }

    private fun buildAutoTocPreview(bookTitle: String): List<WdeAutoTocItem> {
        if (collectedChapters.isEmpty()) return emptyList()
        return WdeAutoTocBuilder.buildPreviewToc(
            rawChapters = collectedChapters.toList(),
            bookTitle = bookTitle
        )
    }

    private fun normalizeHost(urlOrHost: String): String {
        val trimmed = urlOrHost.trim()
        if (trimmed.isEmpty()) return ""
        val rawHost = if (trimmed.contains("://")) {
            runCatching { Uri.parse(trimmed).host.orEmpty() }.getOrDefault("")
        } else {
            trimmed.substringBefore('/')
        }
        return rawHost.lowercase().removePrefix("www.")
    }

    private fun loadPersistedMetadata(ctx: Context) {
        val prefs = ctx.getSharedPreferences(PREFS_WDE, Context.MODE_PRIVATE)
        val lastUrl = prefs.getString(KEY_LAST_URL, null)?.takeIf { it.isNotBlank() }
            ?: WdeSessionState.DEFAULT_HOME_URL
        val recentJson = prefs.getString(KEY_RECENT_BOOKS, null).orEmpty()
        val recentList = parseRecentBooks(recentJson)
        val customTargetsJson = prefs.getString(KEY_CUSTOM_NEXT_TARGETS, null).orEmpty()
        val autoNextEnabled = prefs.getBoolean(KEY_AUTO_NEXT_CHAPTER, false)
        val savedMaxBgMinutes = prefs.getInt(KEY_MAX_BG_MINUTES, 30).coerceAtLeast(0)
        val savedMinPageDelayMs = prefs.getLong(KEY_MIN_PAGE_DELAY_MS, 300L).coerceIn(200L, 3000L)
        val savedTurboEnabled = prefs.getBoolean(KEY_TURBO_MODE_ENABLED, true)
        customNextTargetsByHost.clear()
        customNextTargetsByHost.putAll(parseCustomNextTargets(customTargetsJson))
        val hostKey = normalizeHost(lastUrl)
        val pendingCheckpoint = WdeCheckpointManager.loadCheckpoint(ctx)
        _state.update {
            it.copy(
                currentUrl = lastUrl,
                currentHost = hostKey,
                savedNextTargetForHost = customNextTargetsByHost[hostKey],
                recentBooks = recentList,
                autoNextChapterEnabled = autoNextEnabled,
                maxBackgroundMinutes = savedMaxBgMinutes,
                minPageDelayMs = savedMinPageDelayMs,
                turboModeEnabled = savedTurboEnabled,
                pendingCheckpoint = pendingCheckpoint
            )
        }
    }

    private fun persistScanPreferences(ctx: Context, config: WdeScanConfig) {
        ctx.getSharedPreferences(PREFS_WDE, Context.MODE_PRIVATE)
            .edit()
            .putInt(KEY_MAX_BG_MINUTES, config.maxBackgroundMinutes.coerceAtLeast(0))
            .putLong(KEY_MIN_PAGE_DELAY_MS, config.minPageDelayMs.coerceIn(200L, 3000L))
            .putBoolean(KEY_TURBO_MODE_ENABLED, config.turboModeEnabled)
            .apply()
    }

    private fun persistCustomNextTargets(ctx: Context) {
        val arr = JSONArray()
        customNextTargetsByHost.values.forEach { t ->
            arr.put(
                JSONObject().apply {
                    put("host", t.host)
                    put("cssSelector", t.cssSelector)
                    put("elementId", t.elementId)
                    put("tagName", t.tagName)
                    put("className", t.className)
                    put("textLabel", t.textLabel)
                    put("hrefSample", t.hrefSample)
                    put("relX", t.relX.toDouble())
                    put("relY", t.relY.toDouble())
                    put("savedAtMillis", t.savedAtMillis)
                }
            )
        }
        ctx.getSharedPreferences(PREFS_WDE, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_CUSTOM_NEXT_TARGETS, arr.toString())
            .apply()
    }

    private fun parseCustomNextTargets(json: String): Map<String, WdeCustomNextTarget> {
        if (json.isBlank()) return emptyMap()
        return runCatching {
            val arr = JSONArray(json)
            val result = LinkedHashMap<String, WdeCustomNextTarget>()
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val host = normalizeHost(obj.optString("host"))
                if (host.isEmpty()) continue
                result[host] = WdeCustomNextTarget(
                    host = host,
                    cssSelector = obj.optString("cssSelector"),
                    elementId = obj.optString("elementId"),
                    tagName = obj.optString("tagName"),
                    className = obj.optString("className"),
                    textLabel = obj.optString("textLabel"),
                    hrefSample = obj.optString("hrefSample"),
                    relX = obj.optDouble("relX", 0.5).toFloat().coerceIn(0.02f, 0.98f),
                    relY = obj.optDouble("relY", 0.5).toFloat().coerceIn(0.02f, 0.98f),
                    savedAtMillis = obj.optLong("savedAtMillis", 0L)
                )
            }
            result
        }.getOrDefault(emptyMap())
    }

    private fun persistLastUrl(url: String) {
        val ctx = appContext ?: return
        ctx.getSharedPreferences(PREFS_WDE, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_LAST_URL, url)
            .apply()
    }

    private fun normalizeRecentStoryTitleKey(title: String): String {
        val trimmed = title.trim()
        if (trimmed.isEmpty()) return ""
        val decomposed = Normalizer.normalize(trimmed, Normalizer.Form.NFD)
        return decomposed
            .replace(Regex("\\p{InCombiningDiacriticalMarks}+"), "")
            .replace('đ', 'd')
            .replace('Đ', 'd')
            .lowercase()
            .replace(Regex("[^\\p{L}\\d]+"), " ")
            .trim()
    }

    private fun saveRecentBookRecord(
        ctx: Context,
        record: WdeRecentBookRecord,
        replacedBookId: String? = null,
        replacedTitle: String? = null
    ) {
        val incomingTitleKey = normalizeRecentStoryTitleKey(record.title)
        val replacedTitleKey = replacedTitle?.let { normalizeRecentStoryTitleKey(it) }.orEmpty()
        // Nếu bản 2 quét tiếp hoặc quét mới lại cùng truyện của bản 1 -> chỉ giữ bản mới nhất (bản 2), bỏ bản 1!
        val filteredExisting = _state.value.recentBooks.filterNot { existing ->
            existing.bookId == record.bookId ||
                (!replacedBookId.isNullOrBlank() && existing.bookId == replacedBookId) ||
                (incomingTitleKey.isNotEmpty() && normalizeRecentStoryTitleKey(existing.title) == incomingTitleKey) ||
                (replacedTitleKey.isNotEmpty() && normalizeRecentStoryTitleKey(existing.title) == replacedTitleKey)
        }
        val updated = (listOf(record) + filteredExisting).take(15)
        val arr = JSONArray()
        updated.forEach { r ->
            arr.put(
                JSONObject().apply {
                    put("bookId", r.bookId)
                    put("title", r.title)
                    put("sourceHost", r.sourceHost)
                    put("chapterCount", r.chapterCount)
                    put("createdAtMillis", r.createdAtMillis)
                }
            )
        }
        ctx.getSharedPreferences(PREFS_WDE, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_RECENT_BOOKS, arr.toString())
            .apply()
        _state.update { it.copy(recentBooks = updated) }
    }

    fun removeRecentBookRecord(context: Context, bookId: String) {
        val ctx = context.applicationContext
        val updated = _state.value.recentBooks.filterNot { it.bookId == bookId }
        val arr = JSONArray()
        updated.forEach { r ->
            arr.put(
                JSONObject().apply {
                    put("bookId", r.bookId)
                    put("title", r.title)
                    put("sourceHost", r.sourceHost)
                    put("chapterCount", r.chapterCount)
                    put("createdAtMillis", r.createdAtMillis)
                }
            )
        }
        ctx.getSharedPreferences(PREFS_WDE, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_RECENT_BOOKS, arr.toString())
            .apply()
        _state.update { state ->
            state.copy(
                recentBooks = updated,
                completedBookId = if (state.completedBookId == bookId) null else state.completedBookId
            )
        }
    }

    private fun parseRecentBooks(json: String): List<WdeRecentBookRecord> {
        if (json.isBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(json)
            val seenIds = HashSet<String>()
            val seenTitleKeys = HashSet<String>()
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val id = obj.optString("bookId").trim()
                    val title = obj.optString("title").trim()
                    if (id.isNotEmpty() && title.isNotEmpty()) {
                        val titleKey = normalizeRecentStoryTitleKey(title)
                        if (id in seenIds) continue
                        if (titleKey.isNotEmpty() && titleKey in seenTitleKeys) continue
                        seenIds.add(id)
                        if (titleKey.isNotEmpty()) seenTitleKeys.add(titleKey)
                        add(
                            WdeRecentBookRecord(
                                bookId = id,
                                title = title,
                                sourceHost = obj.optString("sourceHost", "Web"),
                                chapterCount = obj.optInt("chapterCount", 1).coerceAtLeast(1),
                                createdAtMillis = obj.optLong("createdAtMillis", 0L)
                            )
                        )
                    }
                }
            }
        }.getOrDefault(emptyList())
    }
}
