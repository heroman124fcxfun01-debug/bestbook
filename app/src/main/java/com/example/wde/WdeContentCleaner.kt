package com.example.wde

import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import org.jsoup.nodes.Element
import org.jsoup.nodes.Node
import org.jsoup.nodes.TextNode
import java.net.URI
import java.text.Normalizer

/**
 * Kết quả sau khi lọc rác DOM và trích xuất nội dung gốc của một chương truyện từ trang web.
 */
data class CleanedWebChapter(
    val title: String,
    val paragraphs: List<String>,
    val removedJunkCount: Int,
    val nextChapterUrl: String = "",
    val detectedHeadings: List<String> = emptyList()
)

/**
 * Bộ trích xuất nhanh nội dung gốc cho PHẦN 7 (WDE) — ĐỘC LẬP HOÀN TOÀN, KHÔNG GỌI PHẦN 3 (CleanBook):
 * - Chỉ lọc bỏ thẻ `<script>`, `<style>`, `<iframe>`, bình luận, điều hướng và quảng cáo rác.
 * - Giữ nguyên vẹn văn bản gốc của truyện để tải cực nhanh (người dùng tự chọn chạy CleanBook sau nếu muốn).
 */
object WdeContentCleaner {

    private val urlRegex = Regex(
        """(?i)(?:https?://|ftp://|www\.)[^\s<>\]\)"']+"""
    )

    private val bareDomainRegex = Regex(
        """(?i)\b(?:[a-z0-9](?:[a-z0-9\-]{0,36}[a-z0-9])?\.)+(?:vn|com|net|org|info|me|io|cc|tv|xyz|top|site|club|online|pro|vip|app|mobi|co|us|uk|com\.vn|net\.vn|edu\.vn)(?:/[^\s<>\]\)"']*)?\b"""
    )

    private val obfuscatedDomainRegex = Regex(
        """(?i)(?:[a-z]\s+){4,}[a-z]\s*\.\s*(?:v\s*n|c\s*o\s*m|n\s*e\s*t|o\s*r\s*g)"""
    )

    private val bracketedJunkRegex = Regex(
        """(?i)[\[\(【（]\s*(?:nguồn|source|đọc\s+tại|đọc\s+full|truyện\s+full|truyenfull|metruyencv|tangthuvien|sstruyen|truyenyy|truyencv|wikidich|sangtacviet|dtruyen|webtruyen|truyenvn|wattpad|bạch\s+ngọc\s+sách|bachngocsach|chương\s+mới\s+nhất)[^\]\)】）]{0,120}[\]\)】）]"""
    )

    private val decorativeLineRegex = Regex("""^[\s*~=_#^•·♦◆★☆●○■□▲△❖✦✧\-–—|\\/<>!?.]{3,}$""")

    private val webNoiseLinePatterns: List<Regex> = listOf(
        Regex("""^(?:chương\s+(?:trước|sau|tiếp|kế(?:\s+tiếp)?)|prev(?:ious)?|next(?:\s+chapter)?|mục\s+lục|danh\s+sách\s+chương|trở\s+về|quay\s+lại|lên\s+đầu\s+trang|báo\s+lỗi(?:\s+chương)?|bình\s+luận|comment|đánh\s+giá|chia\s+sẻ|theo\s+dõi|yêu\s+thích|đề\s+cử|tặng\s+quà|nạp\s+(?:xu|kẹo|hoa)|mở\s+khóa\s+chương|đăng\s+nhập|đăng\s+ký|cài\s+đặt|cỡ\s+chữ|màu\s+nền|font\s+chữ|tắt\s+quảng\s+cáo|bỏ\s+qua\s+quảng\s+cáo|quảng\s+cáo|sponsored|advertisement)[\s:•·|\-–—!?.<>«»→←]*$""", RegexOption.IGNORE_CASE),
        Regex("""^(?:lượt\s+xem|views?|lượt\s+đọc|số\s+(?:chữ|từ)|tác\s+giả|người\s+đăng|dịch\s+giả|converter|editor|nhóm\s+dịch|nguồn|thể\s+loại|trạng\s+thái|cập\s+nhật|ngày\s+đăng|thời\s+gian|id|mã\s+chương|đánh\s+giá)\s*[:：].{0,100}$""", RegexOption.IGNORE_CASE),
        Regex("""^[\d.,\s:/|\-–—•·]+(?:lượt\s+xem|views?|bình\s+luận|comments?|chữ|từ|words?|likes?|votes?|phút\s+trước|giờ\s+trước|ngày\s+trước|tháng\s+trước)?[\d.,\s:/|\-–—•·]*$""", RegexOption.IGNORE_CASE),
        Regex("""^(?:#[\p{L}\d_\-]+\s*)+$"""),
        Regex("""^[\d\s\-_./:|•·,()\[\]{}#@!$%^&*+=~`<>?\\]+$"""),
        Regex(""".*(?:đọc\s+truyện\s+(?:chữ|full|online|miễn\s+phí|nhanh\s+nhất|mới\s+nhất|hay\s+nhất)|truy\s+cập\s+ngay|nhấn\s+vào\s+quảng\s+cáo|tải\s+app\s+đọc\s+truyện|theo\s+dõi\s+(?:kênh|page|nhóm|zalo|telegram)|vào\s+nhóm\s+zalo|bạn\s+đang\s+đọc\s+(?:truyện|bản\s+dịch)\s+tại|truyện\s+được\s+(?:đăng|cập\s+nhật|sưu\s+tầm)\s+(?:tại|bởi|trên)|copy\s+từ|ăn\s+cắp\s+truyện|website\s+chính\s+chủ|trang\s+web\s+chính\s+thức|hãy\s+bình\s+luận\s+và\s+đánh\s+giá|nếu\s+thấy\s+hay\s+hãy\s+(?:like|share|vote|chia\s+sẻ|đề\s+cử)).*""", RegexOption.IGNORE_CASE)
    )

