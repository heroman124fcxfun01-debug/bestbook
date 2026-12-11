package com.example.pipeline

import org.jsoup.nodes.Document
import org.jsoup.nodes.Element

data class Step1Result(val junkRemovedCount: Int)
data class Step3Result(val whitespaceFixesCount: Int)

object TextCleaningEngine {

    // Step 2: Single clean unified CSS (strictly no italic, crisp Vietnamese sans-serif, bold headings)
    const val UNIFIED_STYLE_CSS: String = """@charset "UTF-8";

html, body {
  font-family: -apple-system, "SF Pro Text", "Be Vietnam Pro", "Noto Sans", sans-serif;
  font-style: normal !important;
  font-weight: 400;
  color: #1C1C1E;
  background-color: transparent;
  line-height: 1.65;
  margin: 0;
  padding: 0 3%;
}

*, *::before, *::after {
  font-style: normal !important;
  text-decoration: none !important;
}

h1, h2, h3, h4, h5, h6 {
  font-family: -apple-system, "SF Pro Display", "Be Vietnam Pro", "Noto Sans", sans-serif;
  font-weight: 700;
  font-style: normal !important;
  line-height: 1.35;
  margin-top: 1.5em;
  margin-bottom: 0.75em;
  text-align: left;
  page-break-after: avoid;
}

h1 { font-size: 1.45em; }
h2 { font-size: 1.28em; }
h3 { font-size: 1.14em; }

p {
  font-weight: 400;
  font-style: normal !important;
  margin-top: 0;
  margin-bottom: 0.65em;
  text-indent: 1.25em;
  text-align: justify;
}

img {
  max-width: 100%;
  height: auto;
  display: block;
  margin: 12px auto;
}

figure {
  margin: 12px auto;
  text-align: center;
  page-break-inside: avoid;
}

figcaption {
  font-size: 0.88em;
  opacity: 0.78;
  margin-top: 6px;
  text-align: center;
}
"""

    /**
     * Generates a strict EPUB/WebView CSS override block that forces every text node to render
     * with the user's selected Vietnamese-complete typeface, eliminating mixed-stroke fallback.
     */
    fun buildFontOverrideCss(fontName: String, isSansSerif: Boolean = false): String {
        val safeName = fontName.replace("\"", "").replace("'", "").trim().ifEmpty { "Literata" }
        val fallback = if (isSansSerif) "sans-serif" else "serif"
        return """
            * {
              font-family: "$safeName", $fallback !important;
            }
            img {
              max-width: 100% !important;
              height: auto !important;
              display: block !important;
              margin: 12px auto !important;
            }
        """.trimIndent()
    }

    private val urlRegex = Regex(
        pattern = """(?i)(?:https?://[^\s<>"]+|www\.[^\s<>"]+|[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?\.(?:com|vn|net|org|info|xyz|top|site|online|vip|me|io|cc|tv|edu|gov|blog|club|pro)(?:\.[a-z]{2})?(?:/[^\s<>"]*)?)"""
    )

    private val standaloneJunkPatterns: List<Regex> = listOf(
        Regex("""(?iu)^\s*(?:sưu tầm từ|nguồn truyện|nguồn sách|nguồn ebook|nguồn\s*[:：]|thư viện sách|thư viện ebook|nhà sách miễn phí|kho ebook|tủ sách online)"""),
        Regex("""(?iu)(?:chúc các bạn đọc truyện vui vẻ|chúc bạn đọc sách vui vẻ|chúc các bạn đọc sách vui vẻ|chúc bạn đọc truyện vui vẻ)"""),
        Regex("""(?iu)^\s*(?:đọc truyện tại|đọc truyện online|đọc truyện miễn phí|đọc truyện full|đọc truyện chữ|đọc sách tại|đọc sách online|đọc sách miễn phí|đọc sách hay|đọc ebook tại|đọc ebook online|tải ebook|tải sách miễn phí|ebook được thực hiện bởi|ebook miễn phí|thực hiện ebook|tạo ebook bởi|chia sẻ bởi|convert(?:ed)? by|created by|compiled by|shared by|biên tập bởi website)"""),
        Regex("""(?iu)^\s*(?:mời bạn đón đọc tại|theo dõi fanpage|truy cập website|bản quyền thuộc về website|hãy ủng hộ tác giả tại)"""),
        Regex("""(?iu)^\s*(?:website|fanpage|group|email|liên hệ)\s*[:：]"""),
        Regex("""(?iu)(?:đọc\s+(?:sách|truyện|ebook)(?:\s+(?:online|miễn\s+phí|full|hay|nhanh\s+nhất|mới\s+nhất))*\s+tại\b)"""),
        Regex("""(?iu)^\s*(?:from\s+)?(?:hh\s*[-_.]?\s*books?|dvt\s*[-_.]?\s*e?books?|dtv\s*[-_.]?\s*e?books?)(?:\.[a-z]{2,6})?\b"""),
        Regex("""(?iu)^\s*from\s+[a-z0-9._\- ]{2,36}\s*books?(?:\.[a-z]{2,6})?\s*[!.\s]*$""")
    )

