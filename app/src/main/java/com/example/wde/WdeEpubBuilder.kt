package com.example.wde

import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.UUID
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

data class AppendEpubResult(
    val epubFile: File,
    val previousChapterCount: Int,
    val addedChapterCount: Int,
    val totalChapterCount: Int
)

/**
 * Đóng gói danh sách các chương truyện thành tệp EPUB chuẩn (EPUB 2/3 hybrid)
 * kèm Mục lục đầy đủ (toc.ncx + nav.xhtml), ảnh bìa (tùy chọn), thể loại và CSS trình bày sách in.
 * Hỗ trợ nối thêm chương mới trực tiếp vào cuối tệp `.epub` sẵn có mà giữ nguyên toàn bộ chương & tài nguyên cũ.
 */
object WdeEpubBuilder {

    fun buildEpub(
        outputFile: File,
        bookTitle: String,
        author: String,
        chapters: List<WdeScrapedChapter>,
        genre: String = "",
        coverImageBytes: ByteArray? = null
    ): File {
        require(chapters.isNotEmpty()) { "Không có chương nào để đóng gói thành EPUB." }
        outputFile.parentFile?.mkdirs()

        val safeTitle = bookTitle.trim().ifBlank { "Truyện Web EPUB" }
        val safeAuthor = author.trim().ifBlank { "Sưu tầm Web" }
        val safeGenre = genre.trim()
        val hasCover = coverImageBytes != null && coverImageBytes.isNotEmpty()
        val bookUuid = "urn:uuid:${UUID.randomUUID()}"
        val isoTimestamp = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }.format(Date())

        ZipOutputStream(BufferedOutputStream(FileOutputStream(outputFile))).use { zos ->
            // 1. mimetype MUST be the very first entry, stored UNCOMPRESSED (EPUB OCF spec)
            writeStoredEntry(zos, "mimetype", "application/epub+zip".toByteArray(Charsets.US_ASCII))

            // 2. META-INF/container.xml
            writeDeflatedText(
                zos,
                "META-INF/container.xml",
                """<?xml version="1.0" encoding="UTF-8"?>
<container version="1.0" xmlns="urn:oasis:names:tc:opendocument:xmlns:container">
  <rootfiles>
    <rootfile full-path="OEBPS/content.opf" media-type="application/oebps-package+xml"/>
  </rootfiles>
</container>
"""
            )

            // 3. OEBPS/style.css
            writeDeflatedText(
                zos,
                "OEBPS/style.css",
                DEFAULT_EPUB_CSS
            )

            // 3b. Optional embedded cover image (OEBPS/Images/cover.jpg)
            if (hasCover && coverImageBytes != null) {
                writeDeflatedBytes(zos, "OEBPS/Images/cover.jpg", coverImageBytes)
            }

            // 4. Individual chapter XHTML files in exact scraped order
            val chapterItems = chapters.mapIndexed { idx, chap ->
                val num = idx + 1
                val id = "chap_%04d".format(num)
                val href = "chap_%04d.xhtml".format(num)
                val title = chap.title.trim().ifBlank { "Chương $num" }
                val xhtml = buildChapterXhtml(title = title, paragraphs = chap.paragraphs)
                writeDeflatedText(zos, "OEBPS/$href", xhtml)
                Triple(id, href, title)
            }

            // 5. OEBPS/nav.xhtml (EPUB 3 Table of Contents)
            writeDeflatedText(
                zos,
                "OEBPS/nav.xhtml",
                buildNavXhtml(safeTitle, chapterItems)
            )

            // 6. OEBPS/toc.ncx (EPUB 2 backwards-compatible TOC)
            writeDeflatedText(
                zos,
                "OEBPS/toc.ncx",
                buildTocNcx(bookUuid, safeTitle, chapterItems)
            )

            // 7. OEBPS/content.opf (Package Manifest & Spine)
            writeDeflatedText(
                zos,
                "OEBPS/content.opf",
                buildContentOpf(
                    bookUuid = bookUuid,
                    title = safeTitle,
                    author = safeAuthor,
                    genre = safeGenre,
                    hasCover = hasCover,
                    modifiedIso = isoTimestamp,
                    chapterItems = chapterItems
                )
            )
        }

