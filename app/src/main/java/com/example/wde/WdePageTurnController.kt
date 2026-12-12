package com.example.wde

import android.os.SystemClock
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import android.webkit.WebView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject
import org.json.JSONTokener
import kotlin.coroutines.resume
import kotlin.math.sin

/**
 * Hai chế độ chuyển trang tự động dành riêng cho chế độ Đọc trực tiếp WebView (Live Reader)
 * — dùng chung lõi điều khiển Native Android Touch với bộ máy quét WDE để không lặp code.
 */
enum class WdeLivePageTurnMode(
    val key: String,
    val label: String,
    val shortLabel: String,
    val description: String
) {
    /**
     * Chế độ 1 (mặc định cho sách lật trang):
     * Ưu tiên phím mũi tên phải (Zero-Touch ArrowRight) chờ 600ms; chỉ khi trang chưa đổi
     * mới vuốt cảm ứng an toàn trong vùng chữ giữa màn hình (72% → 28% ở 55% chiều cao, 300ms).
     */
    HORIZONTAL_SWIPE(
        key = "horizontal_swipe",
        label = "Vuốt ngang sang trang",
        shortLabel = "Vuốt ngang",
        description = "Ưu tiên phím ArrowRight (600ms) → vuốt an toàn 72% → 28% trong 300ms"
    ),

    /**
     * Chế độ 2 (cho truyện cuộn dọc):
     * Cuộn mượt xuống đáy khung đọc thực tế (window hoặc div overflow-y: auto/scroll),
     * rồi bấm nút chuyển chương theo ưu tiên: (a) nút khóa thủ công -> (b) Chương N+1 / số lớn nhất -> (c) từ khóa cuối trang.
     */
    VERTICAL_SCROLL_NEXT(
        key = "vertical_scroll_next",
        label = "Lướt xuống tìm nút chương",
        shortLabel = "Tìm nút chương",
        description = "Cuộn xuống đáy trang và tự bấm nút chuyển chương"
    )
}

/**
 * Vùng hiển thị tương đối (0..1) của thẻ `<iframe>` đang hoạt động mới nhất trên trang đọc.
 */
data class ActiveIframeBounds(
    val relLeft: Float,
    val relTop: Float,
    val relRight: Float,
    val relBottom: Float,
    val sameOrigin: Boolean,
    val iframeCount: Int
)

/**
 * Bộ điều khiển chuyển trang WebView dùng chung cho cả WdeScraperEngine và WdeLiveReaderEngine:
 * - Ưu tiên thao tác vuốt cảm ứng gốc của Android (`MotionEvent` `TOOL_TYPE_FINGER` + `SOURCE_TOUCHSCREEN`)
 *   trực tiếp lên `WebView` để tạo sự kiện chạm tin cậy (`isTrusted = true`), chống web chặn vuốt JS.
 * - Giữ phím `ArrowRight` gốc (`KeyEvent.KEYCODE_DPAD_RIGHT` + JS `ArrowRight`) làm dự phòng.
 * - Tự động quét và gắn lại tham chiếu tới thẻ `<iframe>` đang hiển thị mới nhất sau mỗi lần chuyển chương/trang.
 */
object WdePageTurnController {

    /**
     * Quét và gắn lại tham chiếu tới thẻ `<iframe>` đang hiển thị lớn nhất/mới nhất trên trang web
     * (sau mỗi lần chuyển chương hoặc khi DOM thay đổi lớn).
     */
    suspend fun rebindActiveIframe(webView: WebView): ActiveIframeBounds? = withContext(Dispatchers.Main) {
        val raw = evaluateJsSuspend(webView, WdeDomExtractorJs.REBIND_ACTIVE_IFRAME_JS)
        val obj = parseJsonObject(raw) ?: return@withContext null
        if (!obj.optBoolean("found", false)) return@withContext null
        val left = obj.optDouble("relLeft", 0.0).toFloat().coerceIn(0f, 0.9f)
        val top = obj.optDouble("relTop", 0.0).toFloat().coerceIn(0f, 0.9f)
        val right = obj.optDouble("relRight", 1.0).toFloat().coerceIn(left + 0.1f, 1f)
        val bottom = obj.optDouble("relBottom", 1.0).toFloat().coerceIn(top + 0.1f, 1f)
        ActiveIframeBounds(
            relLeft = left,
            relTop = top,
            relRight = right,
            relBottom = bottom,
            sameOrigin = obj.optBoolean("sameOrigin", false),
            iframeCount = obj.optInt("iframeCount", 1)
        )
    }

