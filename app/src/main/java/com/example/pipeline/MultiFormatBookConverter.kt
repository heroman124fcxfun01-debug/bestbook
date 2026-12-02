package com.example.pipeline

import android.content.Context
import android.util.Base64
import com.github.junrar.Archive
import org.jsoup.Jsoup
import org.jsoup.nodes.Element
import org.jsoup.parser.Parser
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction
import java.nio.charset.StandardCharsets
import java.util.zip.ZipInputStream

// ==================== PHẦN 4: NHẬP & ĐÓNG GÓI SÁCH (Import EPUB, PDF, TXT, MOBI, AZW3, FB2, CBZ, CBR và lưu tệp) ====================

data class ConvertedBookContent(
    val title: String,
    val author: String,
    val chapters: List<ChapterDescriptor>,
    val coverBytes: ByteArray?,
    val imageRelativePaths: List<String>
)

data class ComicExtractionResult(
    val title: String,
    val pagePaths: List<String>,
    val coverSourcePath: String?
)

/**
 * Multi-format converter & extractor for `.txt`, `.fb2` (`.fb2.zip`), `.mobi`, `.azw3`, `.pdf`,
 * and comic archives `.cbz` / `.cbr`.
 *
 * IMPORTANT:
 * - Text extraction methods here do NOT run any text-cleaning filters so "Không quét" ->
 *   "Giữ nguyên file đọc" / "Chuyển thành EPUB" preserves the exact original wording.
 * - Comics (`.cbz`, `.cbr`) NEVER go through text cleaning or format conversion.
 */
object MultiFormatBookConverter {

    private val comicImageExtensions = setOf("jpg", "jpeg", "png", "webp", "gif", "bmp")

    private val chapterHeadingRegex = Regex(
        """^(?i)(chương|chuong|hồi|hoi|phần|phan|quyển|quyen|tập|tap|tiết|tiet|chapter|part|book|prologue|epilogue|lời\s+mở\s+đầu|lời\s+nói\s+đầu)\b.{0,90}$"""
    )

    // -------------------------------------------------------------------------
    // Unified Text-Book Extraction (PDF, TXT, MOBI, AZW3, FB2) — NO Cleaning
    // -------------------------------------------------------------------------

    suspend fun extractTextBookToXhtmlChapters(
        context: Context,
        inputFile: File,
        fileType: InputFileType,
        fallbackTitle: String,
        outputTextDir: File,
        outputImagesDir: File,
        onProgress: (Float, String) -> Unit = { _, _ -> }
    ): ConvertedBookContent {
        outputTextDir.mkdirs()
        outputImagesDir.mkdirs()
        val safeTitle = fallbackTitle.trim().ifBlank { inputFile.nameWithoutExtension.ifBlank { "Sách mới" } }

        return when (fileType) {
            InputFileType.PDF -> {
                val chapters = PdfToXhtmlConverter.convertToXhtmlChapters(
                    context = context,
                    pdfFile = inputFile,
                    bookTitle = safeTitle,
                    outputTextDir = outputTextDir,
                    onPageProgress = { cur, total ->
                        val frac = (cur.toFloat() / total.coerceAtLeast(1)).coerceIn(0f, 1f)
                        onProgress(frac, "Đang trích xuất nội dung PDF (trang $cur/$total)…")
                    },
                    outputImagesDir = outputImagesDir
                )
                val imgPaths = outputImagesDir.listFiles()
                    ?.filter { it.isFile && it.length() > 0L }
                    ?.sortedBy { it.name }
                    ?.map { "Images/${it.name}" }
                    .orEmpty()
                ConvertedBookContent(
                    title = safeTitle,
                    author = "Tài liệu PDF",
                    chapters = chapters,
                    coverBytes = null,
                    imageRelativePaths = imgPaths
                )
            }

            InputFileType.TXT -> {
                onProgress(0.3f, "Đang đọc tệp văn bản TXT…")
                extractTxtToXhtmlChapters(
                    txtFile = inputFile,
                    fallbackTitle = safeTitle,
                    outputTextDir = outputTextDir
                )
            }

            InputFileType.MOBI, InputFileType.AZW3 -> {
                val res = MobiAzw3Parser.extractToXhtmlChapters(
                    inputFile = inputFile,
                    fallbackTitle = safeTitle,
                    outputTextDir = outputTextDir,
                    outputImagesDir = outputImagesDir,
                    onProgress = onProgress
                )
                ConvertedBookContent(
                    title = res.title,
                    author = res.author,
                    chapters = res.chapters,
                    coverBytes = res.coverBytes,
                    imageRelativePaths = res.imageRelativePaths
                )
            }

            InputFileType.FB2 -> {
                onProgress(0.3f, "Đang phân tích cấu trúc FictionBook (FB2)…")
                extractFb2ToXhtmlChapters(
                    fb2File = inputFile,
                    fallbackTitle = safeTitle,
                    outputTextDir = outputTextDir,
                    outputImagesDir = outputImagesDir
                )
            }

            InputFileType.EPUB -> {
                throw IllegalArgumentException("Tệp EPUB nên được mở trực tiếp bằng EpubWorkspaceManager.")
            }

            InputFileType.CBZ, InputFileType.CBR -> {
                throw IllegalArgumentException("Truyện tranh ${fileType.label} không chạy trích xuất văn bản.")
            }
        }
    }

