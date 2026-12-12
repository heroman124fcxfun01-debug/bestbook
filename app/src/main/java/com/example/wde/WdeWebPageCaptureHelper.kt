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
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.PixelCopy
import android.webkit.WebView
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.TextRecognizer
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject
import org.json.JSONTokener
import java.text.Normalizer
import java.util.Locale
import kotlin.coroutines.resume
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Kết quả chụp/trích xuất nội dung 1 trang WebView dùng cho bộ quét gom EPUB (`WdeScraperEngine`).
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
 * Bộ hỗ trợ chụp trang WebView (DOM + ML Kit OCR dự phòng) và so sánh dấu vân tay chống trùng
 * dành riêng cho bộ quét gom EPUB trong WDE.
 */
object WdeWebPageCaptureHelper {

    private const val TAG = "WdeWebPageCaptureHelper"
    internal const val PAGE_SETTLE_DELAY_MS = 500L
    private const val MAX_OCR_WIDTH_PX = 1280
    private const val CROP_MARGIN_FRACTION = 0.02f
    private const val OCR_PROCESS_TIMEOUT_MS = 6_000L

    @Volatile
    var preferredPageTurnMode: WdeLivePageTurnMode = WdeLivePageTurnMode.HORIZONTAL_SWIPE

    @Volatile
    private var textRecognizer: TextRecognizer? = null

    suspend fun captureWebViewPageContent(
        webView: WebView,
        mode: WdeLivePageTurnMode
    ): WdeCapturedPageContent {
        WdePageTurnController.rebindActiveIframe(webView)

        val currentUrl = withContext(Dispatchers.Main) { webView.url.orEmpty() }
        val pageTitleFallback = withContext(Dispatchers.Main) { webView.title.orEmpty() }
        val host = runCatching { Uri.parse(currentUrl).host.orEmpty() }.getOrDefault("")

        val rawAnalyze = WdePageTurnController.evaluateJsSuspend(
            webView = webView,
            script = WdeDomExtractorJs.ANALYZE_AND_EXTRACT_JS,
            timeoutMs = 3_200L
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

        if (mode == WdeLivePageTurnMode.VERTICAL_SCROLL_NEXT && analyzeObj != null) {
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

        var ocrText = captureAndOcrWebViewPage(webView)
        if (ocrText.trim().length < 15) {
            delay(350L)
            val retryOcr = captureAndOcrWebViewPage(webView)
            if (retryOcr.trim().length > ocrText.trim().length) {
                ocrText = retryOcr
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

    private suspend fun extractCleanedDomFromAnalyze(
        analyzeObj: JSONObject,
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

    private suspend fun captureAndOcrWebViewPage(webView: WebView): String {
        val bitmap = captureCroppedScaledBitmap(webView) ?: return ""
        return try {
            runMlKitOcr(bitmap)
        } finally {
            if (!bitmap.isRecycled) {
                bitmap.recycle()
            }
        }
    }

    private suspend fun captureCroppedScaledBitmap(webView: WebView): Bitmap? {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val gpuBmp = captureViaPixelCopy(webView)
            if (gpuBmp != null) {
                if (hasMeaningfulVisualContent(gpuBmp)) {
                    return cropAndScaleForOcr(gpuBmp)
                } else if (!gpuBmp.isRecycled) {
                    gpuBmp.recycle()
                }
            }
        }
        val swBmp = captureViaSoftwareDraw(webView) ?: return null
        return cropAndScaleForOcr(swBmp)
    }

    private suspend fun captureViaPixelCopy(webView: WebView): Bitmap? = withContext(Dispatchers.Main) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return@withContext null
        if (!webView.isAttachedToWindow || webView.width < 64 || webView.height < 64) return@withContext null
        val activity = resolveHostActivity(webView) ?: return@withContext null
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
            canvas.drawColor(
                if (WdeScraperEngine.isActiveWebReaderDarkPaper()) Color.rgb(20, 20, 22)
                else Color.WHITE
            )
            canvas.translate(-webView.scrollX.toFloat(), -webView.scrollY.toFloat())
            webView.draw(canvas)
            bmp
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

    private fun resolveHostActivity(webView: WebView): Activity? {
        unwrapActivity(webView.context)?.let { return it }
        var parentView = webView.parent as? android.view.View
        var guard = 0
        while (parentView != null && guard++ < 16) {
            unwrapActivity(parentView.context)?.let { return it }
            parentView = parentView.parent as? android.view.View
        }
        return unwrapActivity(webView.rootView?.context)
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
        for (r in 1..18) {
            val y = (h * r) / 19
            for (c in 1..14) {
                val x = (w * c) / 15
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
        for (r in 1..12) {
            val y = (h * r) / 13
            for (c in 1..10) {
                val x = (w * c) / 11
                val px = bitmap.getPixel(x, y)
                sum += (Color.red(px) * 299 + Color.green(px) * 587 + Color.blue(px) * 114) / 1000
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
                            val sb = StringBuilder()
                            for (block in visionText.textBlocks) {
                                for (line in block.lines) {
                                    val t = line.text.trim()
                                    if (t.isNotEmpty()) {
                                        sb.append(t).append('\n')
                                    }
                                }
                            }
                            if (cont.isActive) cont.resume(sb.toString().trim())
                        }
                        .addOnFailureListener {
                            if (cont.isActive) cont.resume("")
                        }
                }
            }.orEmpty()
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Throwable) {
            ""
        }
    }

    private fun decodeJsString(raw: String): String {
        val trimmed = raw.trim()
        if (trimmed.isEmpty() || trimmed == "null" || trimmed == "undefined") return ""
        return runCatching {
            val tok = JSONTokener(trimmed).nextValue()
            tok?.toString().orEmpty()
        }.getOrDefault(trimmed.trim('"'))
    }
}
