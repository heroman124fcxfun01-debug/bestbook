package com.example.wde

import org.jsoup.nodes.Document
import java.net.URI
import java.util.Locale

/** Kết quả sắp xếp mục lục: danh sách chương theo đúng thứ tự đọc kèm số chương thiếu / trùng. */
data class WdeTocReport(
    val links: List<WdeChapterLink>,
    val missingNumbers: List<Int> = emptyList(),
    val duplicateNumbers: List<Int> = emptyList()
) {
    val isComplete: Boolean
        get() = links.isNotEmpty() && missingNumbers.isEmpty() && duplicateNumbers.isEmpty()
}

/** Logic thuần (không phụ thuộc Android) cho chế độ quét HTML: mục lục, số chương, trang chia nhỏ. */
object WdeHtmlToc {

    private val TITLE_NUMBER = Regex("""(?iu)(?:chương|chuong|chapter|chap|hồi)\s*[:.#\-]?\s*(\d{1,5})""")
    private val URL_NUMBER = Regex("""(?i)(?:chuong|chapter|chap|hoi)[-_/=]?(\d{1,5})""")

    fun normalizeUrl(url: String): String =
        url.substringBefore('#').trimEnd('/').lowercase(Locale.ROOT)

    fun chapterNumber(link: WdeChapterLink): Int? =
        (TITLE_NUMBER.find(link.title) ?: URL_NUMBER.find(link.url))?.groupValues?.get(1)?.toIntOrNull()

    /**
     * Bỏ link trùng (giữ vị trí xuất hiện CUỐI để khối "chương mới nhất" ở đầu trang không làm lệch thứ tự),
     * rồi sắp theo số chương. Nếu số chương đánh lại từ đầu theo quyển/phần thì giữ thứ tự của trang.
     */
    fun organize(raw: List<WdeChapterLink>): WdeTocReport {
        val lastIndexByUrl = HashMap<String, Int>()
        raw.forEachIndexed { i, link -> lastIndexByUrl[normalizeUrl(link.url)] = i }
        val unique = raw.filterIndexed { i, link -> lastIndexByUrl[normalizeUrl(link.url)] == i }

        val numbers = unique.map { chapterNumber(it) }
        val known = numbers.filterNotNull()
        val mostlyNumbered = known.size >= 2 && known.size >= unique.size * 0.8
        val restarts = known.count { it == 1 } > 1

        val ordered = when {
            !mostlyNumbered -> unique
            restarts -> {
                val falling = known.zipWithNext().count { it.second < it.first }
                if (falling > known.size / 2) unique.asReversed() else unique
            }
            else -> {
                var previous = 0
                unique.mapIndexed { i, link ->
                    val n = numbers[i] ?: previous
                    previous = n
                    n to link
                }.sortedBy { it.first }.map { it.second }
            }
        }

        var missing = emptyList<Int>()
        var duplicates = emptyList<Int>()
        if (mostlyNumbered && !restarts) {
            val set = known.toHashSet()
            val max = known.maxOrNull() ?: 0
            if (max <= 20000) missing = (1..max).filter { it !in set }.take(100)
            duplicates = known.groupingBy { it }.eachCount().filterValues { it > 1 }.keys.sorted().take(100)
        }
        return WdeTocReport(
            links = ordered.mapIndexed { i, link -> link.copy(index = i + 1) },
            missingNumbers = missing,
            duplicateNumbers = duplicates
        )
    }

    private val TOC_PAGE_SUFFIX = Regex("""(?i)(?:/(?:trang-|page/)?(\d{1,4})(?:\.html?)?/?|[?&](?:page|trang|p)=(\d{1,4}))$""")