    /**
     * Converts any non-EPUB text book (`.pdf`, `.txt`, `.mobi`, `.azw3`, `.fb2`) into a standard
     * EPUB 3 file WITHOUT running any text-cleaning filters.
     */
    suspend fun convertToStandardEpubWithoutCleaning(
        context: Context,
        inputFile: File,
        fileType: InputFileType,
        fallbackTitle: String,
        sessionDir: File,
        outputEpubFile: File,
        onProgress: (Float, String) -> Unit = { _, _ -> }
    ): File {
        val stageTextDir = File(sessionDir, "stage/OEBPS/Text").apply { mkdirs() }
        val stageImagesDir = File(sessionDir, "stage/OEBPS/Images").apply { mkdirs() }

        val extracted = extractTextBookToXhtmlChapters(
            context = context,
            inputFile = inputFile,
            fileType = fileType,
            fallbackTitle = fallbackTitle,
            outputTextDir = stageTextDir,
            outputImagesDir = stageImagesDir,
            onProgress = { frac, msg -> onProgress((frac * 0.8f).coerceIn(0.05f, 0.82f), msg) }
        )

        onProgress(0.88f, "Đang đóng gói tệp EPUB tiêu chuẩn…")
        val workspace = EpubWorkspaceManager.prepareConvertedBookWorkspace(
            bookTitle = extracted.title,
            bookAuthor = extracted.author,
            fileType = fileType,
            sessionDir = sessionDir,
            chapters = extracted.chapters,
            coverBytes = extracted.coverBytes
        )
        val packed = EpubWorkspaceManager.packStandardEpub(
            workspace = workspace,
            regenerateToc = true
        )
        if (packed.canonicalPath != outputEpubFile.canonicalPath) {
            outputEpubFile.parentFile?.mkdirs()
            packed.copyTo(outputEpubFile, overwrite = true)
        }
        onProgress(1.0f, "Hoàn tất chuyển đổi sang EPUB!")
        return outputEpubFile
    }

    // -------------------------------------------------------------------------
    // TXT Extractor (Pure Kotlin, UTF-8 / UTF-16 / Windows-1258)
    // -------------------------------------------------------------------------

