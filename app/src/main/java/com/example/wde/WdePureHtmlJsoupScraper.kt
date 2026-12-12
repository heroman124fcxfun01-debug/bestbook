package com.example.wde

import android.content.ContentValues
import android.content.Context
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import com.example.data.LibraryManager
import com.example.service.WdeHtmlScanService
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import org.jsoup.nodes.Element
import org.jsoup.nodes.Node
import org.jsoup.nodes.TextNode
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import java.net.URI
import java.text.Normalizer
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.UUID
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * Giai đoạn của bộ quét truyện thuần HTML 100% bằng Jsoup (tuyệt đối không dùng WebView).
 */
enum class WdePureHtmlPhase {
    IDLE,
    INSPECTING_TOC,
    DOWNLOADING,
    PACKAGING,
    COMPLETED,
    CANCELLED,
    ERROR
}

/**
 * Trạng thái reactive cho giao diện Compose của chế độ quét thứ 3: Quét thuần HTML (Jsoup -> EPUB).
 */
data class WdePureHtmlScrapeState(
    val phase: WdePureHtmlPhase = WdePureHtmlPhase.IDLE,
    val tocUrl: String = "",
    val bookTitle: String = "",
    val bookAuthor: String = "",
    val bookGenre: String = "",
    val coverUrl: String = "",
    val discoveredChapterCount: Int = 0,
    val discoveredChaptersPreview: List<WdeChapterLink> = emptyList(),
    val fromChapter: Int = 1,
    val toChapter: Int = 50,
    val currentDownloadedCount: Int = 0,
    val totalToDownload: Int = 0,
    val succeededCount: Int = 0,
    val skippedCount: Int = 0,
    val currentChapterTitle: String = "",
    val statusMessage: String = "",
    val errorMessage: String? = null,
    val savedDeviceDisplayPath: String = "",
    val savedBookId: String? = null,
    val savedBookTitle: String = "",
    val savedChapterCount: Int = 0,
    val pendingPlan: WdeHtmlPlan? = null,
    val activeJobId: String? = null,
    val isPaused: Boolean = false
) {
    val isBusy: Boolean
        get() = phase == WdePureHtmlPhase.INSPECTING_TOC ||
            phase == WdePureHtmlPhase.DOWNLOADING ||
            phase == WdePureHtmlPhase.PACKAGING

    val progressFraction: Float
        get() = when (phase) {
            WdePureHtmlPhase.COMPLETED -> 1f
            WdePureHtmlPhase.PACKAGING -> 0.96f
            WdePureHtmlPhase.DOWNLOADING -> if (totalToDownload > 0) {
                (currentDownloadedCount.toFloat() / totalToDownload.toFloat()).coerceIn(0f, 0.95f)
            } else {
                0f
            }
            else -> 0f
        }

    val progressPercent: Int
        get() = (progressFraction * 100f).toInt().coerceIn(0, 100)
}

/** Kết quả đọc mục lục, chờ người dùng xác nhận trong bảng trước khi quét. */
data class WdeHtmlPlan(
    val url: String,
    val title: String,
    val author: String,
    val genre: String,
    val description: String,
    val coverUrl: String,
    val links: List<WdeChapterLink>,
    val missingNumbers: List<Int> = emptyList(),
    val duplicateNumbers: List<Int> = emptyList(),
    val declaredTotal: Int? = null,
    val chain: Boolean = false,
    val fromChapter: Int = 1,
    val toChapter: Int = 1,
    val appendBookId: String = "",
    val appendBookTitle: String = ""
)

class WdeScanStopException(message: String) : IllegalStateException(message)

/**
 * Chế độ quét thứ 3 trong WDE: Bộ quét truyện thuần HTML 100% bằng Jsoup và đóng gói EPUB bằng ZipOutputStream thuần Java.
 *
 * Đặc tả cốt lõi:
 * 1. Quét thuần HTML 100% bằng Jsoup trên `Dispatchers.IO` (tuyệt đối KHÔNG đụng tới WebView hay CookieManager).
 *    Gửi kèm User-Agent trình duyệt Chrome và độ trễ 300ms mỗi chương để chống chặn IP.
 * 2. Tự nhận diện vùng nội dung chương (`#chapter-c`, `.chapter-content`, `#content`...), xóa sạch `<script>`,
 *    quảng cáo, điều hướng và tên miền rác; chỉ giữ lại văn bản thuần và cấu trúc xuống dòng `<p>`, `<br>`.
 * 3. Đóng gói trực tiếp thành tệp `.epub` chuẩn bằng `ZipOutputStream` thuần của Java:
 *    `mimetype` (không nén STORED ở đầu), `META-INF/container.xml`, `OEBPS/content.opf`, `OEBPS/toc.ncx`,
 *    `OEBPS/nav.xhtml` và các tệp chương `OEBPS/chap_XXXX.xhtml`.
 * 4. Quét xong truyện nằm ở mục "Gần đây"; chỉ khi người dùng bấm Lưu mới đóng gói vào máy + Thư viện.
 */
object WdePureHtmlJsoupScraper {

    private const val CHROME_USER_AGENT =
        "Mozilla/5.0 (Linux; Android 14; Pixel 8 Pro) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"

    private const val REQUEST_TIMEOUT_MS = 15_000
    private const val CHAPTER_DELAY_MS = 300L
    private const val MAX_TOC_PAGES_TO_SCAN = 200
    private const val MAX_COVER_BYTES = 4 * 1024 * 1024
    private const val MAX_AUTO_HTML_CHAPTERS = 5000
    private const val MAX_ATTEMPTS = 3
    private const val MAX_FAILURES_IN_ROW = 5
    private const val MAX_SPLIT_PAGES = 20
    private const val MIN_GUESSED_CHARS = 300
    private const val SHORT_CHAPTER_CHARS = 500

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _state = MutableStateFlow(WdePureHtmlScrapeState())
    val state: StateFlow<WdePureHtmlScrapeState> = _state.asStateFlow()

    @Volatile
    private var activeJob: Job? = null

    @Volatile
    private var inspectJob: Job? = null

    private val paused = MutableStateFlow(false)

    // Các bộ chọn nội dung chương phổ biến trên web truyện (ưu tiên #chapter-c, .chapter-content, #content)
    private val chapterContentSelectors = listOf(
        "#chapter-c",
        ".chapter-content",
        "#content",
        "#chapter-content",
        ".chapter-c",
        ".chapter-body",
        "#vung_doc",
        "#content_chap",
        "#chapter_content",
        "#js-truyenkk-read-content",
        ".reading-content",
        ".chapter-text",
        ".box-chap",
        ".nh-read__content",
        "#article",
        ".entry-content",
        ".post-content",
        ".story-content",
        "[id*='chapter'][id*='content']",
        "[class*='chapter'][class*='content']",
        "[id*='chap'][id*='content']",
        "[class*='chap'][class*='content']",
        "article",
        "main"
    )

