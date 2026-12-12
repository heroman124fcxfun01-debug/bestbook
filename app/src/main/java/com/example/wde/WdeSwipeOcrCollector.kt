package com.example.wde

import android.app.Activity
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.graphics.Rect
import android.net.Uri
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
 * Bộ quét OCR trọn chương theo từng trang dành riêng cho CHẾ ĐỘ VUỐT NGANG sang chương sau
 * trên ĐÚNG 1 WebView trực tiếp (tách biệt hoàn toàn với `WdeRollOcrCollector`):
 * - Bật tấm chắn chạm trong suốt trong lúc quét chương, gỡ ngay khi gom xong.
 * - Chụp trang hiện tại -> vuốt ngang từ phải sang trái -> chờ hiệu ứng lật dừng hẳn rồi mới chụp tiếp.
 * - Dừng lật khi:
 *   1) Trang cuối có nút chuyển chương (lưu tọa độ nút + `lastPageIndex`), HOẶC
 *   2) Ảnh vùng đọc đứng im sau 1 lần vuốt thử lại, HOẶC
 *   3) Trang mới xuất hiện mốc mở đầu chương N+1 -> lùi lại 1 trang làm ranh giới cuối của N (không nuốt N+1).
 */
internal object WdeSwipeOcrCollector {

    private const val TAG = "WdeSwipeOcrCollector"
    private const val MAX_OCR_WIDTH_PX = 1280
    private const val OCR_TIMEOUT_MS = 6_000L
    private const val MAX_SWIPE_PAGES_PER_CHAPTER = 40
    private const val INITIAL_FLIP_SETTLE_MS = 320L
    private const val ANIM_POLL_INTERVAL_MS = 140L
    private const val MAX_ANIM_SETTLE_WAIT_MS = 1_100L

    @Volatile
    private var recognizer: TextRecognizer? = null

    data class GatheredSwipeChapterResult(
        val chapter: WdeAssembledSwipeChapter,
        val currentWebViewPageIndex: Int
    )

    private data class SwipeFrameSnapshot(
        val readingRect: WdeOcrRect,
        val viewportWidth: Float,
        val viewportHeight: Float,
        val blocks: List<WdeOcrBlock>,
        val visualGrid: IntArray
    )

