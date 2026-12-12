package com.example.wde

import android.app.Activity
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.graphics.Rect
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.view.PixelCopy
import android.webkit.WebView
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.Text
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.TextRecognizer
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.coroutineContext
import kotlin.coroutines.resume
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Bộ quét OCR trọn chương theo chế độ cuộn xuống (Roll) trên ĐÚNG 1 WebView trực tiếp:
 * - Bật tấm chắn chạm trong suốt khi đang gom chương, gỡ ngay khi gom xong.
 * - Cuộn dọc nội bộ theo nhịp gối đầu ~22% (`0.78f` chiều cao vùng đọc).
 * - Dừng cuộn khi ảnh vùng đọc đứng im ở đáy (thử cuộn thêm 1 nhịp xác nhận).
 * - Chuyển chương sát đuôi: cuộn về `bottomScrollY` rồi mới bấm tọa độ nút chuyển chương đã lưu,
 *   chờ nội dung đầu trang N+1 khác hẳn đầu chương N rồi bật tấm chắn gom trọn chương N+1.
 */
internal object WdeRollOcrCollector {

    private const val TAG = "WdeRollOcrCollector"
    private const val MAX_OCR_WIDTH_PX = 1280
    private const val OCR_TIMEOUT_MS = 6_000L
    private const val STEP_SCROLL_FRACTION = 0.78f // gối đầu 22% (trong khoảng 20–25%)
    private const val MAX_ROLL_STEPS = 48
    private const val SCROLL_SETTLE_MS = 260L
    private const val CONFIRM_BOTTOM_SETTLE_MS = 320L

    @Volatile
    private var recognizer: TextRecognizer? = null

    data class FrameSnapshot(
        val scrollY: Int,
        val viewportWidth: Float,
        val viewportHeight: Float,
        val blocks: List<WdeOcrBlock>,
        val visualGrid: IntArray
    )

    /**
     * Quét trọn chương hiện tại trên WebView (từ vị trí đang đứng hoặc đầu chương xuống tới đáy).
     * Luôn gọi `onScanningChanged(false)` trong `finally` để không bao giờ kẹt tấm chắn chạm.
     */
    suspend fun gatherFullChapter(
        webView: WebView,
        resolveActivity: (WebView) -> Activity?,
        spokenChapterKeys: MutableSet<String>,
        isCancelled: () -> Boolean,
        onMarkProgrammaticScroll: () -> Unit,
        onCapturingScreenshotChanged: (Boolean) -> Unit,
        onScanningChanged: (scanning: Boolean, stepCount: Int) -> Unit
    ): WdeAssembledRollChapter? {
        onScanningChanged(true, 0)
        try {
            val steps = ArrayList<WdeRollCaptureStep>(12)
            var prevVisualGrid: IntArray? = null
            var bottomConfirmAttempted = false

            for (stepIdx in 0 until MAX_ROLL_STEPS) {
                if (isCancelled() || !coroutineContext.isActive) return null

                val snapshot = captureViewportFrame(
                    webView = webView,
                    resolveActivity = resolveActivity,
                    onCapturingScreenshotChanged = onCapturingScreenshotChanged
                ) ?: break

                if (isCancelled() || !coroutineContext.isActive) return null

                val visualUnchanged = prevVisualGrid != null &&
                    isReadingAreaVisuallyStatic(prevVisualGrid, snapshot.visualGrid)

                if (stepIdx == 0 || !visualUnchanged) {
                    steps.add(
                        WdeRollCaptureStep(
                            scrollY = snapshot.scrollY,
                            viewportWidth = snapshot.viewportWidth,
                            viewportHeight = snapshot.viewportHeight,
                            blocks = snapshot.blocks
                        )
                    )
                    prevVisualGrid = snapshot.visualGrid
                    bottomConfirmAttempted = false
                    onScanningChanged(true, steps.size)
                } else {
                    // Ảnh vùng đọc đã đứng im ở đáy -> thử cuộn thêm 1 nhịp xác nhận trước khi dừng hẳn
                    if (bottomConfirmAttempted) {
                        break
                    }
                    bottomConfirmAttempted = true
                    onMarkProgrammaticScroll()
                    WdePageTurnController.scrollVerticalDownWithOverlap(webView, STEP_SCROLL_FRACTION)
                    delay(CONFIRM_BOTTOM_SETTLE_MS)
                    continue
                }

                // Kiểm tra đã tới gần sát đáy chưa trước khi cuộn nhịp kế tiếp
                onMarkProgrammaticScroll()
                val beforeY = snapshot.scrollY
                val afterMetrics = WdePageTurnController.scrollVerticalDownWithOverlap(webView, STEP_SCROLL_FRACTION)
                delay(if (afterMetrics.scrollY == beforeY) CONFIRM_BOTTOM_SETTLE_MS else SCROLL_SETTLE_MS)
            }

            if (isCancelled() || !coroutineContext.isActive || steps.isEmpty()) return null

            val pageTitleFallback = withContext(Dispatchers.Main) { webView.title.orEmpty() }
            val host = withContext(Dispatchers.Main) {
                runCatching { android.net.Uri.parse(webView.url.orEmpty()).host.orEmpty() }.getOrDefault("")
            }
            val cleanFallback = WdeContentCleaner.cleanBookTitle(pageTitleFallback, host)

            return WdeRollChapterAssembler.assembleChapter(
                steps = steps,
                spokenChapterKeys = spokenChapterKeys,
                fallbackTitle = cleanFallback
            )
        } finally {
            onCapturingScreenshotChanged(false)
            onScanningChanged(false, 0)
        }
    }

