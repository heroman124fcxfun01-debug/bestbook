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
import android.view.MotionEvent
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.DownloadListener
import android.webkit.GeolocationPermissions
import android.webkit.JavascriptInterface
import android.webkit.JsPromptResult
import android.webkit.JsResult
import android.webkit.PermissionRequest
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
import com.example.service.WdeScraperForegroundService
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
import kotlin.coroutines.resume

// ==================== PHẦN 7: TRÌNH DUYỆT WEB QUÉT TRUYỆN & ĐỒNG BỘ (WebView, chạy ngầm, WebDAV, Google Drive, Dropbox) ====================

private const val TAG = "WdeScraperEngine"
private const val PREFS_WDE = "wde_scraper_prefs_v1"
private const val KEY_RECENT_BOOKS = "recent_books_json"
private const val KEY_LAST_URL = "last_url"
private const val KEY_CUSTOM_NEXT_TARGETS = "custom_next_targets_json"
private const val KEY_AUTO_NEXT_CHAPTER = "auto_next_chapter_enabled"
private const val MAX_CHAPTERS_SAFETY = 2000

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
                scheduleRealtimeStoryDetection(delayMs = 240L)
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
                        if (activeWebReaderConfig.enabled) {
                            view.evaluateJavascript(
                                WdeWebReaderStyleHelper.buildApplyReaderModeJs(activeWebReaderConfig),
                                null
                            )
                        }
                        injectRealtimeObserverAndAutoNext(view)
                        scheduleRealtimeStoryDetection(delayMs = 180L)
                    }
                }

                override fun onPageFinished(view: WebView?, url: String?) {
                    isPageCurrentlyLoading = false
                    pageLoadSequence++
                    runCatching { CookieManager.getInstance().flush() }
                    val safeUrl = url.orEmpty()
                    val safeTitle = view?.title?.trim().orEmpty()
                    if (view != null) {
                        if (activeWebReaderConfig.enabled) {
                            view.evaluateJavascript(
                                WdeWebReaderStyleHelper.buildApplyReaderModeJs(activeWebReaderConfig),
                                null
                            )
                        }
                        injectRealtimeObserverAndAutoNext(view)
                        scheduleRealtimeStoryDetection(delayMs = 150L)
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
                        val desc = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                            error?.description?.toString().orEmpty()
                        } else {
                            ""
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
        }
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
     * Đặt lại toàn bộ kết quả đã quét về 0 chương (dừng quét nếu đang chạy, xóa sạch danh sách tạm).
     */
    fun resetScrapedResults(context: Context) {
        ensureInitialized(context)
        val ctx = context.applicationContext
        scrapeJob?.cancel()
        scrapeJob = null
        collectedChapters.clear()
        visitedUrls.clear()
        seenContentFingerprints.clear()
        lastAnalyzedUrlScraped = null
        lastMainFrameError = null
        activeScanConfig = WdeScanConfig()
        WdeScraperForegroundService.stop(ctx)
        _state.update {
            it.copy(
                phase = WdeScrapePhase.IDLE,
                isRunningInBackground = false,
                scrapedChapterCount = 0,
                collectTotalTarget = 0,
                scrapedChaptersPreview = emptyList(),
                lastChapterTitle = "",
                statusMessage = "Đã đặt lại danh sách quét về 0.",
                obstacleReason = null,
                errorMessage = null,
                appendTargetBookId = null,
                appendTargetBookTitle = null,
                appendExistingChapterCount = 0,
                completedAddedChapterCount = 0,
                isAppendCompleted = false
            )
        }
    }

    /**
     * Bắt đầu phiên Quét trực tiếp trên màn hình WebView theo cấu hình đầy đủ:
     * - Kiểu lật trang (`AUTO`, `TAP_RIGHT_EDGE`, `CLICK_NEXT_CHAPTER`)
     * - Giới hạn số Chương hoặc số Trang muốn quét (`targetCount`)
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
        lastAnalyzedUrlScraped = null
        lastMainFrameError = null

        val safeTargetCount = config.targetCount.coerceIn(1, MAX_CHAPTERS_SAFETY)
        val normalizedConfig = config.copy(targetCount = safeTargetCount)
        activeScanConfig = normalizedConfig

        val host = runCatching { Uri.parse(wv.url.orEmpty()).host.orEmpty() }.getOrDefault("")
        val detected = _state.value.detectedStory
        val appendTarget = normalizedConfig.appendTarget
        val resolvedBookTitle = appendTarget?.bookTitle?.ifBlank { null }
            ?: customBookTitle.trim().ifBlank { null }
            ?: detected?.bookTitle?.ifBlank { null }
            ?: WdeContentCleaner.cleanBookTitle(wv.title.orEmpty(), host)
        val resolvedAuthor = detected?.author?.ifBlank { null }
            ?: if (host.isNotBlank()) "Web • ${host.removePrefix("www.")}" else "Sưu tầm Web"
        val unitLabel = normalizedConfig.unit.label
        val modeLabel = normalizedConfig.turnMode.shortLabel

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
                lastChapterTitle = "",
                statusMessage = if (appendTarget != null) {
                    "Quét tiếp 0/$safeTargetCount $unitLabel ($modeLabel) vào \"${appendTarget.bookTitle}\"…"
                } else {
                    "Đang quét 0/$safeTargetCount $unitLabel ($modeLabel)…"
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
                appendExistingChapterCount = appendTarget?.existingChapterCount ?: 0
            )
        }

        WdeScraperForegroundService.updateProgress(
            context = ctx,
            bookTitle = resolvedBookTitle,
            detail = if (appendTarget != null) {
                "Quét tiếp vào \"${appendTarget.bookTitle}\" ($modeLabel)…"
            } else {
                "Đang quét $unitLabel đầu tiên ($modeLabel)…"
            },
            chapterCount = 0,
            targetCount = safeTargetCount,
            unitLabel = unitLabel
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
        startConfiguredScrapingSession(
            context = context,
            config = WdeScanConfig(
                turnMode = WdePageTurnMode.AUTO,
                unit = WdeScanUnit.CHAPTERS,
                targetCount = 50,
                runInBackground = runInBackground,
                appendTarget = null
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
            WdeScraperForegroundService.updateProgress(
                context = context.applicationContext,
                bookTitle = st.bookTitle,
                detail = st.statusMessage.ifBlank { "Đang quét ${st.scanUnit.label} tiếp theo…" },
                chapterCount = st.scrapedChapterCount,
                targetCount = st.scanTargetCount,
                unitLabel = st.scanUnit.label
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
        _state.update {
            it.copy(
                phase = WdeScrapePhase.RUNNING,
                obstacleReason = null,
                statusMessage = "Đang tiếp tục quét (${collectedChapters.size}/${cfg.targetCount} ${cfg.unit.label})…"
            )
        }
        val st = _state.value
        WdeScraperForegroundService.updateProgress(
            context = ctx,
            bookTitle = st.bookTitle,
            detail = "Đã tiếp tục quét sau khi xử lý sự cố…",
            chapterCount = st.scrapedChapterCount,
            targetCount = cfg.targetCount,
            unitLabel = cfg.unit.label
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
            val prevProbeHash = evaluateJsSuspend(wv, WdeDomExtractorJs.CONTENT_HASH_PROBE_JS).hashCode()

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
                // Cuộn lên đầu chương mới & tự quét lại ngay
                wv.evaluateJavascript("window.scrollTo(0, 0);", null)
                injectRealtimeObserverAndAutoNext(wv)
                scheduleRealtimeStoryDetection(delayMs = 260L)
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
     * Quét nhận diện truyện & danh sách chương theo thời gian thực trên WebView hiện tại.
     */
    fun triggerManualRealtimeDetection() {
        scheduleRealtimeStoryDetection(delayMs = 80L)
    }

    private fun scheduleRealtimeStoryDetection(delayMs: Long = 220L) {
        realtimeDetectJob?.cancel()
        realtimeDetectJob = engineScope.launch {
            if (delayMs > 0L) delay(delayMs)
            val wv = webView ?: return@launch
            val rawJson = evaluateJsSuspend(wv, WdeRealtimeDetectorJs.DETECT_STORY_AND_CHAPTERS_JS)
            val obj = parseJsonObject(rawJson) ?: return@launch
            val typeStr = obj.optString("pageType", "UNKNOWN")
            val pageType = when (typeStr) {
                "TOC" -> WdeDetectedPageType.TOC
                "CHAPTER" -> WdeDetectedPageType.CHAPTER
                else -> WdeDetectedPageType.UNKNOWN
            }
            val pageUrl = obj.optString("pageUrl").trim().ifBlank { wv.url.orEmpty() }
            if (pageType == WdeDetectedPageType.UNKNOWN) {
                _state.update { it.copy(detectedStory = null) }
                return@launch
            }
            val host = normalizeHost(pageUrl)
            val cleanTitle = WdeContentCleaner.cleanBookTitle(obj.optString("bookTitle"), host)
            val author = obj.optString("author").trim()
            val genre = obj.optString("genre").trim()
            val coverUrl = obj.optString("coverUrl").trim()
            val tocUrl = obj.optString("tocUrl").trim()
            val curChapTitle = obj.optString("currentChapterTitle").trim()
            val nextUrl = obj.optString("nextChapterUrl").trim()
            val prevUrl = obj.optString("prevChapterUrl").trim()
            val hasNextBtn = obj.optBoolean("hasNextButton", nextUrl.isNotEmpty())
            val hasPrevBtn = obj.optBoolean("hasPrevButton", prevUrl.isNotEmpty())

            val chapArr = obj.optJSONArray("chapters")
            val chapters = buildList {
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

            // Giữ lại thông tin tác giả/ảnh bìa/thể loại đã biết cùng tên miền nếu trang chương không ghi meta
            val prevDet = _state.value.detectedStory
            val sameBookHint = prevDet != null &&
                normalizeHost(prevDet.pageUrl) == host &&
                (prevDet.bookTitle.equals(cleanTitle, ignoreCase = true) ||
                    (tocUrl.isNotBlank() && normalizeUrlKey(prevDet.tocUrl) == normalizeUrlKey(tocUrl)))

            val merged = WdeDetectedStory(
                pageType = pageType,
                pageUrl = pageUrl,
                bookTitle = cleanTitle,
                author = author.ifBlank { if (sameBookHint) prevDet?.author.orEmpty() else "" },
                genre = genre.ifBlank { if (sameBookHint) prevDet?.genre.orEmpty() else "" },
                coverUrl = coverUrl.ifBlank { if (sameBookHint) prevDet?.coverUrl.orEmpty() else "" },
                tocUrl = tocUrl.ifBlank { if (sameBookHint) prevDet?.tocUrl.orEmpty() else "" },
                chapters = if (chapters.isNotEmpty()) chapters else if (sameBookHint) prevDet?.chapters.orEmpty() else emptyList(),
                currentChapterTitle = curChapTitle,
                nextChapterUrl = nextUrl,
                prevChapterUrl = prevUrl,
                hasNextButton = hasNextBtn,
                hasPrevButton = hasPrevBtn
            )

            _state.update { st ->
                st.copy(
                    detectedStory = merged,
                    bookTitle = if (st.phase == WdeScrapePhase.IDLE) merged.bookTitle else st.bookTitle,
                    bookAuthor = if (st.phase == WdeScrapePhase.IDLE && merged.author.isNotBlank()) merged.author else st.bookAuthor,
                    bookGenre = if (st.phase == WdeScrapePhase.IDLE && merged.genre.isNotBlank()) merged.genre else st.bookGenre,
                    bookCoverUrl = if (st.phase == WdeScrapePhase.IDLE && merged.coverUrl.isNotBlank()) merged.coverUrl else st.bookCoverUrl
                )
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
     * Gom chương gốc tốc độ cao (KHÔNG qua CleanBook PHẦN 3):
     * - Dùng chung User-Agent và Cookie của WebView.
     * - Hỗ trợ phạm vi: Tất cả chương, Từ chương X đến Y, hoặc 50 / 100 chương tiếp.
     * - Khi gom xong chuyển sang `WdeScrapePhase.READY_TO_SAVE` để mở bảng đặt Tên, Tác giả, Bìa & Lưu vào Thư viện.
     */
    fun startFastBatchCollect(
        context: Context,
        rangeConfig: WdeCollectRangeConfig
    ) {
        ensureInitialized(context)
        val ctx = context.applicationContext
        val wv = obtainWebView(ctx)
        val ua = wv.settings.userAgentString
            ?: "Mozilla/5.0 (Linux; Android 14; Mobile) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36"

        scrapeJob?.cancel()
        collectedChapters.clear()
        visitedUrls.clear()
        seenContentFingerprints.clear()
        lastAnalyzedUrlScraped = null
        lastMainFrameError = null

        val detected = _state.value.detectedStory
        val curUrl = wv.url.orEmpty().ifBlank { _state.value.currentUrl }
        val host = normalizeHost(curUrl)
        val initTitle = detected?.bookTitle?.ifBlank { null }
            ?: WdeContentCleaner.cleanBookTitle(wv.title.orEmpty(), host)
        val initAuthor = detected?.author?.ifBlank { null }
            ?: if (host.isNotBlank()) "Web • $host" else "Sưu tầm Web"
        val initGenre = detected?.genre.orEmpty()
        val initCoverUrl = detected?.coverUrl.orEmpty()

        _state.update {
            it.copy(
                phase = WdeScrapePhase.RUNNING,
                isRunningInBackground = false,
                bookTitle = initTitle,
                bookAuthor = initAuthor,
                bookGenre = initGenre,
                bookCoverUrl = initCoverUrl,
                scrapedChapterCount = 0,
                collectTotalTarget = 0,
                scrapedChaptersPreview = emptyList(),
                lastChapterTitle = "",
                statusMessage = "Đang chuẩn bị gom chương gốc (không qua CleanBook)…",
                obstacleReason = null,
                completedBookId = null,
                completedBookTitle = null,
                completedChapterCount = 0,
                errorMessage = null
            )
        }

        WdeScraperForegroundService.updateProgress(
            context = ctx,
            bookTitle = initTitle,
            detail = "Đang gom chương gốc tốc độ cao…",
            chapterCount = 0
        )

        scrapeJob = engineScope.launch {
            try {
                var effectiveStory = detected
                var tocLinks: List<WdeChapterLink> = effectiveStory?.chapters.orEmpty()

                // Nếu đang ở trang Đọc chương mà chưa có danh sách link mục lục nhưng có tocUrl -> tải nhanh trang Mục lục để lấy metadata/list
                if (tocLinks.isEmpty() && !effectiveStory?.tocUrl.isNullOrBlank() &&
                    (rangeConfig.mode == WdeCollectRangeMode.ALL || rangeConfig.mode == WdeCollectRangeMode.CUSTOM_RANGE)
                ) {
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
                                bookTitle = fetchedToc.bookTitle.ifBlank { st.bookTitle },
                                bookAuthor = fetchedToc.author.ifBlank { st.bookAuthor },
                                bookGenre = fetchedToc.genre.ifBlank { st.bookGenre },
                                bookCoverUrl = fetchedToc.coverUrl.ifBlank { st.bookCoverUrl }
                            )
                        }
                    }
                }

                // Xác định chỉ mục bắt đầu nếu người dùng đang đứng ở giữa 1 chương và chọn 50/100 chương tiếp
                val curNorm = normalizeUrlKey(curUrl)
                val currentChapterIdxInToc = if (tocLinks.isNotEmpty()) {
                    tocLinks.indexOfFirst { normalizeUrlKey(it.url) == curNorm }.coerceAtLeast(0)
                } else {
                    0
                }

                if (tocLinks.isNotEmpty()) {
                    val targetLinks = WdeCollectRangeConfig.sliceChapterLinks(
                        links = tocLinks,
                        config = rangeConfig,
                        startOffsetIndex = currentChapterIdxInToc
                    ).take(MAX_CHAPTERS_SAFETY)

                    _state.update {
                        it.copy(
                            collectTotalTarget = targetLinks.size,
                            statusMessage = "Đang gom nhanh 0/${targetLinks.size} chương gốc…"
                        )
                    }

                    var refererUrl = effectiveStory?.pageUrl?.ifBlank { curUrl } ?: curUrl
                    var consecutiveHttpFailures = 0

                    for ((idx, link) in targetLinks.withIndex()) {
                        val chapNum = idx + 1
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
                            appendCollectedChapter(
                                ctx = ctx,
                                sourceUrl = link.url,
                                title = extracted.title.ifBlank { link.title },
                                paragraphs = extracted.paragraphs,
                                totalTarget = targetLinks.size
                            )
                        } else {
                            consecutiveHttpFailures++
                            val errMsg = res.exceptionOrNull()?.message.orEmpty()
                            // Nếu trang web chặn HTTP (Cloudflare / JS-only) ngay từ đầu -> mở link đầu tiên trên WebView & chuyển sang quét WebView
                            if (consecutiveHttpFailures >= 2 && collectedChapters.isEmpty()) {
                                _state.update {
                                    it.copy(statusMessage = "Trang yêu cầu chạy JS trình duyệt, đang chuyển sang gom qua WebView…")
                                }
                                wv.loadUrl(link.url)
                                launchScrapeLoop(ctx, maxChapterLimit = targetLinks.size, openSaveDialogWhenDone = true)
                                return@launch
                            }
                            if (errMsg == "CLOUDFLARE_CHALLENGE") {
                                pauseForObstacle(ctx, "Trang web yêu cầu xác minh trình duyệt (Cloudflare). Vui lòng xác minh rồi bấm Tiếp tục hoặc Lưu lại.")
                                return@launch
                            }
                        }
                        delay(110L)
                    }
                } else {
                    // Chế độ bám chuỗi nút "Chương sau" trực tiếp từ trang Đọc chương hiện tại
                    val maxCount = when (rangeConfig.mode) {
                        WdeCollectRangeMode.NEXT_50 -> 50
                        WdeCollectRangeMode.NEXT_100 -> 100
                        WdeCollectRangeMode.CUSTOM_RANGE -> (rangeConfig.toChapter - rangeConfig.fromChapter + 1).coerceIn(1, MAX_CHAPTERS_SAFETY)
                        WdeCollectRangeMode.ALL -> MAX_CHAPTERS_SAFETY
                    }
                    _state.update {
                        it.copy(
                            collectTotalTarget = if (rangeConfig.mode == WdeCollectRangeMode.ALL) 0 else maxCount,
                            statusMessage = "Đang trích xuất chương hiện tại & tải nhanh các chương tiếp…"
                        )
                    }

                    // 1. Lấy chương đầu tiên ngay từ DOM hiện tại trên WebView
                    val domRaw = evaluateJsSuspend(wv, WdeDomExtractorJs.ANALYZE_AND_EXTRACT_JS)
                    val domObj = parseJsonObject(domRaw)
                    var nextUrlToFetch = ""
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
                        val firstChap = withContext(Dispatchers.Default) {
                            WdeContentCleaner.cleanExtractedChapter(
                                rawChapterTitle = domObj.optString("chapterTitle"),
                                rawContentHtml = domObj.optString("contentHtml"),
                                rawFallbackParagraphs = fallbackList,
                                chapterIndex = 1
                            )
                        }
                        if (firstChap.paragraphs.isNotEmpty()) {
                            appendCollectedChapter(
                                ctx = ctx,
                                sourceUrl = curUrl,
                                title = firstChap.title,
                                paragraphs = firstChap.paragraphs,
                                totalTarget = if (rangeConfig.mode == WdeCollectRangeMode.ALL) 0 else maxCount
                            )
                        }
                        nextUrlToFetch = domObj.optString("nextHref").trim()
                            .ifBlank { effectiveStory?.nextChapterUrl.orEmpty() }
                    } else {
                        nextUrlToFetch = curUrl
                    }

                    var refererUrl = curUrl
                    var guardSteps = 0
                    while (collectedChapters.size < maxCount && nextUrlToFetch.startsWith("http") && guardSteps < MAX_CHAPTERS_SAFETY) {
                        guardSteps++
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
                                totalTarget = if (rangeConfig.mode == WdeCollectRangeMode.ALL) 0 else maxCount
                            )
                            refererUrl = nextUrlToFetch
                            nextUrlToFetch = extracted.nextChapterUrl
                        } else {
                            // Nếu chương tiếp theo cần JS render -> bàn giao cho vòng quét WebView
                            if (collectedChapters.size < maxCount && collectedChapters.size <= 1) {
                                wv.loadUrl(nextUrlToFetch)
                                launchScrapeLoop(ctx, maxChapterLimit = maxCount, openSaveDialogWhenDone = true)
                                return@launch
                            }
                            break
                        }
                        delay(110L)
                    }
                }

                WdeScraperForegroundService.stop(ctx)
                if (collectedChapters.isEmpty()) {
                    _state.update {
                        it.copy(
                            phase = WdeScrapePhase.ERROR,
                            isRunningInBackground = false,
                            errorMessage = "Không gom được nội dung chương nào từ trang này. Hãy mở đúng trang Mục lục hoặc trang Đọc chương rồi thử lại."
                        )
                    }
                } else {
                    _state.update {
                        it.copy(
                            phase = WdeScrapePhase.READY_TO_SAVE,
                            isRunningInBackground = false,
                            statusMessage = "Đã gom xong ${collectedChapters.size} chương gốc — sẵn sàng đặt tên & chọn bìa."
                        )
                    }
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                Log.e(TAG, "Fast batch collect failed", t)
                WdeScraperForegroundService.stop(ctx)
                if (collectedChapters.isNotEmpty()) {
                    _state.update {
                        it.copy(
                            phase = WdeScrapePhase.READY_TO_SAVE,
                            isRunningInBackground = false,
                            statusMessage = "Đã gom ${collectedChapters.size} chương — sẵn sàng lưu vào Thư viện."
                        )
                    }
                } else {
                    _state.update {
                        it.copy(
                            phase = WdeScrapePhase.ERROR,
                            isRunningInBackground = false,
                            errorMessage = "Lỗi gom chương: ${t.localizedMessage ?: "Không xác định"}"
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
                paragraphs = paragraphs
            )
        )
        val count = collectedChapters.size
        val progressLabel = if (totalTarget > 0) "Đã gom $count/$totalTarget chương • $cleanTitle" else "Đã gom $count chương • $cleanTitle"
        _state.update {
            it.copy(
                scrapedChapterCount = count,
                scrapedChaptersPreview = buildChapterSummaries(),
                lastChapterTitle = cleanTitle,
                statusMessage = progressLabel
            )
        }
        WdeScraperForegroundService.updateProgress(
            context = ctx,
            bookTitle = _state.value.bookTitle,
            detail = progressLabel,
            chapterCount = count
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

        if (collectedChapters.isEmpty()) {
            WdeScraperForegroundService.stop(ctx)
            _state.update {
                it.copy(
                    phase = WdeScrapePhase.IDLE,
                    isRunningInBackground = false,
                    statusMessage = "Chưa có chương nào để lưu.",
                    obstacleReason = null,
                    errorMessage = null
                )
            }
            return
        }

        val appendTarget = activeScanConfig.appendTarget
        if (appendTarget != null) {
            engineScope.launch {
                finalizeAppendToExistingBook(ctx = ctx, target = appendTarget, stoppedEarly = true)
            }
            return
        }

        WdeScraperForegroundService.stop(ctx)
        _state.update {
            it.copy(
                phase = WdeScrapePhase.READY_TO_SAVE,
                isRunningInBackground = false,
                obstacleReason = null,
                errorMessage = null,
                statusMessage = "Đã gom ${collectedChapters.size} ${it.scanUnit.label} — đặt tên, chọn bìa và lưu vào Thư viện."
            )
        }
    }

    /**
     * Đóng bảng Lưu (giữ nguyên các chương đã gom trong bảng kết quả bên dưới để người dùng bấm Lưu lại sau).
     */
    fun dismissReadyToSaveDialog() {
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

        if (collectedChapters.isEmpty()) {
            WdeScraperForegroundService.stop(ctx)
            activeScanConfig = WdeScanConfig()
            _state.update {
                it.copy(
                    phase = WdeScrapePhase.IDLE,
                    isRunningInBackground = false,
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
        collectedChapters.clear()
        visitedUrls.clear()
        seenContentFingerprints.clear()
        lastAnalyzedUrlScraped = null
        lastMainFrameError = null
        activeScanConfig = WdeScanConfig()
        WdeScraperForegroundService.stop(ctx)
        _state.update {
            it.copy(
                phase = WdeScrapePhase.IDLE,
                isRunningInBackground = false,
                scrapedChapterCount = 0,
                collectTotalTarget = 0,
                scrapedChaptersPreview = emptyList(),
                lastChapterTitle = "",
                statusMessage = "",
                obstacleReason = null,
                errorMessage = null,
                appendTargetBookId = null,
                appendTargetBookTitle = null,
                appendExistingChapterCount = 0,
                completedAddedChapterCount = 0,
                isAppendCompleted = false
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
            try {
                while (collectedChapters.size < effectiveLimit) {
                    // 1. Đợi trang web tải xong & DOM ổn định
                    waitForPageSettled(maxWaitMs = 15_000L)

                    val mainErr = lastMainFrameError
                    if (!mainErr.isNullOrBlank()) {
                        pauseForObstacle(ctx, "$mainErr Vui lòng tải lại hoặc kiểm tra trang web rồi tiếp tục.")
                        return@launch
                    }

                    // 1b. Chỉ lướt xuống cuối trang ở chế độ Tự động / Bấm Chương sau (tránh làm lệch khung đọc sách lật trang)
                    if (turnMode != WdePageTurnMode.TAP_RIGHT_EDGE) {
                        _state.update {
                            it.copy(statusMessage = "Đang lướt trang & trích xuất ${unitLabel} ${collectedChapters.size + 1}/$effectiveLimit…")
                        }
                        scrollPageToBottomSmoothly(wv)
                    } else {
                        _state.update {
                            it.copy(statusMessage = "Đang đọc nội dung $unitLabel ${collectedChapters.size + 1}/$effectiveLimit…")
                        }
                        delay(260L)
                    }

                    // 2. Chạy bộ phân tích toàn bộ trang
                    val rawJson = evaluateJsSuspend(wv, WdeDomExtractorJs.ANALYZE_AND_EXTRACT_JS)
                    val parsed = parseJsonObject(rawJson)
                    if (parsed == null) {
                        pauseForObstacle(ctx, "Không đọc được cấu trúc trang web hiện tại.")
                        return@launch
                    }

                    val ok = parsed.optBoolean("ok", false)
                    val obstacle = parsed.optString("obstacle").trim()
                    if (!ok || obstacle.isNotEmpty()) {
                        pauseForObstacle(
                            ctx,
                            obstacle.ifBlank { "Trang web gặp sự cố cản trở quá trình quét." }
                        )
                        return@launch
                    }

                    val pageUrl = parsed.optString("url").trim().ifBlank { wv.url.orEmpty() }
                    val normalizedUrlKey = normalizeUrlKey(pageUrl)

                    val rawChapterTitle = parsed.optString("chapterTitle")
                    val rawContentHtml = parsed.optString("contentHtml")
                    val fallbackArr = parsed.optJSONArray("fallbackParagraphs")
                    val fallbackList = buildList {
                        if (fallbackArr != null) {
                            for (i in 0 until fallbackArr.length()) {
                                val s = fallbackArr.optString(i).trim()
                                if (s.isNotEmpty()) add(s)
                            }
                        }
                    }

                    val hasNextElement = parsed.optBoolean("hasNextElement", false)
                    val hasNextSelect = parsed.optBoolean("hasNextSelect", false)
                    val nextHref = parsed.optString("nextHref").trim()
                    val nextStrategy = parsed.optString("nextStrategy", "none")
                    val nextDisabled = parsed.optBoolean("nextDisabled", false)
                    val rightEdgeSafe = parsed.optBoolean("rightEdgeSafe", true)

                    // Trích xuất & kiểm tra trùng bằng dấu vân tay nội dung (hỗ trợ cả web lật trang cùng 1 URL)
                    val nextSeqNum = (appendTarget?.existingChapterCount ?: 0) + collectedChapters.size + 1
                    val cleaned = withContext(Dispatchers.Default) {
                        WdeContentCleaner.cleanExtractedChapter(
                            rawChapterTitle = rawChapterTitle,
                            rawContentHtml = rawContentHtml,
                            rawFallbackParagraphs = fallbackList,
                            chapterIndex = nextSeqNum
                        )
                    }

                    val totalChars = cleaned.paragraphs.sumOf { it.length }
                    val fingerprint = if (cleaned.paragraphs.isNotEmpty()) {
                        buildContentFingerprint(cleaned.paragraphs)
                    } else {
                        0
                    }
                    val alreadyScrapedSameContent = fingerprint != 0 && fingerprint in seenContentFingerprints

                    if (!alreadyScrapedSameContent) {
                        if (cleaned.paragraphs.isEmpty() || totalChars < 60) {
                            pauseForObstacle(
                                ctx,
                                "Không trích xuất được nội dung truyện sạch trên trang này (có thể đang bị che quảng cáo, yêu cầu đăng nhập hoặc tải lỗi)."
                            )
                            return@launch
                        }

                        seenContentFingerprints.add(fingerprint)
                        if (normalizedUrlKey.isNotEmpty()) {
                            visitedUrls.add(normalizedUrlKey)
                        }
                        lastAnalyzedUrlScraped = normalizedUrlKey

                        val currentBookTitle = _state.value.bookTitle
                        val detectedBookTitle = parsed.optString("bookTitle").trim()
                        val host = runCatching { Uri.parse(pageUrl).host.orEmpty() }.getOrDefault("")
                        val updatedBookTitle = if (appendTarget == null && collectedChapters.isEmpty() && currentBookTitle.startsWith("Truyện từ") && detectedBookTitle.isNotBlank()) {
                            WdeContentCleaner.cleanBookTitle(detectedBookTitle, host)
                        } else {
                            currentBookTitle
                        }

                        val resolvedChapterTitle = when {
                            collectedChapters.isNotEmpty() &&
                                collectedChapters.last().title.equals(cleaned.title, ignoreCase = true) ->
                                "${cleaned.title} (Trang ${collectedChapters.size + 1})"
                            cfg.unit == WdeScanUnit.PAGES && cleaned.title.startsWith("Chương ") && rawChapterTitle.isBlank() ->
                                "Trang $nextSeqNum"
                            else -> cleaned.title
                        }

                        collectedChapters.add(
                            WdeScrapedChapter(
                                index = collectedChapters.size,
                                sourceUrl = pageUrl,
                                title = resolvedChapterTitle,
                                paragraphs = cleaned.paragraphs
                            )
                        )

                        val count = collectedChapters.size
                        val statusMsg = "Đã quét $count/$effectiveLimit $unitLabel • $resolvedChapterTitle"
                        val summariesSnapshot = buildChapterSummaries()
                        _state.update {
                            it.copy(
                                bookTitle = updatedBookTitle,
                                scrapedChapterCount = count,
                                scrapedChaptersPreview = summariesSnapshot,
                                lastChapterTitle = resolvedChapterTitle,
                                statusMessage = statusMsg
                            )
                        }
                        WdeScraperForegroundService.updateProgress(
                            context = ctx,
                            bookTitle = updatedBookTitle,
                            detail = resolvedChapterTitle,
                            chapterCount = count,
                            targetCount = effectiveLimit,
                            unitLabel = unitLabel
                        )
                    }

                    // Đạt đúng giới hạn số Chương / số Trang người dùng nhập -> dừng ngay lập tức không lật dư!
                    if (collectedChapters.size >= effectiveLimit) {
                        break
                    }

                    // 3. Chuyển sang chương/trang tiếp theo đúng theo Kiểu lật trang đã chọn
                    val prevSeq = pageLoadSequence
                    val prevUrl = pageUrl
                    val prevProbeHash = evaluateJsSuspend(wv, WdeDomExtractorJs.CONTENT_HASH_PROBE_JS).hashCode()

                    val hasValidNextHref = nextHref.isNotBlank() &&
                        normalizeUrlKey(nextHref) != normalizedUrlKey &&
                        normalizeUrlKey(nextHref) !in visitedUrls

                    var advanced = false
                    var customTargetDisabled = false
                    lastMainFrameError = null

                    when (turnMode) {
                        WdePageTurnMode.TAP_RIGHT_EDGE -> {
                            _state.update {
                                it.copy(statusMessage = "Chạm cạnh phải chuyển sang $unitLabel ${collectedChapters.size + 1}/$effectiveLimit…")
                            }
                            performRightEdgeTap(wv)
                            advanced = waitForNavigationOrDomChange(
                                wv = wv,
                                prevSeq = prevSeq,
                                prevUrl = prevUrl,
                                prevProbeHash = prevProbeHash,
                                timeoutMs = 3_600L
                            )
                            if (!advanced && lastMainFrameError.isNullOrBlank()) {
                                evaluateJsSuspend(wv, WdeDomExtractorJs.tapAtPointJs(0.90f, 0.50f))
                                advanced = waitForNavigationOrDomChange(
                                    wv = wv,
                                    prevSeq = prevSeq,
                                    prevUrl = prevUrl,
                                    prevProbeHash = prevProbeHash,
                                    timeoutMs = 3_200L
                                )
                            }
                            if (!advanced && lastMainFrameError.isNullOrBlank()) {
                                evaluateJsSuspend(wv, WdeDomExtractorJs.PRESS_ARROW_RIGHT_JS)
                                advanced = waitForNavigationOrDomChange(
                                    wv = wv,
                                    prevSeq = prevSeq,
                                    prevUrl = prevUrl,
                                    prevProbeHash = prevProbeHash,
                                    timeoutMs = 2_800L
                                )
                            }
                            if (!advanced && lastMainFrameError.isNullOrBlank()) {
                                performLeftSwipe(wv)
                                advanced = waitForNavigationOrDomChange(
                                    wv = wv,
                                    prevSeq = prevSeq,
                                    prevUrl = prevUrl,
                                    prevProbeHash = prevProbeHash,
                                    timeoutMs = 3_000L
                                )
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
                                            timeoutMs = if (hasValidCustomHref) 5_500L else 9_000L
                                        )

                                        if (!advanced && lastMainFrameError.isNullOrBlank()) {
                                            performPointTap(wv, rectRelX, rectRelY)
                                            advanced = waitForNavigationOrDomChange(
                                                wv = wv,
                                                prevSeq = prevSeq,
                                                prevUrl = prevUrl,
                                                prevProbeHash = prevProbeHash,
                                                timeoutMs = 4_500L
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
                                            timeoutMs = 4_500L
                                        )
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

                                if (hasNextElement || hasNextSelect) {
                                    val clickResult = evaluateJsSuspend(wv, WdeDomExtractorJs.CLICK_NEXT_CHAPTER_JS)
                                    if (!clickResult.contains("NOT_FOUND") && !clickResult.contains("ERROR")) {
                                        advanced = waitForNavigationOrDomChange(
                                            wv = wv,
                                            prevSeq = prevSeq,
                                            prevUrl = prevUrl,
                                            prevProbeHash = prevProbeHash,
                                            timeoutMs = if (hasValidNextHref) 6_000L else 14_000L
                                        )
                                    }
                                }

                                if (!advanced && hasValidNextHref) {
                                    val refererHeaders = if (prevUrl.startsWith("http")) {
                                        mapOf("Referer" to prevUrl)
                                    } else {
                                        emptyMap()
                                    }
                                    if (refererHeaders.isNotEmpty()) {
                                        wv.loadUrl(nextHref, refererHeaders)
                                    } else {
                                        wv.loadUrl(nextHref)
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

                            // 3b. Ở chế độ AUTO: dự phòng chạm cạnh phải nếu không tìm thấy nút Chương sau
                            if (turnMode == WdePageTurnMode.AUTO &&
                                !advanced && !nextDisabled && !customTargetDisabled && rightEdgeSafe && lastMainFrameError.isNullOrBlank()
                            ) {
                                _state.update {
                                    it.copy(statusMessage = "Đang thử chạm cạnh phải màn hình để chuyển trang…")
                                }
                                performRightEdgeTap(wv)
                                advanced = waitForNavigationOrDomChange(
                                    wv = wv,
                                    prevSeq = prevSeq,
                                    prevUrl = prevUrl,
                                    prevProbeHash = prevProbeHash,
                                    timeoutMs = 3_800L
                                )
                            }

                            // 3c. Dự phòng phím mũi tên phải (ArrowRight)
                            if (!advanced && !nextDisabled && !customTargetDisabled && lastMainFrameError.isNullOrBlank()) {
                                evaluateJsSuspend(wv, WdeDomExtractorJs.PRESS_ARROW_RIGHT_JS)
                                advanced = waitForNavigationOrDomChange(
                                    wv = wv,
                                    prevSeq = prevSeq,
                                    prevUrl = prevUrl,
                                    prevProbeHash = prevProbeHash,
                                    timeoutMs = 3_000L
                                )
                            }

                            // 3d. Ở chế độ AUTO: dự phòng vuốt ngang sang trái
                            if (turnMode == WdePageTurnMode.AUTO &&
                                !advanced && !nextDisabled && !customTargetDisabled && rightEdgeSafe && lastMainFrameError.isNullOrBlank()
                            ) {
                                performLeftSwipe(wv)
                                advanced = waitForNavigationOrDomChange(
                                    wv = wv,
                                    prevSeq = prevSeq,
                                    prevUrl = prevUrl,
                                    prevProbeHash = prevProbeHash,
                                    timeoutMs = 3_200L
                                )
                            }
                        }
                    }

                    if (!advanced) {
                        if (!lastMainFrameError.isNullOrBlank()) {
                            pauseForObstacle(ctx, lastMainFrameError!!)
                            return@launch
                        }
                        val hadNoNextAtAll = !hasValidNextHref && !hasNextElement && !hasNextSelect
                        if (nextDisabled || customTargetDisabled || (hadNoNextAtAll && collectedChapters.size >= 2)) {
                            break
                        } else {
                            pauseForObstacle(
                                ctx,
                                "Chưa tự chuyển được sang $unitLabel tiếp theo. Bạn có thể chọn lại kiểu lật trang hoặc chỉ định điểm sang trang rồi tiếp tục."
                            )
                            return@launch
                        }
                    }

                    delay(650L)
                }

                // Kết thúc vòng lặp thành công:
                // - Nếu là phiên "Quét tiếp" -> tự động giải nén EPUB cũ, nối chương mới và lưu thẳng vào Thư viện!
                // - Nếu là phiên "Quét" mới -> mở hộp thoại đặt Tên sách, Tác giả, Thể loại & Chọn bìa!
                if (appendTarget != null) {
                    finalizeAppendToExistingBook(ctx = ctx, target = appendTarget, stoppedEarly = false)
                } else if (openSaveDialogWhenDone) {
                    WdeScraperForegroundService.stop(ctx)
                    _state.update {
                        it.copy(
                            phase = WdeScrapePhase.READY_TO_SAVE,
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
        val count = collectedChapters.size
        _state.update {
            it.copy(
                phase = WdeScrapePhase.PAUSED_OBSTACLE,
                obstacleReason = reason,
                statusMessage = "Tạm dừng: $reason"
            )
        }
        WdeScraperForegroundService.notifyObstacle(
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
        if (chaptersSnapshot.isEmpty()) {
            WdeScraperForegroundService.stop(ctx)
            _state.update {
                it.copy(
                    phase = WdeScrapePhase.IDLE,
                    isRunningInBackground = false,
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
        WdeScraperForegroundService.updateProgress(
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
                        val bmp = com.example.ui.components.BookCoverGenerator.renderCoverBitmap(
                            template = coverChoice.template,
                            title = currentTitle,
                            author = currentAuthor,
                            genre = currentGenre,
                            widthPx = 480,
                            heightPx = 700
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

                val epubDir = File(ctx.filesDir, "wde_epubs").apply { mkdirs() }
                val safeSlug = currentTitle
                    .replace(Regex("""[^\p{L}\d]+"""), "_")
                    .trim('_')
                    .take(48)
                    .ifBlank { "wde_book" }
                val epubFile = File(epubDir, "${safeSlug}_${System.currentTimeMillis()}.epub")

                // PHẦN 4: Đóng gói thành tệp .epub chuẩn (không qua CleanBook PHẦN 3)
                WdeEpubBuilder.buildEpub(
                    outputFile = epubFile,
                    bookTitle = currentTitle,
                    author = currentAuthor,
                    chapters = chaptersSnapshot,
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
            activeScanConfig = WdeScanConfig()

            val doneMsg = if (stoppedEarly) {
                "Đã dừng & lưu \"${book.title}\" (${chaptersSnapshot.size} chương) vào Thư viện."
            } else {
                "Đã lưu \"${book.title}\" (${chaptersSnapshot.size} chương) vào Thư viện sách."
            }
            _state.update {
                it.copy(
                    phase = WdeScrapePhase.COMPLETED,
                    isRunningInBackground = false,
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
                    errorMessage = null
                )
            }
            _libraryUpdatedEvents.tryEmit(book.id)

            WdeScraperForegroundService.notifyCompleted(
                context = ctx,
                bookId = book.id,
                bookTitle = book.title,
                chapterCount = book.chapterCount,
                isAppend = false
            )
        }.onFailure { err ->
            Log.e(TAG, "Failed to package WDE EPUB", err)
            WdeScraperForegroundService.stop(ctx)
            _state.update {
                it.copy(
                    phase = WdeScrapePhase.ERROR,
                    isRunningInBackground = false,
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
        if (chaptersSnapshot.isEmpty()) {
            WdeScraperForegroundService.stop(ctx)
            activeScanConfig = WdeScanConfig()
            _state.update {
                it.copy(
                    phase = WdeScrapePhase.IDLE,
                    isRunningInBackground = false,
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
        WdeScraperForegroundService.updateProgress(
            context = ctx,
            bookTitle = target.bookTitle,
            detail = "Đang gộp ${chaptersSnapshot.size} $unitLabel mới vào tệp EPUB…",
            chapterCount = chaptersSnapshot.size,
            targetCount = chaptersSnapshot.size,
            unitLabel = unitLabel
        )

        val result = withContext(Dispatchers.IO) {
            LibraryManager(ctx).appendScrapedChaptersToExistingBook(
                bookId = target.bookId,
                newChapters = chaptersSnapshot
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
            saveRecentBookRecord(ctx, record)
            activeScanConfig = WdeScanConfig()

            val added = chaptersSnapshot.size
            val doneMsg = "Đã gộp thêm $added $unitLabel mới vào \"${updatedBook.title}\" (tổng ${updatedBook.chapterCount} chương)."
            _state.update {
                it.copy(
                    phase = WdeScrapePhase.COMPLETED,
                    isRunningInBackground = false,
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
                    errorMessage = null
                )
            }
            _libraryUpdatedEvents.tryEmit(updatedBook.id)

            WdeScraperForegroundService.notifyCompleted(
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
            WdeScraperForegroundService.stop(ctx)
            _state.update {
                it.copy(
                    phase = WdeScrapePhase.ERROR,
                    isRunningInBackground = false,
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
     * Thực hiện chạm thật vào cạnh phải màn hình WebView (92% chiều rộng, 50% chiều cao)
     * bằng Android MotionEvent (khi đang hiển thị) kết hợp sự kiện chạm JS (hỗ trợ cả khi chạy ẩn).
     */
    private suspend fun performRightEdgeTap(wv: WebView) {
        performPointTap(wv, 0.92f, 0.50f)
    }

    /**
     * Thực hiện chạm vào tọa độ tương đối (relX, relY) trên WebView bằng MotionEvent khi đang mở
     * hoặc JS click tổng hợp khi WebView đang thu nhỏ chạy ẩn dưới nền.
     */
    private suspend fun performPointTap(wv: WebView, relX: Float, relY: Float) {
        val cx = relX.coerceIn(0.02f, 0.98f)
        val cy = relY.coerceIn(0.02f, 0.98f)
        val w = wv.width
        val h = wv.height
        if (w >= 48 && h >= 48) {
            val tapX = w * cx
            val tapY = h * cy
            val downTime = SystemClock.uptimeMillis()
            val downEv = MotionEvent.obtain(downTime, downTime, MotionEvent.ACTION_DOWN, tapX, tapY, 0)
            wv.dispatchTouchEvent(downEv)
            downEv.recycle()

            delay(55L)

            val upTime = SystemClock.uptimeMillis()
            val upEv = MotionEvent.obtain(downTime, upTime, MotionEvent.ACTION_UP, tapX, tapY, 0)
            wv.dispatchTouchEvent(upEv)
            upEv.recycle()
        } else {
            evaluateJsSuspend(wv, WdeDomExtractorJs.tapAtPointJs(cx, cy))
        }
    }

    private suspend fun performLeftSwipe(wv: WebView) {
        val w = wv.width
        val h = wv.height
        if (w < 80 || h < 80) return
        val startX = w * 0.85f
        val endX = w * 0.18f
        val y = h * 0.50f
        val downTime = SystemClock.uptimeMillis()
        val downEv = MotionEvent.obtain(downTime, downTime, MotionEvent.ACTION_DOWN, startX, y, 0)
        wv.dispatchTouchEvent(downEv)
        downEv.recycle()

        val steps = 6
        for (s in 1..steps) {
            delay(28L)
            val frac = s / steps.toFloat()
            val curX = startX + (endX - startX) * frac
            val moveEv = MotionEvent.obtain(downTime, SystemClock.uptimeMillis(), MotionEvent.ACTION_MOVE, curX, y, 0)
            wv.dispatchTouchEvent(moveEv)
            moveEv.recycle()
        }
        delay(20L)
        val upEv = MotionEvent.obtain(downTime, SystemClock.uptimeMillis(), MotionEvent.ACTION_UP, endX, y, 0)
        wv.dispatchTouchEvent(upEv)
        upEv.recycle()
    }

    private suspend fun waitForPageSettled(maxWaitMs: Long) {
        val start = System.currentTimeMillis()
        while (isPageCurrentlyLoading && System.currentTimeMillis() - start < maxWaitMs) {
            delay(200L)
        }
        // Chờ thêm 500ms để các script render nội dung trên trang chạy xong
        delay(500L)
    }

    private suspend fun waitForNavigationOrDomChange(
        wv: WebView,
        prevSeq: Long,
        prevUrl: String,
        prevProbeHash: Int,
        timeoutMs: Long
    ): Boolean {
        val start = System.currentTimeMillis()
        while (System.currentTimeMillis() - start < timeoutMs) {
            if (!lastMainFrameError.isNullOrBlank()) return false
            if (pageLoadSequence > prevSeq && !isPageCurrentlyLoading) {
                return true
            }
            val nowUrl = wv.url.orEmpty()
            if (nowUrl.isNotBlank() && nowUrl != prevUrl) {
                if (!isPageCurrentlyLoading) {
                    delay(450L)
                    return true
                }
            }
            // Kiểm tra trường hợp SPA/AJAX hoặc web đọc truyện lật trang tại chỗ (cùng URL nhưng nội dung đã đổi!)
            if (System.currentTimeMillis() - start >= 500L && !isPageCurrentlyLoading) {
                val probe = evaluateJsSuspend(wv, WdeDomExtractorJs.CONTENT_HASH_PROBE_JS)
                if (probe.length > 24 && probe.hashCode() != prevProbeHash) {
                    delay(350L)
                    return true
                }
            }
            delay(220L)
        }
        if (pageLoadSequence > prevSeq || (wv.url.orEmpty().isNotBlank() && wv.url.orEmpty() != prevUrl)) {
            return true
        }
        val finalProbe = evaluateJsSuspend(wv, WdeDomExtractorJs.CONTENT_HASH_PROBE_JS)
        return finalProbe.length > 40 && finalProbe.hashCode() != prevProbeHash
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
        val sample = paragraphs.take(4).joinToString("|").take(400)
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
        customNextTargetsByHost.clear()
        customNextTargetsByHost.putAll(parseCustomNextTargets(customTargetsJson))
        val hostKey = normalizeHost(lastUrl)
        _state.update {
            it.copy(
                currentUrl = lastUrl,
                currentHost = hostKey,
                savedNextTargetForHost = customNextTargetsByHost[hostKey],
                recentBooks = recentList,
                autoNextChapterEnabled = autoNextEnabled
            )
        }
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

    private fun saveRecentBookRecord(ctx: Context, record: WdeRecentBookRecord) {
        val updated = (listOf(record) + _state.value.recentBooks.filterNot { it.bookId == record.bookId })
            .take(15)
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

    private fun parseRecentBooks(json: String): List<WdeRecentBookRecord> {
        if (json.isBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(json)
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val id = obj.optString("bookId").trim()
                    val title = obj.optString("title").trim()
                    if (id.isNotEmpty() && title.isNotEmpty()) {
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