    private val knownPiracyDomainsRegex = Regex(
        """(?i)\b(?:dvt\s*[-_.]?\s*e?books?|dtv\s*[-_.]?\s*e?books?|hh\s*[-_.]?\s*books?|sachvui|truyenfull|truyencv|truyenyy|truyenvn|truyenhd|truyenwiki|webtruyen|sstruyen|dtruyen|metruyencv|metruyenchu|tve-?4u|nhasachmienphi|thuviensach|thuvienebook|ebookmienphi|ebookhay|sachhayonline|docsachonline|docsachhay|isach|tangthuvien|bachngocsach|wikidich|wikisach|sangtacviet|wattpad|vnsub|zingtruyen|thichtruyen|vnthuquan|gacsach|diendanlequydon|vnsach|tailieufree|tailieumienphi|khoebook|sachmoi|epub\.vn|ebook\.vn)(?:\.[a-z]{2,6})?\b"""
    )

    private val chapterOrSectionHeadingRegex = Regex(
        """(?iu)^(?:chương|hồi|quyển|phần|tập|mục|tiết|thứ|đệ|chapter|chap|ch\.?|part|book|volume|vol\.?|prologue|epilogue|mở\s+đầu|lời\s+mở\s+đầu|lời\s+nói\s+đầu|lời\s+tác\s+giả|dẫn\s+nhập|ngoại\s+truyện|phiên\s+ngoại|vĩ\s+thanh|kết\s+thúc)\b"""
    )
    private val chapterLeadingZeroRegex = Regex("""(?iu)\b(chương|hồi|quyển|phần|tập|chapter|chap|part|book|vol)\s*0+(\d+)\b""")
    private val titleDedupNoiseRegex = Regex("""[^\p{L}\p{N}\s]+""")
    private val dialogueStartChars = setOf('-', '–', '—', '"', '“', '”', '\'', '‘', '«')
    private val headingTagNames = setOf("h1", "h2", "h3", "h4", "h5", "h6")

    private val invisibleIntraWordRegex = Regex("""[\u00AD\u200B\u200C\u200D\u2060\uFEFF]+""")
    private val whitespaceSpecialRegex = Regex("""[\u00A0\u2000-\u200A\u202F\u205F\u3000\t\r\n]+""")
    private val multiSpaceRegex = Regex(""" {2,}""")
    private val spaceBeforePunctRegex = Regex("""\s+([,.;:!?)\]»”])""")
    private val spaceAfterOpenBracketRegex = Regex("""([(\[«“])\s+""")
    private val missingSpaceAfterPunctRegex = Regex("""([,;:!?])([\p{L}])""")
    private val missingSpaceAfterPeriodRegex = Regex("""(?<!\.)\.(\p{L}{2,})""")