    /**
     * Quét trọn chương N theo từng trang vuốt ngang (phải -> trái).
     * Luôn gỡ tấm chắn chạm (`onScanningChanged(false, 0)`) trong `finally`.
     */
    suspend fun gatherFullChapter(
        webView: WebView,
        resolveActivity: (WebView) -> Activity?,
        spokenChapterKeys: MutableSet<String>,
        headerCutCache: WdeSwipeHeaderCutCache,
        fontSignature: String,
        isCancelled: () -> Boolean,
        onMarkProgrammaticGesture: () -> Unit,
        onCapturingScreenshotChanged: (Boolean) -> Unit,
        onScanningChanged: (scanning: Boolean, pageCount: Int) -> Unit
    ): GatheredSwipeChapterResult? {
        onScanningChanged(true, 0)
        try {
            val pages = ArrayList<WdeSwipeCapturePage>(10)
            var prevVisualGrid: IntArray? = null
            var retrySwipeAttempted = false
            var detectedChapterKey = ""
            var currentWebViewPageIndex = 0

            val startUrl = withContext(Dispatchers.Main) { webView.url.orEmpty() }
            val domain = runCatching { Uri.parse(startUrl).host.orEmpty().lowercase() }.getOrDefault("")
            val cacheKey = WdeHeaderCutCacheKey(domain = domain, fontSignature = fontSignature)
            headerCutCache.resetIfContextChanged(cacheKey)

            for (step in 0 until MAX_SWIPE_PAGES_PER_CHAPTER) {
                if (isCancelled() || !coroutineContext.isActive) return null

                val snap = captureViewportFrame(
                    webView = webView,
                    resolveActivity = resolveActivity,
                    onCapturingScreenshotChanged = onCapturingScreenshotChanged
                ) ?: break

                if (isCancelled() || !coroutineContext.isActive) return null

                val visualUnchanged = prevVisualGrid != null &&
                    isReadingAreaVisuallyStatic(prevVisualGrid, snap.visualGrid)

                if (step > 0 && visualUnchanged) {
                    // Ảnh vùng đọc đứng im -> thử vuốt lại 1 lần xác nhận trước khi dừng hẳn
                    if (retrySwipeAttempted) {
                        break
                    }
                    retrySwipeAttempted = true
                    onMarkProgrammaticGesture()
                    WdePageTurnController.dispatchSmoothHorizontalSwipe(webView)
                    waitForFlipAnimationSettled(
                        webView = webView,
                        resolveActivity = resolveActivity,
                        onCapturingScreenshotChanged = onCapturingScreenshotChanged,
                        isCancelled = isCancelled
                    )
                    continue
                }

                // Kiểm tra mốc mở đầu chương N+1 trên trang vừa lật tới (step >= 1)
                if (pages.isNotEmpty() &&
                    WdeSwipeChapterAssembler.isNewChapterStartPage(
                        pageBlocks = snap.blocks,
                        readingRect = snap.readingRect,
                        currentChapterKey = detectedChapterKey
                    )
                ) {
                    // Đã lật sang đầu chương N+1 -> lùi lại 1 trang làm ranh giới cuối của chương N, KHÔNG nuốt N+1!
                    onMarkProgrammaticGesture()
                    WdePageTurnController.dispatchReverseHorizontalSwipe(webView)
                    waitForFlipAnimationSettled(
                        webView = webView,
                        resolveActivity = resolveActivity,
                        onCapturingScreenshotChanged = onCapturingScreenshotChanged,
                        isCancelled = isCancelled
                    )
                    currentWebViewPageIndex = pages.last().pageIndex
                    break
                }

                val capturedPageIndex = pages.size
                val capturedPage = WdeSwipeCapturePage(
                    pageIndex = capturedPageIndex,
                    readingRect = snap.readingRect,
                    viewportWidth = snap.viewportWidth,
                    viewportHeight = snap.viewportHeight,
                    blocks = snap.blocks
                )
                pages.add(capturedPage)
                prevVisualGrid = snap.visualGrid
                retrySwipeAttempted = false
                currentWebViewPageIndex = capturedPageIndex
                onScanningChanged(true, pages.size)

                if (capturedPageIndex == 0) {
                    val anchor = WdeSwipeChapterAssembler.findChapterAnchorBlock(
                        blocks = snap.blocks,
                        readingRect = snap.readingRect,
                        allowOnlyUpperRegion = false
                    )
                    if (anchor != null) {
                        detectedChapterKey = WdeSwipeChapterAssembler.buildChapterKey(anchor.text)
                    }
                }

                // Nếu trang hiện tại đã có nút chuyển chương ở cuối trang -> dừng lật ngay!
                if (WdeSwipeChapterAssembler.hasBottomNextChapterButton(capturedPage)) {
                    break
                }

                // Vuốt ngang từ phải sang trái sang trang kế tiếp -> chờ hiệu ứng lật dừng hẳn
                onMarkProgrammaticGesture()
                WdePageTurnController.dispatchSmoothHorizontalSwipe(webView)
                waitForFlipAnimationSettled(
                    webView = webView,
                    resolveActivity = resolveActivity,
                    onCapturingScreenshotChanged = onCapturingScreenshotChanged,
                    isCancelled = isCancelled
                )
            }

            if (isCancelled() || !coroutineContext.isActive || pages.isEmpty()) return null

            val pageTitleFallback = withContext(Dispatchers.Main) { webView.title.orEmpty() }
            val cleanFallback = WdeContentCleaner.cleanBookTitle(pageTitleFallback, domain)

            val assembled = WdeSwipeChapterAssembler.assembleChapter(
                rawPages = pages,
                spokenChapterKeys = spokenChapterKeys,
                headerCutCache = headerCutCache,
                cacheKey = cacheKey,
                fallbackTitle = cleanFallback
            )

            return GatheredSwipeChapterResult(
                chapter = assembled,
                currentWebViewPageIndex = currentWebViewPageIndex.coerceIn(0, assembled.lastPageIndex)
            )
        } finally {
            onCapturingScreenshotChanged(false)
            onScanningChanged(false, 0)
        }
    }