    /**
     * Thực hiện chuyển sang chương N+1 trên cùng 1 WebView trong lúc TTS vẫn đọc nốt các câu cuối của N:
     * 1) Cuộn WebView về đúng `bottomScrollY` đã lưu rồi mới bấm vào tọa độ nút chuyển chương (không bấm mù!).
     * 2) Chờ nội dung đầu trang N+1 khác hẳn đầu chương N.
     * 3) Bật tấm chắn chạm và gom trọn chương N+1.
     */
    suspend fun transitionAndGatherNextChapter(
        webView: WebView,
        currentChapter: WdeAssembledRollChapter,
        currentChapterUrl: String,
        customFallbackTarget: WdeCustomNextTarget?,
        resolveActivity: (WebView) -> Activity?,
        spokenChapterKeys: MutableSet<String>,
        isCancelled: () -> Boolean,
        onMarkProgrammaticScroll: () -> Unit,
        onCapturingScreenshotChanged: (Boolean) -> Unit,
        onScanningChanged: (scanning: Boolean, stepCount: Int) -> Unit
    ): WdeAssembledRollChapter? {
        if (isCancelled() || !coroutineContext.isActive) return null

        // Bước 1: Cuộn WebView về bottomScrollY đã lưu TRƯỚC KHI bấm tọa độ nút chuyển chương
        val savedTarget = currentChapter.nextButtonTarget
        val targetScrollY = savedTarget?.bottomScrollY ?: currentChapter.bottomScrollY
        onMarkProgrammaticScroll()
        WdePageTurnController.scrollVerticalToY(webView, targetScrollY, smooth = false)
        delay(280L)
        if (isCancelled() || !coroutineContext.isActive) return null

        // Bước 2: Bấm nút chuyển chương bằng tọa độ đã lưu (hoặc dự phòng bộ tìm nút nếu trang không có nút OCR)
        var clickedBySavedCoord = false
        if (savedTarget != null) {
            onMarkProgrammaticScroll()
            clickedBySavedCoord = WdePageTurnController.dispatchTapAtRelativeCoord(
                webView = webView,
                relX = savedTarget.relX,
                relY = savedTarget.relY
            )
            Log.d(TAG, "Tapped saved OCR next button '${savedTarget.labelText}' at (${savedTarget.relX}, ${savedTarget.relY}) bottomScrollY=$targetScrollY ok=$clickedBySavedCoord")
        }
        if (!clickedBySavedCoord) {
            onMarkProgrammaticScroll()
            WdePageTurnController.performVerticalScrollNextChapter(webView, customFallbackTarget)
        }

        // Bước 3: Chờ nội dung đầu trang N+1 khác hẳn đầu chương N
        val waitDeadlineMs = SystemClock.elapsedRealtime() + 8_500L
        var fallbackTried = !clickedBySavedCoord
        var detectedNewChapterHead = false
        var pollIndex = 0

        while (SystemClock.elapsedRealtime() < waitDeadlineMs && !isCancelled() && coroutineContext.isActive) {
            delay(420L)
            if (isCancelled() || !coroutineContext.isActive) return null
            pollIndex++

            val liveUrl = withContext(Dispatchers.Main) { webView.url.orEmpty() }
            val urlChanged = liveUrl.isNotBlank() &&
                currentChapterUrl.isNotBlank() &&
                normalizeUrlForDiff(liveUrl) != normalizeUrlForDiff(currentChapterUrl)

            // Nếu URL đã đổi nhưng WebView đang tải -> đợi ngắn cho DOM/render xuất hiện chữ
            if (urlChanged && WdeScraperEngine.state.value.isPageLoading && pollIndex < 14) {
                continue
            }

            // Nếu đã bấm tọa độ OCR nhưng sau ~2.1s URL chưa đổi và đầu trang vẫn y hệt -> thử 1 lần dự phòng tìm nút DOM
            if (!urlChanged && !fallbackTried && pollIndex >= 5) {
                fallbackTried = true
                onMarkProgrammaticScroll()
                WdePageTurnController.scrollVerticalToY(webView, targetScrollY, smooth = false)
                delay(180L)
                WdePageTurnController.performVerticalScrollNextChapter(webView, customFallbackTarget)
                continue
            }

            // Kiểm tra phần đầu trang (scrollY == 0 nếu đã chuyển trang/SPA)
            val metrics = WdePageTurnController.readVerticalScrollMetrics(webView)
            if (urlChanged && metrics.scrollY > 80) {
                onMarkProgrammaticScroll()
                WdePageTurnController.scrollVerticalToY(webView, 0, smooth = false)
                delay(200L)
            }

            val headSnap = captureViewportFrame(
                webView = webView,
                resolveActivity = resolveActivity,
                onCapturingScreenshotChanged = onCapturingScreenshotChanged
            ) ?: continue

            val newHeadFp = WdeRollChapterAssembler.buildHeadFingerprintFromBlocks(headSnap.blocks)
            val headDistinct = WdeRollChapterAssembler.isDistinctChapterHead(
                oldHeadFp = currentChapter.headFingerprint,
                newHeadFp = newHeadFp
            )

            // Nếu trang SPA tự thay nội dung tại chỗ hoặc tải URL mới và nội dung đầu đã khác hẳn đầu chương N
            if (headDistinct && (urlChanged || metrics.scrollY <= 180 || pollIndex >= 3)) {
                if (metrics.scrollY > 40) {
                    onMarkProgrammaticScroll()
                    WdePageTurnController.scrollVerticalToY(webView, 0, smooth = false)
                    delay(220L)
                }
                detectedNewChapterHead = true
                break
            }
        }

        if (!detectedNewChapterHead || isCancelled() || !coroutineContext.isActive) {
            return null
        }

        // Bước 4: Nội dung đầu trang N+1 đã khác hẳn -> bật tấm chắn chạm, gom trọn chương N+1
        return gatherFullChapter(
            webView = webView,
            resolveActivity = resolveActivity,
            spokenChapterKeys = spokenChapterKeys,
            isCancelled = isCancelled,
            onMarkProgrammaticScroll = onMarkProgrammaticScroll,
            onCapturingScreenshotChanged = onCapturingScreenshotChanged,
            onScanningChanged = onScanningChanged
        )
    }