    fun extractTxtToXhtmlChapters(
        txtFile: File,
        fallbackTitle: String,
        outputTextDir: File
    ): ConvertedBookContent {
        outputTextDir.mkdirs()
        val rawText = decodeTextSmartly(txtFile.readBytes())
        val normalizedLines = rawText
            .replace("\r\n", "\n")
            .replace("\r", "\n")
            .split('\n')

        val paragraphs = mutableListOf<String>()
        for (line in normalizedLines) {
            val trimmed = line.trim()
            if (trimmed.isNotEmpty()) {
                paragraphs.add(trimmed)
            }
        }
        if (paragraphs.isEmpty()) {
            throw IllegalStateException("Tệp văn bản TXT bị trống.")
        }

        val headingIndices = paragraphs.indices.filter { idx ->
            val p = paragraphs[idx]
            p.length <= 100 && chapterHeadingRegex.matches(p)
        }

        val chapterSections = mutableListOf<Pair<String, List<String>>>()
        if (headingIndices.size >= 2) {
            if (headingIndices.first() > 0) {
                chapterSections.add("Mở đầu" to paragraphs.subList(0, headingIndices.first()))
            }
            for (hIdx in headingIndices.indices) {
                val start = headingIndices[hIdx]
                val end = if (hIdx + 1 < headingIndices.size) headingIndices[hIdx + 1] else paragraphs.size
                val heading = paragraphs[start]
                val bodyParas = if (start + 1 < end) paragraphs.subList(start + 1, end) else listOf(heading)
                chapterSections.add(heading to bodyParas)
            }
        } else {
            val chunkSize = 120
            var start = 0
            var partNo = 1
            while (start < paragraphs.size) {
                val end = (start + chunkSize).coerceAtMost(paragraphs.size)
                val title = if (paragraphs.size <= chunkSize) {
                    fallbackTitle.ifBlank { "Nội dung" }
                } else {
                    "Phần $partNo"
                }
                chapterSections.add(title to paragraphs.subList(start, end))
                start = end
                partNo++
            }
        }

        val chapters = mutableListOf<ChapterDescriptor>()
        chapterSections.forEachIndexed { idx, (chapTitle, paras) ->
            val fileName = "chapter_%04d.xhtml".format(idx + 1)
            val outFile = File(outputTextDir, fileName)
            val bodyBuilder = StringBuilder()
            bodyBuilder.append("<h2>").append(escapeXml(chapTitle)).append("</h2>\n")
            for (p in paras) {
                bodyBuilder.append("<p>").append(escapeXml(p)).append("</p>\n")
            }
            val xhtml = EpubWorkspaceManager.buildValidXhtmlDocument(chapTitle, bodyBuilder.toString())
            outFile.writeText(xhtml, Charsets.UTF_8)
            chapters.add(
                ChapterDescriptor(
                    id = "chap_${idx + 1}",
                    fileName = fileName,
                    title = chapTitle,
                    filePath = outFile.absolutePath
                )
            )
        }

        return ConvertedBookContent(
            title = fallbackTitle.ifBlank { txtFile.nameWithoutExtension },
            author = "Văn bản TXT",
            chapters = chapters,
            coverBytes = null,
            imageRelativePaths = emptyList()
        )
    }