    /**
     * Mọi trang của mục lục khi web chỉ cho link theo số (1, 2, … 161): lấy số lớn nhất thấy được
     * rồi tự ghép đủ link từ 2 đến số đó.
     */
    fun tocPageUrls(doc: Document, tocUrl: String): List<String> {
        val base = tocUrl.substringBefore('#').replace(TOC_PAGE_SUFFIX, "").trimEnd('/')
        var template: Pair<String, Int>? = null
        for (a in doc.select("a[href]")) {
            val href = a.absUrl("href").substringBefore('#')
            val match = TOC_PAGE_SUFFIX.find(href) ?: continue
            if (!href.substring(0, match.range.first).trimEnd('/').equals(base, ignoreCase = true)) continue
            val group = match.groups[1] ?: match.groups[2] ?: continue
            val number = group.value.toInt()
            if (number > (template?.second ?: 1)) template = href to number
        }
        val (href, last) = template ?: return emptyList()
        val match = TOC_PAGE_SUFFIX.find(href)!!
        val range = (match.groups[1] ?: match.groups[2])!!.range
        return (2..last).map { href.replaceRange(range, it.toString()) }
    }

    /** Link quay về trang mục lục khi người dùng dán link của một chương. */
    fun findTocLink(doc: Document, currentUrl: String): String? {
        val host = hostOf(currentUrl)
        val wanted = Regex("""(?iu)^\W*(mục\s*lục|danh\s*sách\s*chương|ds\s*chương|table of contents|toc)\W*$""")
        return doc.select("a[href]").firstOrNull { a ->
            val label = a.text().trim().ifBlank { a.attr("title").trim() }
            val abs = a.absUrl("href")
            wanted.matches(label) && abs.startsWith("http") && hostOf(abs) == host &&
                normalizeUrl(abs) != normalizeUrl(currentUrl)
        }?.absUrl("href")
    }

    /** `.../chuong-5` -> `.../chuong-6`. Chỉ dùng khi trang không có link "Chương sau". */
    fun incrementChapterUrl(url: String): String? {
        val clean = url.substringBefore('#')
        val match = URL_NUMBER.findAll(clean).lastOrNull() ?: return null
        val group = match.groups[1] ?: return null
        val next = (group.value.toIntOrNull() ?: return null) + 1
        return clean.replaceRange(group.range, next.toString().padStart(group.value.length, '0'))
    }

    private val SPLIT_PAGE_SUFFIXES = listOf(
        Regex("""(?i)[?&](?:page|trang)=(\d{1,3})$"""),
        Regex("""(?i)(?:/|-)(?:trang|page)-?(\d{1,3})(?:\.html?)?/?$"""),
        Regex("""(?i)(?<=(?:chuong|chapter|chap)-\d{1,5})/(\d{1,3})/?$""")
    )

    private fun splitPage(url: String): Pair<String, Int> {
        val clean = url.substringBefore('#')
        for (regex in SPLIT_PAGE_SUFFIXES) {
            val m = regex.find(clean) ?: continue
            val page = m.groupValues[1].toIntOrNull() ?: continue
            return normalizeUrl(clean.removeRange(m.range).replace(Regex("""(?i)\.html?$"""), "")) to page
        }
        return normalizeUrl(clean.replace(Regex("""(?i)\.html?/?$"""), "")) to 1
    }

    /** `next` có phải trang tiếp theo của CÙNG một chương bị chia nhỏ hay không. */
    fun isSplitContinuation(current: String, next: String): Boolean {
        val (baseA, pageA) = splitPage(current)
        val (baseB, pageB) = splitPage(next)
        return baseA == baseB && pageB == pageA + 1
    }

    fun extractDescription(doc: Document): String {
        val block = doc.selectFirst(".desc-text, .story-detail-info, .book-intro, .summary, .description, [itemprop=description]:not(meta)")
        val text = block?.text()?.trim().orEmpty()
            .ifBlank { doc.selectFirst("meta[property=og:description]")?.attr("content")?.trim().orEmpty() }
            .ifBlank { doc.selectFirst("meta[name=description]")?.attr("content")?.trim().orEmpty() }
        return text.take(2000)
    }

    private fun hostOf(url: String): String =
        runCatching { URI(url).host.orEmpty().removePrefix("www.").lowercase(Locale.ROOT) }.getOrDefault("")
}