    private val excessSymbolRunsRegex = Regex("""([*~=_#^•·♦◆★☆●○■□▲△❖✦✧|\\/<>]{3,}|[!?]{4,}|\.{5,})""")
    private val invisibleJunkRegex = Regex("""[\u200B-\u200F\u202A-\u202E\u2060-\u206F\uFEFF\u00AD\uE000-\uF8FF]""")

    // DOM selectors guaranteed to be non-story junk (scripts, styles, ads, nav, comments)
    private val junkDomSelector = listOf(
        "script", "style", "noscript", "iframe", "ins", "form", "button", "input", "select", "textarea",
        "nav", "header", "footer", "aside", "svg", "canvas", "audio", "video", "object", "embed",
        "[hidden]", "[aria-hidden='true']",
        ".ads", ".ad", ".advert", ".advertisement", ".banner", ".quangcao", ".quang-cao", ".qc",
        "[id*='ads']", "[class*='ads-']", "[class*='ad-banner']", "[class*='google-auto-placed']",
        ".comment", ".comments", "#comments", "#comment", ".fb-comments", ".disqus",
        ".chapter-nav", ".chap-nav", ".navigation", ".pagination", ".breadcrumb", ".breadcrumbs",
        ".share", ".social", ".rating", ".vote", ".report", ".error-report", ".author-note-ad",
        ".related", ".recommend", ".sidebar", ".menu", ".toolbar", ".popup", ".modal",
        ".watermark", ".copyright", ".notice", ".alert", ".donate", ".support"
    ).joinToString(", ")

    private val mainContentSelectors = listOf(
        "#chapter-c", "#chapter-content", ".chapter-c", ".chapter-content", ".chapter-body",
        "#vung_doc", "#content_chap", "#chapter_content", "#js-truyenkk-read-content",
        ".reading-content", ".chapter-text", ".box-chap", ".nh-read__content",
        "#article", ".entry-content", ".post-content", ".story-content",
        "[id*='chapter'][id*='content']", "[class*='chapter'][class*='content']",
        "[id*='chap'][id*='content']", "[class*='chap'][class*='content']",
        "article", "main"
    )

    private val chapterTitleSelectors = listOf(
        ".chapter-title", "a.chapter-title", "h1.chapter-title", "h2.chapter-title",
        ".chap-title", "#chapter-title", "[class*='chapter-title']", "[class*='chap-title']",
        "[class*='chapter_title']", "h1", "h2"
    )

    private val nextChapterSelectors = listOf(
        "a[rel='next']", "#next_chap", "a#next_chap", "a#next-chap", "a#nextChap",
        "a#btn-next", ".btn-next", "a.btn-next", "a.next-chap", "a.next_chap",
        "a.chap-next", "a.next-chapter", "#next_chapter", "a#next_chapter",
        "a[title*='Chương sau']", "a[title*='Chương tiếp']", "a[title*='Next']"
    )

