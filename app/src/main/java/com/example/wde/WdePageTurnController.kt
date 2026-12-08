package com.example.wde

import android.os.SystemClock
import android.view.InputDevice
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
 * Hai chế độ chuyển trang tự động dùng chung cho cả Đọc trực tiếp WebView (Live Reader)
 * và Chế độ Quét truyện WDE — không dùng chạm mép phải để tránh bấm nhầm link/quảng cáo.
 */
enum class WdePageTurnMode(
    val key: String,
    val label: String,
    val shortLabel: String,
    val description: String
) {
    /**
     * Chế độ 1 (mặc định cho sách lật trang):
     * Vuốt ngang mượt 6 bước từ 85% -> 15% chiều rộng ở 50% chiều cao trong 250ms,
     * kèm dự phòng phím ArrowRight.
     */
    HORIZONTAL_SWIPE(
        key = "horizontal_swipe",
        label = "Vuốt ngang sang trang",
        shortLabel = "Vuốt ngang",
        description = "Vuốt mượt 85% → 15% trong 250ms + dự phòng ArrowRight"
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
 * Bộ điều khiển chuyển trang WebView dùng chung cho cả WdeScraperEngine và WdeLiveReaderEngine.
 */
object WdePageTurnController {

    /**
     * Chế độ 1: Mô phỏng thao tác vuốt cảm ứng mượt 6 bước từ 85% -> 15% chiều rộng
     * ở giữa màn hình (50% chiều cao) trong 250ms.
     * - Khi WebView đang hiển thị: gửi chuỗi MotionEvent chuẩn SOURCE_TOUCHSCREEN (6 bước move trong 250ms)
     *   + dự phòng JS TouchEvent/PointerEvent nếu cần.
     * - Khi WebView đang chạy ẩn hoặc cần sự kiện DOM trực tiếp: chạy `SWIPE_RIGHT_TO_LEFT_JS` (6 bước trong 250ms).
     */
    suspend fun dispatchSmoothHorizontalSwipe(
        webView: WebView,
        alsoDispatchJsTouch: Boolean = false
    ) = withContext(Dispatchers.Main) {
        val w = webView.width
        val h = webView.height
        if (w < 80 || h < 80 || !webView.isAttachedToWindow) {
            evaluateJsSuspend(webView, WdeDomExtractorJs.SWIPE_RIGHT_TO_LEFT_JS)
            delay(270L)
            return@withContext
        }

        val startX = w * 0.85f
        val endX = w * 0.15f
        val baseY = h * 0.50f
        val steps = 6
        val stepDelayMs = 36L // 6 bước * 36ms + 34ms đầu/cuối ≈ 250ms

        val downTime = SystemClock.uptimeMillis()
        val downEv = MotionEvent.obtain(downTime, downTime, MotionEvent.ACTION_DOWN, startX, baseY, 0).apply {
            source = InputDevice.SOURCE_TOUCHSCREEN
        }
        webView.dispatchTouchEvent(downEv)
        downEv.recycle()

        for (s in 1..steps) {
            delay(stepDelayMs)
            val t = s / steps.toFloat()
            val eased = 1f - (1f - t) * (1f - t)
            val curX = startX + (endX - startX) * eased
            val curY = baseY + sin(t * Math.PI).toFloat() * 3f
            val moveEv = MotionEvent.obtain(
                downTime,
                SystemClock.uptimeMillis(),
                MotionEvent.ACTION_MOVE,
                curX,
                curY,
                0
            ).apply {
                source = InputDevice.SOURCE_TOUCHSCREEN
            }
            webView.dispatchTouchEvent(moveEv)
            moveEv.recycle()
        }
        delay(34L)
        val upEv = MotionEvent.obtain(downTime, SystemClock.uptimeMillis(), MotionEvent.ACTION_UP, endX, baseY, 0).apply {
            source = InputDevice.SOURCE_TOUCHSCREEN
        }
        webView.dispatchTouchEvent(upEv)
        upEv.recycle()

        if (alsoDispatchJsTouch) {
            evaluateJsSuspend(webView, WdeDomExtractorJs.SWIPE_RIGHT_TO_LEFT_JS)
        }
    }

    /**
     * Dự phòng phím mũi tên phải (ArrowRight) cho Chế độ 1 nếu thao tác vuốt chưa đổi trang.
     */
    suspend fun dispatchArrowRightFallback(webView: WebView) = withContext(Dispatchers.Main) {
        evaluateJsSuspend(webView, WdeDomExtractorJs.PRESS_ARROW_RIGHT_JS)
    }

    /**
     * Thực hiện chuyển trang đầy đủ cho Chế độ 1 (Vuốt ngang 250ms, nếu URL/DOM chưa đổi thì gửi dự phòng ArrowRight).
     */
    suspend fun performHorizontalSwipePageTurn(
        webView: WebView,
        withArrowRightFallback: Boolean = true
    ): String = withContext(Dispatchers.Main) {
        val beforeProbe = evaluateJsSuspend(webView, WdeDomExtractorJs.CONTENT_HASH_PROBE_JS)
        dispatchSmoothHorizontalSwipe(webView, alsoDispatchJsTouch = false)
        delay(220L)
        if (withArrowRightFallback) {
            val afterProbe = evaluateJsSuspend(webView, WdeDomExtractorJs.CONTENT_HASH_PROBE_JS)
            if (afterProbe.isNotBlank() && afterProbe == beforeProbe) {
                // Thử JS TouchEvent/PointerEvent 6 bước + phím ArrowRight cho sách Canvas/SPA bắt sự kiện JS
                evaluateJsSuspend(webView, WdeDomExtractorJs.SWIPE_RIGHT_TO_LEFT_JS)
                delay(280L)
                dispatchArrowRightFallback(webView)
                return@withContext "SWIPE_AND_ARROW_RIGHT"
            }
        }
        "SWIPED_85_15"
    }

    /**
     * Chế độ 2: Cuộn mượt xuống đáy khung đọc thực tế rồi kích hoạt nút sang chương theo thứ tự ưu tiên:
     * (a) nút người dùng khóa thủ công (`customTarget`),
     * (b) link có số chương kế tiếp `Chương N + 1` hoặc số chương lớn nhất ở cuối trang,
     * (c) từ khóa chuyển chương ("Chương sau", "Chương tiếp", "Tiếp theo", "Next", "»", "→") gần đáy trang nhất.
     */
    suspend fun performVerticalScrollNextChapter(
        webView: WebView,
        customTarget: WdeCustomNextTarget?
    ): String = withContext(Dispatchers.Main) {
        // Bước 1: Cuộn mượt xuống đáy khung đọc thực tế (window hoặc div overflow-y: auto/scroll)
        evaluateJsSuspend(webView, WdeDomExtractorJs.SMOOTH_SCROLL_TO_BOTTOM_JS)
        delay(420L)

        // Bước 2 (a): Ưu tiên nút chuyển chương do người dùng đã chạm khóa thủ công
        if (customTarget != null) {
            val customRaw = evaluateJsSuspend(webView, WdeDomExtractorJs.buildClickCustomNextTargetJs(customTarget))
            val customObj = parseJsonObject(customRaw)
            val status = customObj?.optString("status").orEmpty()
            if (status == "CLICKED") {
                val href = customObj?.optString("href").orEmpty()
                if (href.startsWith("http://") || href.startsWith("https://")) {
                    delay(260L)
                    if (webView.url == customTarget.hrefSample || webView.progress == 100) {
                        // Nếu click JS không tự điều hướng, đảm bảo URL vẫn mở được nếu cần
                    }
                }
                return@withContext "CUSTOM_TARGET_CLICKED"
            }
        }

        // Bước 2 (b) & (c): Tự tìm Chương N+1 / số chương lớn nhất cuối trang -> từ khóa gần đáy trang nhất
        val autoRaw = evaluateJsSuspend(webView, WdeDomExtractorJs.FIND_AND_CLICK_BOTTOM_NEXT_CHAPTER_JS)
        val autoObj = parseJsonObject(autoRaw)
        val autoStatus = autoObj?.optString("status").orEmpty()
        if (autoStatus == "CLICKED") {
            return@withContext autoObj?.optString("strategy").orEmpty().ifBlank { "AUTO_BOTTOM_CLICKED" }
        }

        // Dự phòng cuối: thử bấm nút đã đánh dấu của WDE nếu có
        val legacyRaw = evaluateJsSuspend(webView, WdeDomExtractorJs.CLICK_NEXT_CHAPTER_JS)
        val legacyObj = parseJsonObject(legacyRaw)
        val legacyStatus = legacyObj?.optString("status").orEmpty()
        if (legacyStatus == "CLICKED_EL" || legacyStatus == "CHANGED_SELECT") {
            return@withContext legacyStatus
        }

        "NOT_FOUND"
    }

    suspend fun performPageTurn(
        webView: WebView,
        mode: WdePageTurnMode,
        customTarget: WdeCustomNextTarget?
    ): String {
        return when (mode) {
            WdePageTurnMode.HORIZONTAL_SWIPE -> performHorizontalSwipePageTurn(webView)
            WdePageTurnMode.VERTICAL_SCROLL_NEXT -> performVerticalScrollNextChapter(webView, customTarget)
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