    /**
     * Step 1: Strip URLs, bare domains, source signatures, ebook library advertisements,
     * and consecutive duplicate chapter titles / repeated consecutive headings.
     */
    fun cleanJunkAndLinks(doc: Document): Step1Result {
        var removedCount = 0

        // Remove anchor links pointing to external URLs (keep inner text only if it's normal prose, else drop)
        doc.select("a[href]").forEach { anchor ->
            val href = anchor.attr("href").trim()
            val isExternal = href.startsWith("http://", ignoreCase = true) ||
                href.startsWith("https://", ignoreCase = true) ||
                href.startsWith("www.", ignoreCase = true) ||
                href.startsWith("mailto:", ignoreCase = true)

            if (isExternal) {
                val anchorText = anchor.text().trim()
                if (anchorText.isEmpty() || urlRegex.containsMatchIn(anchorText) || isJunkSignature(anchorText)) {
                    anchor.remove()
                    removedCount++
                } else {
                    anchor.unwrap()
                    removedCount++
                }
            }
        }

        // Scan block elements for junk signatures or embedded URLs
        val blocks = doc.body().select("p, div, li, blockquote, span, h1, h2, h3, h4, h5, h6").toList()
        for (el in blocks) {
            if (el.parent() == null) continue
            if (el.select("img").isNotEmpty()) continue
            // Only process leaf-like text containers to avoid double-counting wrapper divs
            if (el.tagName() == "div" && el.select("p, h1, h2, h3, div").isNotEmpty()) continue

            val rawText = el.text().replace('\u00A0', ' ').trim()
            if (rawText.isEmpty()) continue

            if (isJunkSignature(rawText)) {
                el.remove()
                removedCount++
                continue
            }

            val urlMatches = urlRegex.findAll(rawText).count()
            var stripped = if (urlMatches > 0) urlRegex.replace(rawText, " ") else rawText
            val domainMatches = knownPiracyDomainsRegex.findAll(stripped).count()
            if (domainMatches > 0) {
                stripped = knownPiracyDomainsRegex.replace(stripped, " ")
            }
            val totalInlineMatches = urlMatches + domainMatches

            if (totalInlineMatches > 0) {
                stripped = stripped.replace(multiSpaceRegex, " ").trim()
                removedCount += totalInlineMatches
                if (stripped.isEmpty() || stripped.length <= 3) {
                    el.remove()
                } else {
                    el.text(stripped)
                }
            }
        }

        // Sau khi xóa sạch link/địa chỉ rác: quét và xóa các tiêu đề chương / tiêu đề bị lặp lại ngay ở dòng kế tiếp
        removedCount += removeConsecutiveDuplicateHeadings(doc)

        return Step1Result(junkRemovedCount = removedCount)
    }

    /**
     * Phát hiện và xóa 1 dòng khi tiêu đề chương (ví dụ "Chương 3: Cổ Nguyệt...") hoặc bất kỳ tiêu đề nào
     * bị lặp lại ngay ở dòng phía sau (kể cả khác hoa/thường, dấu câu `: - – …`, số 0 đầu hoặc thẻ h1..h6 với p/div).
     * Đồng thời xử lý cả trường hợp 2 dòng lặp nằm trong cùng một đoạn ngăn bởi `<br>`.
     */
    internal fun removeConsecutiveDuplicateHeadings(doc: Document): Int {
        val body = doc.body() ?: return 0
        var removedCount = 0

        // 1. Dọn dòng tiêu đề lặp ngay phía sau bên trong cùng một phần tử có thẻ <br>
        val brContainers = body.select("h1, h2, h3, h4, h5, h6, p, div").toList()
        for (el in brContainers) {
            if (el.parent() == null) continue
            if (el.select("img, svg, table").isNotEmpty()) continue
            if (el.tagName() == "div" && el.select("p, h1, h2, h3, h4, h5, h6, div").isNotEmpty()) continue
            if (el.select("br").isEmpty()) continue

            val rawHtmlLines = el.html().split(Regex("""(?i)<br\s*/?>"""))
            if (rawHtmlLines.size < 2) continue

            val keptHtmlLines = mutableListOf<String>()
            var prevNormKey: String? = null
            var prevLineText = ""
            var modified = false
            val isHeadingEl = el.tagName().lowercase() in headingTagNames

            for (partHtml in rawHtmlLines) {
                val plainLine = org.jsoup.Jsoup.parseBodyFragment(partHtml).text().replace('\u00A0', ' ').trim()
                if (plainLine.isEmpty()) continue
                val normKey = normalizeTitleForDedup(plainLine)
                val isDuplicateOfPrev = prevNormKey != null &&
                    normKey.isNotEmpty() &&
                    normKey == prevNormKey &&
                    isEligibleRepeatedHeadingLine(plainLine, prevLineText, isHeadingEl, isHeadingEl)

                if (isDuplicateOfPrev) {
                    removedCount++
                    modified = true
                } else {
                    keptHtmlLines.add(partHtml.trim())
                    prevNormKey = normKey
                    prevLineText = plainLine
                }
            }
            if (modified) {
                if (keptHtmlLines.isEmpty()) {
                    el.remove()
                } else {
                    el.html(keptHtmlLines.joinToString("<br />"))
                }
            }
        }

        // 2. Dọn các khối liên tiếp (h1..h6, p, div, blockquote) có tiêu đề chương / tiêu đề lặp ngay phía sau
        val orderedLeafBlocks = body.select("h1, h2, h3, h4, h5, h6, p, div, blockquote").filter { el ->
            if (el.parent() == null) return@filter false
            if (el.select("img, svg, table, video, audio").isNotEmpty()) return@filter false
            val tag = el.tagName().lowercase()
            if (tag == "div" && el.select("p, h1, h2, h3, h4, h5, h6, div, blockquote").isNotEmpty()) {
                return@filter false
            }
            if (tag == "blockquote" && el.select("p, h1, h2, h3, h4, h5, h6, div").isNotEmpty()) {
                return@filter false
            }
            el.text().replace('\u00A0', ' ').trim().isNotEmpty()
        }

        var prevEl: Element? = null
        var prevText = ""
        var prevNorm = ""

        for (currEl in orderedLeafBlocks) {
            if (currEl.parent() == null) continue
            val currText = currEl.text().replace('\u00A0', ' ').trim()
            if (currText.isEmpty()) continue
            val currNorm = normalizeTitleForDedup(currText)

            val previous = prevEl
            if (previous != null && previous.parent() != null && prevNorm.isNotEmpty() && currNorm == prevNorm) {
                val prevIsHeading = previous.tagName().lowercase() in headingTagNames
                val currIsHeading = currEl.tagName().lowercase() in headingTagNames

                if (isEligibleRepeatedHeadingLine(currText, prevText, prevIsHeading, currIsHeading)) {
                    // Nếu phần tử sau là thẻ tiêu đề (h1..h6) còn phần tử trước chỉ là <p>/<div> -> giữ thẻ tiêu đề
                    if (currIsHeading && !prevIsHeading) {
                        previous.remove()
                        prevEl = currEl
                        prevText = currText
                        prevNorm = currNorm
                    } else {
                        currEl.remove()
                    }
                    removedCount++
                    continue
                }
            }

            prevEl = currEl
            prevText = currText
            prevNorm = currNorm
        }

        return removedCount
    }