    /**
     * Đưa WebView từ `currentPageIndex` tới `targetPageIndex` bằng các nhịp vuốt ngang (phải->trái hoặc trái->phải)
     * và chờ ngắn để hiệu ứng lật ổn định. Trả về `targetPageIndex` mới đạt được.
     */
    suspend fun navigateToPageIndex(
        webView: WebView,
        fromPageIndex: Int,
        toPageIndex: Int,
        isCancelled: () -> Boolean,
        onMarkProgrammaticGesture: () -> Unit
    ): Int {
        var cur = fromPageIndex
        if (cur == toPageIndex) return cur
        val stepDir = if (toPageIndex > cur) 1 else -1
        val totalSteps = abs(toPageIndex - cur).coerceAtMost(MAX_SWIPE_PAGES_PER_CHAPTER)

        repeat(totalSteps) {
            if (isCancelled() || !coroutineContext.isActive) return cur
            onMarkProgrammaticGesture()
            if (stepDir > 0) {
                WdePageTurnController.dispatchSmoothHorizontalSwipe(webView)
            } else {
                WdePageTurnController.dispatchReverseHorizontalSwipe(webView)
            }
            cur += stepDir
            delay(280L)
        }
        return cur
    }

    /**
     * Chuyển sang chương N+1 ở sát đuôi chương N trên ĐÚNG 1 WebView:
     * 1) Đưa WebView về `lastPageIndex` của chương N.
     * 2) Nếu có tọa độ nút chuyển chương đã lưu -> bấm tọa độ nút; nếu không có nút -> vuốt ngang sang trang kế.
     * 3) Chờ nội dung trang đầu N+1 khác hẳn trang 1 của chương N.
     * 4) Bật tấm chắn chạm và gom trọn chương N+1.
     */
    suspend fun transitionAndGatherNextChapter(
        webView: WebView,
        currentChapter: WdeAssembledSwipeChapter,
        currentChapterUrl: String,
        currentWebViewPageIndex: Int,
        resolveActivity: (WebView) -> Activity?,
        spokenChapterKeys: MutableSet<String>,
        headerCutCache: WdeSwipeHeaderCutCache,
        fontSignature: String,
        isCancelled: () -> Boolean,
        onMarkProgrammaticGesture: () -> Unit,
        onCapturingScreenshotChanged: (Boolean) -> Unit,
        onScanningChanged: (scanning: Boolean, pageCount: Int) -> Unit
    ): GatheredSwipeChapterResult? {
        if (isCancelled() || !coroutineContext.isActive) return null

        // Bước 1: Đưa WebView về đúng lastPageIndex trước khi chuyển chương
        navigateToPageIndex(
            webView = webView,
            fromPageIndex = currentWebViewPageIndex,
            toPageIndex = currentChapter.lastPageIndex,
            isCancelled = isCancelled,
            onMarkProgrammaticGesture = onMarkProgrammaticGesture
        )
        delay(240L)
        if (isCancelled() || !coroutineContext.isActive) return null

        // Bước 2: Bấm tọa độ nút nếu có, còn không có nút thì vuốt ngang sang trang kế
        val savedBtn = currentChapter.nextButtonTarget
        if (savedBtn != null) {
            onMarkProgrammaticGesture()
            val tapped = WdePageTurnController.dispatchTapAtRelativeCoord(
                webView = webView,
                relX = savedBtn.relX,
                relY = savedBtn.relY
            )
            Log.d(TAG, "Tapped saved swipe next button '${savedBtn.labelText}' at (${savedBtn.relX}, ${savedBtn.relY}) lastPage=${savedBtn.lastPageIndex} ok=$tapped")
            if (!tapped) {
                onMarkProgrammaticGesture()
                WdePageTurnController.dispatchSmoothHorizontalSwipe(webView)
            }
        } else {
            onMarkProgrammaticGesture()
            WdePageTurnController.dispatchSmoothHorizontalSwipe(webView)
        }

        // Bước 3: Chờ nội dung trang đầu N+1 khác hẳn trang 1 của N
        val waitDeadlineMs = SystemClock.elapsedRealtime() + 8_500L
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

            if (urlChanged && WdeScraperEngine.state.value.isPageLoading && pollIndex < 14) {
                continue
            }

            val snap = captureViewportFrame(
                webView = webView,
                resolveActivity = resolveActivity,
                onCapturingScreenshotChanged = onCapturingScreenshotChanged
            ) ?: continue

            val newHeadFp = WdeSwipeChapterAssembler.buildHeadFingerprintFromBlocks(snap.blocks)
            val isNewAnchor = WdeSwipeChapterAssembler.isNewChapterStartPage(
                pageBlocks = snap.blocks,
                readingRect = snap.readingRect,
                currentChapterKey = currentChapter.chapterKey
            )
            val headDistinct = WdeSwipeChapterAssembler.isDistinctChapterHead(
                oldHeadFp = currentChapter.headFingerprint,
                newHeadFp = newHeadFp
            )

            if (isNewAnchor || (headDistinct && (urlChanged || pollIndex >= 2))) {
                detectedNewChapterHead = true
                break
            }
        }