    private val siteTitleSuffixRegex = Regex(
        """\s*(?:\||—|–|\s-\s)\s*(?:truyenfull|metruyencv|tangthuvien|sstruyen|truyenyy|dtruyen|webtruyen|wikidich|sangtacviet|wattpad|truyenvn|truyencv|truyện\s+full|đọc\s+truyện|chương\s+mới).*$""",
        RegexOption.IGNORE_CASE
    )

    fun cleanBookTitle(rawTitle: String, fallbackHost: String): String {
        var s = sanitizeTextBasic(rawTitle)
        s = urlRegex.replace(s, "")
        s = bareDomainRegex.replace(s, "")
        s = siteTitleSuffixRegex.replace(s, "")
        s = s.replace(Regex("""\s*[-–—|:]\s*(?:chương|hồi|quyển|tập|chapter|chap)\s*\d+.*$""", RegexOption.IGNORE_CASE), "")
        s = s.trim(' ', '-', '–', '—', '|', ':', '•', '·', '«', '»', '[', ']')
        return s.ifBlank {
            val cleanHost = fallbackHost.removePrefix("www.").substringBefore('.').replaceFirstChar { it.uppercase() }
            if (cleanHost.isNotBlank()) "Truyện từ $cleanHost" else "Truyện Web EPUB"
        }
    }

    fun cleanChapterTitle(rawTitle: String, fallbackIndex: Int): String {
        var s = sanitizeTextBasic(rawTitle)
        s = urlRegex.replace(s, "")
        s = bareDomainRegex.replace(s, "")
        s = siteTitleSuffixRegex.replace(s, "")
        s = excessSymbolRunsRegex.replace(s, " ")
        s = s.replace(Regex("""\s+"""), " ")
            .trim(' ', '-', '–', '—', '|', '•', '·', '*', '=', '~', '#')
        return if (s.length in 2..160) s else "Chương $fallbackIndex"
    }

    /**
     * Trích xuất nhanh chương gốc từ toàn bộ HTML tải qua HTTP (dùng chung Cookie/User-Agent với WebView):
     * - Chỉ loại bỏ `<script>`, `<style>`, quảng cáo rác DOM, GIỮ NGUYÊN văn bản gốc (không gọi CleanBook PHẦN 3).
     * - Đồng thời tìm luôn đường dẫn `nextChapterUrl` để tải nối tiếp chuỗi chương cực nhanh.
     */
    fun extractRawChapterFast(
        fullPageHtml: String,
        baseUrl: String,
        fallbackTitle: String,
        chapterIndex: Int
    ): CleanedWebChapter {
        val doc = Jsoup.parse(fullPageHtml, baseUrl)

        // 1. Tìm link chương sau trước khi dọn DOM điều hướng
        val nextUrl = extractNextChapterHrefFromDocument(doc, baseUrl)

        // 2. Lấy tiêu đề chương
        var rawChapTitle = ""
        for (sel in chapterTitleSelectors) {
            val el = doc.selectFirst(sel)
            val txt = el?.text()?.trim().orEmpty()
            if (txt.length in 2..180) {
                rawChapTitle = txt
                break
            }
        }
        if (rawChapTitle.isBlank()) {
            rawChapTitle = fallbackTitle.ifBlank { doc.title().trim() }
        }

        // 3. Tìm vùng nội dung chính của chương
        var contentRoot: Element? = null
        for (sel in mainContentSelectors) {
            val cand = doc.selectFirst(sel)
            if (cand != null && cand.text().trim().length >= 120) {
                contentRoot = cand
                break
            }
        }
        if (contentRoot == null) {
            contentRoot = findBestStoryBlock(doc) ?: doc.body()
        }

        // 4. Chỉ xóa <script>, <style> và quảng cáo rác — giữ nguyên văn bản gốc
        var removedCount = 0
        val clone = contentRoot.clone()
        clone.select(junkDomSelector).forEach {
            it.remove()
            removedCount++
        }
        clone.select("div, p, li, span").toList().forEach { el ->
            if (el.parent() != null && isMostlyLinks(el)) {
                el.remove()
                removedCount++
            }
        }

        val cleanTitle = cleanChapterTitle(rawChapTitle, chapterIndex)
        val normalizedTitleKey = normalizeForCompare(cleanTitle)
        val extractedHeadings = extractHeadingsFromElement(clone)
        val rawParagraphs = extractParagraphsFromElement(clone)
        val kept = mutableListOf<String>()

        for ((idx, rawPara) in rawParagraphs.withIndex()) {
            val cleaned = cleanRawWebParagraphFast(rawPara)
            if (cleaned == null) {
                removedCount++
                continue
            }
            if (idx <= 1 && kept.isEmpty()) {
                val paraKey = normalizeForCompare(cleaned)
                if (paraKey == normalizedTitleKey ||
                    (normalizedTitleKey.length >= 6 && paraKey.length <= normalizedTitleKey.length + 12 && paraKey.contains(normalizedTitleKey))
                ) {
                    removedCount++
                    continue
                }
            }
            if (kept.lastOrNull() == cleaned) {
                removedCount++
                continue
            }
            kept.add(cleaned)
        }

        return CleanedWebChapter(
            title = cleanTitle,
            paragraphs = kept,
            removedJunkCount = removedCount,
            nextChapterUrl = nextUrl,
            detectedHeadings = extractedHeadings
        )
    }