    // =========================================================================
    // Viewport Capture, Visual Diff & Coordinate-Preserving ML Kit OCR
    // =========================================================================

    private suspend fun captureViewportFrame(
        webView: WebView,
        resolveActivity: (WebView) -> Activity?,
        onCapturingScreenshotChanged: (Boolean) -> Unit
    ): FrameSnapshot? {
        val metrics = WdePageTurnController.readVerticalScrollMetrics(webView)
        val rawBmp = captureFullWebViewBitmap(
            webView = webView,
            resolveActivity = resolveActivity,
            onCapturingScreenshotChanged = onCapturingScreenshotChanged
        ) ?: return null

        val rawW = rawBmp.width.toFloat().coerceAtLeast(1f)
        val rawH = rawBmp.height.toFloat().coerceAtLeast(1f)
        val visualGrid = sampleReadingAreaLuminanceGrid(rawBmp)

        val scale = if (rawBmp.width > MAX_OCR_WIDTH_PX) {
            MAX_OCR_WIDTH_PX.toFloat() / rawBmp.width.toFloat()
        } else {
            1f
        }
        val ocrBmp = if (scale < 0.999f) {
            val outW = MAX_OCR_WIDTH_PX
            val outH = (rawBmp.height * scale).roundToInt().coerceAtLeast(64)
            runCatching { Bitmap.createScaledBitmap(rawBmp, outW, outH, true) }.getOrNull() ?: rawBmp
        } else {
            rawBmp
        }
        if (ocrBmp !== rawBmp && !rawBmp.isRecycled) {
            rawBmp.recycle()
        }

        val blocks = try {
            runMlKitOcrBlocks(ocrBmp, inverseScale = if (scale > 0f) 1f / scale else 1f)
        } finally {
            if (!ocrBmp.isRecycled) ocrBmp.recycle()
        }

        return FrameSnapshot(
            scrollY = metrics.scrollY,
            viewportWidth = rawW,
            viewportHeight = rawH,
            blocks = blocks,
            visualGrid = visualGrid
        )
    }