    internal fun normalizeTitleForDedup(raw: String): String {
        val cleaned = java.text.Normalizer.normalize(raw, java.text.Normalizer.Form.NFC)
            .replace('\u00A0', ' ')
            .trim()
            .lowercase()
        if (cleaned.isEmpty()) return ""
        val normalizedNum = chapterLeadingZeroRegex.replace(cleaned) { m ->
            "${m.groupValues[1]} ${m.groupValues[2]}"
        }
        return titleDedupNoiseRegex.replace(normalizedNum, " ")
            .replace(multiSpaceRegex, " ")
            .trim()
    }

    private fun isEligibleRepeatedHeadingLine(
        currText: String,
        prevText: String,
        prevIsHeadingTag: Boolean,
        currIsHeadingTag: Boolean
    ): Boolean {
        if (prevIsHeadingTag || currIsHeadingTag) return true
        if (chapterOrSectionHeadingRegex.containsMatchIn(currText) ||
            chapterOrSectionHeadingRegex.containsMatchIn(prevText)
        ) {
            return true
        }
        // Các tiêu đề thông thường (không phải lời thoại bắt đầu bằng gạch ngang/ngoặc kép) lặp lại ngay dòng sau
        if (currText.length !in 2..160) return false
        val firstChar = currText.first()
        if (firstChar in dialogueStartChars) return false
        return true
    }

    private fun isJunkSignature(text: String): Boolean {
        if (text.length > 260) return false
        if (chapterOrSectionHeadingRegex.containsMatchIn(text)) return false
        if (standaloneJunkPatterns.any { it.containsMatchIn(text) }) return true
        // If text is short and contains a known ebook site watermark with almost no narrative text left
        if (knownPiracyDomainsRegex.containsMatchIn(text)) {
            val remainder = knownPiracyDomainsRegex.replace(urlRegex.replace(text, ""), "")
                .replace(Regex("""(?iu)\b(?:from|by|tại|nguồn|web|website|ebook|sách|truyện|online|miễn\s+phí|đọc|tải)\b"""), "")
                .replace(Regex("""[^\p{L}\p{N}]+"""), " ")
                .trim()
            if (remainder.length < 22) return true
        }
        return false
    }

