package com.example.pipeline

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.cos.COSArray
import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.io.MemoryUsageSetting
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDResources
import com.tom_roush.pdfbox.pdmodel.graphics.form.PDFormXObject
import com.tom_roush.pdfbox.pdmodel.graphics.image.PDImageXObject
import com.tom_roush.pdfbox.text.PDFTextStripper
import kotlinx.coroutines.ensureActive
import java.io.File
import java.io.FileOutputStream
import kotlin.coroutines.coroutineContext
import kotlin.math.abs

// ==================== PHẦN 4: NHẬP & ĐÓNG GÓI SÁCH (Import EPUB, PDF, TXT, MOBI, AZW3, FB2, CBZ, CBR và lưu tệp) ====================

object PdfToXhtmlConverter {

    private val chapterHeadingRegex = Regex(
        """^(CHƯƠNG|Chương|PHẦN|Phần|HỒI|Hồi|CHAPTER|Chapter|MỤC|Mục)\s+([0-9IVXLCDM]+)(\b.*)?$"""
    )
    private val pageNumberOnlyRegex = Regex(
        """^[-–—•·\s]*(?:trang|page|p\.?)?\s*\d{1,5}(?:\s*/\s*\d{1,5})?[-–—•·\s]*$""",
        RegexOption.IGNORE_CASE
    )
    private val sentenceTerminalChars = setOf('.', '!', '?', ':', ';', '…', '”', '"', '»', ')', ']')

    private const val MIN_IMAGE_EDGE_PX = 48
    private const val MIN_HIGH_RES_RENDER_WIDTH_PX = 1800
    private const val MAX_STORED_IMAGE_EDGE_PX = 2400

    private val SPECIAL_COLOR_SPACES = setOf(
        "DeviceCMYK",
        "DeviceN",
        "Separation",
        "Indexed"
    )

    private val SPECIAL_IMAGE_FILTERS = setOf(
        "JPXDecode",
        "JBIG2Decode",
        "CCITTFaxDecode"
    )

    private data class PageImageExtractionResult(
        val savedFileNames: List<String>,
        val needsPdfRendererFallback: Boolean
    )

    private sealed class ChapterBlock {
        data class Text(val content: String) : ChapterBlock()
        data class Image(val relativeHref: String, val caption: String) : ChapterBlock()
    }