    // Thẻ rác bắt buộc xóa trước khi lấy chữ
    private val junkElementsSelector = listOf(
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

    private val chapterTitleSelectors = listOf(
        ".chapter-title", "a.chapter-title", "h1.chapter-title", "h2.chapter-title",
        ".chap-title", "#chapter-title", "[class*='chapter-title']", "[class*='chap-title']",
        "[class*='chapter_title']", "h1", "h2"
    )

    private val tocLinkContainerSelectors = listOf(
        "#list-chapter a[href]", ".list-chapter a[href]", "#chapter-list a[href]",
        ".chapter-list a[href]", ".list-chap a[href]", ".chapters a[href]",
        ".book-chapters a[href]", ".panel-chapters a[href]", "ul.list-chapter a[href]",
        ".list-chapters a[href]", "#chapters a[href]"
    )

    private val tocPaginationNextSelectors = listOf(
        ".pagination li.active + li a[href]",
        ".pagination a[rel='next']",
        "a[rel='next']",
        ".pagination a[title*='Trang tiếp']",
        ".pagination a[title*='Trang sau']",
        ".page-nav a.next",
        "ul.pagination a[href*='trang-']",
        "ul.pagination a[href*='page=']"
    )

    private val nextChapterSelectors = listOf(
        "a[rel='next']", "#next_chap", "a#next_chap", "a#next-chap", "a#nextChap",
        "a#btn-next", ".btn-next", "a.btn-next", "a.next-chap", "a.next_chap",
        "a.chap-next", "a.next-chapter", "#next_chapter", "a#next_chapter",
        "a[title*='Chương sau']", "a[title*='Chương tiếp']", "a[title*='Next']"
    )

    private val urlJunkRegex = Regex("""(?i)(?:https?://|ftp://|www\.)[^\s<>\]\)"']+""")
    private val domainJunkRegex = Regex(
        """(?i)\b(?:[a-z0-9](?:[a-z0-9\-]{0,36}[a-z0-9])?\.)+(?:vn|com|net|org|info|me|io|cc|tv|xyz|top|site|club|online|pro|vip|app|mobi|co|us|uk|com\.vn|net\.vn|edu\.vn)(?:/[^\s<>\]\)"']*)?\b"""
    )
    private val spacedDomainJunkRegex = Regex(
        """(?i)(?:[a-z]\s+){4,}[a-z]\s*\.\s*(?:v\s*n|c\s*o\s*m|n\s*e\s*t|o\s*r\s*g)"""
    )
    private val bracketPromoRegex = Regex(
        """(?i)[\[\(【（]\s*(?:nguồn|source|đọc\s+tại|đọc\s+full|truyện\s+full|truyenfull|metruyencv|tangthuvien|sstruyen|truyenyy|truyencv|wikidich|sangtacviet|dtruyen|webtruyen|truyenvn|wattpad|bạch\s+ngọc\s+sách|bachngocsach|chương\s+mới\s+nhất)[^\]\)】）]{0,140}[\]\)】）]"""
    )
    private val adNoiseLinePatterns = listOf(
        Regex(""".*(?:đọc\s+truyện\s+(?:chữ|full|online|miễn\s+phí|nhanh\s+nhất|mới\s+nhất|hay\s+nhất)|truy\s+cập\s+ngay|nhấn\s+vào\s+quảng\s+cáo|tải\s+app\s+đọc\s+truyện|theo\s+dõi\s+(?:kênh|page|nhóm|zalo|telegram)|vào\s+nhóm\s+zalo|bạn\s+đang\s+đọc\s+(?:truyện|bản\s+dịch)\s+tại|truyện\s+được\s+(?:đăng|cập\s+nhật|sưu\s+tầm)\s+(?:tại|bởi|trên)|website\s+chính\s+chủ|trang\s+web\s+chính\s+thức|hãy\s+bình\s+luận\s+và\s+đánh\s+giá).*""", RegexOption.IGNORE_CASE),
        Regex("""^(?:chương\s+(?:trước|sau|tiếp|kế(?:\s+tiếp)?)|prev(?:ious)?|next(?:\s+chapter)?|mục\s+lục|danh\s+sách\s+chương|báo\s+lỗi(?:\s+chương)?|bình\s+luận|comment|quảng\s+cáo|sponsored|advertisement)[\s:•·|\-–—!?.<>«»→←]*$""", RegexOption.IGNORE_CASE)
    )
    private val invisibleCharsRegex = Regex("""[\u200B-\u200F\u202A-\u202E\u2060-\u206F\uFEFF\u00AD\uE000-\uF8FF]""")
    private val decorativeLineRegex = Regex("""^[\s*~=_#^•·♦◆★☆●○■□▲△❖✦✧\-–—|\\/<>!?.]{3,}$""")

    /** Nút "Dò mục lục": tải mục lục rồi mở bảng chọn trước khi quét. */
    fun inspectTocUrl(context: Context, rawUrl: String) {
        preparePlan(context, rawUrl)
    }

    /** Ô dán link nhanh trên màn hình WDE: tìm chương rồi mở bảng "Quét hết / chọn khoảng". */
    fun startAutoFullHtmlScraping(context: Context, rawUrl: String) {
        preparePlan(context, rawUrl)
    }

    /** Nút bắt đầu trong bảng quét HTML: mở bảng xác nhận với khoảng chương đã nhập sẵn. */
    fun startScraping(
        context: Context,
        rawUrl: String,
        fromChapter: Int,
        toChapter: Int,
        customBookTitle: String = "",
        appendTarget: WdeAppendTarget? = null
    ) {
        preparePlan(context, rawUrl, fromChapter, toChapter, customBookTitle, appendTarget)
    }

    private var hiddenBrowser: WdeHiddenBrowser? = null

    private fun prepareBrowser(context: Context) {
        if (hiddenBrowser == null) hiddenBrowser = WdeHiddenBrowser(context.applicationContext)
    }

    private fun preparePlan(
        context: Context,
        rawUrl: String,
        fromChapter: Int = 1,
        toChapter: Int = MAX_AUTO_HTML_CHAPTERS,
        customBookTitle: String = "",
        appendTarget: WdeAppendTarget? = null
    ) {
        WdeHtmlJobStore.init(context)
        prepareBrowser(context)
        val url = normalizeInputUrl(rawUrl)
        if (url == null) {
            _state.update {
                it.copy(
                    phase = WdePureHtmlPhase.ERROR,
                    errorMessage = "Link truyện không hợp lệ. Vui lòng dán đúng đường dẫn trang mục lục hoặc chương truyện."
                )
            }
            return
        }
        if (_state.value.activeJobId != null) {
            _state.update { it.copy(statusMessage = "Đang quét một truyện khác. Hãy chờ xong hoặc hủy trước.") }
            return
        }

        inspectJob?.cancel()
        inspectJob = scope.launch {
            _state.update {
                WdePureHtmlScrapeState(
                    phase = WdePureHtmlPhase.INSPECTING_TOC,
                    tocUrl = url,
                    statusMessage = "Đang đọc mục lục bằng Jsoup..."
                )
            }
            try {
                val plan = buildPlan(url) { page, found ->
                    _state.update { it.copy(statusMessage = "Đang quét mục lục trang $page ($found chương)...") }
                }
                val total = plan.links.size
                val from = if (plan.chain) 1 else fromChapter.coerceIn(1, total)
                val to = if (plan.chain) toChapter else toChapter.coerceIn(from, total)
                val filled = plan.copy(
                    title = customBookTitle.trim().ifBlank { appendTarget?.bookTitle?.ifBlank { null } ?: plan.title },
                    fromChapter = from,
                    toChapter = to,
                    appendBookId = appendTarget?.bookId.orEmpty(),
                    appendBookTitle = appendTarget?.bookTitle.orEmpty()
                )
                _state.update {
                    it.copy(
                        phase = WdePureHtmlPhase.IDLE,
                        pendingPlan = filled,
                        bookTitle = filled.title,
                        bookAuthor = filled.author,
                        coverUrl = filled.coverUrl,
                        discoveredChapterCount = if (filled.chain) 0 else total,
                        discoveredChaptersPreview = filled.links.take(8),
                        statusMessage = if (filled.chain) {
                            "Không thấy mục lục — sẽ lần theo liên kết Chương sau."
                        } else {
                            "Đã tìm thấy $total chương."
                        }
                    )
                }
            } catch (ce: CancellationException) {
                _state.update { it.copy(phase = WdePureHtmlPhase.CANCELLED, statusMessage = "Đã hủy đọc mục lục.") }
            } catch (t: Throwable) {
                _state.update {
                    it.copy(phase = WdePureHtmlPhase.ERROR, errorMessage = formatFriendlyError(t), statusMessage = "")
                }
            }
        }
    }

    private suspend fun buildPlan(url: String, onPage: (Int, Int) -> Unit): WdeHtmlPlan {
        var doc = fetchWithRetry(url)
        var pageUrl = doc.location().ifBlank { url }
        var tocUrl = pageUrl

        // Người dùng dán link một chương: tìm đường dẫn về mục lục
        val looksLikeChapter = WdeHtmlToc.chapterNumber(WdeChapterLink(0, "", pageUrl)) != null
        var chapterWithoutToc = false
        if (looksLikeChapter) {
            val link = WdeHtmlToc.findTocLink(doc, pageUrl)
            val tocDoc = link?.let { runCatching { fetchWithRetry(it, referer = pageUrl) }.getOrNull() }
            if (tocDoc != null && extractTocLinksFromDoc(tocDoc, tocDoc.location()).size >= 3) {
                doc = tocDoc
                tocUrl = tocDoc.location().ifBlank { link.orEmpty() }
                pageUrl = tocUrl
            } else {
                chapterWithoutToc = true
            }
        }

        var raw = if (chapterWithoutToc) emptyList() else collectAllTocLinks(doc, pageUrl, onPage)
        // Mục lục do JavaScript nạp: HTML tải về không có (hoặc chỉ có vài) link chương
        val staticTotal = declaredChapterCount(doc)
        val found = WdeHtmlToc.organize(raw).links.size
        if (found < 3 || (staticTotal != null && found < staticTotal / 2)) {
            val rendered = collectRenderedToc(pageUrl, onPage)
            if (rendered != null && WdeHtmlToc.organize(rendered.second).links.size > maxOf(found, 2)) {
                doc = rendered.first
                raw = rendered.second
                tocUrl = pageUrl
                chapterWithoutToc = false
            }
        }

        val story = WdeContentCleaner.extractStoryAndTocFromHtml(doc.outerHtml(), pageUrl)
        val declaredTotal = declaredChapterCount(doc)
        val report = if (chapterWithoutToc) WdeTocReport(emptyList()) else WdeHtmlToc.organize(raw)
        val chain = report.links.size < 2
        return WdeHtmlPlan(
            url = if (chain) url else tocUrl,
            title = story.bookTitle.ifBlank { "Truyện HTML EPUB" },
            author = story.author.ifBlank { "Sưu tầm Web" },
            genre = story.genre,
            description = WdeHtmlToc.extractDescription(doc),
            coverUrl = story.coverUrl,
            links = if (chain) listOf(WdeChapterLink(1, "", url)) else report.links,
            missingNumbers = report.missingNumbers,
            duplicateNumbers = report.duplicateNumbers,
            declaredTotal = declaredTotal,
            chain = chain
        )
    }

    private fun declaredChapterCount(doc: Document): Int? = (
        Regex("""(?iu)(?:số chương|tổng số chương|tổng cộng)\s*[:：]?\s*(\d{1,5})""").find(doc.text())
            ?: Regex("""(?iu)\b(\d{2,5})\s+chương\b""").find(doc.text())
        )?.groupValues?.get(1)?.toIntOrNull()

    /** Mở mục lục bằng WebView ẩn rồi đi qua từng trang (theo link số hoặc bấm nút sang trang). */
    private suspend fun collectRenderedToc(
        url: String,
        onPage: (Int, Int) -> Unit
    ): Pair<Document, List<WdeChapterLink>>? {
        val browser = hiddenBrowser ?: return null
        return try {
            val first = browser.load(url)
            val raw = mutableListOf<WdeChapterLink>()
            val seen = HashSet<String>()
            var numbered = WdeHtmlToc.tocPageUrls(first, url)
            var doc = first
            var page = 1
            while (true) {
                val links = extractTocLinksFromDoc(doc, url)
                var added = 0
                links.forEach { if (seen.add(WdeHtmlToc.normalizeUrl(it.url))) added++ }
                raw.addAll(links)
                onPage(page, seen.size)
                if (added == 0 || page >= MAX_TOC_PAGES_TO_SCAN) break
                if (page > 1) {
                    val more = WdeHtmlToc.tocPageUrls(doc, url)
                    if (more.size > numbered.size) numbered = more
                }
                val address = numbered.getOrNull(page - 1)
                doc = if (address != null) browser.load(address) else browser.nextTocPage(url) ?: break
                page++
            }
            first to raw
        } finally {
            browser.close()
        }
    }

    private suspend fun collectAllTocLinks(
        firstDoc: Document,
        firstUrl: String,
        onPage: (Int, Int) -> Unit
    ): List<WdeChapterLink> {
        val raw = mutableListOf<WdeChapterLink>()
        val seen = HashSet<String>()
        val visitedPages = hashSetOf(WdeHtmlToc.normalizeUrl(firstUrl))
        var doc = firstDoc
        var pageUrl = firstUrl
        var page = 1
        // Phân trang theo số: biết trước toàn bộ các trang
        var numbered = WdeHtmlToc.tocPageUrls(firstDoc, firstUrl)
        while (true) {
            val links = extractTocLinksFromDoc(doc, pageUrl)
            var added = 0
            links.forEach { if (seen.add(WdeHtmlToc.normalizeUrl(it.url))) added++ }
            raw.addAll(links)
            onPage(page, seen.size)
            if (page > 1 && added == 0) break
            if (page >= MAX_TOC_PAGES_TO_SCAN) break
            if (page > 1) {
                // Một số web chỉ lộ thêm số trang lớn hơn khi đã sang các trang sau
                val more = WdeHtmlToc.tocPageUrls(doc, firstUrl)
                if (more.size > numbered.size) numbered = more
            }
            val nextUrl = numbered.getOrNull(page - 1)
                ?: findNextTocPageUrl(doc, pageUrl, visitedPages) ?: break
            visitedPages.add(WdeHtmlToc.normalizeUrl(nextUrl))
            delay(CHAPTER_DELAY_MS)
            // Lỗi một trang mục lục thì báo lỗi luôn, không cắt cụt danh sách chương một cách âm thầm
            doc = fetchWithRetry(nextUrl, referer = pageUrl)
            pageUrl = doc.location().ifBlank { nextUrl }
            page++
        }
        return raw
    }

    /** Mục lục thiếu: bỏ mục lục, đi từ chương đầu theo liên kết Chương sau. */
    fun followNextFromFirst(plan: WdeHtmlPlan) {
        _state.update {
            it.copy(
                pendingPlan = plan.copy(
                    chain = true,
                    links = plan.links.take(1),
                    missingNumbers = emptyList(),
                    duplicateNumbers = emptyList(),
                    fromChapter = 1,
                    toChapter = MAX_AUTO_HTML_CHAPTERS
                )
            )
        }
    }

    fun dismissPlan() {
        _state.update { it.copy(pendingPlan = null) }
    }

    /** Tạo truyện trong mục "Gần đây" từ bảng xác nhận và bắt đầu quét. */
    fun confirmPlan(
        context: Context,
        plan: WdeHtmlPlan,
        title: String,
        description: String,
        fromChapter: Int,
        toChapter: Int,
        pickedCover: ByteArray?
    ) {
        WdeHtmlJobStore.init(context)
        val from = fromChapter.coerceAtLeast(1)
        val links = if (plan.chain) plan.links else {
            val start = (from - 1).coerceAtMost(plan.links.lastIndex)
            val end = (toChapter - 1).coerceIn(start, plan.links.lastIndex)
            plan.links.subList(start, end + 1)
        }
        val job = WdeHtmlJob(
            id = UUID.randomUUID().toString(),
            tocUrl = plan.url,
            title = title.trim().ifBlank { plan.title },
            author = plan.author,
            genre = plan.genre,
            description = description.trim(),
            coverUrl = plan.coverUrl,
            links = links,
            firstOrdinal = if (plan.chain) 1 else from,
            chain = plan.chain,
            maxChapters = if (plan.chain) toChapter.coerceIn(1, MAX_AUTO_HTML_CHAPTERS) else links.size,
            appendBookId = plan.appendBookId,
            appendBookTitle = plan.appendBookTitle
        )
        WdeHtmlJobStore.add(job)
        if (pickedCover != null) WdeHtmlJobStore.saveCover(job.id, pickedCover)
        dismissPlan()
        startJob(context, job.id)
    }

    /** Bắt đầu / tiếp tục / tải lại chương lỗi: chương đã có tệp thì bỏ qua. */
    @Synchronized
    fun startJob(context: Context, jobId: String): Boolean {
        prepareBrowser(context)
        WdeHtmlJobStore.init(context)
        if (_state.value.activeJobId != null) return false
        val job = WdeHtmlJobStore.update(jobId) {
            it.copy(status = WdeHtmlJobStatus.SCANNING, message = "", failed = emptyMap(), warnings = emptyList())
        } ?: return false
        val appCtx = context.applicationContext
        inspectJob?.cancel()
        paused.value = false
        _state.update {
            WdePureHtmlScrapeState(
                phase = WdePureHtmlPhase.DOWNLOADING,
                activeJobId = jobId,
                tocUrl = job.tocUrl,
                bookTitle = job.title,
                totalToDownload = if (job.chain) 0 else job.links.size,
                statusMessage = "Đang quét ${job.title}..."
            )
        }
        activeJob = scope.launch {
            try {
                if (job.coverUrl.isNotBlank() && WdeHtmlJobStore.coverFile(jobId)?.isFile != true) {
                    downloadCoverPureJsoup(job.coverUrl, referer = job.tocUrl)?.let {
                        WdeHtmlJobStore.saveCover(jobId, it)
                    }
                }
                runJob(jobId)
                finishJob(jobId)
            } catch (ce: CancellationException) {
                WdeHtmlJobStore.update(jobId) {
                    it.copy(status = WdeHtmlJobStatus.STOPPED, message = "Đã hủy. Có thể bấm Tiếp tục.")
                }
                endRun(WdePureHtmlPhase.CANCELLED, "Đã hủy quét. Phần đã tải nằm trong Gần đây.")
            } catch (t: Throwable) {
                val reason = formatFriendlyError(t)
                WdeHtmlJobStore.update(jobId) { it.copy(status = WdeHtmlJobStatus.STOPPED, message = reason) }
                endRun(WdePureHtmlPhase.ERROR, reason)
            }
        }
        runCatching { WdeHtmlScanService.start(appCtx, jobId) }
        return true
    }

    private fun endRun(phase: WdePureHtmlPhase, message: String) {
        scope.launch { hiddenBrowser?.close() }
        paused.value = false
        _state.update {
            it.copy(
                phase = phase,
                activeJobId = null,
                isPaused = false,
                statusMessage = message,
                errorMessage = if (phase == WdePureHtmlPhase.ERROR) message else null,
                savedChapterCount = it.succeededCount
            )
        }
    }

    private suspend fun runJob(jobId: String) {
        var position = 0
        var failuresInRow = 0
        var done = 0
        while (true) {
            val job = WdeHtmlJobStore.get(jobId) ?: throw CancellationException()
            if (position >= job.links.size) break
            paused.first { !it }
            currentCoroutineContext().ensureActive()

            val link = job.links[position]
            val isChainTail = job.chain && position == job.links.lastIndex && !job.chainEnded
            if (WdeHtmlJobStore.hasChapter(jobId, position) && !isChainTail) {
                done++
                position++
                publishProgress(jobId, done, position, link.title)
                continue
            }

            val ordinal = job.firstOrdinal + position
            val label = link.title.ifBlank { "Chương $ordinal" }
            _state.update { it.copy(currentChapterTitle = label, statusMessage = "Đang tải: $label") }
            val guessed = position in job.guessed

            val fetched = try {
                fetchChapter(link, job.tocUrl, ordinal)
            } catch (ce: CancellationException) {
                throw ce
            } catch (stop: WdeScanStopException) {
                throw stop
            } catch (t: Throwable) {
                if (guessed) {
                    endChain(jobId, position)
                    break
                }
                WdeHtmlJobStore.update(jobId) { it.copy(failed = it.failed + (position to "$label: ${formatFriendlyError(t)}")) }
                if (++failuresInRow >= MAX_FAILURES_IN_ROW) {
                    throw WdeScanStopException("Dừng vì $failuresInRow chương liên tiếp bị lỗi: ${formatFriendlyError(t)}")
                }
                if (job.chain) {
                    val guess = WdeHtmlToc.incrementChapterUrl(link.url)
                    if (guess == null) break
                    appendChainLink(jobId, guess, guessed = true)
                }
                position++
                publishProgress(jobId, done, position, label)
                continue
            }

            // Link đoán bằng cách tăng số chỉ được nhận khi có nội dung thật và khác chương trước
            if (guessed) {
                val previous = WdeHtmlJobStore.loadChapter(jobId, position - 1)
                if (fetched.chapter.paragraphs.sumOf { it.length } < MIN_GUESSED_CHARS ||
                    previous?.paragraphs == fetched.chapter.paragraphs
                ) {
                    endChain(jobId, position)
                    break
                }
            }
            failuresInRow = 0
            WdeHtmlJobStore.saveChapter(jobId, position, fetched.chapter)
            done++

            if (job.chain) {
                val visited = job.links.map { WdeHtmlToc.normalizeUrl(it.url) }.toSet()
                val next = fetched.nextUrl.takeIf { it.isNotBlank() && WdeHtmlToc.normalizeUrl(it) !in visited }
                val guess = if (next == null) WdeHtmlToc.incrementChapterUrl(link.url) else null
                if (position == job.links.lastIndex) {
                    when {
                        job.links.size >= job.maxChapters -> WdeHtmlJobStore.update(jobId) { it.copy(chainEnded = true) }
                        next != null -> appendChainLink(jobId, next, guessed = false)
                        guess != null && WdeHtmlToc.normalizeUrl(guess) !in visited ->
                            appendChainLink(jobId, guess, guessed = true)
                        else -> WdeHtmlJobStore.update(jobId) { it.copy(chainEnded = true) }
                    }
                }
            } else {
                val expected = job.links.getOrNull(position + 1)?.url
                if (expected != null && fetched.nextUrl.isNotBlank() &&
                    WdeHtmlToc.normalizeUrl(fetched.nextUrl) != WdeHtmlToc.normalizeUrl(expected)
                ) {
                    WdeHtmlJobStore.update(jobId) {
                        it.copy(warnings = it.warnings + "$label: link Chương sau không khớp mục lục")
                    }
                }
            }

            position++
            publishProgress(jobId, done, position, fetched.chapter.title)
            delay(CHAPTER_DELAY_MS)
        }
    }

    private fun publishProgress(jobId: String, done: Int, position: Int, title: String) {
        val job = WdeHtmlJobStore.update(jobId) { it.copy(doneCount = done) } ?: return
        _state.update {
            it.copy(
                currentDownloadedCount = position,
                totalToDownload = if (job.chain) 0 else job.links.size,
                succeededCount = done,
                skippedCount = job.failed.size,
                currentChapterTitle = title
            )
        }
    }

    private fun appendChainLink(jobId: String, url: String, guessed: Boolean) {
        WdeHtmlJobStore.update(jobId) {
            it.copy(
                links = it.links + WdeChapterLink(it.links.size + 1, "", url),
                guessed = if (guessed) it.guessed + it.links.size else it.guessed
            )
        }
    }

    private fun endChain(jobId: String, position: Int) {
        WdeHtmlJobStore.update(jobId) {
            it.copy(links = it.links.take(position), guessed = it.guessed - position, chainEnded = true)
        }
    }

    private class FetchedChapter(val chapter: WdeScrapedChapter, val nextUrl: String)

    /** Tải một chương, gộp các trang nếu chương bị chia nhỏ, dừng nếu gặp trang bị chặn/khóa. */
    private suspend fun fetchChapter(link: WdeChapterLink, tocUrl: String, ordinal: Int): FetchedChapter {
        var url = link.url
        var doc = fetchWithRetry(url, referer = tocUrl)
        var first = extractCleanChapterFromDocument(doc, url, link.title, ordinal)
        // Nội dung chương do JavaScript nạp: dựng trang bằng WebView ẩn rồi đọc lại
        val browser = hiddenBrowser
        if (browser != null && first.paragraphs.sumOf { it.length } < 300 && doc.select("script").isNotEmpty()) {
            val rendered = browser.load(url)
            val again = extractCleanChapterFromDocument(rendered, url, link.title, ordinal)
            if (again.paragraphs.sumOf { it.length } > first.paragraphs.sumOf { it.length }) {
                doc = rendered
                first = again
            }
        }
        checkReadable(doc, first.paragraphs, first.title)

        val paragraphs = first.paragraphs.toMutableList()
        var next = first.nextChapterUrl
        var pages = 1
        while (pages < MAX_SPLIT_PAGES) {
            val continuation = doc.select("a[href]").map { it.absUrl("href") }
                .firstOrNull { it.startsWith("http") && WdeHtmlToc.isSplitContinuation(url, it) } ?: break
            delay(CHAPTER_DELAY_MS)
            val nextDoc = fetchWithRetry(continuation, referer = url)
            val part = extractCleanChapterFromDocument(nextDoc, continuation, first.title, ordinal)
            if (part.paragraphs.isEmpty() || paragraphs.containsAll(part.paragraphs)) break
            paragraphs.addAll(part.paragraphs)
            url = continuation
            doc = nextDoc
            next = part.nextChapterUrl
            pages++
        }
        if (next.isNotBlank() && WdeHtmlToc.isSplitContinuation(url, next)) next = ""

        return FetchedChapter(
            WdeScrapedChapter(
                index = ordinal,
                sourceUrl = link.url,
                title = first.title,
                paragraphs = paragraphs,
                detectedHeadings = first.detectedHeadings
            ),
            next
        )
    }

    private fun checkReadable(doc: Document, paragraphs: List<String>, title: String) {
        val length = paragraphs.sumOf { it.length }
        if (length >= 300) return
        val text = doc.body()?.text().orEmpty()
        if (Regex("""(?iu)(đăng nhập để (đọc|xem)|chương (này )?(đã )?(bị )?khóa|mở khóa chương|mua chương|chương vip|trả phí để đọc)""")
                .containsMatchIn(text)
        ) {
            throw WdeScanStopException("Dừng ở \"$title\": chương bị khóa hoặc yêu cầu đăng nhập/trả phí.")
        }
        if (length == 0 && text.length < 400 && doc.select("script").isNotEmpty()) {
            throw WdeScanStopException("Dừng ở \"$title\": trang chỉ hiện nội dung bằng JavaScript nên chế độ HTML không đọc được.")
        }
        if (length == 0) throw IllegalStateException("Không tìm thấy nội dung chương")
    }

    private suspend fun fetchWithRetry(url: String, referer: String = ""): Document {
        var attempt = 0
        while (true) {
            try {
                return fetchDocumentPureJsoup(url, referer)
            } catch (stop: WdeScanStopException) {
                throw stop
            } catch (t: Exception) {
                if (++attempt >= MAX_ATTEMPTS) throw t
                delay(1_500L * attempt)
            }
        }
    }

    private fun finishJob(jobId: String) {
        val job = WdeHtmlJobStore.get(jobId) ?: return endRun(WdePureHtmlPhase.CANCELLED, "")
        val short = mutableListOf<String>()
        val duplicated = mutableListOf<String>()
        val seen = HashMap<Int, String>()
        for (position in job.links.indices) {
            val chapter = WdeHtmlJobStore.loadChapter(jobId, position) ?: continue
            if (chapter.paragraphs.sumOf { it.length } < SHORT_CHAPTER_CHARS) short.add(chapter.title)
            val previous = seen.put(chapter.paragraphs.joinToString("\n").hashCode(), chapter.title)
            if (previous != null) duplicated.add("$previous = ${chapter.title}")
        }
        val extra = buildList {
            if (short.isNotEmpty()) add("Chương ngắn bất thường (${short.size}): ${short.take(10).joinToString("; ")}")
            if (duplicated.isNotEmpty()) add("Nội dung trùng (${duplicated.size}): ${duplicated.take(10).joinToString("; ")}")
        }
        val hasErrors = job.failed.isNotEmpty() || job.doneCount == 0
        val message = if (hasErrors) {
            "Tải được ${job.doneCount} chương, lỗi ${job.failed.size} chương."
        } else {
            "Đã quét xong ${job.doneCount} chương. Vào Gần đây để xem và bấm Lưu."
        }
        WdeHtmlJobStore.update(jobId) {
            it.copy(
                status = if (hasErrors) WdeHtmlJobStatus.ERRORS else WdeHtmlJobStatus.DONE,
                warnings = it.warnings + extra,
                message = message
            )
        }
        endRun(WdePureHtmlPhase.COMPLETED, message)
    }

    fun pauseScraping() {
        val id = _state.value.activeJobId ?: return
        paused.value = true
        WdeHtmlJobStore.update(id) { it.copy(status = WdeHtmlJobStatus.PAUSED) }
        _state.update { it.copy(isPaused = true, statusMessage = "Đang tạm dừng") }
    }

    fun resumeScraping() {
        val id = _state.value.activeJobId ?: return
        WdeHtmlJobStore.update(id) { it.copy(status = WdeHtmlJobStatus.SCANNING) }
        _state.update { it.copy(isPaused = false, statusMessage = "Đang quét tiếp...") }
        paused.value = false
    }

    fun cancelScraping() {
        inspectJob?.cancel()
        activeJob?.cancel()
    }

    fun resetStatus() {
        if (!_state.value.isBusy) {
            _state.update {
                it.copy(phase = WdePureHtmlPhase.IDLE, errorMessage = null, statusMessage = "")
            }
        }
    }

    /** Người dùng bấm "Lưu" trong Gần đây: đóng gói EPUB, lưu vào máy và Thư viện. Trả về id sách. */
    suspend fun saveJobToLibrary(context: Context, jobId: String): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val appCtx = context.applicationContext
            val job = WdeHtmlJobStore.get(jobId) ?: error("Không tìm thấy truyện.")
            val chapters = job.links.indices
                .mapNotNull { WdeHtmlJobStore.loadChapter(jobId, it) }
                .mapIndexed { i, chapter -> chapter.copy(index = i + 1) }
            check(chapters.isNotEmpty()) { "Chưa tải được chương nào để lưu." }

            val coverFile = WdeHtmlJobStore.coverFile(jobId)
            val coverBytes = coverFile?.takeIf { it.isFile }?.readBytes()
            val safeSlug = job.title.replace(Regex("""[^\p{L}\d]+"""), "_").trim('_').take(48)
                .ifBlank { "truyen_html" }
            val libraryManager = LibraryManager(appCtx)
            val bookId: String
            val bookTitle: String
            val chapterCount: Int

            if (job.appendBookId.isNotBlank()) {
                val updated = libraryManager.appendScrapedChaptersToExistingBook(job.appendBookId, chapters).getOrThrow()
                bookId = updated.id
                bookTitle = updated.title
                chapterCount = updated.chapterCount
                libraryManager.getOrBuildSyncableBookFile(updated)?.takeIf { it.isFile }?.let {
                    exportEpubToDeviceStorage(appCtx, it, "${safeSlug}_gop_${chapterCount}c.epub")
                }
            } else {
                val dir = File(appCtx.filesDir, "wde_pure_html_epubs").apply { mkdirs() }
                val epub = File(dir, "${safeSlug}_${System.currentTimeMillis()}.epub")
                packagePureEpubWithZip(epub, job.title, job.author, job.genre, chapters, coverBytes, job.description)
                exportEpubToDeviceStorage(
                    appCtx,
                    epub,
                    "${safeSlug}_C${job.firstOrdinal}-${job.firstOrdinal + chapters.size - 1}.epub"
                )
                val imported = libraryManager.importCleanedEpubFromFile(appCtx, epub, job.title).getOrThrow()
                libraryManager.updateBookMetadataAndCover(
                    context = appCtx,
                    bookId = imported.id,
                    newTitle = job.title,
                    newAuthor = job.author,
                    newGenre = job.genre,
                    generatedCoverBitmap = coverBytes?.let {
                        android.graphics.BitmapFactory.decodeByteArray(it, 0, it.size)
                    },
                    customCoverUri = null
                )
                val marked = libraryManager.markBookAsWebScraped(imported.id, System.currentTimeMillis()) ?: imported
                bookId = marked.id
                bookTitle = marked.title
                chapterCount = marked.chapterCount
            }

            WdeScraperEngine.recordExternalRecentBook(
                context = appCtx,
                bookId = bookId,
                title = bookTitle,
                sourceHost = extractHost(job.tocUrl),
                chapterCount = chapterCount
            )
            WdeHtmlJobStore.update(jobId) { it.copy(savedBookId = bookId) }
            bookId
        }
    }

    // =========================================================================
    // 1. TẢI HTML THUẦN BẰNG JSOUP (KHÔNG WEBVIEW, USER-AGENT CHROME)
    // =========================================================================

    private fun fetchDocumentPureJsoup(url: String, referer: String = ""): Document {
        val conn = Jsoup.connect(url)
            .userAgent(CHROME_USER_AGENT)
            .timeout(REQUEST_TIMEOUT_MS)
            .followRedirects(true)
            .ignoreHttpErrors(true)
            .maxBodySize(8 * 1024 * 1024)
            .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,image/webp,*/*;q=0.8")
            .header("Accept-Language", "vi-VN,vi;q=0.9,en-US;q=0.8,en;q=0.7")
            .header("Cache-Control", "no-cache")
        if (referer.startsWith("http://") || referer.startsWith("https://")) {
            conn.referrer(referer)
        }
        val response = conn.execute()
        val status = response.statusCode()
        if (status == 401 || status == 402 || status == 403) {
            throw WdeScanStopException("Trang web từ chối truy cập (HTTP $status): $url")
        }
        if (status >= 400) {
            throw IllegalStateException("Máy chủ trả về mã lỗi HTTP $status khi tải $url")
        }
        val html = response.body()
        val sample = html.take(3200).lowercase(Locale.ROOT)
        if (sample.contains("cf-browser-verification") ||
            sample.contains("challenge-platform") ||
            sample.contains("just a moment...") ||
            sample.contains("verify you are human")
        ) {
            throw WdeScanStopException("Trang web bật chống bot Cloudflare. Hãy chuyển sang Chế độ Vuốt ngang hoặc Tìm nút chương trên WebView.")
        }
        val finalUrl = response.url()?.toString().orEmpty().ifBlank { url }
        return Jsoup.parse(html, finalUrl)
    }

    private fun extractTocLinksFromDoc(doc: Document, baseUrl: String): List<WdeChapterLink> {
        val curHost = extractHost(baseUrl).lowercase(Locale.ROOT)
        val baseNorm = baseUrl.substringBefore('#').trimEnd('/').lowercase(Locale.ROOT)
        val seen = LinkedHashSet<String>()
        val links = mutableListOf<WdeChapterLink>()

        val chapterUrlPattern = Regex("""(?i)(chuong|chapter|chap|hoi|quyen|tap|c)[-_\/=]?\d+""")
        val chapterTitlePattern = Regex("""(?i)^(chương|chuong|chapter|chap|hồi|tập|quyển|tiết|phần|ngoại\s*truyện|vĩ\s*thanh|mở\s*đầu)\b""")

        fun collect(anchors: List<Element>, strict: Boolean) {
            for (a in anchors) {
                val abs = a.absUrl("href").trim()
                if (!abs.startsWith("http://") && !abs.startsWith("https://")) continue
                val h = extractHost(abs).lowercase(Locale.ROOT)
                if (curHost.isNotEmpty() && h != curHost) continue
                val key = abs.substringBefore('#').trimEnd('/').lowercase(Locale.ROOT)
                if (key == baseNorm || key in seen) continue
                val label = a.text().replace(Regex("""\s+"""), " ").trim()
                if (label.length < 2 || label.length > 160) continue
                if (strict && !chapterUrlPattern.containsMatchIn(abs) && !chapterTitlePattern.containsMatchIn(label)) {
                    continue
                }
                seen.add(key)
                links.add(WdeChapterLink(index = links.size + 1, title = label, url = abs))
            }
        }

        for (selector in tocLinkContainerSelectors) {
            val found = doc.select(selector)
            if (found.size >= 3) {
                collect(found, strict = false)
                if (links.size >= 3) break
            }
        }
        if (links.size < 3) {
            collect(doc.select("a[href]"), strict = true)
        }
        return links
    }

    private fun findNextTocPageUrl(
        doc: Document,
        currentUrl: String,
        visitedPages: Set<String>
    ): String? {
        val curHost = extractHost(currentUrl).lowercase(Locale.ROOT)

        fun validNext(el: Element?): String? {
            if (el == null) return null
            val abs = el.absUrl("href").trim()
            if (!abs.startsWith("http://") && !abs.startsWith("https://")) return null
            if (extractHost(abs).lowercase(Locale.ROOT) != curHost) return null
            val key = abs.substringBefore('#').trimEnd('/').lowercase(Locale.ROOT)
            if (key in visitedPages) return null
            return abs
        }

        for (sel in tocPaginationNextSelectors) {
            for (el in doc.select(sel)) {
                val txt = el.text().trim()
                if (sel.contains("page=") || sel.contains("trang-")) {
                    // Chỉ chọn liên kết số trang kế tiếp hoặc biểu tượng > / »
                    if (txt in setOf(">", "»", "Next", "Tiếp", "Sau")) {
                        validNext(el)?.let { return it }
                    }
                } else {
                    validNext(el)?.let { return it }
                }
            }
        }

        // Fallback: tìm nút số trang hiện tại + 1 trong khối phân trang
        val activePageNum = doc.selectFirst(".pagination li.active, .pagination .current, .page-numbers.current")
            ?.text()?.trim()?.toIntOrNull()
        if (activePageNum != null) {
            val wanted = (activePageNum + 1).toString()
            for (a in doc.select(".pagination a[href], .page-nav a[href], .nav-links a[href]")) {
                if (a.text().trim() == wanted) {
                    validNext(a)?.let { return it }
                }
            }
        }
        return null
    }

    // =========================================================================
    // 2. LẤY CHỮ & LỌC RÁC THUẦN HTML (CHỈ GIỮ CHỮ VÀ XUỐNG DÒNG <p>, <br>)
    // =========================================================================

    private fun extractCleanChapterFromDocument(
        doc: Document,
        baseUrl: String,
        fallbackTitle: String,
        chapterIndex: Int
    ): CleanedWebChapter {
        val nextUrl = findNextChapterHref(doc, baseUrl)

        var rawTitle = ""
        for (sel in chapterTitleSelectors) {
            val txt = doc.selectFirst(sel)?.text()?.trim().orEmpty()
            if (txt.length in 2..180) {
                rawTitle = txt
                break
            }
        }
        if (rawTitle.isBlank()) {
            rawTitle = fallbackTitle.ifBlank { doc.title().trim() }
        }
        val cleanTitle = WdeContentCleaner.cleanChapterTitle(rawTitle, chapterIndex)

        var contentRoot: Element? = null
        for (sel in chapterContentSelectors) {
            val cand = doc.selectFirst(sel)
            if (cand != null && cand.text().trim().length >= 100) {
                contentRoot = cand
                break
            }
        }
        if (contentRoot == null) {
            contentRoot = findDensestTextContainer(doc) ?: doc.body()
        }

        val clone = contentRoot.clone()
        var removedCount = 0
        clone.select(junkElementsSelector).forEach {
            it.remove()
            removedCount++
        }
        // Xóa các khối toàn link điều hướng / quảng cáo nội tuyến
        clone.select("div, p, li, span").toList().forEach { el ->
            if (el.parent() != null) {
                val t = el.text().trim()
                if (t.isNotEmpty() && t.length <= 200) {
                    val linksLen = el.select("a").sumOf { it.text().trim().length }
                    if (linksLen.toFloat() / t.length >= 0.85f) {
                        el.remove()
                        removedCount++
                    }
                }
            }
        }

        // Chỉ giữ lại văn bản và cấu trúc xuống dòng từ <p>, <br> (và các thẻ khối)
        val rawParagraphs = extractParagraphsPreservingBreaks(clone)
        val cleanedParagraphs = mutableListOf<String>()
        val titleKey = normalizeCompare(cleanTitle)

        for ((idx, rawLine) in rawParagraphs.withIndex()) {
            val cleaned = cleanStoryParagraph(rawLine)
            if (cleaned == null) {
                removedCount++
                continue
            }
            if (idx <= 1 && cleanedParagraphs.isEmpty()) {
                val key = normalizeCompare(cleaned)
                if (key == titleKey || (titleKey.length >= 6 && key.length <= titleKey.length + 14 && key.contains(titleKey))) {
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
            nextChapterUrl = nextUrl
        )
    }

    private fun extractParagraphsPreservingBreaks(root: Element): List<String> {
        val out = mutableListOf<String>()
        val sb = StringBuilder()

        fun flush() {
            val raw = sb.toString().trim()
            if (raw.isNotEmpty()) {
                raw.split('\n').forEach { part ->
                    val trimmed = part.trim()
                    if (trimmed.isNotEmpty()) out.add(trimmed)
                }
            }
            sb.setLength(0)
        }

        fun walk(node: Node) {
            when (node) {
                is TextNode -> sb.append(node.text())
                is Element -> {
                    when (node.tagName().lowercase(Locale.ROOT)) {
                        "br" -> flush()
                        "p", "div", "section", "article", "blockquote", "li", "h1", "h2", "h3", "h4", "h5", "h6", "tr", "hr" -> {
                            flush()
                            for (child in node.childNodes()) walk(child)
                            flush()
                        }
                        else -> {
                            for (child in node.childNodes()) walk(child)
                        }
                    }
                }
            }
        }

        walk(root)
        flush()
        return out
    }

    private fun cleanStoryParagraph(raw: String): String? {
        var text = Normalizer.normalize(raw, Normalizer.Form.NFC)
        text = invisibleCharsRegex.replace(text, "")
            .replace('\u00A0', ' ')
            .replace('\t', ' ')
            .replace(Regex("""\s+"""), " ")
            .trim()

        if (text.isBlank()) return null
        if (decorativeLineRegex.matches(text)) return null
        if (adNoiseLinePatterns.any { it.matches(text) }) return null

        text = bracketPromoRegex.replace(text, " ")
        text = urlJunkRegex.replace(text, " ")
        text = spacedDomainJunkRegex.replace(text, " ")
        text = domainJunkRegex.replace(text, " ")
        text = text.replace(Regex("""\s+"""), " ").trim()

        if (text.isBlank() || text.count { it.isLetter() } < 2) return null
        if (adNoiseLinePatterns.any { it.matches(text) }) return null
        return text
    }

    private fun findDensestTextContainer(doc: Document): Element? {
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
            val pAndBr = el.select("p, br").size
            var score = txt.length * (1.0 - linkRatio) + pAndBr * 45.0
            if (el.select("div").size > 35) score *= 0.65
            if (score > bestScore) {
                bestScore = score
                best = el
            }
        }
        return best
    }

    private fun findNextChapterHref(doc: Document, baseUrl: String): String {
        val curHost = extractHost(baseUrl).lowercase(Locale.ROOT)
        val curNorm = baseUrl.substringBefore('#').trimEnd('/').lowercase(Locale.ROOT)

        fun validHref(el: Element?): String {
            if (el == null) return ""
            val cls = el.className().lowercase(Locale.ROOT)
            if (Regex("""\b(disabled|btn-disabled|is-disabled|inactive)\b""").containsMatchIn(cls)) return ""
            val abs = el.absUrl("href").trim()
            if (!abs.startsWith("http://") && !abs.startsWith("https://")) return ""
            if (abs.substringBefore('#').trimEnd('/').lowercase(Locale.ROOT) == curNorm) return ""
            if (curHost.isNotEmpty() && extractHost(abs).lowercase(Locale.ROOT) != curHost) return ""
            return abs
        }

        for (sel in nextChapterSelectors) {
            for (el in doc.select(sel)) {
                val href = validHref(el)
                if (href.isNotEmpty()) return href
            }
        }
        val nextRegex = Regex("""(?i)^(chương\s*(sau|tiếp(\s*theo)?|kế(\s*tiếp)?)|chuong\s*(sau|tiep)|next(\s*chapter)?|tiếp\s*theo|sau|tiếp|»|→|>>)$""")
        for (a in doc.select("a[href]")) {
            val txt = a.text().replace(Regex("""\s+"""), " ").trim()
            val core = txt.trim(' ', '»', '→', '>', '›').ifEmpty { txt }
            if (txt.length <= 32 && nextRegex.matches(core)) {
                val href = validHref(a)
                if (href.isNotEmpty()) return href
            }
        }
        for (el in doc.select("a[id*=next], a[class*=next]")) {
            val href = validHref(el)
            if (href.isNotEmpty()) return href
        }
        return ""
    }

    private fun downloadCoverPureJsoup(coverUrl: String, referer: String): ByteArray? {
        if (!coverUrl.startsWith("http://") && !coverUrl.startsWith("https://")) return null
        return runCatching {
            val conn = Jsoup.connect(coverUrl)
                .userAgent(CHROME_USER_AGENT)
                .ignoreContentType(true)
                .timeout(REQUEST_TIMEOUT_MS)
                .maxBodySize(MAX_COVER_BYTES)
            if (referer.startsWith("http://") || referer.startsWith("https://")) {
                conn.referrer(referer)
            }
            val bytes = conn.execute().bodyAsBytes()
            bytes.takeIf { it.size in 256..MAX_COVER_BYTES }
        }.getOrNull()
    }

    // =========================================================================
    // 3. TỰ ĐÓNG GÓI EPUB BẰNG ZIPOUTPUTSTREAM THUẦN CỦA JAVA
    // =========================================================================

    /**
     * Đóng gói trực tiếp thành tệp `.epub` chuẩn bằng `ZipOutputStream` thuần của Java:
     * - File `mimetype` KHÔNG NÉN (`ZipEntry.STORED`) nằm ở vị trí đầu tiên.
     * - `META-INF/container.xml`
     * - `OEBPS/style.css`
     * - `OEBPS/chap_0001.xhtml`, ... (chỉ chứa tiêu đề + các đoạn `<p>` sạch)
     * - `OEBPS/toc.ncx` & `OEBPS/nav.xhtml`
     * - `OEBPS/content.opf`
     */
    fun packagePureEpubWithZip(
        outputFile: File,
        bookTitle: String,
        author: String,
        genre: String,
        chapters: List<WdeScrapedChapter>,
        coverImageBytes: ByteArray? = null,
        description: String = ""
    ): File {
        require(chapters.isNotEmpty()) { "Không có chương nào để đóng gói EPUB." }
        outputFile.parentFile?.mkdirs()

        val safeTitle = bookTitle.trim().ifBlank { "Truyện HTML EPUB" }
        val safeAuthor = author.trim().ifBlank { "Sưu tầm Web" }
        val safeGenre = genre.trim()
        val hasCover = coverImageBytes != null && coverImageBytes.isNotEmpty()
        val bookUuid = "urn:uuid:${UUID.randomUUID()}"
        val modifiedIso = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }.format(Date())

        ZipOutputStream(BufferedOutputStream(FileOutputStream(outputFile))).use { zos ->
            // 1. mimetype KHÔNG NÉN (STORED) bắt buộc ở vị trí đầu tiên theo chuẩn EPUB OCF
            writeUncompressedEntry(zos, "mimetype", "application/epub+zip".toByteArray(Charsets.US_ASCII))

            // 2. META-INF/container.xml
            writeCompressedText(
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
            writeCompressedText(
                zos,
                "OEBPS/style.css",
                """body { font-family: serif; line-height: 1.65; margin: 1em; }
h1 { font-size: 1.35em; font-weight: bold; text-align: center; margin: 1.2em 0 1em 0; }
p { text-indent: 1.2em; margin: 0 0 0.7em 0; text-align: justify; }
"""
            )

            if (hasCover && coverImageBytes != null) {
                writeCompressedBytes(zos, "OEBPS/Images/cover.jpg", coverImageBytes)
            }

            // 4. Các chương .xhtml
            val chapterItems = chapters.mapIndexed { idx, chap ->
                val num = idx + 1
                val id = "chap_%04d".format(num)
                val href = "chap_%04d.xhtml".format(num)
                val title = chap.title.trim().ifBlank { "Chương $num" }
                val xhtml = buildString(2048) {
                    append("<?xml version=\"1.0\" encoding=\"utf-8\"?>\n")
                    append("<!DOCTYPE html>\n")
                    append("<html xmlns=\"http://www.w3.org/1999/xhtml\" xml:lang=\"vi\" lang=\"vi\">\n")
                    append("<head>\n")
                    append("  <meta charset=\"utf-8\"/>\n")
                    append("  <title>").append(escapeXml(title)).append("</title>\n")
                    append("  <link rel=\"stylesheet\" type=\"text/css\" href=\"style.css\"/>\n")
                    append("</head>\n")
                    append("<body>\n")
                    append("  <h1>").append(escapeXml(title)).append("</h1>\n")
                    for (para in chap.paragraphs) {
                        if (para.isNotBlank()) {
                            append("  <p>").append(escapeXml(para)).append("</p>\n")
                        }
                    }
                    append("</body>\n</html>\n")
                }
                writeCompressedText(zos, "OEBPS/$href", xhtml)
                Triple(id, href, title)
            }

            // 5. OEBPS/nav.xhtml (EPUB 3 TOC)
            val navXhtml = buildString(1024) {
                append("<?xml version=\"1.0\" encoding=\"utf-8\"?>\n")
                append("<!DOCTYPE html>\n")
                append("<html xmlns=\"http://www.w3.org/1999/xhtml\" xmlns:epub=\"http://www.idpf.org/2007/ops\" xml:lang=\"vi\" lang=\"vi\">\n")
                append("<head><meta charset=\"utf-8\"/><title>Mục lục - ").append(escapeXml(safeTitle)).append("</title></head>\n")
                append("<body>\n  <nav epub:type=\"toc\" id=\"toc\">\n    <h1>Mục lục</h1>\n    <ol>\n")
                for ((_, href, title) in chapterItems) {
                    append("      <li><a href=\"").append(href).append("\">").append(escapeXml(title)).append("</a></li>\n")
                }
                append("    </ol>\n  </nav>\n</body>\n</html>\n")
            }
            writeCompressedText(zos, "OEBPS/nav.xhtml", navXhtml)

            // 6. OEBPS/toc.ncx (EPUB 2 TOC)
            val tocNcx = buildString(1024) {
                append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n")
                append("<ncx xmlns=\"http://www.daisy.org/z3986/2005/ncx/\" version=\"2005-1\">\n")
                append("  <head>\n")
                append("    <meta name=\"dtb:uid\" content=\"").append(escapeXml(bookUuid)).append("\"/>\n")
                append("    <meta name=\"dtb:depth\" content=\"1\"/>\n")
                append("    <meta name=\"dtb:totalPageCount\" content=\"0\"/>\n")
                append("    <meta name=\"dtb:maxPageNumber\" content=\"0\"/>\n")
                append("  </head>\n")
                append("  <docTitle><text>").append(escapeXml(safeTitle)).append("</text></docTitle>\n")
                append("  <navMap>\n")
                chapterItems.forEachIndexed { idx, (_, href, title) ->
                    val order = idx + 1
                    append("    <navPoint id=\"navPoint-").append(order).append("\" playOrder=\"").append(order).append("\">\n")
                    append("      <navLabel><text>").append(escapeXml(title)).append("</text></navLabel>\n")
                    append("      <content src=\"").append(href).append("\"/>\n")
                    append("    </navPoint>\n")
                }
                append("  </navMap>\n</ncx>\n")
            }
            writeCompressedText(zos, "OEBPS/toc.ncx", tocNcx)

            // 7. OEBPS/content.opf
            val manifestXml = buildString(1024) {
                if (hasCover) {
                    append("    <item id=\"cover-image\" href=\"Images/cover.jpg\" media-type=\"image/jpeg\" properties=\"cover-image\"/>\n")
                }
                for ((id, href, _) in chapterItems) {
                    append("    <item id=\"").append(id).append("\" href=\"").append(href).append("\" media-type=\"application/xhtml+xml\"/>\n")
                }
            }
            val spineXml = buildString(512) {
                for ((id, _, _) in chapterItems) {
                    append("    <itemref idref=\"").append(id).append("\"/>\n")
                }
            }
            val genreTag = if (safeGenre.isNotBlank()) "    <dc:subject>${escapeXml(safeGenre)}</dc:subject>\n" else ""
            val descriptionTag = if (description.isNotBlank()) {
                "    <dc:description>${escapeXml(description)}</dc:description>\n"
            } else ""
            val coverMeta = if (hasCover) "    <meta name=\"cover\" content=\"cover-image\"/>\n" else ""
            val contentOpf = """<?xml version="1.0" encoding="utf-8"?>
<package xmlns="http://www.idpf.org/2007/opf" version="3.0" unique-identifier="BookId">
  <metadata xmlns:dc="http://purl.org/dc/elements/1.1/">
    <dc:identifier id="BookId">${escapeXml(bookUuid)}</dc:identifier>
    <dc:title>${escapeXml(safeTitle)}</dc:title>
    <dc:creator>${escapeXml(safeAuthor)}</dc:creator>
    <dc:language>vi</dc:language>
$genreTag$descriptionTag$coverMeta    <meta property="dcterms:modified">$modifiedIso</meta>
  </metadata>
  <manifest>
    <item id="ncx" href="toc.ncx" media-type="application/x-dtbncx+xml"/>
    <item id="nav" href="nav.xhtml" media-type="application/xhtml+xml" properties="nav"/>
    <item id="css" href="style.css" media-type="text/css"/>
$manifestXml  </manifest>
  <spine toc="ncx">
$spineXml  </spine>
</package>
"""
            writeCompressedText(zos, "OEBPS/content.opf", contentOpf)
        }

        return outputFile
    }

    /**
     * Lưu bản sao file `.epub` ra bộ nhớ máy (Downloads/BookTiflo trên Android 10+ qua MediaStore không cần quyền storage,
     * dự phòng thư mục Documents của app nếu thiết bị cũ hơn).
     */
    private fun exportEpubToDeviceStorage(
        context: Context,
        sourceEpubFile: File,
        displayFileName: String
    ): String {
        val safeName = displayFileName
            .replace(Regex("""[\\/:*?"<>|]"""), "_")
            .let { if (it.endsWith(".epub", ignoreCase = true)) it else "$it.epub" }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val savedViaMediaStore = runCatching {
                val resolver = context.contentResolver
                val values = ContentValues().apply {
                    put(MediaStore.Downloads.DISPLAY_NAME, safeName)
                    put(MediaStore.Downloads.MIME_TYPE, "application/epub+zip")
                    put(MediaStore.Downloads.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/BookTiflo")
                    put(MediaStore.Downloads.IS_PENDING, 1)
                }
                val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                    ?: return@runCatching null
                resolver.openOutputStream(uri)?.use { out ->
                    sourceEpubFile.inputStream().use { input -> input.copyTo(out) }
                }
                values.clear()
                values.put(MediaStore.Downloads.IS_PENDING, 0)
                resolver.update(uri, values, null, null)
                "Downloads/BookTiflo/$safeName"
            }.getOrNull()
            if (!savedViaMediaStore.isNullOrBlank()) return savedViaMediaStore
        }

        val fallbackDir = File(
            context.getExternalFilesDir(Environment.DIRECTORY_DOCUMENTS) ?: context.filesDir,
            "BookTiflo"
        ).apply { mkdirs() }
        val destFile = File(fallbackDir, safeName)
        runCatching { sourceEpubFile.copyTo(destFile, overwrite = true) }
        return destFile.absolutePath
    }

    private fun writeUncompressedEntry(zos: ZipOutputStream, name: String, bytes: ByteArray) {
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

    private fun writeCompressedText(zos: ZipOutputStream, name: String, text: String) {
        writeCompressedBytes(zos, name, text.toByteArray(Charsets.UTF_8))
    }

    private fun writeCompressedBytes(zos: ZipOutputStream, name: String, bytes: ByteArray) {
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
                    if (code == 0x9 || code == 0xA || code == 0xD || (code in 0x20..0xD7FF) || (code in 0xE000..0xFFFD)) {
                        sb.append(ch)
                    }
                }
            }
        }
        return sb.toString()
    }

    private fun normalizeInputUrl(raw: String): String? {
        val trimmed = raw.trim()
        if (trimmed.isBlank()) return null
        val withScheme = if (trimmed.startsWith("http://", ignoreCase = true) ||
            trimmed.startsWith("https://", ignoreCase = true)
        ) {
            trimmed
        } else if (trimmed.contains('.') && !trimmed.contains(' ')) {
            "https://$trimmed"
        } else {
            return null
        }
        val uri = runCatching { URI(withScheme) }.getOrNull() ?: return null
        return if (!uri.host.isNullOrBlank()) withScheme else null
    }

    private fun extractHost(url: String): String {
        return runCatching { URI(url).host.orEmpty().removePrefix("www.") }.getOrDefault("")
    }

    private fun normalizeCompare(text: String): String {
        return text.lowercase(Locale.ROOT).replace(Regex("""[^\p{L}\d]+"""), " ").trim()
    }

    private fun formatFriendlyError(t: Throwable): String {
        val raw = t.message?.trim().orEmpty()
        return when {
            raw.isNotBlank() -> raw
            t is java.net.UnknownHostException -> "Không thể kết nối máy chủ. Kiểm tra lại đường dẫn hoặc kết nối mạng."
            t is java.net.SocketTimeoutException -> "Hết thời gian chờ phản hồi từ trang web. Vui lòng thử lại."
            else -> "Đã xảy ra lỗi khi quét HTML thuần."
        }
    }
}