    /**
     * Tọa độ vuốt an toàn đã kiểm tra `elementFromPoint` (tránh `<button>`, `<a>`, `<svg>`, `<header>`, `<footer>`, thanh công cụ nổi).
     */
    private data class SafeSwipePlan(
        val startRelX: Float = 0.72f,
        val endRelX: Float = 0.28f,
        val relY: Float = 0.55f
    )

    private suspend fun computeSafeSwipePlan(webView: WebView): SafeSwipePlan = withContext(Dispatchers.Main) {
        val raw = evaluateJsSuspend(webView, WdeDomExtractorJs.COMPUTE_SAFE_SWIPE_COORDS_JS)
        val obj = parseJsonObject(raw) ?: return@withContext SafeSwipePlan()
        SafeSwipePlan(
            startRelX = obj.optDouble("startRelX", 0.72).toFloat().coerceIn(0.16f, 0.80f),
            endRelX = obj.optDouble("endRelX", 0.28).toFloat().coerceIn(0.16f, 0.80f),
            relY = obj.optDouble("relY", 0.55).toFloat().coerceIn(0.20f, 0.80f)
        )
    }

    /**
     * Dự phòng vuốt ngang an toàn chống nhận nhầm thành Tap mở menu:
     * - Thu hẹp vùng vuốt vào vùng chữ giữa màn hình: `72% -> 28%` chiều rộng, tại `55%` chiều cao
     *   (tránh xa vùng 20% sát mép trên, mép dưới và hai cạnh bên nơi đặt icon).
     * - Trước khi bắt đầu vuốt, chạy `elementFromPoint` kiểm tra nếu đang đè lên `<button>`, `<a>`, `<svg>`,
     *   `<header>`, `<footer>` hoặc thanh công cụ nổi -> tự động dịch điểm xuất phát vào tâm khung văn bản.
     * - Kéo 8 bước mượt trong đúng `300ms` với quãng đường tối thiểu `160px`, KHÔNG phát sự kiện `click`.
     */
    suspend fun dispatchSmoothHorizontalSwipe(
        webView: WebView,
        alsoDispatchJsTouch: Boolean = false,
        iframeBounds: ActiveIframeBounds? = null
    ) = withContext(Dispatchers.Main) {
        val w = webView.width
        val h = webView.height
        if (w < 80 || h < 80 || !webView.isAttachedToWindow) {
            // Dùng JS mô phỏng vuốt an toàn 72% -> 28% (8 bước touchmove trong 300ms, không click)
            evaluateJsSuspend(webView, WdeDomExtractorJs.SWIPE_RIGHT_TO_LEFT_JS)
            delay(320L)
            return@withContext
        }

        val safePlan = computeSafeSwipePlan(webView)
        val density = webView.resources?.displayMetrics?.density?.coerceAtLeast(1f) ?: 1f
        val minDragPx = (160f * density).coerceAtMost(w * 0.64f)

        var startX = (w * safePlan.startRelX).coerceIn(w * 0.20f, w * 0.80f)
        var endX = (w * safePlan.endRelX).coerceIn(w * 0.16f, w * 0.80f)
        if (startX - endX < minDragPx) {
            endX = startX - minDragPx
            if (endX < w * 0.16f) {
                endX = w * 0.16f
                startX = (endX + minDragPx).coerceAtMost(w * 0.80f)
            }
        }
        val baseY = (h * safePlan.relY).coerceIn(h * 0.20f, h * 0.80f)

        val steps = 8
        val stepDelayMs = 34L // 8 bước * 34ms + 28ms thả tay = đúng 300ms

        val pointerProps = arrayOf(
            MotionEvent.PointerProperties().apply {
                id = 0
                toolType = MotionEvent.TOOL_TYPE_FINGER
            }
        )
        val pointerCoords = arrayOf(
            MotionEvent.PointerCoords().apply {
                x = startX
                y = baseY
                pressure = 0.8f
                size = 0.2f
            }
        )

        val downTime = SystemClock.uptimeMillis()
        var finishedUp = false
        val downEv = MotionEvent.obtain(
            downTime,
            downTime,
            MotionEvent.ACTION_DOWN,
            1,
            pointerProps,
            pointerCoords,
            0,
            0,
            1f,
            1f,
            0,
            0,
            InputDevice.SOURCE_TOUCHSCREEN,
            0
        )
        webView.dispatchTouchEvent(downEv)
        downEv.recycle()

        try {
            for (s in 1..steps) {
                delay(stepDelayMs)
                val t = s / steps.toFloat()
                val eased = 1f - (1f - t) * (1f - t) * (1f - t) // Cubic ease-out tự nhiên như ngón tay thật
                pointerCoords[0].x = startX + (endX - startX) * eased
                pointerCoords[0].y = baseY + sin(t * Math.PI).toFloat() * 2.5f
                pointerCoords[0].pressure = 0.75f
                val moveEv = MotionEvent.obtain(
                    downTime,
                    SystemClock.uptimeMillis(),
                    MotionEvent.ACTION_MOVE,
                    1,
                    pointerProps,
                    pointerCoords,
                    0,
                    0,
                    1f,
                    1f,
                    0,
                    0,
                    InputDevice.SOURCE_TOUCHSCREEN,
                    0
                )
                webView.dispatchTouchEvent(moveEv)
                moveEv.recycle()
            }

            delay(28L)
            pointerCoords[0].x = endX
            pointerCoords[0].y = baseY
            pointerCoords[0].pressure = 0f
            val upEv = MotionEvent.obtain(
                downTime,
                SystemClock.uptimeMillis(),
                MotionEvent.ACTION_UP,
                1,
                pointerProps,
                pointerCoords,
                0,
                0,
                1f,
                1f,
                0,
                0,
                InputDevice.SOURCE_TOUCHSCREEN,
                0
            )
            webView.dispatchTouchEvent(upEv)
            upEv.recycle()
            finishedUp = true
        } finally {
            if (!finishedUp) {
                runCatching {
                    val cancelEv = MotionEvent.obtain(
                        downTime,
                        SystemClock.uptimeMillis(),
                        MotionEvent.ACTION_CANCEL,
                        1,
                        pointerProps,
                        pointerCoords,
                        0,
                        0,
                        1f,
                        1f,
                        0,
                        0,
                        InputDevice.SOURCE_TOUCHSCREEN,
                        0
                    )
                    webView.dispatchTouchEvent(cancelEv)
                    cancelEv.recycle()
                }
            }
        }

        if (alsoDispatchJsTouch) {
            evaluateJsSuspend(webView, WdeDomExtractorJs.SWIPE_RIGHT_TO_LEFT_JS)
        }
    }