    suspend fun convertToXhtmlChapters(
        context: Context,
        pdfFile: File,
        bookTitle: String,
        outputTextDir: File,
        onPageProgress: (currentPage: Int, totalPages: Int) -> Unit,
        outputImagesDir: File? = null
    ): List<ChapterDescriptor> {
        PDFBoxResourceLoader.init(context.applicationContext)
        outputTextDir.mkdirs()
        val imagesDir = (outputImagesDir ?: File(outputTextDir.parentFile ?: outputTextDir, "Images")).apply {
            mkdirs()
        }

        // Độ phân giải render tối thiểu gấp 2x chiều rộng màn hình (sắc nét cho biểu đồ & hình minh họa PDF)
        val screenWidthPx = runCatching {
            context.applicationContext.resources.displayMetrics.widthPixels
        }.getOrDefault(1080).coerceAtLeast(900)
        val targetRenderWidthPx = (screenWidthPx * 2).coerceIn(MIN_HIGH_RES_RENDER_WIDTH_PX, MAX_STORED_IMAGE_EDGE_PX)

        val rendererPfd = runCatching {
            ParcelFileDescriptor.open(pdfFile, ParcelFileDescriptor.MODE_READ_ONLY)
        }.getOrNull()
        val pdfRenderer = rendererPfd?.let { pfd ->
            runCatching { PdfRenderer(pfd) }.getOrNull()
        }

        try {
            // Stream PDF with temp-file backing to stay well within 4GB RAM device limits
            PDDocument.load(pdfFile, MemoryUsageSetting.setupTempFileOnly()).use { document ->
                val totalPages = document.numberOfPages
                if (totalPages <= 0) {
                    throw IllegalStateException("Tệp PDF không có trang nội dung nào.")
                }

                val stripper = PDFTextStripper().apply {
                    sortByPosition = true
                    lineSeparator = "\n"
                }

                // Pass 1 (lightweight sample): detect repeating headers & footers
                val sampleStep = (totalPages / 24).coerceAtLeast(1)
                val topLineFreq = mutableMapOf<String, Int>()
                val bottomLineFreq = mutableMapOf<String, Int>()
                var sampledCount = 0

                var samplePage = 1
                while (samplePage <= totalPages) {
                    coroutineContext.ensureActive()
                    stripper.startPage = samplePage
                    stripper.endPage = samplePage
                    val lines = stripper.getText(document)
                        .lines()
                        .map { it.trim() }
                        .filter { it.isNotEmpty() }
                    if (lines.isNotEmpty()) {
                        sampledCount++
                        val first = normalizeHeaderKey(lines.first())
                        val last = normalizeHeaderKey(lines.last())
                        if (first.length in 2..90) {
                            topLineFreq[first] = (topLineFreq[first] ?: 0) + 1
                        }
                        if (last.length in 2..90 && lines.size > 1) {
                            bottomLineFreq[last] = (bottomLineFreq[last] ?: 0) + 1
                        }
                    }
                    samplePage += sampleStep
                }

                val repeatThreshold = (sampledCount * 0.35).toInt().coerceAtLeast(3)
                val repeatingHeaders = topLineFreq.filterValues { it >= repeatThreshold }.keys
                val repeatingFooters = bottomLineFreq.filterValues { it >= repeatThreshold }.keys

                // Pass 2: Stream page-by-page, extract text AND crisp illustrations/diagrams
                val chapters = mutableListOf<ChapterDescriptor>()
                var currentChapterTitle = bookTitle
                val currentBlocks = mutableListOf<ChapterBlock>()
                val paragraphBuffer = StringBuilder()
                var pagesInCurrentChapter = 0
                var chapterCounter = 0
                var globalImageIndex = 0

                fun flushParagraph() {
                    val text = paragraphBuffer.toString().trim()
                    if (text.isNotEmpty()) {
                        currentBlocks.add(ChapterBlock.Text(text))
                    }
                    paragraphBuffer.clear()
                }

                fun flushChapterToDisk() {
                    flushParagraph()
                    if (currentBlocks.isEmpty()) return
                    chapterCounter++
                    val fileName = "chapter_%04d.xhtml".format(chapterCounter)
                    val outFile = File(outputTextDir, fileName)
                    writeXhtmlChapter(outFile, currentChapterTitle, currentBlocks)
                    chapters.add(
                        ChapterDescriptor(
                            id = "chap_$chapterCounter",
                            fileName = fileName,
                            title = currentChapterTitle,
                            filePath = outFile.absolutePath
                        )
                    )
                    currentBlocks.clear()
                    pagesInCurrentChapter = 0
                }

                for (pageNum in 1..totalPages) {
                    coroutineContext.ensureActive()
                    onPageProgress(pageNum, totalPages)

                    stripper.startPage = pageNum
                    stripper.endPage = pageNum
                    val rawPageText = stripper.getText(document)
                    val rawLines = rawPageText.lines()

                    val cleanedLines = rawLines.mapIndexedNotNull { idx, rawLine ->
                        val trimmed = rawLine.trim()
                        if (trimmed.isEmpty()) return@mapIndexedNotNull ""
                        if (pageNumberOnlyRegex.matches(trimmed)) return@mapIndexedNotNull null
                        val key = normalizeHeaderKey(trimmed)
                        if (idx <= 1 && key in repeatingHeaders) return@mapIndexedNotNull null
                        if (idx >= rawLines.size - 2 && key in repeatingFooters) return@mapIndexedNotNull null
                        trimmed
                    }

                    val nonEmptyTextChars = cleanedLines.sumOf { it.length }

                    for (line in cleanedLines) {
                        if (line.isEmpty()) {
                            val bufStr = paragraphBuffer.toString().trimEnd()
                            if (bufStr.isNotEmpty() && endsSentence(bufStr)) {
                                flushParagraph()
                            }
                            continue
                        }

                        if (chapterHeadingRegex.matches(line) && line.length <= 100) {
                            flushChapterToDisk()
                            currentChapterTitle = line
                            continue
                        }

                        if (paragraphBuffer.isEmpty()) {
                            paragraphBuffer.append(line)
                        } else {
                            val prevText = paragraphBuffer.toString().trimEnd()
                            if (shouldJoinHardWrappedLine(prevText, line)) {
                                if (prevText.endsWith("-") && !prevText.endsWith(" -")) {
                                    paragraphBuffer.setLength(prevText.length - 1)
                                    paragraphBuffer.append(line)
                                } else {
                                    paragraphBuffer.append(' ').append(line)
                                }
                            } else {
                                flushParagraph()
                                paragraphBuffer.append(line)
                            }
                        }
                    }

                    // Trích xuất hình minh họa / biểu đồ từ trang PDF:
                    // Nếu gặp ảnh nén đặc biệt (CMYK, JPEG2000, JBIG2, mặt nạ alpha, vector) hoặc bóc ảnh thô lỗi,
                    // dùng trực tiếp Android PdfRenderer để render trang thành PNG độ phân giải cao (>= 2x màn hình).
                    val page = document.getPage(pageNum - 1)
                    val extraction = extractPageEmbeddedImages(
                        resources = page.resources,
                        imagesDir = imagesDir,
                        pageNum = pageNum,
                        nextIndex = { ++globalImageIndex }
                    )

                    val hasVisualVectors = extraction.savedFileNames.isEmpty() &&
                        (nonEmptyTextChars < 35 || pageHasSignificantVectorGraphics(page))

                    if (extraction.needsPdfRendererFallback || hasVisualVectors) {
                        val renderedName = if (pdfRenderer != null && pageNum - 1 < pdfRenderer.pageCount) {
                            renderPdfPageToCrispPng(
                                renderer = pdfRenderer,
                                pageIndex = pageNum - 1,
                                imagesDir = imagesDir,
                                pageNum = pageNum,
                                imageSeq = ++globalImageIndex,
                                targetWidthPx = targetRenderWidthPx
                            )
                        } else {
                            null
                        }

                        if (renderedName != null) {
                            // Nếu đã render trọn trang sắc nét bằng PdfRenderer khi bóc ảnh thô lỗi/CMYK/vector,
                            // xóa các ảnh lẻ một phần (nếu có) để tránh lặp hình trên cùng trang.
                            extraction.savedFileNames.forEach { partial ->
                                runCatching { File(imagesDir, partial).delete() }
                            }
                            flushParagraph()
                            currentBlocks.add(
                                ChapterBlock.Image(
                                    relativeHref = "../Images/$renderedName",
                                    caption = ""
                                )
                            )
                        } else if (extraction.savedFileNames.isNotEmpty()) {
                            flushParagraph()
                            extraction.savedFileNames.forEach { fileName ->
                                currentBlocks.add(
                                    ChapterBlock.Image(
                                        relativeHref = "../Images/$fileName",
                                        caption = ""
                                    )
                                )
                            }
                        }
                    } else if (extraction.savedFileNames.isNotEmpty()) {
                        flushParagraph()
                        extraction.savedFileNames.forEach { fileName ->
                            currentBlocks.add(
                                ChapterBlock.Image(
                                    relativeHref = "../Images/$fileName",
                                    caption = ""
                                )
                            )
                        }
                    }

                    pagesInCurrentChapter++
                    // Split into manageable chapter chunks if PDF has no explicit chapter headings
                    if (pagesInCurrentChapter >= 16 && chapters.isEmpty() && pageNum < totalPages) {
                        flushChapterToDisk()
                        currentChapterTitle = "Phần ${chapterCounter + 1}"
                    } else if (pagesInCurrentChapter >= 24 && pageNum < totalPages) {
                        flushChapterToDisk()
                        currentChapterTitle = "Phần ${chapterCounter + 1}"
                    }
                }

                flushChapterToDisk()

                if (chapters.isEmpty()) {
                    throw IllegalStateException("Không trích xuất được nội dung từ tệp PDF.")
                }

                return chapters
            }
        } finally {
            runCatching { pdfRenderer?.close() }
            runCatching { rendererPfd?.close() }
        }
    }