    /**
     * Phân tích nhanh trang Mục lục HTML (khi tải qua HTTP) để lấy Tên truyện, Tác giả, Thể loại, Bìa & Danh sách chương.
     */
    fun extractStoryAndTocFromHtml(fullPageHtml: String, baseUrl: String): WdeDetectedStory {
        val doc = Jsoup.parse(fullPageHtml, baseUrl)
        val host = runCatching { URI(baseUrl).host.orEmpty().removePrefix("www.") }.getOrDefault("")

        val rawTitle = doc.selectFirst("meta[property=og:title]")?.attr("content")?.trim().orEmpty()
            .ifBlank { doc.selectFirst("h1")?.text()?.trim().orEmpty() }
            .ifBlank { doc.selectFirst(".truyen-title, .book-title, .novel-title")?.text()?.trim().orEmpty() }
            .ifBlank { doc.title().trim() }
        val cleanTitle = cleanBookTitle(rawTitle, host)

        val author = doc.selectFirst("meta[name=author], meta[property=book:author]")?.attr("content")?.trim().orEmpty()
            .ifBlank { doc.selectFirst("[itemprop=author], a[href*='tac-gia'], a[href*='/author/'], .author a, .author")?.text()?.trim().orEmpty() }
            .replace(Regex("""(?i)^tác\s*giả\s*[:：]\s*"""), "")
            .trim()
            .take(80)

        val genre = doc.select("[itemprop=genre], a[href*='the-loai'], .categories a, .genre a")
            .map { it.text().trim() }
            .filter { it.length in 2..36 }
            .distinct()
            .take(2)
            .joinToString(", ")

        val coverUrl = listOf(
            doc.selectFirst("meta[property=og:image]")?.attr("abs:content").orEmpty(),
            doc.selectFirst("meta[name=twitter:image]")?.attr("abs:content").orEmpty(),
            doc.selectFirst(".book img, .books img, .book-cover img, .story-cover img, .nh-thumb img, .cover img")?.attr("abs:src").orEmpty()
        ).firstOrNull { it.startsWith("http://") || it.startsWith("https://") }.orEmpty()

        val chapterLinks = extractChapterLinksFromDocument(doc, baseUrl)
        val pageType = if (chapterLinks.size >= 2) WdeDetectedPageType.TOC else WdeDetectedPageType.UNKNOWN

        return WdeDetectedStory(
            pageType = pageType,
            pageUrl = baseUrl,
            bookTitle = cleanTitle,
            author = author.ifBlank { if (host.isNotBlank()) "Web • $host" else "Sưu tầm Web" },
            genre = genre,
            coverUrl = coverUrl,
            tocUrl = baseUrl,
            chapters = chapterLinks
        )
    }