    internal fun decodeTextSmartly(bytes: ByteArray): String {
        if (bytes.isEmpty()) return ""
        // BOM detection
        if (bytes.size >= 3 && bytes[0] == 0xEF.toByte() && bytes[1] == 0xBB.toByte() && bytes[2] == 0xBF.toByte()) {
            return String(bytes, 3, bytes.size - 3, StandardCharsets.UTF_8)
        }
        if (bytes.size >= 2 && bytes[0] == 0xFF.toByte() && bytes[1] == 0xFE.toByte()) {
            return String(bytes, 2, bytes.size - 2, StandardCharsets.UTF_16LE)
        }
        if (bytes.size >= 2 && bytes[0] == 0xFE.toByte() && bytes[1] == 0xFF.toByte()) {
            return String(bytes, 2, bytes.size - 2, StandardCharsets.UTF_16BE)
        }
        // Strict UTF-8 validation
        val utf8Decoder = StandardCharsets.UTF_8.newDecoder()
            .onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT)
        runCatching {
            return utf8Decoder.decode(ByteBuffer.wrap(bytes)).toString()
        }
        // Fallback for legacy Vietnamese / Windows text files
        val fallbackCharset = runCatching { Charset.forName("windows-1258") }
            .getOrElse { Charset.forName("windows-1252") }
        return String(bytes, fallbackCharset)
    }

    // -------------------------------------------------------------------------
    // FB2 (.fb2 & .fb2.zip) Extractor (Jsoup XML Parser + Embedded Base64 Images)
    // -------------------------------------------------------------------------

    fun extractFb2ToXhtmlChapters(
        fb2File: File,
        fallbackTitle: String,
        outputTextDir: File,
        outputImagesDir: File
    ): ConvertedBookContent {
        outputTextDir.mkdirs()
        outputImagesDir.mkdirs()

        val xmlBytes = readFb2XmlBytes(fb2File)
        val xmlText = decodeTextSmartly(xmlBytes)
        val doc = Jsoup.parse(xmlText, "", Parser.xmlParser())

        val title = doc.selectFirst("description > title-info > book-title")
            ?.text()?.trim()?.takeIf { it.isNotEmpty() }
            ?: fallbackTitle.ifBlank { fb2File.nameWithoutExtension }

        val authorEl = doc.selectFirst("description > title-info > author")
        val author = if (authorEl != null) {
            listOfNotNull(
                authorEl.selectFirst("first-name")?.text()?.trim()?.takeIf { it.isNotEmpty() },
                authorEl.selectFirst("middle-name")?.text()?.trim()?.takeIf { it.isNotEmpty() },
                authorEl.selectFirst("last-name")?.text()?.trim()?.takeIf { it.isNotEmpty() }
            ).joinToString(" ").ifBlank {
                authorEl.selectFirst("nickname")?.text()?.trim().orEmpty()
            }.ifBlank { "Không rõ tác giả" }
        } else {
            "Không rõ tác giả"
        }

        // Decode embedded <binary id="..." content-type="..."> base64 images
        val coverHrefId = doc.selectFirst("description > title-info > coverpage > image")
            ?.let { imgEl ->
                imgEl.attributes().firstOrNull { it.key.endsWith("href", ignoreCase = true) }?.value
            }
            ?.removePrefix("#")
            ?.trim()

        val binaryIdToRelativePath = LinkedHashMap<String, String>()
        val imageRelativePaths = mutableListOf<String>()
        var coverBytes: ByteArray? = null
        var imgCounter = 0

        doc.select("binary[id]").forEach { bin ->
            val id = bin.attr("id").trim()
            if (id.isEmpty()) return@forEach
            val contentType = bin.attr("content-type").lowercase()
            val ext = when {
                contentType.contains("png") -> "png"
                contentType.contains("gif") -> "gif"
                contentType.contains("webp") -> "webp"
                else -> "jpg"
            }
            val cleanedB64 = bin.text().replace(Regex("\\s+"), "")
            val decoded = runCatching { decodeBase64Compat(cleanedB64) }.getOrNull()
            if (decoded != null && decoded.isNotEmpty()) {
                if (id == coverHrefId || (coverBytes == null && imgCounter == 0)) {
                    coverBytes = decoded
                }
                imgCounter++
                val fileName = "img_%04d.%s".format(imgCounter, ext)
                File(outputImagesDir, fileName).writeBytes(decoded)
                binaryIdToRelativePath[id] = "../Images/$fileName"
                imageRelativePaths.add("Images/$fileName")
            }
        }

        val bodies = doc.select("FictionBook > body").ifEmpty { doc.select("body") }
        val sectionNodes = mutableListOf<Element>()
        for (body in bodies) {
            val topSections = body.children().filter { it.tagName().equals("section", ignoreCase = true) }
            if (topSections.isNotEmpty()) {
                sectionNodes.addAll(topSections)
            } else {
                sectionNodes.add(body)
            }
        }

        val chapters = mutableListOf<ChapterDescriptor>()
        sectionNodes.forEachIndexed { idx, section ->
            val chapTitle = section.selectFirst("> title")?.text()?.trim()
                ?.takeIf { it.isNotEmpty() }
                ?: "Chương ${idx + 1}"
            val htmlBuilder = StringBuilder()
            htmlBuilder.append("<h2>").append(escapeXml(chapTitle)).append("</h2>\n")
            renderFb2Element(section, htmlBuilder, binaryIdToRelativePath, skipDirectTitle = true)

            val contentHtml = htmlBuilder.toString().trim()
            if (contentHtml.isNotEmpty()) {
                val fileName = "chapter_%04d.xhtml".format(chapters.size + 1)
                val outFile = File(outputTextDir, fileName)
                outFile.writeText(
                    EpubWorkspaceManager.buildValidXhtmlDocument(chapTitle, contentHtml),
                    Charsets.UTF_8
                )
                chapters.add(
                    ChapterDescriptor(
                        id = "chap_${chapters.size + 1}",
                        fileName = fileName,
                        title = chapTitle,
                        filePath = outFile.absolutePath
                    )
                )
            }
        }

        if (chapters.isEmpty()) {
            throw IllegalStateException("Không tìm thấy nội dung chương trong tệp FB2.")
        }

        return ConvertedBookContent(
            title = title,
            author = author,
            chapters = chapters,
            coverBytes = coverBytes,
            imageRelativePaths = imageRelativePaths
        )
    }

    private fun readFb2XmlBytes(file: File): ByteArray {
        val raw = file.readBytes()
        // Support .fb2.zip archives transparently
        if (raw.size >= 4 && raw[0] == 0x50.toByte() && raw[1] == 0x4B.toByte() &&
            raw[2] == 0x03.toByte() && raw[3] == 0x04.toByte()
        ) {
            ZipInputStream(raw.inputStream()).use { zis ->
                var entry = zis.nextEntry
                while (entry != null) {
                    if (!entry.isDirectory && entry.name.lowercase().endsWith(".fb2")) {
                        return zis.readBytes()
                    }
                    entry = zis.nextEntry
                }
            }
        }
        return raw
    }

    private fun renderFb2Element(
        element: Element,
        out: StringBuilder,
        imageMap: Map<String, String>,
        skipDirectTitle: Boolean = false
    ) {
        for (child in element.children()) {
            when (child.tagName().lowercase()) {
                "title" -> if (!skipDirectTitle) {
                    val t = child.text().trim()
                    if (t.isNotEmpty()) out.append("<h3>").append(escapeXml(t)).append("</h3>\n")
                }
                "subtitle" -> {
                    val t = child.text().trim()
                    if (t.isNotEmpty()) out.append("<h3>").append(escapeXml(t)).append("</h3>\n")
                }
                "p", "v", "text-author" -> {
                    val t = child.text().trim()
                    if (t.isNotEmpty()) out.append("<p>").append(escapeXml(t)).append("</p>\n")
                }
                "image" -> {
                    val href = child.attributes()
                        .firstOrNull { it.key.endsWith("href", ignoreCase = true) }
                        ?.value?.removePrefix("#")?.trim()
                    val mapped = href?.let { imageMap[it] }
                    if (mapped != null) {
                        out.append("<p><img src=\"").append(escapeXml(mapped)).append("\" alt=\"\" /></p>\n")
                    }
                }
                "section", "epigraph", "cite", "poem", "stanza", "annotation" -> {
                    renderFb2Element(child, out, imageMap, skipDirectTitle = false)
                }
            }
        }
    }

    private fun decodeBase64Compat(b64: String): ByteArray {
        return try {
            Base64.decode(b64, Base64.DEFAULT)
        } catch (_: Throwable) {
            // JVM unit-test fallback where android.util.Base64 isn't mocked
            java.util.Base64.getDecoder().decode(b64)
        }
    }

    // -------------------------------------------------------------------------
    // Comic Archive Extractor (.cbz / .cbr) — NO Text Cleaning, NO Conversion
    // -------------------------------------------------------------------------

    fun extractComicPages(
        comicFile: File,
        fileType: InputFileType,
        outputPagesDir: File,
        fallbackTitle: String
    ): ComicExtractionResult {
        outputPagesDir.mkdirs()
        if (!comicFile.exists() || comicFile.length() < 8L) {
            throw IllegalArgumentException("Tệp truyện tranh không tồn tại hoặc bị hỏng.")
        }

        val header = ByteArray(8)
        FileInputStream(comicFile).use { it.read(header) }

        val isZipMagic = header[0] == 0x50.toByte() && header[1] == 0x4B.toByte() &&
            header[2] == 0x03.toByte() && header[3] == 0x04.toByte()
        val isRar5Magic = header[0] == 0x52.toByte() && header[1] == 0x61.toByte() &&
            header[2] == 0x72.toByte() && header[3] == 0x21.toByte() &&
            header[4] == 0x1A.toByte() && header[5] == 0x07.toByte() &&
            header[6] == 0x01.toByte() && header[7] == 0x00.toByte()
        val isRar4Magic = header[0] == 0x52.toByte() && header[1] == 0x61.toByte() &&
            header[2] == 0x72.toByte() && header[3] == 0x21.toByte() &&
            header[4] == 0x1A.toByte() && header[5] == 0x07.toByte() &&
            header[6] == 0x00.toByte()

        val extractedEntries = mutableListOf<Pair<String, File>>() // (logicalPath, diskFile)
        val rawTempDir = File(outputPagesDir, "_extract_tmp").apply { mkdirs() }

        try {
            when {
                isZipMagic || (fileType == InputFileType.CBZ && !isRar4Magic && !isRar5Magic) -> {
                    extractZipComicEntries(comicFile, rawTempDir, extractedEntries)
                }
                isRar4Magic -> {
                    extractRar4ComicEntries(comicFile, rawTempDir, extractedEntries)
                }
                isRar5Magic -> {
                    extractRar5StoredComicEntries(comicFile, rawTempDir, extractedEntries)
                }
                else -> {
                    // Best effort fallback: try ZIP then junrar
                    val zipAttempt = runCatching {
                        extractZipComicEntries(comicFile, rawTempDir, extractedEntries)
                    }
                    if (zipAttempt.isFailure || extractedEntries.isEmpty()) {
                        extractedEntries.clear()
                        extractRar4ComicEntries(comicFile, rawTempDir, extractedEntries)
                    }
                }
            }

            if (extractedEntries.isEmpty()) {
                throw IllegalStateException("Không tìm thấy trang ảnh hợp lệ trong tệp truyện tranh ${fileType.label}.")
            }

            // Natural alphanumeric page ordering (e.g., page_2.jpg before page_10.jpg)
            extractedEntries.sortWith { a, b -> compareNatural(a.first, b.first) }

            val finalPagePaths = ArrayList<String>(extractedEntries.size)
            extractedEntries.forEachIndexed { idx, (_, srcFile) ->
                val ext = srcFile.extension.lowercase().ifBlank { "jpg" }
                val destFile = File(outputPagesDir, "page_%05d.%s".format(idx + 1, ext))
                if (destFile.exists()) destFile.delete()
                if (!srcFile.renameTo(destFile)) {
                    srcFile.copyTo(destFile, overwrite = true)
                }
                finalPagePaths.add(destFile.absolutePath)
            }

            return ComicExtractionResult(
                title = fallbackTitle.trim().ifBlank { comicFile.nameWithoutExtension.ifBlank { "Truyện tranh" } },
                pagePaths = finalPagePaths,
                coverSourcePath = finalPagePaths.firstOrNull()
            )
        } finally {
            rawTempDir.deleteRecursively()
        }
    }

    private fun extractZipComicEntries(
        zipFile: File,
        destDir: File,
        outEntries: MutableList<Pair<String, File>>
    ) {
        val canonicalRoot = destDir.canonicalPath + File.separator
        var counter = 0
        ZipInputStream(FileInputStream(zipFile).buffered()).use { zis ->
            var entry = zis.nextEntry
            val buf = ByteArray(16 * 1024)
            while (entry != null) {
                val name = entry.name.replace('\\', '/')
                if (!entry.isDirectory && isValidComicImageEntry(name)) {
                    counter++
                    val ext = name.substringAfterLast('.').lowercase()
                    val outFile = File(destDir, "raw_%05d.%s".format(counter, ext))
                    if (!outFile.canonicalPath.startsWith(canonicalRoot)) {
                        throw SecurityException("Đường dẫn tệp nén CBZ không hợp lệ.")
                    }
                    FileOutputStream(outFile).use { fos ->
                        var read: Int
                        while (zis.read(buf).also { read = it } != -1) {
                            fos.write(buf, 0, read)
                        }
                    }
                    if (outFile.length() > 0L) {
                        outEntries.add(name to outFile)
                    }
                }
                zis.closeEntry()
                entry = zis.nextEntry
            }
        }
    }

    private fun extractRar4ComicEntries(
        rarFile: File,
        destDir: File,
        outEntries: MutableList<Pair<String, File>>
    ) {
        var counter = 0
        Archive(rarFile).use { archive ->
            if (archive.isEncrypted) {
                throw IllegalStateException("Tệp CBR đang được đặt mật khẩu nên không thể mở.")
            }
            var fh = archive.nextFileHeader()
            while (fh != null) {
                val rawName = fh.fileName.replace('\\', '/')
                if (!fh.isDirectory && isValidComicImageEntry(rawName)) {
                    counter++
                    val ext = rawName.substringAfterLast('.').lowercase()
                    val outFile = File(destDir, "raw_%05d.%s".format(counter, ext))
                    FileOutputStream(outFile).use { fos ->
                        archive.extractFile(fh, fos)
                    }
                    if (outFile.length() > 0L) {
                        outEntries.add(rawName to outFile)
                    }
                }
                fh = archive.nextFileHeader()
            }
        }
    }

    /**
     * Pure-Kotlin RAR5 block reader supporting stored (`method == 0`) comic image entries.
     * Most comic `.cbr` archives packed with RAR5 use Store mode (`-m0`) since JPEG/PNG/WebP
     * images are already compressed.
     */
    private fun extractRar5StoredComicEntries(
        rarFile: File,
        destDir: File,
        outEntries: MutableList<Pair<String, File>>
    ) {
        val data = rarFile.readBytes()
        var pos = 8 // skip 8-byte RAR5 signature
        var compressedImageFound = false
        var counter = 0

        while (pos + 4 < data.size) {
            pos += 4 // skip Header CRC32
            val (headerSize, p1) = readRar5Vint(data, pos)
            if (headerSize <= 0 || p1 + headerSize > data.size) break
            val headerStart = p1
            val headerEnd = (headerStart + headerSize).toInt()
            var cur = headerStart

            val (headerType, p2) = readRar5Vint(data, cur); cur = p2
            val (headerFlags, p3) = readRar5Vint(data, cur); cur = p3

            var extraAreaSize = 0L
            if ((headerFlags and 0x0001L) != 0L) {
                val (v, pn) = readRar5Vint(data, cur); extraAreaSize = v; cur = pn
            }
            var dataAreaSize = 0L
            if ((headerFlags and 0x0002L) != 0L) {
                val (v, pn) = readRar5Vint(data, cur); dataAreaSize = v; cur = pn
            }

            // Header type 2 = File header
            if (headerType == 2L && dataAreaSize > 0L) {
                val (fileFlags, pf1) = readRar5Vint(data, cur); cur = pf1
                val (_, pf2) = readRar5Vint(data, cur); cur = pf2 // unpackedSize
                val (_, pf3) = readRar5Vint(data, cur); cur = pf3 // attributes
                if ((fileFlags and 0x0002L) != 0L) cur += 4 // mtime
                if ((fileFlags and 0x0004L) != 0L) cur += 4 // data CRC32
                val (compInfo, pf4) = readRar5Vint(data, cur); cur = pf4
                val (_, pf5) = readRar5Vint(data, cur); cur = pf5 // host OS
                val (nameLen, pf6) = readRar5Vint(data, cur); cur = pf6

                val isDir = (fileFlags and 0x0001L) != 0L
                val method = ((compInfo ushr 7) and 0x07L).toInt()
                val safeNameLen = nameLen.toInt().coerceAtLeast(0)

                if (!isDir && safeNameLen > 0 && cur + safeNameLen <= headerEnd - extraAreaSize.toInt()) {
                    val entryName = String(data, cur, safeNameLen, StandardCharsets.UTF_8).replace('\\', '/')
                    if (isValidComicImageEntry(entryName)) {
                        if (method == 0) {
                            val dataStart = headerEnd
                            val dataEnd = (dataStart + dataAreaSize).toInt().coerceAtMost(data.size)
                            if (dataEnd > dataStart) {
                                counter++
                                val ext = entryName.substringAfterLast('.').lowercase()
                                val outFile = File(destDir, "raw_%05d.%s".format(counter, ext))
                                FileOutputStream(outFile).use { fos ->
                                    fos.write(data, dataStart, dataEnd - dataStart)
                                }
                                outEntries.add(entryName to outFile)
                            }
                        } else {
                            compressedImageFound = true
                        }
                    }
                }
            }

            if (headerType == 5L) break // End of archive
            val nextPos = headerEnd.toLong() + dataAreaSize
            if (nextPos <= pos || nextPos > data.size) break
            pos = nextPos.toInt()
        }

        if (outEntries.isEmpty() && compressedImageFound) {
            throw IllegalStateException(
                "Tệp CBR này nén theo chuẩn RAR5 có nén dữ liệu. Vui lòng chuyển sang .cbz (ZIP) hoặc RAR4/RAR5 không nén."
            )
        }
    }

    private fun readRar5Vint(data: ByteArray, startOffset: Int): Pair<Long, Int> {
        var result = 0L
        var shift = 0
        var pos = startOffset
        while (pos < data.size && shift < 63) {
            val b = data[pos++].toInt() and 0xFF
            result = result or ((b and 0x7F).toLong() shl shift)
            if ((b and 0x80) == 0) break
            shift += 7
        }
        return result to pos
    }

    private fun isValidComicImageEntry(entryPath: String): Boolean {
        val normalized = entryPath.trim()
        if (normalized.isEmpty()) return false
        if (normalized.contains("__MACOSX", ignoreCase = true)) return false
        val fileName = normalized.substringAfterLast('/')
        if (fileName.startsWith(".") || fileName.startsWith("._")) return false
        val ext = fileName.substringAfterLast('.', "").lowercase()
        return ext in comicImageExtensions
    }

    /**
     * Natural alphanumeric comparator so `page_2.jpg` sorts before `page_10.jpg`.
     */
    internal fun compareNatural(a: String, b: String): Int {
        var ia = 0
        var ib = 0
        val la = a.length
        val lb = b.length
        while (ia < la && ib < lb) {
            val ca = a[ia]
            val cb = b[ib]
            if (ca.isDigit() && cb.isDigit()) {
                var naEnd = ia
                while (naEnd < la && a[naEnd].isDigit()) naEnd++
                var nbEnd = ib
                while (nbEnd < lb && b[nbEnd].isDigit()) nbEnd++

                val sa = a.substring(ia, naEnd).trimStart('0')
                val sb = b.substring(ib, nbEnd).trimStart('0')
                if (sa.length != sb.length) return sa.length.compareTo(sb.length)
                val numCmp = sa.compareTo(sb)
                if (numCmp != 0) return numCmp
                val rawLenCmp = (naEnd - ia).compareTo(nbEnd - ib)
                if (rawLenCmp != 0) return rawLenCmp
                ia = naEnd
                ib = nbEnd
            } else {
                val cCmp = ca.lowercaseChar().compareTo(cb.lowercaseChar())
                if (cCmp != 0) return cCmp
                ia++
                ib++
            }
        }
        return (la - ia).compareTo(lb - ib)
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