    private fun extractPageEmbeddedImages(
        resources: PDResources?,
        imagesDir: File,
        pageNum: Int,
        nextIndex: () -> Int,
        visitedForms: MutableSet<Any> = HashSet()
    ): PageImageExtractionResult {
        if (resources == null) return PageImageExtractionResult(emptyList(), false)
        val savedNames = mutableListOf<String>()
        var needsFallback = false
        val xObjectNames = runCatching { resources.xObjectNames }.getOrNull()
            ?: return PageImageExtractionResult(emptyList(), false)

        for (name in xObjectNames) {
            val xObject = runCatching { resources.getXObject(name) }.getOrNull()
            if (xObject == null) {
                needsFallback = true
                continue
            }
            when (xObject) {
                is PDImageXObject -> {
                    if (xObject.width < MIN_IMAGE_EDGE_PX || xObject.height < MIN_IMAGE_EDGE_PX) {
                        continue
                    }
                    // Bỏ qua đường kẻ ngang/dọc trang trí quá mỏng
                    val aspect = xObject.width.toFloat() / xObject.height.coerceAtLeast(1).toFloat()
                    if (aspect > 18f || aspect < 0.055f) continue

                    // Phát hiện ảnh nén đặc biệt (CMYK, JPEG2000, JBIG2, mặt nạ alpha/stencil)
                    // để ưu tiên render trực tiếp qua PdfRenderer tránh vỡ màu hoặc khung xanh thay thế
                    if (requiresPdfRendererDecoding(xObject)) {
                        needsFallback = true
                        continue
                    }

                    val bitmap = runCatching { xObject.image }.getOrNull()
                    if (bitmap == null) {
                        needsFallback = true
                        continue
                    }
                    try {
                        // Loại bỏ mảng màu đơn sắc hoặc dải màu nền phẳng không có chi tiết minh họa thật
                        if (isUniformOrFlatGradientBitmap(bitmap)) {
                            needsFallback = true
                            continue
                        }
                        val seq = nextIndex()
                        val scaled = downscaleIfHuge(bitmap)
                        val fileName = "pdf_p%04d_%04d.png".format(pageNum, seq)
                        val outFile = File(imagesDir, fileName)
                        val saved = saveBitmapCrispPng(scaled, outFile)
                        if (scaled !== bitmap) {
                            scaled.recycle()
                        }
                        if (saved) {
                            savedNames.add(fileName)
                        } else {
                            needsFallback = true
                        }
                    } finally {
                        if (!bitmap.isRecycled) {
                            bitmap.recycle()
                        }
                    }
                }
                is PDFormXObject -> {
                    val key = xObject.cosObject
                    if (visitedForms.add(key)) {
                        val nested = extractPageEmbeddedImages(
                            resources = xObject.resources,
                            imagesDir = imagesDir,
                            pageNum = pageNum,
                            nextIndex = nextIndex,
                            visitedForms = visitedForms
                        )
                        savedNames.addAll(nested.savedFileNames)
                        if (nested.needsPdfRendererFallback) {
                            needsFallback = true
                        } else if (nested.savedFileNames.isEmpty()) {
                            // PDFormXObject không chứa ảnh raster -> nhiều khả năng là biểu đồ/hình vẽ vector
                            needsFallback = true
                        }
                    }
                }
            }
        }
        return PageImageExtractionResult(savedNames, needsFallback)
    }