    /**
     * Lọc rác DOM & quảng cáo cho đoạn HTML trích xuất từ WebView (giữ nguyên văn bản gốc, không qua CleanBook PHẦN 3).
     */
    fun cleanExtractedChapter(
        rawChapterTitle: String,
        rawContentHtml: String,
        rawFallbackParagraphs: List<String>,
        chapterIndex: Int,
        rawDetectedHeadings: List<String> = emptyList()
    ): CleanedWebChapter {
        var removedCount = 0
        val cleanTitle = cleanChapterTitle(rawChapterTitle, chapterIndex)
        val detectedHeadingsSet = LinkedHashSet<String>()

        rawDetectedHeadings.forEach { rawH ->
            val cleanedH = cleanRawWebParagraphFast(rawH)
            if (cleanedH != null && cleanedH.length in 2..140) {
                detectedHeadingsSet.add(cleanedH)
            }
        }

        val candidateParagraphs: List<String> = if (rawContentHtml.isNotBlank()) {
            val doc: Document = Jsoup.parseBodyFragment(rawContentHtml)
            doc.select(junkDomSelector).forEach {
                it.remove()
                removedCount++
            }
            doc.body().select("div, p, li, span").toList().forEach { el ->
                if (el.parent() != null && isMostlyLinks(el)) {
                    el.remove()
                    removedCount++
                }
            }
            extractHeadingsFromElement(doc.body()).forEach { detectedHeadingsSet.add(it) }
            extractParagraphsFromElement(doc.body())
        } else {
            rawFallbackParagraphs
        }

        val cleanedParagraphs = mutableListOf<String>()
        val normalizedTitleKey = normalizeForCompare(cleanTitle)

        for ((idx, rawPara) in candidateParagraphs.withIndex()) {
            val cleaned = cleanSingleParagraph(rawPara)
            if (cleaned == null) {
                removedCount++
                continue
            }
            if (idx <= 1 && cleanedParagraphs.isEmpty()) {
                val paraKey = normalizeForCompare(cleaned)
                if (paraKey == normalizedTitleKey ||
                    (normalizedTitleKey.length >= 6 && paraKey.length <= normalizedTitleKey.length + 12 && paraKey.contains(normalizedTitleKey))
                ) {
                    removedCount++
                    continue
                }
            }
            if (cleanedParagraphs.lastOrNull() == cleaned) {
                removedCount++
                continue
            }
            cleanedParagraphs.add(cleaned)
        }

        return CleanedWebChapter(
            title = cleanTitle,
            paragraphs = cleanedParagraphs,
            removedJunkCount = removedCount,
            detectedHeadings = detectedHeadingsSet.toList()
        )
    }

    /**
     * Lọc nhanh từng đoạn văn bản: chỉ bỏ dòng quảng cáo/rác thuần túy & URL ẩn, giữ nguyên nội dung truyện gốc.
     */
    private fun cleanRawWebParagraphFast(raw: String): String? {
        val text = sanitizeTextBasic(raw)
        if (text.isBlank()) return null
        if (decorativeLineRegex.matches(text)) return null
        if (webNoiseLinePatterns.any { it.matches(text) }) return null
        if (text.count { it.isLetter() } < 2) return null
        return text
    }

    fun cleanSingleParagraph(raw: String): String? {
        var text = sanitizeTextBasic(raw)
        if (text.isBlank()) return null

        if (decorativeLineRegex.matches(text)) return null
        if (webNoiseLinePatterns.any { it.matches(text) }) return null

        text = bracketedJunkRegex.replace(text, " ")
        text = urlRegex.replace(text, " ")
        text = obfuscatedDomainRegex.replace(text, " ")
        text = bareDomainRegex.replace(text, " ")
        text = excessSymbolRunsRegex.replace(text, " ")

        text = text.replace(Regex("""\s+"""), " ")
            .trim()
            .trimStart('*', '=', '~', '#', '|', '•', '·', '>', '<')
            .trimEnd('*', '=', '~', '#', '|', '•', '·')
            .trim()

        if (text.isBlank()) return null

        val letterCount = text.count { it.isLetter() }
        if (letterCount < 2) return null

        val nonSpaceCount = text.count { !it.isWhitespace() }.coerceAtLeast(1)
        val symbolOrDigitCount = text.count { !it.isLetter() && !it.isWhitespace() && it !in ".,;:!?\"'“”‘’()-–—…" }
        if (nonSpaceCount >= 6 && symbolOrDigitCount.toFloat() / nonSpaceCount > 0.45f) {
            return null
        }

        if (webNoiseLinePatterns.any { it.matches(text) }) return null
        return text
    }