    /**
     * Step 2: Remove all old CSS/styles, strip italics (<i>, <em>, font-style: italic), underlines,
     * strange font colors, and bind the single clean unified stylesheet.
     */
    fun enforceUnifiedTypography(doc: Document, cssRelativeHref: String = "../Styles/style.css") {
        // Remove all embedded <style>, <script>, and external stylesheet links
        doc.select("style, script, link[rel=stylesheet]").remove()

        // Ensure head exists and links our single clean stylesheet
        val head = doc.head()
        head.select("meta[charset]").remove()
        head.prependElement("meta").attr("charset", "UTF-8")
        head.appendElement("link")
            .attr("rel", "stylesheet")
            .attr("type", "text/css")
            .attr("href", cssRelativeHref)

        // Strictly remove italic, underline, font, and strike tags while preserving text
        val forbiddenInlineTags = listOf("i", "em", "u", "font", "s", "strike", "tt", "big", "small")
        for (tag in forbiddenInlineTags) {
            doc.body().select(tag).forEach { el ->
                el.unwrap()
            }
        }

        // Convert bare <div> text blocks into proper <p> paragraphs for uniform styling
        doc.body().select("div").forEach { div ->
            val hasBlockChildren = div.children().any {
                it.tagName() in setOf("p", "div", "h1", "h2", "h3", "h4", "ul", "ol", "table", "section", "article")
            }
            if (!hasBlockChildren && div.select("img").isEmpty() && div.text().isNotBlank()) {
                div.tagName("p")
            }
        }

        // Strip inline style, class, color, face, size attributes from all text elements
        doc.body().allElements.forEach { el ->
            if (el.tagName() != "img" && el.tagName() != "svg" && el.tagName() != "image") {
                el.removeAttr("style")
                el.removeAttr("class")
                el.removeAttr("color")
                el.removeAttr("face")
                el.removeAttr("size")
                el.removeAttr("bgcolor")
                el.removeAttr("align")
            }
        }

        // Ensure bold tags inside headings aren't redundant, keep headings strictly h1..h3
        doc.body().select("h4, h5, h6").forEach { it.tagName("h3") }
    }

    /**
     * Step 3: Absolute whitespace normalization.
     * Trims start/end of every paragraph, collapses consecutive spaces/&nbsp;/tabs to strictly 1 space,
     * normalizes punctuation spacing, and drops empty paragraphs.
     */
    fun normalizeWhitespace(doc: Document): Step3Result {
        var fixCount = 0
        val elements = doc.body().select("p, h1, h2, h3, li, blockquote")

        for (el in elements) {
            if (el.select("img").isNotEmpty()) continue

            val original = EpubXhtmlTextExtractor.extractElementText(el)
            val normalized = normalizeParagraphText(original)

            if (normalized.isEmpty()) {
                el.remove()
                fixCount++
            } else if (normalized != original || el.wholeText() != normalized) {
                EpubXhtmlTextExtractor.applyTextPreservingInlineHtml(el, normalized)
                fixCount += estimateWhitespaceEdits(el.wholeText(), normalized)
            }
        }

        return Step3Result(whitespaceFixesCount = fixCount)
    }

    fun normalizeParagraphText(raw: String): String {
        if (raw.isEmpty()) return ""
        var text = invisibleIntraWordRegex.replace(raw, "")
        text = EpubXhtmlTextExtractor.normalizeExtractedString(text, preserveNewlines = false)
        text = whitespaceSpecialRegex.replace(text, " ")
        text = multiSpaceRegex.replace(text, " ")
        text = text.trim()
        text = spaceBeforePunctRegex.replace(text, "$1")
        text = spaceAfterOpenBracketRegex.replace(text, "$1")
        text = missingSpaceAfterPunctRegex.replace(text, "$1 $2")
        text = missingSpaceAfterPeriodRegex.replace(text, ". $1")
        text = multiSpaceRegex.replace(text, " ").trim()
        return text
    }

    private fun estimateWhitespaceEdits(before: String, after: String): Int {
        var count = 0
        if (before.firstOrNull()?.isWhitespace() == true || before.lastOrNull()?.isWhitespace() == true) {
            count++
        }
        count += invisibleIntraWordRegex.findAll(before).count()
        count += whitespaceSpecialRegex.findAll(before).count()
        count += multiSpaceRegex.findAll(before).count()
        count += spaceBeforePunctRegex.findAll(before).count()
        return count.coerceAtLeast(1)
    }

    fun extractTitleFromDocument(doc: Document, fallback: String): String {
        val heading = doc.body().selectFirst("h1, h2, h3")?.let {
            EpubXhtmlTextExtractor.extractElementText(it)
        }
        if (!heading.isNullOrBlank()) return heading.take(80)
        val docTitle = EpubXhtmlTextExtractor.normalizeExtractedString(doc.title())
        if (docTitle.isNotBlank()) return docTitle.take(80)
        return fallback
    }

    fun extractEditableParagraphs(doc: Document): List<Element> {
        return doc.body().select("p, h1, h2, h3").filter { el ->
            el.select("img").isEmpty() && EpubXhtmlTextExtractor.extractElementText(el).isNotBlank()
        }
    }
}