    /**
     * Kiểm tra XObject ảnh có dùng không gian màu CMYK/DeviceN/Indexed, nén JPEG2000/JBIG2,
     * hoặc mặt nạ mềm (SoftMask / Stencil) mà bộ bóc ảnh thô PDFBox-Android thường giải mã sai màu.
     */
    private fun requiresPdfRendererDecoding(xObject: PDImageXObject): Boolean {
        if (runCatching { xObject.isStencil }.getOrDefault(false)) return true
        if (runCatching { xObject.softMask != null }.getOrDefault(false)) return true

        val csName = runCatching { xObject.colorSpace?.name }.getOrNull()
        if (csName != null && csName in SPECIAL_COLOR_SPACES) return true
        val numComponents = runCatching { xObject.colorSpace?.numberOfComponents }.getOrNull() ?: 3
        if (numComponents >= 4) return true

        val filterObj = runCatching { xObject.cosObject.getDictionaryObject(COSName.FILTER) }.getOrNull()
        when (filterObj) {
            is COSName -> if (filterObj.name in SPECIAL_IMAGE_FILTERS) return true
            is COSArray -> {
                for (i in 0 until filterObj.size()) {
                    val item = filterObj.getObject(i)
                    if (item is COSName && item.name in SPECIAL_IMAGE_FILTERS) return true
                }
            }
        }
        return false
    }

