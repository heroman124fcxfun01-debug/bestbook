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
     * Vuốt cảm ứng gốc Android Native (MotionEvent `isTrusted = true`) kéo ngang 85% → 15%
     * chiều rộng màn hình trong 250ms, kèm dự phòng phím ArrowRight gốc & tự gắn lại iframe.
     */
    HORIZONTAL_SWIPE(
        key = "horizontal_swipe",
        label = "Vuốt ngang sang trang",
        shortLabel = "Vuốt ngang",
        description = "Vuốt cảm ứng Android gốc 85% → 15% trong 250ms + dự phòng ArrowRight"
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
     * Chế độ 1 (Ưu tiên Native Android Touch):
     * Bắn trực tiếp chuỗi `MotionEvent` chuẩn cảm ứng ngón tay (`TOOL_TYPE_FINGER`, `SOURCE_TOUCHSCREEN`)
     * kéo ngang từ 85% sang 15% chiều rộng màn hình (hoặc khung `<iframe>` đang hiển thị) trong đúng 250ms.
     * Tạo sự kiện cảm ứng thật (`isTrusted = true`) trên Chromium WebView, chống web chặn vuốt JS!
     */
    suspend fun dispatchSmoothHorizontalSwipe(
        webView: WebView,
        alsoDispatchJsTouch: Boolean = false,
        iframeBounds: ActiveIframeBounds? = null
    ) = withContext(Dispatchers.Main) {
        val w = webView.width
        val h = webView.height
        if (w < 80 || h < 80 || !webView.isAttachedToWindow) {
            // Chỉ dùng JS dự phòng khi WebView chưa gắn vào cửa sổ hiển thị
            evaluateJsSuspend(webView, WdeDomExtractorJs.SWIPE_RIGHT_TO_LEFT_JS)
            delay(270L)
            return@withContext
        }

        val leftPx = if (iframeBounds != null) w * iframeBounds.relLeft else 0f
        val rightPx = if (iframeBounds != null) w * iframeBounds.relRight else w.toFloat()
        val topPx = if (iframeBounds != null) h * iframeBounds.relTop else 0f
        val bottomPx = if (iframeBounds != null) h * iframeBounds.relBottom else h.toFloat()

        val activeW = (rightPx - leftPx).coerceAtLeast(w * 0.5f)
        val activeH = (bottomPx - topPx).coerceAtLeast(h * 0.5f)

        val startX = (leftPx + activeW * 0.85f).coerceIn(w * 0.10f, w * 0.94f)
        val endX = (leftPx + activeW * 0.15f).coerceIn(w * 0.06f, w * 0.90f)
        val baseY = (topPx + activeH * 0.50f).coerceIn(h * 0.18f, h * 0.82f)

        val steps = 8
        val stepDelayMs = 28L // 8 bước * 28ms + 26ms thả tay = 250ms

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

        for (s in 1..steps) {
            delay(stepDelayMs)
            val t = s / steps.toFloat()
            val eased = 1f - (1f - t) * (1f - t) * (1f - t) // Cubic ease-out tự nhiên như ngón tay thật
            pointerCoords[0].x = startX + (endX - startX) * eased
            pointerCoords[0].y = baseY + sin(t * Math.PI).toFloat() * 3.5f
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

        delay(26L)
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

        if (alsoDispatchJsTouch) {
            evaluateJsSuspend(webView, WdeDomExtractorJs.SWIPE_RIGHT_TO_LEFT_JS)
        }
    }

    /**
     * Dự phòng phím mũi tên phải (ArrowRight):
     * Bắn phím gốc Android `KeyEvent.KEYCODE_DPAD_RIGHT` (`isTrusted = true`) trực tiếp vào WebView,
     * đồng thời gửi dự phòng JS `ArrowRight` tới cả trang chính và thẻ `<iframe>` đang hoạt động.
     */
    suspend fun dispatchArrowRightFallback(webView: WebView) = withContext(Dispatchers.Main) {
        runCatching {
            val now = SystemClock.uptimeMillis()
            val down = KeyEvent(now, now, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_RIGHT, 0)
            val up = KeyEvent(now, now + 35L, KeyEvent.ACTION_UP, KeyEvent.KEYCODE_DPAD_RIGHT, 0)
            webView.dispatchKeyEvent(down)
            delay(35L)
            webView.dispatchKeyEvent(up)
        }
        evaluateJsSuspend(webView, WdeDomExtractorJs.PRESS_ARROW_RIGHT_JS)
    }

    /**
     * Thực hiện chuyển trang đầy đủ cho Chế độ 1:
     * 1. Quét & gắn tham chiếu `<iframe>` đang hiển thị mới nhất.
     * 2. Vuốt cảm ứng gốc Android (`MotionEvent` 85% -> 15% trong 250ms, `isTrusted = true`).
     * 3. Quét lại `<iframe>` (phòng trường hợp đổi chương thay thế thẻ `<iframe>`).
     * 4. Nếu trang/DOM chưa đổi và cho phép dự phòng -> bắn phím `ArrowRight` gốc + JS rồi gắn lại `<iframe>`.
     */
    suspend fun performHorizontalSwipePageTurn(
        webView: WebView,
        withArrowRightFallback: Boolean = true
    ): String = withContext(Dispatchers.Main) {
        val activeIframe = rebindActiveIframe(webView)
        val beforeProbe = evaluateJsSuspend(webView, WdeDomExtractorJs.CONTENT_HASH_PROBE_JS)

        dispatchSmoothHorizontalSwipe(
            webView = webView,
            alsoDispatchJsTouch = false,
            iframeBounds = activeIframe
        )
        delay(240L)
        rebindActiveIframe(webView)

        if (withArrowRightFallback) {
            val afterProbe = evaluateJsSuspend(webView, WdeDomExtractorJs.CONTENT_HASH_PROBE_JS)
            if (afterProbe.isNotBlank() && afterProbe == beforeProbe) {
                // Dự phòng phím ArrowRight gốc Android + JS (không gửi JS touch giả gây xung đột)
                dispatchArrowRightFallback(webView)
                delay(220L)
                rebindActiveIframe(webView)
                return@withContext "NATIVE_SWIPE_AND_ARROW_RIGHT"
            }
        }
        "NATIVE_SWIPE_85_15"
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

    suspend fun evaluateJsSuspend(webView: WebView, script: String): String = withContext(Dispatchers.Main) {
        suspendCancellableCoroutine { cont ->
            try {
                webView.evaluateJavascript(script) { raw ->
                    if (cont.isActive) cont.resume(raw.orEmpty())
                }
            } catch (_: Throwable) {
                if (cont.isActive) cont.resume("")
            }
        }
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