    private suspend fun captureFullWebViewBitmap(
        webView: WebView,
        resolveActivity: (WebView) -> Activity?,
        onCapturingScreenshotChanged: (Boolean) -> Unit
    ): Bitmap? {
        onCapturingScreenshotChanged(true)
        try {
            delay(65L)
            val pixelCopyBmp = captureViaPixelCopy(webView, resolveActivity)
            if (pixelCopyBmp != null && hasMeaningfulVisualContent(pixelCopyBmp)) {
                return pixelCopyBmp
            }
            if (pixelCopyBmp != null && !pixelCopyBmp.isRecycled) {
                pixelCopyBmp.recycle()
            }
        } finally {
            onCapturingScreenshotChanged(false)
        }
        return captureViaSoftwareDraw(webView)
    }

    private suspend fun captureViaPixelCopy(
        webView: WebView,
        resolveActivity: (WebView) -> Activity?
    ): Bitmap? = withContext(Dispatchers.Main) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return@withContext null
        if (!webView.isAttachedToWindow || webView.width < 64 || webView.height < 64) return@withContext null
        val activity = resolveActivity(webView) ?: return@withContext null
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
                    Log.w(TAG, "PixelCopy failed: ${t.message}")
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
            canvas.drawColor(Color.WHITE)
            webView.draw(canvas)
            bmp
        }.getOrNull()
    }

    private suspend fun runMlKitOcrBlocks(
        bitmap: Bitmap,
        inverseScale: Float
    ): List<WdeOcrBlock> = withContext(Dispatchers.Default) {
        val darkPage = isDarkBitmap(bitmap)
        var bestBlocks: List<WdeOcrBlock> = emptyList()

        if (darkPage) {
            val inverted = createInvertedHighContrastBitmap(bitmap)
            if (inverted != null) {
                try {
                    bestBlocks = runMlKitOcrBlocksSinglePass(inverted, inverseScale)
                } finally {
                    if (!inverted.isRecycled) inverted.recycle()
                }
            }
        }

        val bestChars = bestBlocks.sumOf { it.text.length }
        if (bestChars < 30) {
            val rawBlocks = runMlKitOcrBlocksSinglePass(bitmap, inverseScale)
            if (rawBlocks.sumOf { it.text.length } > bestChars) {
                bestBlocks = rawBlocks
            }
        }
        bestBlocks
    }

    private suspend fun runMlKitOcrBlocksSinglePass(
        bitmap: Bitmap,
        inverseScale: Float
    ): List<WdeOcrBlock> {
        return try {
            val client = recognizer ?: TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS).also {
                recognizer = it
            }
            val image = InputImage.fromBitmap(bitmap, 0)
            withTimeoutOrNull(OCR_TIMEOUT_MS) {
                suspendCancellableCoroutine<List<WdeOcrBlock>> { cont ->
                    client.process(image)
                        .addOnSuccessListener { visionText ->
                            val extracted = extractOcrLineBlocks(visionText, inverseScale)
                            if (cont.isActive) cont.resume(extracted)
                        }
                        .addOnFailureListener { err ->
                            Log.w(TAG, "ML Kit OCR failed: ${err.message}")
                            if (cont.isActive) cont.resume(emptyList())
                        }
                }
            }.orEmpty()
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            Log.w(TAG, "ML Kit OCR threw exception: ${t.message}")
            emptyList()
        }
    }

    /**
     * Xuất từng dòng OCR kèm tọa độ chuẩn trên khung nhìn WebView để đảm bảo:
     * - Xác định chính xác chiều cao dòng tiêu đề chương (`<= 1.2x` khoảng cách dọc).
     * - Tính chính xác khoảng cách tách cụm nút cuối trang (`>= 1.8x` chiều cao dòng) và tọa độ bấm.
     * - Khớp gối đầu 2–3 dòng cuối/đầu giữa các nhịp cuộn.
     */
    private fun extractOcrLineBlocks(
        visionText: Text,
        inverseScale: Float
    ): List<WdeOcrBlock> {
        val out = ArrayList<WdeOcrBlock>(48)
        for (block in visionText.textBlocks) {
            for (line in block.lines) {
                val txt = line.text.trim()
                val box = line.boundingBox ?: continue
                if (txt.isEmpty()) continue
                out.add(
                    WdeOcrBlock(
                        text = txt,
                        rect = WdeOcrRect(
                            left = box.left * inverseScale,
                            top = box.top * inverseScale,
                            right = box.right * inverseScale,
                            bottom = box.bottom * inverseScale
                        )
                    )
                )
            }
        }
        return out.sortedWith(compareBy<WdeOcrBlock> { it.rect.top }.thenBy { it.rect.left })
    }

    private fun sampleReadingAreaLuminanceGrid(bitmap: Bitmap): IntArray {
        val cols = 24
        val rows = 32
        val grid = IntArray(cols * rows)
        val w = bitmap.width
        val h = bitmap.height
        if (w < 32 || h < 32) return grid

        val startX = (w * 0.08f).roundToInt()
        val endX = (w * 0.92f).roundToInt().coerceAtLeast(startX + 1)
        val startY = (h * 0.12f).roundToInt()
        val endY = (h * 0.88f).roundToInt().coerceAtLeast(startY + 1)
        val spanX = (endX - startX).coerceAtLeast(1)
        val spanY = (endY - startY).coerceAtLeast(1)

        var idx = 0
        for (r in 0 until rows) {
            val y = (startY + (spanY * r) / rows).coerceIn(0, h - 1)
            for (c in 0 until cols) {
                val x = (startX + (spanX * c) / cols).coerceIn(0, w - 1)
                val px = bitmap.getPixel(x, y)
                grid[idx++] = (Color.red(px) * 299 + Color.green(px) * 587 + Color.blue(px) * 114) / 1000
            }
        }
        return grid
    }

    private fun isReadingAreaVisuallyStatic(a: IntArray, b: IntArray): Boolean {
        if (a.size != b.size || a.isEmpty()) return false
        var sumDiff = 0L
        var changed = 0
        for (i in a.indices) {
            val d = abs(a[i] - b[i])
            sumDiff += d
            if (d > 10) changed++
        }
        val avgDiff = sumDiff.toFloat() / a.size.toFloat()
        val changedRatio = changed.toFloat() / a.size.toFloat()
        return avgDiff < 2.2f && changedRatio < 0.025f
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

    private fun normalizeUrlForDiff(url: String): String {
        return url.trim().substringBefore('#').trimEnd('/')
    }
}