        if (!detectedNewChapterHead || isCancelled() || !coroutineContext.isActive) {
            return null
        }

        // Bước 4: Đã thấy trang đầu N+1 khác hẳn -> bật tấm chắn chạm, gom trọn chương N+1
        return gatherFullChapter(
            webView = webView,
            resolveActivity = resolveActivity,
            spokenChapterKeys = spokenChapterKeys,
            headerCutCache = headerCutCache,
            fontSignature = fontSignature,
            isCancelled = isCancelled,
            onMarkProgrammaticGesture = onMarkProgrammaticGesture,
            onCapturingScreenshotChanged = onCapturingScreenshotChanged,
            onScanningChanged = onScanningChanged
        )
    }

    // =========================================================================
    // Animation Settle Detection, Viewport Capture & Coordinate-Preserving OCR
    // =========================================================================

    /**
     * Chờ hiệu ứng lật trang ngang dừng hẳn trước khi chụp OCR trang tiếp theo.
     */
    private suspend fun waitForFlipAnimationSettled(
        webView: WebView,
        resolveActivity: (WebView) -> Activity?,
        onCapturingScreenshotChanged: (Boolean) -> Unit,
        isCancelled: () -> Boolean
    ) {
        delay(INITIAL_FLIP_SETTLE_MS)
        val deadline = SystemClock.elapsedRealtime() + MAX_ANIM_SETTLE_WAIT_MS
        var prevGrid: IntArray? = null

        while (SystemClock.elapsedRealtime() < deadline && !isCancelled() && coroutineContext.isActive) {
            val bmp = captureFullWebViewBitmap(
                webView = webView,
                resolveActivity = resolveActivity,
                onCapturingScreenshotChanged = onCapturingScreenshotChanged
            ) ?: break
            val curGrid = try {
                sampleReadingAreaLuminanceGrid(bmp)
            } finally {
                if (!bmp.isRecycled) bmp.recycle()
            }

            if (prevGrid != null && isReadingAreaVisuallyStatic(prevGrid, curGrid)) {
                return
            }
            prevGrid = curGrid
            delay(ANIM_POLL_INTERVAL_MS)
        }
    }

    private suspend fun captureViewportFrame(
        webView: WebView,
        resolveActivity: (WebView) -> Activity?,
        onCapturingScreenshotChanged: (Boolean) -> Unit
    ): SwipeFrameSnapshot? {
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

        return SwipeFrameSnapshot(
            readingRect = WdeOcrRect(0f, 0f, rawW, rawH),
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