    /**
     * Kiểm tra nhanh xem bitmap trích xuất thô có phải chỉ là khung nền phẳng / gradient đơn điệu
     * (không chứa nét vẽ hay chi tiết ảnh thật) hay không.
     */
    private fun isUniformOrFlatGradientBitmap(bitmap: Bitmap): Boolean {
        val w = bitmap.width
        val h = bitmap.height
        if (w < 8 || h < 8) return true
        val grid = 12
        var edgeSamples = 0
        var totalPairs = 0
        val colorBuckets = HashSet<Int>(32)

        for (gy in 0 until grid) {
            val y = ((gy + 0.5f) / grid * h).toInt().coerceIn(0, h - 1)
            var prevPixel = 0
            for (gx in 0 until grid) {
                val x = ((gx + 0.5f) / grid * w).toInt().coerceIn(0, w - 1)
                val px = bitmap.getPixel(x, y)
                val r = Color.red(px)
                val g = Color.green(px)
                val b = Color.blue(px)
                colorBuckets.add(((r shr 5) shl 6) or ((g shr 5) shl 3) or (b shr 5))
                if (gx > 0) {
                    totalPairs++
                    val diff = abs(r - Color.red(prevPixel)) +
                        abs(g - Color.green(prevPixel)) +
                        abs(b - Color.blue(prevPixel))
                    if (diff >= 36) edgeSamples++
                }
                prevPixel = px
            }
        }
        // Chỉ có 1–2 tông màu phẳng hoặc hoàn toàn không có biên tương phản nội bộ
        return colorBuckets.size <= 2 || (totalPairs > 0 && edgeSamples == 0)
    }

    /**
     * Phát hiện trang PDF có chứa biểu đồ / sơ đồ vector vẽ trực tiếp bằng lệnh path/curve/shading.
     */
    private fun pageHasSignificantVectorGraphics(page: PDPage): Boolean {
        return runCatching {
            val bytes = page.contents?.use { input ->
                val maxRead = 64 * 1024
                val buf = ByteArray(maxRead)
                var total = 0
                while (total < maxRead) {
                    val n = input.read(buf, total, maxRead - total)
                    if (n <= 0) break
                    total += n
                }
                String(buf, 0, total, Charsets.ISO_8859_1)
            } ?: return@runCatching false

            val curveAndPathOps = Regex("""(?:^|\s)(?:c|v|y|re|sh)(?:\s|$)""").findAll(bytes).count()
            val strokeFillOps = Regex("""(?:^|\s)(?:S|s|f|F|f\*|B|B\*|b|b\*)(?:\s|$)""").findAll(bytes).count()
            curveAndPathOps >= 10 && strokeFillOps >= 6
        }.getOrDefault(false)
    }