        return outputFile
    }

    /**
     * PHẦN 4: Giải nén tệp `.epub` hiện có, giữ nguyên toàn bộ chương cũ, ảnh bìa & tài nguyên,
     * chèn nối tiếp các chương mới (`chap_0051.xhtml`, `chap_0052.xhtml`...) vào cuối sách,
     * cập nhật đầy đủ `content.opf` (manifest + spine), `toc.ncx` và `nav.xhtml`, rồi đóng gói lại an toàn.
     */
    fun appendChaptersToEpub(
        epubFile: File,
        newChapters: List<WdeScrapedChapter>
    ): AppendEpubResult {
        require(epubFile.isFile && epubFile.length() > 0L) { "Tệp EPUB đích không tồn tại hoặc bị trống." }
        require(newChapters.isNotEmpty()) { "Không có chương mới để nối vào EPUB." }

        val isoTimestamp = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }.format(Date())

        val tempOut = File(epubFile.parentFile ?: epubFile.absoluteFile.parentFile, "${epubFile.name}.append_${System.currentTimeMillis()}.tmp")

        try {
            var previousChapterCount = 0
            ZipFile(epubFile).use { zip ->
                val allEntryNames = mutableSetOf<String>()
                val entriesList = zip.entries().toList()
                for (entry in entriesList) {
                    allEntryNames.add(entry.name)
                }

                // 1. Tìm đường dẫn file content.opf từ META-INF/container.xml
                val containerXml = zip.getEntry("META-INF/container.xml")?.let {
                    zip.getInputStream(it).bufferedReader(Charsets.UTF_8).use { r -> r.readText() }
                }.orEmpty()
                val opfPathFromContainer = Regex("""full-path\s*=\s*["']([^"']+)["']""", RegexOption.IGNORE_CASE)
                    .find(containerXml)
                    ?.groupValues
                    ?.getOrNull(1)
                    ?.trim()
                    ?.trimStart('/')
                val opfPath = when {
                    !opfPathFromContainer.isNullOrBlank() && zip.getEntry(opfPathFromContainer) != null -> opfPathFromContainer
                    zip.getEntry("OEBPS/content.opf") != null -> "OEBPS/content.opf"
                    else -> entriesList.firstOrNull { it.name.endsWith(".opf", ignoreCase = true) }?.name
                        ?: throw IllegalStateException("Không tìm thấy content.opf bên trong tệp EPUB.")
                }
                val opfDir = if (opfPath.contains('/')) opfPath.substringBeforeLast('/') + "/" else ""
                val opfContent = zip.getInputStream(zip.getEntry(opfPath)).bufferedReader(Charsets.UTF_8).use { it.readText() }

                // 2. Đếm số chương hiện có trong <spine> và thu thập danh sách ID đã tồn tại để tránh trùng
                val existingItemRefs = Regex("""<itemref\b[^>]*>""", RegexOption.IGNORE_CASE)
                    .findAll(opfContent)
                    .count()
                previousChapterCount = existingItemRefs
                val existingIds = Regex("""\bid\s*=\s*["']([^"']+)["']""", RegexOption.IGNORE_CASE)
                    .findAll(opfContent)
                    .map { it.groupValues[1] }
                    .toMutableSet()

                // Tìm tệp CSS sẵn có trong cùng thư mục OPF (nếu có) hoặc thêm wde_append_style.css
                val cssHrefMatch = Regex(
                    """<item\b[^>]*media-type\s*=\s*["']text/css["'][^>]*href\s*=\s*["']([^"']+)["']|<item\b[^>]*href\s*=\s*["']([^"']+)["'][^>]*media-type\s*=\s*["']text/css["']""",
                    RegexOption.IGNORE_CASE
                ).find(opfContent)
                val existingCssHref = cssHrefMatch?.let { m ->
                    m.groupValues[1].ifBlank { m.groupValues[2] }.trim()
                }
                val resolvedCssHref = existingCssHref?.takeIf { it.isNotBlank() } ?: "wde_append_style.css"
                val needAddCssEntry = existingCssHref.isNullOrBlank() && "${opfDir}wde_append_style.css" !in allEntryNames
                var cssManifestItemId: String? = null
                if (needAddCssEntry) {
                    var cid = "wde_append_css"
                    var suffix = 1
                    while (cid in existingIds) {
                        cid = "wde_append_css_$suffix"
                        suffix++
                    }
                    existingIds.add(cid)
                    cssManifestItemId = cid
                }

                // 3. Tạo danh sách chương mới đánh số nối tiếp sau chương cuối cùng (VD: chap_0051.xhtml...)
                val appendedItems = mutableListOf<Triple<String, String, String>>() // (id, hrefRelativeToOpf, title)
                val newChapterEntryMap = LinkedHashMap<String, String>() // (zipPath -> xhtml)
                var nextNum = previousChapterCount + 1
                for (chap in newChapters) {
                    var id = "chap_%04d".format(nextNum)
                    var href = "chap_%04d.xhtml".format(nextNum)
                    while (id in existingIds || "$opfDir$href" in allEntryNames) {
                        nextNum++
                        id = "chap_%04d".format(nextNum)
                        href = "chap_%04d.xhtml".format(nextNum)
                    }
                    existingIds.add(id)
                    allEntryNames.add("$opfDir$href")

                    val title = chap.title.trim().ifBlank { "Chương $nextNum" }
                    val xhtml = buildChapterXhtml(
                        title = title,
                        paragraphs = chap.paragraphs,
                        stylesheetHref = resolvedCssHref
                    )
                    appendedItems.add(Triple(id, href, title))
                    newChapterEntryMap["$opfDir$href"] = xhtml
                    nextNum++
                }

                // 4. Cập nhật content.opf (manifest + spine + dcterms:modified)
                val manifestInsert = StringBuilder()
                if (needAddCssEntry && cssManifestItemId != null) {
                    manifestInsert.append("    <item id=\"$cssManifestItemId\" href=\"$resolvedCssHref\" media-type=\"text/css\"/>\n")
                }
                val spineInsert = StringBuilder()
                for ((id, href, _) in appendedItems) {
                    manifestInsert.append("    <item id=\"$id\" href=\"$href\" media-type=\"application/xhtml+xml\"/>\n")
                    spineInsert.append("    <itemref idref=\"$id\"/>\n")
                }

                var updatedOpf = insertBeforeLastTag(opfContent, "</manifest>", manifestInsert.toString())
                updatedOpf = insertBeforeLastTag(updatedOpf, "</spine>", spineInsert.toString())
                updatedOpf = updatedOpf.replace(
                    Regex("""(<meta\b[^>]*property\s*=\s*["']dcterms:modified["'][^>]*>)[^<]*(</meta>)""", RegexOption.IGNORE_CASE),
                    "$1$isoTimestamp$2"
                )

                // 5. Cập nhật toc.ncx (nếu tồn tại trong EPUB)
                val ncxHref = findManifestHref(opfContent, mediaType = "application/x-dtbncx+xml")
                    ?: if (zip.getEntry("${opfDir}toc.ncx") != null) "toc.ncx" else null
                val ncxPath = ncxHref?.let { resolveRelativeZipPath(opfDir, it) }
                    ?.takeIf { zip.getEntry(it) != null }
                val updatedNcx = ncxPath?.let { path ->
                    val rawNcx = zip.getInputStream(zip.getEntry(path)).bufferedReader(Charsets.UTF_8).use { it.readText() }
                    val maxPlayOrder = Regex("""playOrder\s*=\s*["'](\d+)["']""", RegexOption.IGNORE_CASE)
                        .findAll(rawNcx)
                        .mapNotNull { it.groupValues[1].toIntOrNull() }
                        .maxOrNull()
                        ?: previousChapterCount
                    val ncxDir = if (path.contains('/')) path.substringBeforeLast('/') + "/" else ""
                    val navPoints = StringBuilder()
                    appendedItems.forEachIndexed { idx, (_, href, title) ->
                        val order = maxPlayOrder + idx + 1
                        val relativeSrc = relativizePath(fromDir = ncxDir, targetPath = "$opfDir$href")
                        navPoints.append(
                            """    <navPoint id="navPoint-append-$order" playOrder="$order">
      <navLabel><text>${escapeXml(title)}</text></navLabel>
      <content src="$relativeSrc"/>
    </navPoint>
"""
                        )
                    }
                    insertBeforeLastTag(rawNcx, "</navMap>", navPoints.toString())
                }

                // 6. Cập nhật nav.xhtml (EPUB 3 TOC, nếu tồn tại trong EPUB)
                val navHref = findNavManifestHref(opfContent)
                    ?: if (zip.getEntry("${opfDir}nav.xhtml") != null) "nav.xhtml" else null
                val navPath = navHref?.let { resolveRelativeZipPath(opfDir, it) }
                    ?.takeIf { zip.getEntry(it) != null }
                val updatedNav = navPath?.let { path ->
                    val rawNav = zip.getInputStream(zip.getEntry(path)).bufferedReader(Charsets.UTF_8).use { it.readText() }
                    val navDir = if (path.contains('/')) path.substringBeforeLast('/') + "/" else ""
                    val liItems = StringBuilder()
                    for ((_, href, title) in appendedItems) {
                        val relHref = relativizePath(fromDir = navDir, targetPath = "$opfDir$href")
                        liItems.append("      <li><a href=\"").append(relHref).append("\">")
                            .append(escapeXml(title)).append("</a></li>\n")
                    }
                    insertIntoTocOrderedList(rawNav, liItems.toString())
                }

                // 7. Ghi lại toàn bộ tệp EPUB mới (mimetype đầu tiên STORED, giữ nguyên toàn bộ tài nguyên cũ)
                val replacedPaths = buildSet {
                    add("mimetype")
                    add(opfPath)
                    if (ncxPath != null && updatedNcx != null) add(ncxPath)
                    if (navPath != null && updatedNav != null) add(navPath)
                }

                ZipOutputStream(BufferedOutputStream(FileOutputStream(tempOut))).use { zos ->
                    writeStoredEntry(zos, "mimetype", "application/epub+zip".toByteArray(Charsets.US_ASCII))

                    for (entry in entriesList) {
                        if (entry.isDirectory || entry.name in replacedPaths) continue
                        val rawBytes = zip.getInputStream(entry).use { it.readBytes() }
                        writeDeflatedBytes(zos, entry.name, rawBytes)
                    }

                    if (needAddCssEntry) {
                        writeDeflatedText(zos, "$opfDir$resolvedCssHref", DEFAULT_EPUB_CSS)
                    }

                    for ((zipPath, xhtml) in newChapterEntryMap) {
                        writeDeflatedText(zos, zipPath, xhtml)
                    }

                    if (ncxPath != null && updatedNcx != null) {
                        writeDeflatedText(zos, ncxPath, updatedNcx)
                    }
                    if (navPath != null && updatedNav != null) {
                        writeDeflatedText(zos, navPath, updatedNav)
                    }
                    writeDeflatedText(zos, opfPath, updatedOpf)
                }
            }

            if (!tempOut.isFile || tempOut.length() <= 0L) {
                throw IllegalStateException("Đóng gói lại tệp EPUB sau khi nối chương thất bại.")
            }

            if (epubFile.exists()) epubFile.delete()
            if (!tempOut.renameTo(epubFile)) {
                tempOut.copyTo(epubFile, overwrite = true)
                tempOut.delete()
            }

            return AppendEpubResult(
                epubFile = epubFile,
                previousChapterCount = previousChapterCount,
                addedChapterCount = newChapters.size,
                totalChapterCount = previousChapterCount + newChapters.size
            )
        } catch (t: Throwable) {
            runCatching { tempOut.delete() }
            throw t
        }
    }

    private fun insertBeforeLastTag(xml: String, closingTag: String, insertion: String): String {
        val idx = xml.lastIndexOf(closingTag, ignoreCase = true)
        return if (idx >= 0) {
            xml.substring(0, idx) + insertion + xml.substring(idx)
        } else {
            xml
        }
    }

    private fun insertIntoTocOrderedList(navXhtml: String, liInsertion: String): String {
        val navOpenIdx = Regex("""<nav\b[^>]*epub:type\s*=\s*["'][^"']*\btoc\b[^"']*["'][^>]*>""", RegexOption.IGNORE_CASE)
            .find(navXhtml)?.range?.first ?: 0
        val navCloseIdx = navXhtml.indexOf("</nav>", startIndex = navOpenIdx, ignoreCase = true)
            .takeIf { it > navOpenIdx } ?: navXhtml.length
        val tocRegion = navXhtml.substring(navOpenIdx, navCloseIdx)
        val lastOlCloseInToc = tocRegion.lastIndexOf("</ol>", ignoreCase = true)
        return if (lastOlCloseInToc >= 0) {
            val absolutePos = navOpenIdx + lastOlCloseInToc
            navXhtml.substring(0, absolutePos) + liInsertion + navXhtml.substring(absolutePos)
        } else {
            insertBeforeLastTag(navXhtml, "</ol>", liInsertion)
        }
    }

    private fun findManifestHref(opfContent: String, mediaType: String): String? {
        val itemRegex = Regex("""<item\b[^>]*>""", RegexOption.IGNORE_CASE)
        for (m in itemRegex.findAll(opfContent)) {
            val tag = m.value
            if (tag.contains(mediaType, ignoreCase = true)) {
                val href = Regex("""\bhref\s*=\s*["']([^"']+)["']""", RegexOption.IGNORE_CASE)
                    .find(tag)?.groupValues?.getOrNull(1)?.trim()
                if (!href.isNullOrBlank()) return href
            }
        }
        return null
    }

    private fun findNavManifestHref(opfContent: String): String? {
        val itemRegex = Regex("""<item\b[^>]*>""", RegexOption.IGNORE_CASE)
        for (m in itemRegex.findAll(opfContent)) {
            val tag = m.value
            val hasNavProp = Regex("""\bproperties\s*=\s*["'][^"']*\bnav\b[^"']*["']""", RegexOption.IGNORE_CASE)
                .containsMatchIn(tag)
            if (hasNavProp) {
                val href = Regex("""\bhref\s*=\s*["']([^"']+)["']""", RegexOption.IGNORE_CASE)
                    .find(tag)?.groupValues?.getOrNull(1)?.trim()
                if (!href.isNullOrBlank()) return href
            }
        }
        return null
    }

    private fun resolveRelativeZipPath(baseDir: String, relativeHref: String): String {
        val cleanHref = relativeHref.substringBefore('#').trim()
        if (cleanHref.startsWith("/")) return cleanHref.trimStart('/')
        val combined = "$baseDir$cleanHref"
        val parts = ArrayList<String>()
        for (segment in combined.split('/')) {
            when (segment) {
                "", "." -> continue
                ".." -> if (parts.isNotEmpty()) parts.removeAt(parts.lastIndex)
                else -> parts.add(segment)
            }
        }
        return parts.joinToString("/")
    }

    private fun relativizePath(fromDir: String, targetPath: String): String {
        if (fromDir.isEmpty()) return targetPath
        if (targetPath.startsWith(fromDir)) return targetPath.removePrefix(fromDir)
        val fromParts = fromDir.trimEnd('/').split('/').filter { it.isNotEmpty() }
        val targetParts = targetPath.split('/').filter { it.isNotEmpty() }
        var common = 0
        while (common < fromParts.size && common < targetParts.size && fromParts[common] == targetParts[common]) {
            common++
        }
        val ups = List(fromParts.size - common) { ".." }
        val rest = targetParts.drop(common)
        return (ups + rest).joinToString("/")
    }

    fun buildChapterXhtml(
        chapter: ChapterScanResult,
        stylesheetHref: String = "style.css"
    ): String {
        val cleanParagraphs = WdeEpubChapterScanFilter.stripLeadingDuplicateTitle(
            paragraphs = chapter.paragraphs,
            chapterTitle = chapter.chapterTitle,
            chapterKey = chapter.chapterKey
        )
        return buildChapterXhtml(
            title = chapter.chapterTitle,
            paragraphs = cleanParagraphs,
            stylesheetHref = stylesheetHref
        )
    }

    fun buildChapterXhtml(
        title: String,
        paragraphs: List<String>,
        stylesheetHref: String = "style.css"
    ): String {
        val cleanTitle = title.trim()
        val dedupedParagraphs = WdeEpubChapterScanFilter.stripLeadingDuplicateTitle(
            paragraphs = paragraphs,
            chapterTitle = cleanTitle,
            chapterKey = WdeEpubChapterScanFilter.buildChapterKey(cleanTitle)
        )
        val sb = StringBuilder(2048)
        sb.append(
            """<?xml version="1.0" encoding="utf-8"?>
<!DOCTYPE html>
<html xmlns="http://www.w3.org/1999/xhtml" xml:lang="vi" lang="vi">
<head>
  <meta charset="utf-8"/>
  <title>${escapeXml(cleanTitle)}</title>
  <link rel="stylesheet" type="text/css" href="${escapeXml(stylesheetHref)}"/>
</head>
<body>
  <h1>${escapeXml(cleanTitle)}</h1>
"""
        )
        for (para in dedupedParagraphs) {
            if (para.isNotBlank()) {
                sb.append("  <p>").append(escapeXml(para)).append("</p>\n")
            }
        }
        sb.append("</body>\n</html>\n")
        return sb.toString()
    }

    private const val DEFAULT_EPUB_CSS = """body {
  font-family: serif;
  line-height: 1.65;
  margin: 1em;
}
h1, h1.chapter-heading {
  font-size: 1.35em;
  font-weight: bold;
  text-align: center;
  margin: 1.2em 0 1em 0;
}
p {
  text-indent: 1.2em;
  margin: 0 0 0.7em 0;
  text-align: justify;
}
"""

    private fun buildNavXhtml(
        bookTitle: String,
        chapterItems: List<Triple<String, String, String>>
    ): String {
        val sb = StringBuilder(1024)
        sb.append(
            """<?xml version="1.0" encoding="utf-8"?>
<!DOCTYPE html>
<html xmlns="http://www.w3.org/1999/xhtml" xmlns:epub="http://www.idpf.org/2007/ops" xml:lang="vi" lang="vi">
<head>
  <meta charset="utf-8"/>
  <title>Mục lục - ${escapeXml(bookTitle)}</title>
</head>
<body>
  <nav epub:type="toc" id="toc">
    <h1>Mục lục</h1>
    <ol>
"""
        )
        for ((_, href, title) in chapterItems) {
            sb.append("      <li><a href=\"").append(href).append("\">")
                .append(escapeXml(title)).append("</a></li>\n")
        }
        sb.append(
            """    </ol>
  </nav>
</body>
</html>
"""
        )
        return sb.toString()
    }

    private fun buildTocNcx(
        bookUuid: String,
        bookTitle: String,
        chapterItems: List<Triple<String, String, String>>
    ): String {
        val sb = StringBuilder(1024)
        sb.append(
            """<?xml version="1.0" encoding="UTF-8"?>
<ncx xmlns="http://www.daisy.org/z3986/2005/ncx/" version="2005-1">
  <head>
    <meta name="dtb:uid" content="${escapeXml(bookUuid)}"/>
    <meta name="dtb:depth" content="1"/>
    <meta name="dtb:totalPageCount" content="0"/>
    <meta name="dtb:maxPageNumber" content="0"/>
  </head>
  <docTitle><text>${escapeXml(bookTitle)}</text></docTitle>
  <navMap>
"""
        )
        chapterItems.forEachIndexed { idx, (_, href, title) ->
            val order = idx + 1
            sb.append(
                """    <navPoint id="navPoint-$order" playOrder="$order">
      <navLabel><text>${escapeXml(title)}</text></navLabel>
      <content src="$href"/>
    </navPoint>
"""
            )
        }
        sb.append("  </navMap>\n</ncx>\n")
        return sb.toString()
    }

    private fun buildContentOpf(
        bookUuid: String,
        title: String,
        author: String,
        genre: String,
        hasCover: Boolean,
        modifiedIso: String,
        chapterItems: List<Triple<String, String, String>>
    ): String {
        val manifest = StringBuilder(1024)
        val spine = StringBuilder(512)
        if (hasCover) {
            manifest.append("    <item id=\"cover-image\" href=\"Images/cover.jpg\" media-type=\"image/jpeg\" properties=\"cover-image\"/>\n")
        }
        for ((id, href, _) in chapterItems) {
            manifest.append("    <item id=\"$id\" href=\"$href\" media-type=\"application/xhtml+xml\"/>\n")
            spine.append("    <itemref idref=\"$id\"/>\n")
        }
        val genreTag = if (genre.isNotBlank()) "    <dc:subject>${escapeXml(genre)}</dc:subject>\n" else ""
        val coverMeta = if (hasCover) "    <meta name=\"cover\" content=\"cover-image\"/>\n" else ""
        return """<?xml version="1.0" encoding="utf-8"?>
<package xmlns="http://www.idpf.org/2007/opf" version="3.0" unique-identifier="BookId">
  <metadata xmlns:dc="http://purl.org/dc/elements/1.1/">
    <dc:identifier id="BookId">${escapeXml(bookUuid)}</dc:identifier>
    <dc:title>${escapeXml(title)}</dc:title>
    <dc:creator>${escapeXml(author)}</dc:creator>
    <dc:language>vi</dc:language>
$genreTag$coverMeta    <meta property="dcterms:modified">$modifiedIso</meta>
  </metadata>
  <manifest>
    <item id="ncx" href="toc.ncx" media-type="application/x-dtbncx+xml"/>
    <item id="nav" href="nav.xhtml" media-type="application/xhtml+xml" properties="nav"/>
    <item id="css" href="style.css" media-type="text/css"/>
$manifest  </manifest>
  <spine toc="ncx">
$spine  </spine>
</package>
"""
    }

    private fun writeStoredEntry(zos: ZipOutputStream, name: String, bytes: ByteArray) {
        val crc = CRC32().apply { update(bytes) }.value
        val entry = ZipEntry(name).apply {
            method = ZipEntry.STORED
            size = bytes.size.toLong()
            compressedSize = bytes.size.toLong()
            this.crc = crc
        }
        zos.putNextEntry(entry)
        zos.write(bytes)
        zos.closeEntry()
    }

    private fun writeDeflatedText(zos: ZipOutputStream, name: String, content: String) {
        writeDeflatedBytes(zos, name, content.toByteArray(Charsets.UTF_8))
    }

    private fun writeDeflatedBytes(zos: ZipOutputStream, name: String, bytes: ByteArray) {
        val entry = ZipEntry(name).apply { method = ZipEntry.DEFLATED }
        zos.putNextEntry(entry)
        zos.write(bytes)
        zos.closeEntry()
    }

    private fun escapeXml(raw: String): String {
        val sb = StringBuilder(raw.length + 16)
        for (ch in raw) {
            when (ch) {
                '&' -> sb.append("&amp;")
                '<' -> sb.append("&lt;")
                '>' -> sb.append("&gt;")
                '"' -> sb.append("&quot;")
                '\'' -> sb.append("&apos;")
                else -> {
                    val code = ch.code
                    if (code == 0x9 || code == 0xA || code == 0xD || code >= 0x20) {
                        sb.append(ch)
                    }
                }
            }
        }
        return sb.toString()
    }
}