    private fun extractNextChapterHrefFromDocument(doc: Document, baseUrl: String): String {
        val curHost = runCatching { URI(baseUrl).host.orEmpty().lowercase() }.getOrDefault("")
        val curNorm = baseUrl.substringBefore('#').trimEnd('/').lowercase()

        fun validHref(el: Element?): String {
            if (el == null) return ""
            val cls = el.className().lowercase()
            if (Regex("""\b(disabled|btn-disabled|is-disabled|inactive)\b""").containsMatchIn(cls)) return ""
            val abs = el.absUrl("href").trim()
            if (!abs.startsWith("http://") && !abs.startsWith("https://")) return ""
            if (abs.substringBefore('#').trimEnd('/').lowercase() == curNorm) return ""
            val h = runCatching { URI(abs).host.orEmpty().lowercase() }.getOrDefault("")
            if (curHost.isNotEmpty() && h != curHost) return ""
            return abs
        }

        // 1. Ưu tiên tuyệt đối các selector chuẩn
        for (sel in nextChapterSelectors) {
            val matches = doc.select(sel)
            for (el in matches) {
                val href = validHref(el)
                if (href.isNotEmpty()) return href
            }
        }

        // 2. Quét thẻ <a> theo nhãn chữ ("Chương sau", "Chương tiếp", "Next", "»")
        val nextTextRegex = Regex("""(?i)^(chương\s*(sau|tiếp(\s*theo)?|kế(\s*tiếp)?)|chuong\s*(sau|tiep)|next(\s*chapter)?|tiếp\s*theo|sau|tiếp|»|→|>>)$""")
        val anchors = doc.select("a[href]")
        for (a in anchors) {
            val txt = a.text().replace(Regex("""\s+"""), " ").trim()
            if (txt.length <= 32 && nextTextRegex.matches(txt)) {
                val href = validHref(a)
                if (href.isNotEmpty()) return href
            }
        }
        return ""
    }

    private fun extractChapterLinksFromDocument(doc: Document, baseUrl: String): List<WdeChapterLink> {
        val curHost = runCatching { URI(baseUrl).host.orEmpty().lowercase() }.getOrDefault("")
        val seenUrls = LinkedHashSet<String>()
        val results = mutableListOf<WdeChapterLink>()

        val containerSelectors = listOf(
            "#list-chapter a[href]", ".list-chapter a[href]", "#chapter-list a[href]",
            ".chapter-list a[href]", ".list-chap a[href]", ".chapters a[href]",
            ".book-chapters a[href]", ".panel-chapters a[href]", "ul.list-chapter a[href]"
        )

        val chapterUrlPattern = Regex("""(?i)(chuong|chapter|chap|hoi|quyen|tap|c)[-_\/=]?\d+""")
        val chapterTitlePattern = Regex("""(?i)^(chương|chuong|chapter|chap|hồi|tập|quyển|tiết|phần|ngoại\s*truyện|vĩ\s*thanh|mở\s*đầu)\b""")

        fun collectAnchors(anchors: List<Element>, strict: Boolean) {
            for (a in anchors) {
                val abs = a.absUrl("href").trim()
                if (!abs.startsWith("http://") && !abs.startsWith("https://")) continue
                val h = runCatching { URI(abs).host.orEmpty().lowercase() }.getOrDefault("")
                if (curHost.isNotEmpty() && h != curHost) continue
                val key = abs.substringBefore('#').trimEnd('/').lowercase()
                if (key == baseUrl.substringBefore('#').trimEnd('/').lowercase()) continue
                if (key in seenUrls) continue
                val label = a.text().replace(Regex("""\s+"""), " ").trim()
                if (label.length < 2 || label.length > 160) continue
                if (strict && !chapterUrlPattern.containsMatchIn(abs) && !chapterTitlePattern.containsMatchIn(label)) {
                    continue
                }
                seenUrls.add(key)
                results.add(WdeChapterLink(index = results.size + 1, title = label, url = abs))
            }
        }

        for (sel in containerSelectors) {
            val found = doc.select(sel)
            if (found.size >= 3) {
                collectAnchors(found, strict = false)
                if (results.size >= 3) break
            }
        }
        if (results.size < 3) {
            collectAnchors(doc.select("a[href]"), strict = true)
        }
        return results
    }