    /**
     * Render trực tiếp trang PDF bằng `android.graphics.pdf.PdfRenderer` thành tệp PNG sắc nét
     * (độ phân giải tối thiểu 2x chiều rộng màn hình) và cắt gọn viền trắng dư thừa xung quanh.
     */
    private fun renderPdfPageToCrispPng(
        renderer: PdfRenderer,
        pageIndex: Int,
        imagesDir: File,
        pageNum: Int,
        imageSeq: Int,
        targetWidthPx: Int
    ): String? {
        return runCatching {
            renderer.openPage(pageIndex).use { page ->
                val srcW = page.width.coerceAtLeast(1)
                val srcH = page.height.coerceAtLeast(1)
                val desiredScale = (targetWidthPx.toFloat() / srcW.toFloat()).coerceIn(2.0f, 3.5f)
                var targetW = (srcW * desiredScale).toInt().coerceAtLeast(640)
                var targetH = (srcH * desiredScale).toInt().coerceAtLeast(640)
                val maxEdge = maxOf(targetW, targetH)
                if (maxEdge > MAX_STORED_IMAGE_EDGE_PX) {
                    val down = MAX_STORED_IMAGE_EDGE_PX.toFloat() / maxEdge.toFloat()
                    targetW = (targetW * down).toInt().coerceAtLeast(320)
                    targetH = (targetH * down).toInt().coerceAtLeast(320)
                }

                val bmp = Bitmap.createBitmap(targetW, targetH, Bitmap.Config.ARGB_8888)
                try {
                    val canvas = Canvas(bmp)
                    canvas.drawColor(Color.WHITE)
                    page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)

                    val cropped = cropExcessWhiteMargins(bmp, paddingPx = 28)
                    val fileName = "pdf_page_%04d_%04d.png".format(pageNum, imageSeq)
                    val outFile = File(imagesDir, fileName)
                    val saved = try {
                        saveBitmapCrispPng(cropped, outFile)
                    } finally {
                        if (cropped !== bmp && !cropped.isRecycled) {
                            cropped.recycle()
                        }
                    }
                    if (saved) fileName else null
                } finally {
                    if (!bmp.isRecycled) bmp.recycle()
                }
            }
        }.getOrNull()
    }

    /**
     * Cắt gọn phần viền trắng rỗng quá rộng ở 4 cạnh trang PDF đã render để hình minh họa/biểu đồ
     * hiển thị to, sắc nét và cân đối trong khung đọc sách.
     */
    private fun cropExcessWhiteMargins(src: Bitmap, paddingPx: Int): Bitmap {
        val w = src.width
        val h = src.height
        if (w < 64 || h < 64) return src

        val step = 4
        var minX = w
        var minY = h
        var maxX = -1
        var maxY = -1
        val rowBuf = IntArray(w)

        var y = 0
        while (y < h) {
            src.getPixels(rowBuf, 0, w, 0, y, w, 1)
            var x = 0
            while (x < w) {
                val px = rowBuf[x]
                val r = Color.red(px)
                val g = Color.green(px)
                val b = Color.blue(px)
                if (r < 246 || g < 246 || b < 246) {
                    if (x < minX) minX = x
                    if (x > maxX) maxX = x
                    if (y < minY) minY = y
                    if (y > maxY) maxY = y
                }
                x += step
            }
            y += step
        }

        if (maxX <= minX || maxY <= minY) return src
        val left = (minX - paddingPx).coerceAtLeast(0)
        val top = (minY - paddingPx).coerceAtLeast(0)
        val right = (maxX + paddingPx + step).coerceAtMost(w)
        val bottom = (maxY + paddingPx + step).coerceAtMost(h)
        val cropW = right - left
        val cropH = bottom - top

        // Chỉ cắt nếu thực sự loại bỏ được viền trắng đáng kể và vùng ảnh còn đủ kích thước hợp lệ
        if (cropW < 80 || cropH < 80) return src
        if (cropW >= w - 16 && cropH >= h - 16) return src

        return runCatching {
            Bitmap.createBitmap(src, left, top, cropW, cropH)
        }.getOrDefault(src)
    }

    private fun downscaleIfHuge(src: Bitmap): Bitmap {
        val maxEdge = maxOf(src.width, src.height)
        if (maxEdge <= MAX_STORED_IMAGE_EDGE_PX) return src
        val ratio = MAX_STORED_IMAGE_EDGE_PX.toFloat() / maxEdge.toFloat()
        val w = (src.width * ratio).toInt().coerceAtLeast(1)
        val h = (src.height * ratio).toInt().coerceAtLeast(1)
        return Bitmap.createScaledBitmap(src, w, h, true)
    }

    private fun saveBitmapCrispPng(bitmap: Bitmap, outFile: File): Boolean {
        return runCatching {
            val flattened = if (bitmap.hasAlpha()) {
                val rgb = Bitmap.createBitmap(bitmap.width, bitmap.height, Bitmap.Config.ARGB_8888)
                val canvas = Canvas(rgb)
                canvas.drawColor(Color.WHITE)
                canvas.drawBitmap(bitmap, 0f, 0f, null)
                rgb
            } else {
                bitmap
            }
            try {
                FileOutputStream(outFile).use { fos ->
                    flattened.compress(Bitmap.CompressFormat.PNG, 100, fos)
                }
            } finally {
                if (flattened !== bitmap && !flattened.isRecycled) {
                    flattened.recycle()
                }
            }
            outFile.exists() && outFile.length() > 0L
        }.getOrDefault(false)
    }

    private fun normalizeHeaderKey(line: String): String {
        return line.replace(Regex("""\d+"""), "#")
            .replace(Regex("""\s+"""), " ")
            .trim()
            .lowercase()
    }

    private fun endsSentence(text: String): Boolean {
        val lastChar = text.lastOrNull() ?: return true
        return lastChar in sentenceTerminalChars
    }

    private fun shouldJoinHardWrappedLine(prevLine: String, nextLine: String): Boolean {
        if (prevLine.isEmpty() || nextLine.isEmpty()) return false
        val firstNext = nextLine.first()
        if (firstNext == '-' || firstNext == '–' || firstNext == '—' || firstNext == '•') {
            return false
        }
        if (!endsSentence(prevLine)) {
            return true
        }
        return firstNext.isLowerCase()
    }

    private fun writeXhtmlChapter(file: File, title: String, blocks: List<ChapterBlock>) {
        val escapedTitle = escapeXml(title)
        val sb = StringBuilder(blocks.size * 140)
        sb.appendLine("""<?xml version="1.0" encoding="UTF-8"?>""")
        sb.appendLine("""<!DOCTYPE html>""")
        sb.appendLine("""<html xmlns="http://www.w3.org/1999/xhtml" xml:lang="vi" lang="vi">""")
        sb.appendLine("<head>")
        sb.appendLine("""  <meta charset="UTF-8" />""")
        sb.appendLine("""  <title>$escapedTitle</title>""")
        sb.appendLine("""  <link rel="stylesheet" type="text/css" href="../Styles/style.css" />""")
        sb.appendLine("</head>")
        sb.appendLine("<body>")
        sb.appendLine("""  <h1>$escapedTitle</h1>""")
        for (block in blocks) {
            when (block) {
                is ChapterBlock.Text -> {
                    sb.appendLine("""  <p>${escapeXml(block.content)}</p>""")
                }
                is ChapterBlock.Image -> {
                    val escapedHref = escapeXml(block.relativeHref)
                    val escapedCaption = escapeXml(block.caption)
                    sb.appendLine("""  <figure class="pdf-figure">""")
                    sb.appendLine("""    <img src="$escapedHref" alt="$escapedCaption" />""")
                    if (block.caption.isNotBlank()) {
                        sb.appendLine("""    <figcaption>$escapedCaption</figcaption>""")
                    }
                    sb.appendLine("""  </figure>""")
                }
            }
        }
        sb.appendLine("</body>")
        sb.appendLine("</html>")
        file.writeText(sb.toString(), Charsets.UTF_8)
    }

    private fun escapeXml(text: String): String {
        return text
            .replace("&", "&amp;")
            .replace("<", "&lt;")
            .replace(">", "&gt;")
            .replace("\"", "&quot;")
            .replace("'", "&#39;")
    }
}