    /**
     * Vuốt ngang ngược từ trái sang phải (`28% -> 72%` tại `55%` chiều cao trong `300ms`)
     * để lùi lại trang trước (khi chạm mốc chương N+1 hoặc đưa WebView về đúng `sourcePageIndex`).
     */
    suspend fun dispatchReverseHorizontalSwipe(
        webView: WebView
    ) = withContext(Dispatchers.Main) {
        val w = webView.width
        val h = webView.height
        if (w < 80 || h < 80 || !webView.isAttachedToWindow) {
            runCatching {
                val now = SystemClock.uptimeMillis()
                webView.dispatchKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_LEFT, 0))
                delay(35L)
                webView.dispatchKeyEvent(KeyEvent(now, now + 35L, KeyEvent.ACTION_UP, KeyEvent.KEYCODE_DPAD_LEFT, 0))
            }
            delay(280L)
            return@withContext
        }

        val safePlan = computeSafeSwipePlan(webView)
        val density = webView.resources?.displayMetrics?.density?.coerceAtLeast(1f) ?: 1f
        val minDragPx = (160f * density).coerceAtMost(w * 0.64f)

        var startX = (w * safePlan.endRelX).coerceIn(w * 0.16f, w * 0.80f)
        var endX = (w * safePlan.startRelX).coerceIn(w * 0.20f, w * 0.84f)
        if (endX - startX < minDragPx) {
            endX = startX + minDragPx
            if (endX > w * 0.84f) {
                endX = w * 0.84f
                startX = (endX - minDragPx).coerceAtLeast(w * 0.16f)
            }
        }
        val baseY = (h * safePlan.relY).coerceIn(h * 0.20f, h * 0.80f)

        val steps = 8
        val stepDelayMs = 34L

        val pointerProps = arrayOf(
            MotionEvent.PointerProperties().apply {
                id = 0
                toolType = MotionEvent.TOOL_TYPE_FINGER
            }
        )
        val pointerCoords = arrayOf(
            MotionEvent.PointerCoords().apply {
                x = startX
                y = baseY
                pressure = 0.8f
                size = 0.2f
            }
        )

        val downTime = SystemClock.uptimeMillis()
        var finishedUp = false
        val downEv = MotionEvent.obtain(
            downTime,
            downTime,
            MotionEvent.ACTION_DOWN,
            1,
            pointerProps,
            pointerCoords,
            0,
            0,
            1f,
            1f,
            0,
            0,
            InputDevice.SOURCE_TOUCHSCREEN,
            0
        )
        webView.dispatchTouchEvent(downEv)
        downEv.recycle()

        try {
            for (s in 1..steps) {
                delay(stepDelayMs)
                val t = s / steps.toFloat()
                val eased = 1f - (1f - t) * (1f - t) * (1f - t)
                pointerCoords[0].x = startX + (endX - startX) * eased
                pointerCoords[0].y = baseY + sin(t * Math.PI).toFloat() * 2.5f
                pointerCoords[0].pressure = 0.75f
                val moveEv = MotionEvent.obtain(
                    downTime,
                    SystemClock.uptimeMillis(),
                    MotionEvent.ACTION_MOVE,
                    1,
                    pointerProps,
                    pointerCoords,
                    0,
                    0,
                    1f,
                    1f,
                    0,
                    0,
                    InputDevice.SOURCE_TOUCHSCREEN,
                    0
                )
                webView.dispatchTouchEvent(moveEv)
                moveEv.recycle()
            }

            delay(28L)
            pointerCoords[0].x = endX
            pointerCoords[0].y = baseY
            pointerCoords[0].pressure = 0f
            val upEv = MotionEvent.obtain(
                downTime,
                SystemClock.uptimeMillis(),
                MotionEvent.ACTION_UP,
                1,
                pointerProps,
                pointerCoords,
                0,
                0,
                1f,
                1f,
                0,
                0,
                InputDevice.SOURCE_TOUCHSCREEN,
                0
            )
            webView.dispatchTouchEvent(upEv)
            upEv.recycle()
            finishedUp = true
        } finally {
            if (!finishedUp) {
                runCatching {
                    val cancelEv = MotionEvent.obtain(
                        downTime,
                        SystemClock.uptimeMillis(),
                        MotionEvent.ACTION_CANCEL,
                        1,
                        pointerProps,
                        pointerCoords,
                        0,
                        0,
                        1f,
                        1f,
                        0,
                        0,
                        InputDevice.SOURCE_TOUCHSCREEN,
                        0
                    )
                    webView.dispatchTouchEvent(cancelEv)
                    cancelEv.recycle()
                }
            }
        }
    }

    /**
     * Ưu tiên phím mũi tên phải (Zero-Touch ArrowRight):
     * - Chỉ gửi sự kiện bàn phím `ArrowRight` vào `window`, `document` và bên trong `<iframe>` đang hiển thị
     *   mà KHÔNG chạm vào màn hình (không bao giờ đụng nhầm icon hay thanh công cụ).
     * - Nếu `<iframe>` là cross-origin (JS không chạm vào được bên trong) thì bổ sung `KeyEvent.KEYCODE_DPAD_RIGHT` gốc.
     */
    suspend fun dispatchZeroTouchArrowRight(
        webView: WebView,
        iframeBounds: ActiveIframeBounds? = null
    ) = withContext(Dispatchers.Main) {
        evaluateJsSuspend(webView, WdeDomExtractorJs.PRESS_ARROW_RIGHT_JS)
        if (iframeBounds != null && !iframeBounds.sameOrigin) {
            runCatching {
                val now = SystemClock.uptimeMillis()
                val down = KeyEvent(now, now, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_RIGHT, 0)
                val up = KeyEvent(now, now + 35L, KeyEvent.ACTION_UP, KeyEvent.KEYCODE_DPAD_RIGHT, 0)
                webView.dispatchKeyEvent(down)
                delay(35L)
                webView.dispatchKeyEvent(up)
            }
        }
    }

    /**
     * Dự phòng phím mũi tên phải (ArrowRight) — tương thích với các lời gọi cũ.
     */
    suspend fun dispatchArrowRightFallback(webView: WebView) = withContext(Dispatchers.Main) {
        val activeIframe = rebindActiveIframe(webView)
        dispatchZeroTouchArrowRight(webView, activeIframe)
    }

    /**
     * Thực hiện chuyển trang an toàn cho Chế độ 1 (Zero-Touch ArrowRight trước -> Vuốt an toàn sau):
     * 1. Quét & gắn tham chiếu `<iframe>` đang hiển thị mới nhất.
     * 2. Gửi CHỈ phím mũi tên phải `ArrowRight` (vào `window`, `document` và `<iframe>` đang hiển thị) — KHÔNG chạm màn hình.
     * 3. Chờ đủ `600ms` rồi kiểm tra nội dung trang đã đổi chưa.
     * 4. CHỈ KHI sau `600ms` nội dung trang vẫn chưa đổi -> mới thực hiện thao tác vuốt cảm ứng an toàn dự phòng
     *    (`72% -> 28%` tại `55%` chiều cao, kiểm tra `elementFromPoint`, tối thiểu `160px` trong `300ms`, không phát `click`).
     */
    suspend fun performHorizontalSwipePageTurn(
        webView: WebView,
        withArrowRightFallback: Boolean = true
    ): String = withContext(Dispatchers.Main) {
        val activeIframe = rebindActiveIframe(webView)
        val beforeProbe = evaluateJsSuspend(webView, WdeDomExtractorJs.CONTENT_HASH_PROBE_JS)

        // Bước 1: Zero-Touch ArrowRight (không chạm màn hình)
        if (withArrowRightFallback) {
            dispatchZeroTouchArrowRight(webView, activeIframe)
            delay(600L)
            rebindActiveIframe(webView)
            val afterKeyProbe = evaluateJsSuspend(webView, WdeDomExtractorJs.CONTENT_HASH_PROBE_JS)
            if (afterKeyProbe.isNotBlank() && beforeProbe.isNotBlank() && afterKeyProbe != beforeProbe) {
                return@withContext "ZERO_TOUCH_ARROW_RIGHT"
            }
        }

        // Bước 2: Sau 600ms nội dung chưa đổi -> mới thực hiện vuốt cảm ứng an toàn (72% -> 28% tại 55%, >=160px, 300ms)
        dispatchSmoothHorizontalSwipe(
            webView = webView,
            alsoDispatchJsTouch = false,
            iframeBounds = activeIframe
        )
        delay(220L)
        rebindActiveIframe(webView)
        "SAFE_SWIPE_72_28_FALLBACK"
    }

    /**
     * Chế độ 2: Cuộn mượt xuống đáy khung đọc thực tế rồi kích hoạt nút sang chương theo thứ tự ưu tiên:
     * (a) nút người dùng khóa thủ công (`customTarget`),
     * (b) link có số chương kế tiếp `Chương N + 1` hoặc số chương lớn nhất ở cuối trang,
     * (c) từ khóa chuyển chương ("Chương sau", "Chương tiếp", "Tiếp theo", "Next", "»", "→") gần đáy trang nhất.
     * Sau khi bấm chuyển chương sẽ tự quét và gắn lại tham chiếu `<iframe>` mới nhất.
     */
    suspend fun performVerticalScrollNextChapter(
        webView: WebView,
        customTarget: WdeCustomNextTarget?
    ): String = withContext(Dispatchers.Main) {
        rebindActiveIframe(webView)
        // Bước 1: Cuộn mượt xuống đáy khung đọc thực tế (window hoặc div overflow-y: auto/scroll)
        evaluateJsSuspend(webView, WdeDomExtractorJs.SMOOTH_SCROLL_TO_BOTTOM_JS)
        delay(420L)

        // Bước 2 (a): Ưu tiên nút chuyển chương do người dùng đã chạm khóa thủ công
        if (customTarget != null) {
            val customRaw = evaluateJsSuspend(webView, WdeDomExtractorJs.buildClickCustomNextTargetJs(customTarget))
            val customObj = parseJsonObject(customRaw)
            val status = customObj?.optString("status").orEmpty()
            if (status == "CLICKED") {
                delay(260L)
                rebindActiveIframe(webView)
                return@withContext "CUSTOM_TARGET_CLICKED"
            }
        }

        // Bước 2 (b) & (c): Tự tìm Chương N+1 / số chương lớn nhất cuối trang -> từ khóa gần đáy trang nhất
        val autoRaw = evaluateJsSuspend(webView, WdeDomExtractorJs.FIND_AND_CLICK_BOTTOM_NEXT_CHAPTER_JS)
        val autoObj = parseJsonObject(autoRaw)
        val autoStatus = autoObj?.optString("status").orEmpty()
        if (autoStatus == "CLICKED") {
            delay(240L)
            rebindActiveIframe(webView)
            return@withContext autoObj?.optString("strategy").orEmpty().ifBlank { "AUTO_BOTTOM_CLICKED" }
        }

        // Nút chỉ có mũi tên / icon / tên class: tra trong thư viện dấu hiệu
        val libraryObj = parseJsonObject(evaluateJsSuspend(webView, WdeNextButtonLibrary.FIND_AND_CLICK_JS))
        if (libraryObj?.optString("status") == "CLICKED") {
            delay(240L)
            rebindActiveIframe(webView)
            return@withContext "LIBRARY_CLICKED"
        }

        // Dự phòng cuối: thử bấm nút đã đánh dấu của WDE nếu có
        val legacyRaw = evaluateJsSuspend(webView, WdeDomExtractorJs.CLICK_NEXT_CHAPTER_JS)
        val legacyObj = parseJsonObject(legacyRaw)
        val legacyStatus = legacyObj?.optString("status").orEmpty()
        if (legacyStatus == "CLICKED_EL" || legacyStatus == "CHANGED_SELECT") {
            delay(240L)
            rebindActiveIframe(webView)
            return@withContext legacyStatus
        }

        "NOT_FOUND"
    }

    suspend fun performPageTurn(
        webView: WebView,
        mode: WdeLivePageTurnMode,
        customTarget: WdeCustomNextTarget?
    ): String {
        return when (mode) {
            WdeLivePageTurnMode.HORIZONTAL_SWIPE -> performHorizontalSwipePageTurn(webView)
            WdeLivePageTurnMode.VERTICAL_SCROLL_NEXT -> performVerticalScrollNextChapter(webView, customTarget)
        }
    }

    suspend fun scrollOneViewportDown(webView: WebView): Boolean = withContext(Dispatchers.Main) {
        val raw = evaluateJsSuspend(webView, WdeDomExtractorJs.SCROLL_ONE_VIEWPORT_DOWN_JS, timeoutMs = 2_200L)
        val obj = parseJsonObject(raw) ?: return@withContext false
        obj.optBoolean("scrolled", false)
    }

    data class WdeVerticalScrollMetrics(
        val scrollY: Int,
        val viewportHeight: Int,
        val scrollHeight: Int,
        val usingInnerContainer: Boolean
    )

    private val RESOLVE_VERTICAL_SCROLL_HOST_JS = """
        function __wdeFindScrollHost() {
            try {
                var cached = window.__wdeRollScrollHost;
                if (cached && cached !== window && document.contains(cached) && (cached.scrollHeight - cached.clientHeight) > 80) {
                    return cached;
                }
            } catch (e) {}
            var docEl = document.scrollingElement || document.documentElement || document.body;
            var docScrollable = docEl ? (docEl.scrollHeight - window.innerHeight) : 0;
            if (docScrollable > 120) {
                window.__wdeRollScrollHost = window;
                return window;
            }
            var best = null;
            var bestScore = 0;
            var all = document.querySelectorAll('main, article, section, div');
            var limit = Math.min(all.length, 260);
            for (var i = 0; i < limit; i++) {
                var el = all[i];
                var sh = el.scrollHeight || 0;
                var ch = el.clientHeight || 0;
                if (ch < window.innerHeight * 0.45) continue;
                if (sh - ch <= 80) continue;
                var st = window.getComputedStyle(el);
                if (!st) continue;
                var ov = (st.overflowY || '').toLowerCase();
                if (ov === 'auto' || ov === 'scroll' || ov === 'overlay') {
                    var score = (sh - ch) * ch;
                    if (score > bestScore) {
                        bestScore = score;
                        best = el;
                    }
                }
            }
            window.__wdeRollScrollHost = best || window;
            return window.__wdeRollScrollHost;
        }
    """.trimIndent()

    suspend fun readVerticalScrollMetrics(webView: WebView): WdeVerticalScrollMetrics = withContext(Dispatchers.Main) {
        val script = """
            (function() {
                $RESOLVE_VERTICAL_SCROLL_HOST_JS
                var host = __wdeFindScrollHost();
                if (host === window) {
                    var docEl = document.scrollingElement || document.documentElement || document.body;
                    return JSON.stringify({
                        scrollY: Math.round(window.scrollY || (docEl ? docEl.scrollTop : 0) || 0),
                        viewportHeight: Math.round(window.innerHeight || 0),
                        scrollHeight: Math.round((docEl ? docEl.scrollHeight : 0) || 0),
                        inner: false
                    });
                }
                return JSON.stringify({
                    scrollY: Math.round(host.scrollTop || 0),
                    viewportHeight: Math.round(host.clientHeight || window.innerHeight || 0),
                    scrollHeight: Math.round(host.scrollHeight || 0),
                    inner: true
                });
            })();
        """.trimIndent()
        val obj = parseJsonObject(evaluateJsSuspend(webView, script, timeoutMs = 1_800L))
        if (obj != null) {
            WdeVerticalScrollMetrics(
                scrollY = obj.optInt("scrollY", webView.scrollY),
                viewportHeight = obj.optInt("viewportHeight", webView.height.coerceAtLeast(1)),
                scrollHeight = obj.optInt("scrollHeight", webView.height.coerceAtLeast(1)),
                usingInnerContainer = obj.optBoolean("inner", false)
            )
        } else {
            WdeVerticalScrollMetrics(
                scrollY = webView.scrollY,
                viewportHeight = webView.height.coerceAtLeast(1),
                scrollHeight = webView.height.coerceAtLeast(1),
                usingInnerContainer = false
            )
        }
    }

    /**
     * Cuộn dọc nội bộ WebView theo từng nhịp có gối đầu ~20–25% (`fraction = 0.78f` -> gối đầu 22%).
     */
    suspend fun scrollVerticalDownWithOverlap(
        webView: WebView,
        stepFraction: Float = 0.78f
    ): WdeVerticalScrollMetrics = withContext(Dispatchers.Main) {
        val clamped = stepFraction.coerceIn(0.65f, 0.82f)
        val script = """
            (function() {
                $RESOLVE_VERTICAL_SCROLL_HOST_JS
                var host = __wdeFindScrollHost();
                if (host === window) {
                    var docEl = document.scrollingElement || document.documentElement || document.body;
                    var curY = window.scrollY || (docEl ? docEl.scrollTop : 0) || 0;
                    var vh = window.innerHeight || 600;
                    var sh = (docEl ? docEl.scrollHeight : vh) || vh;
                    var delta = Math.max(120, Math.round(vh * $clamped));
                    var targetY = Math.min(Math.max(0, sh - vh), curY + delta);
                    window.scrollTo({ top: targetY, behavior: 'auto' });
                    var afterY = window.scrollY || (docEl ? docEl.scrollTop : 0) || targetY;
                    return JSON.stringify({
                        scrollY: Math.round(afterY),
                        viewportHeight: Math.round(vh),
                        scrollHeight: Math.round(sh),
                        inner: false
                    });
                } else {
                    var curY = host.scrollTop || 0;
                    var vh = host.clientHeight || window.innerHeight || 600;
                    var sh = host.scrollHeight || vh;
                    var delta = Math.max(120, Math.round(vh * $clamped));
                    var targetY = Math.min(Math.max(0, sh - vh), curY + delta);
                    host.scrollTop = targetY;
                    return JSON.stringify({
                        scrollY: Math.round(host.scrollTop || targetY),
                        viewportHeight: Math.round(vh),
                        scrollHeight: Math.round(sh),
                        inner: true
                    });
                }
            })();
        """.trimIndent()
        val obj = parseJsonObject(evaluateJsSuspend(webView, script, timeoutMs = 2_000L))
        if (obj != null) {
            WdeVerticalScrollMetrics(
                scrollY = obj.optInt("scrollY", webView.scrollY),
                viewportHeight = obj.optInt("viewportHeight", webView.height.coerceAtLeast(1)),
                scrollHeight = obj.optInt("scrollHeight", webView.height.coerceAtLeast(1)),
                usingInnerContainer = obj.optBoolean("inner", false)
            )
        } else {
            readVerticalScrollMetrics(webView)
        }
    }

    /**
     * Cuộn WebView về mốc `targetY` đã lưu (dùng khi theo dõi câu đang nghe, "Về đoạn đang nghe",
     * hoặc cuộn về `bottomScrollY` trước khi bấm nút chuyển chương).
     */
    suspend fun scrollVerticalToY(
        webView: WebView,
        targetY: Int,
        smooth: Boolean = true
    ): Int = withContext(Dispatchers.Main) {
        val safeY = targetY.coerceAtLeast(0)
        val behavior = if (smooth) "smooth" else "auto"
        val script = """
            (function() {
                $RESOLVE_VERTICAL_SCROLL_HOST_JS
                var host = __wdeFindScrollHost();
                if (host === window) {
                    try {
                        window.scrollTo({ top: $safeY, behavior: '$behavior' });
                    } catch (e) {
                        window.scrollTo(0, $safeY);
                    }
                    var docEl = document.scrollingElement || document.documentElement || document.body;
                    return JSON.stringify({ scrollY: Math.round(window.scrollY || (docEl ? docEl.scrollTop : 0) || $safeY) });
                } else {
                    try {
                        if (host.scrollTo) {
                            host.scrollTo({ top: $safeY, behavior: '$behavior' });
                        } else {
                            host.scrollTop = $safeY;
                        }
                    } catch (e) {
                        host.scrollTop = $safeY;
                    }
                    return JSON.stringify({ scrollY: Math.round(host.scrollTop || $safeY) });
                }
            })();
        """.trimIndent()
        val obj = parseJsonObject(evaluateJsSuspend(webView, script, timeoutMs = 1_800L))
        obj?.optInt("scrollY", safeY) ?: safeY
    }

    /**
     * Gửi thao tác chạm thật tại tọa độ tương đối `(relX, relY)` trên WebView.
     * BẮT BUỘC chỉ gọi sau khi đã cuộn WebView về đúng `bottomScrollY` đã lưu!
     */
    suspend fun dispatchTapAtRelativeCoord(
        webView: WebView,
        relX: Float,
        relY: Float
    ): Boolean = withContext(Dispatchers.Main) {
        val w = webView.width
        val h = webView.height
        if (w < 48 || h < 48) return@withContext false
        val pxX = (w * relX.coerceIn(0.03f, 0.97f))
        val pxY = (h * relY.coerceIn(0.03f, 0.97f))
        val downTime = SystemClock.uptimeMillis()
        runCatching {
            val down = MotionEvent.obtain(downTime, downTime, MotionEvent.ACTION_DOWN, pxX, pxY, 0).apply {
                source = InputDevice.SOURCE_TOUCHSCREEN
            }
            webView.dispatchTouchEvent(down)
            down.recycle()
            delay(40L)
            val upTime = SystemClock.uptimeMillis()
            val up = MotionEvent.obtain(downTime, upTime, MotionEvent.ACTION_UP, pxX, pxY, 0).apply {
                source = InputDevice.SOURCE_TOUCHSCREEN
            }
            webView.dispatchTouchEvent(up)
            up.recycle()
            true
        }.getOrDefault(false)
    }

    suspend fun evaluateJsSuspend(
        webView: WebView,
        script: String,
        timeoutMs: Long = 3_500L
    ): String = withContext(Dispatchers.Main) {
        withTimeoutOrNull(timeoutMs) {
            suspendCancellableCoroutine { cont ->
                try {
                    webView.evaluateJavascript(script) { raw ->
                        if (cont.isActive) cont.resume(raw.orEmpty())
                    }
                } catch (_: Throwable) {
                    if (cont.isActive) cont.resume("")
                }
            }
        }.orEmpty()
    }

    fun parseJsonObject(jsResult: String): JSONObject? {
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
}