    private fun findBestStoryBlock(doc: Document): Element? {
        val badMeta = Regex("""(?i)comment|sidebar|footer|header|nav|menu|popup|modal|ads|advert|banner|related|recommend|breadcrumb|social|share|login""")
        var best: Element? = null
        var bestScore = 0.0
        for (el in doc.select("div, article, section")) {
            val meta = "${el.id()} ${el.className()}"
            if (badMeta.containsMatchIn(meta)) continue
            val txt = el.text().trim()
            if (txt.length < 180) continue
            val linkLen = el.select("a").sumOf { it.text().trim().length }
            val linkRatio = linkLen.toDouble() / txt.length.coerceAtLeast(1)
            if (linkRatio > 0.35) continue
            val pCount = el.select("p, br").size
            var score = txt.length * (1.0 - linkRatio) + pCount * 45.0
            if (el.select("div").size > 35) score *= 0.65
            if (score > bestScore) {
                bestScore = score
                best = el
            }
        }
        return best
    }

    private fun sanitizeTextBasic(input: String): String {
        val nfc = Normalizer.normalize(input, Normalizer.Form.NFC)
        val xmlSafe = stripIllegalXmlCharsLocal(nfc)
        return invisibleJunkRegex.replace(xmlSafe, "")
            .replace('\u00A0', ' ')
            .replace('\t', ' ')
            .replace(Regex("""\s+"""), " ")
            .trim()
    }

    private fun stripIllegalXmlCharsLocal(text: String): String {
        val sb = StringBuilder(text.length)
        for (ch in text) {
            val code = ch.code
            if (code == 0x9 || code == 0xA || code == 0xD ||
                (code in 0x20..0xD7FF) || (code in 0xE000..0xFFFD)
            ) {
                sb.append(ch)
            }
        }
        return sb.toString()
    }

    private fun isMostlyLinks(el: Element): Boolean {
        val text = el.text().trim()
        if (text.isEmpty() || text.length > 220) return false
        val links = el.select("a")
        if (links.isEmpty()) return false
        val linkTextLen = links.sumOf { it.text().trim().length }
        return linkTextLen.toFloat() / text.length >= 0.85f
    }

    private fun extractParagraphsFromElement(root: Element): List<String> {
        val result = mutableListOf<String>()
        val buffer = StringBuilder()

        fun flushBuffer() {
            val s = buffer.toString().trim()
            if (s.isNotEmpty()) {
                s.split('\n').forEach { line ->
                    val trimmed = line.trim()
                    if (trimmed.isNotEmpty()) result.add(trimmed)
                }
            }
            buffer.setLength(0)
        }

        fun walk(node: Node) {
            when (node) {
                is TextNode -> buffer.append(node.text())
                is Element -> {
                    when (node.tagName().lowercase()) {
                        "br" -> flushBuffer()
                        "p", "div", "section", "article", "blockquote", "li", "h1", "h2", "h3", "h4", "h5", "h6", "tr", "hr" -> {
                            flushBuffer()
                            for (child in node.childNodes()) walk(child)
                            flushBuffer()
                        }
                        else -> {
                            for (child in node.childNodes()) walk(child)
                        }
                    }
                }
            }
        }

        walk(root)
        flushBuffer()
        return result
    }

    private val largeInlineFontSizeRegex = Regex(
        """(?i)font-size\s*:\s*(?:(?:2[0-9]|[3-9]\d)(?:\.\d+)?px|(?:1\.[2-9]|[2-9](?:\.\d+)?)(?:em|rem)|(?:1[2-9]\d|[2-9]\d\d)%|x-large|xx-large|large)"""
    )

    private fun extractHeadingsFromElement(root: Element): List<String> {
        val found = LinkedHashSet<String>()
        val nodes = root.select("h1, h2, h3, h4, [data-wde-heading='1'], [style*='font-size'], center > b, center > strong")
        for (el in nodes) {
            val tag = el.tagName().lowercase()
            val isExplicitHeading = tag in setOf("h1", "h2", "h3", "h4") ||
                el.attr("data-wde-heading") == "1" ||
                (tag in setOf("b", "strong") && el.parent()?.tagName()?.equals("center", ignoreCase = true) == true)
            val hasLargeInlineStyle = !isExplicitHeading && largeInlineFontSizeRegex.containsMatchIn(el.attr("style"))
            if (!isExplicitHeading && !hasLargeInlineStyle) continue
            val rawTxt = el.text().trim()
            if (rawTxt.length !in 2..140) continue
            val cleaned = cleanRawWebParagraphFast(rawTxt) ?: continue
            if (cleaned.length in 2..140) {
                found.add(cleaned)
            }
        }
        return found.toList()
    }

    private fun normalizeForCompare(text: String): String {
        return text.lowercase()
            .replace(Regex("""[^\p{L}\d]+"""), " ")
            .trim()
    }
}
