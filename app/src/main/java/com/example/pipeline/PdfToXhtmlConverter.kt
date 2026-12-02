package com.example.pipeline

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.io.MemoryUsageSetting
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDResources
import com.tom_roush.pdfbox.pdmodel.graphics.form.PDFormXObject
import com.tom_roush.pdfbox.pdmodel.graphics.image.PDImageXObject
import com.tom_roush.pdfbox.text.PDFTextStripper
import kotlinx.coroutines.ensureActive
import java.io.File
import java.io.FileOutputStream
import kotlin.coroutines.coroutineContext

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
    private const val MAX_RENDER_PAGE_WIDTH_PX = 1280
    private const val MAX_STORED_IMAGE_EDGE_PX = 1800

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

                // Pass 2: Stream page-by-page, extract text AND embedded images/diagrams in order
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

                    // Extract embedded illustrations, charts, and diagrams from this PDF page
                    val page = document.getPage(pageNum - 1)
                    val extractedOnPage = extractPageEmbeddedImages(
                        resources = page.resources,
                        imagesDir = imagesDir,
                        pageNum = pageNum,
                        nextIndex = { ++globalImageIndex }
                    )

                    if (extractedOnPage.isNotEmpty()) {
                        flushParagraph()
                        extractedOnPage.forEach { fileName ->
                            currentBlocks.add(
                                ChapterBlock.Image(
                                    relativeHref = "../Images/$fileName",
                                    caption = "Hình minh họa — Trang $pageNum"
                                )
                            )
                        }
                    } else if (nonEmptyTextChars < 35 && pdfRenderer != null && pageNum - 1 < pdfRenderer.pageCount) {
                        // Full-page vector diagram, chart, or scanned illustration page -> render crisply
                        val renderedName = renderPdfPageToImage(
                            renderer = pdfRenderer,
                            pageIndex = pageNum - 1,
                            imagesDir = imagesDir,
                            pageNum = pageNum,
                            imageSeq = ++globalImageIndex
                        )
                        if (renderedName != null) {
                            flushParagraph()
                            currentBlocks.add(
                                ChapterBlock.Image(
                                    relativeHref = "../Images/$renderedName",
                                    caption = "Trang hình minh họa $pageNum"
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
    ): List<String> {
        if (resources == null) return emptyList()
        val savedNames = mutableListOf<String>()
        val xObjectNames = runCatching { resources.xObjectNames }.getOrNull() ?: return emptyList()

        for (name in xObjectNames) {
            val xObject = runCatching { resources.getXObject(name) }.getOrNull() ?: continue
            when (xObject) {
                is PDImageXObject -> {
                    if (xObject.width < MIN_IMAGE_EDGE_PX || xObject.height < MIN_IMAGE_EDGE_PX) {
                        continue
                    }
                    // Skip tiny decorative horizontal rules / thin bars
                    val aspect = xObject.width.toFloat() / xObject.height.coerceAtLeast(1).toFloat()
                    if (aspect > 18f || aspect < 0.055f) continue

                    val bitmap = runCatching { xObject.image }.getOrNull() ?: continue
                    try {
                        val seq = nextIndex()
                        val scaled = downscaleIfHuge(bitmap)
                        val fileName = "pdf_p%04d_%04d.jpg".format(pageNum, seq)
                        val outFile = File(imagesDir, fileName)
                        val saved = saveBitmapCrisp(scaled, outFile)
                        if (scaled !== bitmap) {
                            scaled.recycle()
                        }
                        if (saved) {
                            savedNames.add(fileName)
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
                        savedNames.addAll(
                            extractPageEmbeddedImages(
                                resources = xObject.resources,
                                imagesDir = imagesDir,
                                pageNum = pageNum,
                                nextIndex = nextIndex,
                                visitedForms = visitedForms
                            )
                        )
                    }
                }
            }
        }
        return savedNames
    }

    private fun renderPdfPageToImage(
        renderer: PdfRenderer,
        pageIndex: Int,
        imagesDir: File,
        pageNum: Int,
        imageSeq: Int
    ): String? {
        return runCatching {
            renderer.openPage(pageIndex).use { page ->
                val srcW = page.width.coerceAtLeast(1)
                val srcH = page.height.coerceAtLeast(1)
                val scale = (MAX_RENDER_PAGE_WIDTH_PX.toFloat() / srcW.toFloat()).coerceIn(1.0f, 2.2f)
                val targetW = (srcW * scale).toInt().coerceIn(320, MAX_STORED_IMAGE_EDGE_PX)
                val targetH = (srcH * scale).toInt().coerceIn(320, MAX_STORED_IMAGE_EDGE_PX)
                val bmp = Bitmap.createBitmap(targetW, targetH, Bitmap.Config.ARGB_8888)
                try {
                    val canvas = Canvas(bmp)
                    canvas.drawColor(Color.WHITE)
                    page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    val fileName = "pdf_page_%04d_%04d.jpg".format(pageNum, imageSeq)
                    val outFile = File(imagesDir, fileName)
                    if (saveBitmapCrisp(bmp, outFile)) fileName else null
                } finally {
                    if (!bmp.isRecycled) bmp.recycle()
                }
            }
        }.getOrNull()
    }

    private fun downscaleIfHuge(src: Bitmap): Bitmap {
        val maxEdge = maxOf(src.width, src.height)
        if (maxEdge <= MAX_STORED_IMAGE_EDGE_PX) return src
        val ratio = MAX_STORED_IMAGE_EDGE_PX.toFloat() / maxEdge.toFloat()
        val w = (src.width * ratio).toInt().coerceAtLeast(1)
        val h = (src.height * ratio).toInt().coerceAtLeast(1)
        return Bitmap.createScaledBitmap(src, w, h, true)
    }

    private fun saveBitmapCrisp(bitmap: Bitmap, outFile: File): Boolean {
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
                    flattened.compress(Bitmap.CompressFormat.JPEG, 92, fos)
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
