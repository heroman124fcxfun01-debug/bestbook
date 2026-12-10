package com.example.wde

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.data.LibraryManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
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
    val appendTarget: WdeAppendTarget? = null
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
 * 4. Lưu tệp `.epub` vào bộ nhớ máy (`Downloads/BookTiflo/`) đồng thời nhập thẳng vào Thư viện sách để đọc ngay.
 */
object WdePureHtmlJsoupScraper {

    private const val CHROME_USER_AGENT =
        "Mozilla/5.0 (Linux; Android 14; Pixel 8 Pro) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"

    private const val REQUEST_TIMEOUT_MS = 15_000
    private const val CHAPTER_DELAY_MS = 300L
    private const val MAX_TOC_PAGES_TO_SCAN = 25
    private const val MAX_COVER_BYTES = 4 * 1024 * 1024
    private const val MAX_AUTO_HTML_CHAPTERS = 2000
    private const val HTML_PROGRESS_CHANNEL_ID = "wde_pure_html_progress_channel"
    private const val HTML_DONE_CHANNEL_ID = "wde_pure_html_done_channel"
    private const val HTML_PROGRESS_NOTIF_ID = 5401
    private const val HTML_DONE_NOTIF_ID = 5402

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _state = MutableStateFlow(WdePureHtmlScrapeState())
    val state: StateFlow<WdePureHtmlScrapeState> = _state.asStateFlow()

    @Volatile
    private var activeJob: Job? = null

    @Volatile
    private var lastAppContext: Context? = null

    @Volatile
    private var cachedTocUrl: String = ""

    @Volatile
    private var cachedTocStory: WdeDetectedStory? = null

    @Volatile
    private var cachedTocLinks: List<WdeChapterLink> = emptyList()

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

    /**
     * Dò trước trang mục lục thuần HTML bằng Jsoup để xem tên truyện & tổng số chương trước khi tải.
     */
    fun inspectTocUrl(rawUrl: String) {
        val normalizedUrl = normalizeInputUrl(rawUrl)
        if (normalizedUrl == null) {
            _state.update {
                it.copy(
                    phase = WdePureHtmlPhase.ERROR,
                    errorMessage = "Link mục lục không hợp lệ. Vui lòng dán link bắt đầu bằng http:// hoặc https://."
                )
            }
            return
        }

        activeJob?.cancel()
        activeJob = scope.launch {
            _state.update {
                it.copy(
                    phase = WdePureHtmlPhase.INSPECTING_TOC,
                    tocUrl = normalizedUrl,
                    statusMessage = "Đang tải mã nguồn HTML mục lục bằng Jsoup...",
                    errorMessage = null
                )
            }

            try {
                val (story, links) = fetchTocLinksWithJsoup(
                    tocUrl = normalizedUrl,
                    desiredMaxChapters = 250,
                    onPageProgress = { pageNum, foundCount ->
                        _state.update {
                            it.copy(statusMessage = "Đang quét mục lục trang $pageNum ($foundCount chương)...")
                        }
                    }
                )
                cachedTocUrl = normalizedUrl
                cachedTocStory = story
                cachedTocLinks = links

                val suggestedTo = if (links.isNotEmpty()) links.size.coerceAtMost(50) else 50
                _state.update {
                    it.copy(
                        phase = WdePureHtmlPhase.IDLE,
                        tocUrl = normalizedUrl,
                        bookTitle = story.bookTitle.ifBlank { it.bookTitle },
                        bookAuthor = story.author.ifBlank { it.bookAuthor },
                        bookGenre = story.genre.ifBlank { it.bookGenre },
                        coverUrl = story.coverUrl.ifBlank { it.coverUrl },
                        discoveredChapterCount = links.size,
                        discoveredChaptersPreview = links.take(8),
                        fromChapter = 1,
                        toChapter = suggestedTo,
                        statusMessage = if (links.isNotEmpty()) {
                            "Đã tìm thấy ${links.size} chương từ mục lục HTML."
                        } else {
                            "Trang này là trang đọc chương — khi tải sẽ tự lần theo liên kết Chương sau."
                        },
                        errorMessage = null
                    )
                }
            } catch (ce: CancellationException) {
                _state.update {
                    it.copy(phase = WdePureHtmlPhase.CANCELLED, statusMessage = "Đã hủy kiểm tra mục lục.")
                }
            } catch (t: Throwable) {
                _state.update {
                    it.copy(
                        phase = WdePureHtmlPhase.ERROR,
                        errorMessage = formatFriendlyError(t),
                        statusMessage = ""
                    )
                }
            }
        }
    }

    /**
     * Chế độ Quét HTML tự động 1 chạm (dành cho ô dán link truyện nhanh trên màn hình WDE):
     * Tự phân tích mục lục HTML, tải toàn bộ các chương (hoặc tự lần chuỗi chương kế tiếp đến hết),
     * cập nhật thông báo tiến trình liên tục và đóng gói EPUB lưu thẳng vào máy + Thư viện.
     */
    fun startAutoFullHtmlScraping(
        context: Context,
        rawUrl: String,
        onBookImported: ((bookId: String) -> Unit)? = null
    ) {
        startScraping(
            context = context,
            rawUrl = rawUrl,
            fromChapter = 1,
            toChapter = MAX_AUTO_HTML_CHAPTERS,
            customBookTitle = "",
            appendTarget = null,
            autoScanAll = true,
            onBookImported = onBookImported
        )
    }

    /**
     * Bắt đầu quét thuần HTML 100% bằng Jsoup từ chương [fromChapter] đến chương [toChapter] (1-based inclusive)
     * và tự động đóng gói tệp EPUB bằng ZipOutputStream thuần của Java, lưu vào máy + Thư viện sách.
     */
    fun startScraping(
        context: Context,
        rawUrl: String,
        fromChapter: Int,
        toChapter: Int,
        customBookTitle: String = "",
        appendTarget: WdeAppendTarget? = null,
        autoScanAll: Boolean = false,
        onBookImported: ((bookId: String) -> Unit)? = null
    ) {
        val normalizedUrl = normalizeInputUrl(rawUrl)
        if (normalizedUrl == null) {
            _state.update {
                it.copy(
                    phase = WdePureHtmlPhase.ERROR,
                    errorMessage = "Link truyện không hợp lệ. Vui lòng dán đúng đường dẫn trang mục lục hoặc chương truyện."
                )
            }
            return
        }

        val safeFrom = fromChapter.coerceAtLeast(1)
        val safeTo = toChapter.coerceAtLeast(safeFrom).coerceAtMost(safeFrom + 1999)
        val expectedCount = (safeTo - safeFrom + 1).coerceAtLeast(1)
        val appCtx = context.applicationContext
        lastAppContext = appCtx

        activeJob?.cancel()
        activeJob = scope.launch {
            _state.update {
                WdePureHtmlScrapeState(
                    phase = WdePureHtmlPhase.INSPECTING_TOC,
                    tocUrl = normalizedUrl,
                    bookTitle = customBookTitle.trim(),
                    fromChapter = safeFrom,
                    toChapter = safeTo,
                    totalToDownload = if (autoScanAll) 0 else expectedCount,
                    statusMessage = "Đang phân tích mục lục HTML bằng Jsoup...",
                    appendTarget = appendTarget
                )
            }
            postProgressNotification(
                ctx = appCtx,
                title = "Quét HTML • Đang phân tích mục lục",
                detail = extractHost(normalizedUrl).ifBlank { normalizedUrl },
                current = 0,
                total = 0
            )

            try {
                // 1. Tải danh sách chương từ mục lục thuần HTML (tận dụng cache nếu trùng URL và đủ chương)
                val (story, allLinks) = if (cachedTocUrl == normalizedUrl && cachedTocLinks.size >= safeTo && cachedTocStory != null) {
                    cachedTocStory!! to cachedTocLinks
                } else {
                    fetchTocLinksWithJsoup(
                        tocUrl = normalizedUrl,
                        desiredMaxChapters = safeTo,
                        onPageProgress = { pageNum, foundCount ->
                            _state.update {
                                it.copy(statusMessage = "Đang đọc mục lục HTML trang $pageNum ($foundCount chương)...")
                            }
                        }
                    ).also { (s, l) ->
                        cachedTocUrl = normalizedUrl
                        cachedTocStory = s
                        cachedTocLinks = l
                    }
                }

                val resolvedTitle = customBookTitle.trim().ifBlank {
                    appendTarget?.bookTitle?.ifBlank { null }
                        ?: story.bookTitle.ifBlank { "Truyện HTML EPUB" }
                }
                val resolvedAuthor = story.author.ifBlank {
                    val host = extractHost(normalizedUrl)
                    if (host.isNotBlank()) "Web • $host" else "Sưu tầm Web"
                }
                val resolvedGenre = story.genre
                val resolvedCoverUrl = story.coverUrl

                val scrapedChapters = mutableListOf<WdeScrapedChapter>()
                var skipped = 0

                if (allLinks.isNotEmpty()) {
                    // Trường hợp A: Có danh sách liên kết chương từ trang Mục lục
                    val startIdx = (safeFrom - 1).coerceIn(0, allLinks.lastIndex)
                    val endIdx = (safeTo - 1).coerceIn(startIdx, allLinks.lastIndex)
                    val targetLinks = allLinks.subList(startIdx, endIdx + 1)

                    _state.update {
                        it.copy(
                            phase = WdePureHtmlPhase.DOWNLOADING,
                            bookTitle = resolvedTitle,
                            bookAuthor = resolvedAuthor,
                            bookGenre = resolvedGenre,
                            coverUrl = resolvedCoverUrl,
                            discoveredChapterCount = allLinks.size,
                            totalToDownload = targetLinks.size,
                            currentDownloadedCount = 0,
                            statusMessage = "Bắt đầu tải ${targetLinks.size} chương bằng Jsoup (trễ 300ms/chương)..."
                        )
                    }

                    for ((offset, link) in targetLinks.withIndex()) {
                        if (!isActive) throw CancellationException()

                        val chapterOrdinal = safeFrom + offset
                        _state.update {
                            it.copy(
                                currentDownloadedCount = offset,
                                currentChapterTitle = link.title.ifBlank { "Chương $chapterOrdinal" },
                                statusMessage = "Đang tải (${offset + 1}/${targetLinks.size}): ${link.title.ifBlank { "Chương $chapterOrdinal" }}"
                            )
                        }

                        val chapterDoc = runCatching {
                            fetchDocumentPureJsoup(url = link.url, referer = normalizedUrl)
                        }.getOrNull()

                        if (chapterDoc != null) {
                            val extracted = extractCleanChapterFromDocument(
                                doc = chapterDoc,
                                baseUrl = link.url,
                                fallbackTitle = link.title,
                                chapterIndex = chapterOrdinal
                            )
                            if (extracted.paragraphs.isNotEmpty()) {
                                scrapedChapters.add(
                                    WdeScrapedChapter(
                                        index = scrapedChapters.size + 1,
                                        sourceUrl = link.url,
                                        title = extracted.title,
                                        paragraphs = extracted.paragraphs,
                                        detectedHeadings = extracted.detectedHeadings
                                    )
                                )
                            } else {
                                skipped++
                            }
                        } else {
                            skipped++
                        }

                        val currentDone = offset + 1
                        _state.update {
                            it.copy(
                                currentDownloadedCount = currentDone,
                                succeededCount = scrapedChapters.size,
                                skippedCount = skipped
                            )
                        }
                        if (currentDone == 1 || currentDone == targetLinks.size || currentDone % 3 == 0) {
                            postProgressNotification(
                                ctx = appCtx,
                                title = "Đang quét HTML • $resolvedTitle",
                                detail = "Chương $currentDone/${targetLinks.size}: ${link.title.ifBlank { "Chương $chapterOrdinal" }}",
                                current = currentDone,
                                total = targetLinks.size
                            )
                        }

                        // Độ trễ 300ms mỗi chương để chống chặn IP
                        if (offset < targetLinks.lastIndex) {
                            delay(CHAPTER_DELAY_MS)
                        }
                    }
                } else {
                    // Trường hợp B: Người dùng dán trực tiếp link một chương -> tự lần theo link Chương sau
                    val reportedTotal = if (autoScanAll) 0 else expectedCount
                    _state.update {
                        it.copy(
                            phase = WdePureHtmlPhase.DOWNLOADING,
                            bookTitle = resolvedTitle,
                            bookAuthor = resolvedAuthor,
                            bookGenre = resolvedGenre,
                            coverUrl = resolvedCoverUrl,
                            totalToDownload = reportedTotal,
                            currentDownloadedCount = 0,
                            statusMessage = if (autoScanAll) {
                                "Đang tự động quét nối tiếp từng chương bằng Jsoup..."
                            } else {
                                "Đang lần theo liên kết chương tiếp theo bằng Jsoup (trễ 300ms/chương)..."
                            }
                        )
                    }

                    var cursorUrl: String? = normalizedUrl
                    val visited = HashSet<String>()
                    var fetchedCount = 0

                    while (!cursorUrl.isNullOrBlank() && fetchedCount < expectedCount) {
                        if (!isActive) throw CancellationException()
                        val currentUrl = cursorUrl
                        val normKey = currentUrl.substringBefore('#').trimEnd('/').lowercase()
                        if (!visited.add(normKey)) break

                        val chapterOrdinal = safeFrom + fetchedCount
                        _state.update {
                            it.copy(
                                currentDownloadedCount = fetchedCount,
                                currentChapterTitle = "Chương $chapterOrdinal",
                                statusMessage = if (autoScanAll) {
                                    "Đang tải chương ${fetchedCount + 1} bằng Jsoup..."
                                } else {
                                    "Đang tải chương ${fetchedCount + 1}/$expectedCount bằng Jsoup..."
                                }
                            )
                        }

                        val chapterDoc = runCatching {
                            fetchDocumentPureJsoup(url = currentUrl, referer = normalizedUrl)
                        }.getOrNull() ?: break

                        val extracted = extractCleanChapterFromDocument(
                            doc = chapterDoc,
                            baseUrl = currentUrl,
                            fallbackTitle = "Chương $chapterOrdinal",
                            chapterIndex = chapterOrdinal
                        )
                        if (extracted.paragraphs.isNotEmpty()) {
                            scrapedChapters.add(
                                WdeScrapedChapter(
                                    index = scrapedChapters.size + 1,
                                    sourceUrl = currentUrl,
                                    title = extracted.title,
                                    paragraphs = extracted.paragraphs,
                                    detectedHeadings = extracted.detectedHeadings
                                )
                            )
                        } else {
                            skipped++
                        }

                        fetchedCount++
                        _state.update {
                            it.copy(
                                currentDownloadedCount = fetchedCount,
                                currentChapterTitle = extracted.title,
                                succeededCount = scrapedChapters.size,
                                skippedCount = skipped
                            )
                        }
                        if (fetchedCount == 1 || fetchedCount % 3 == 0) {
                            postProgressNotification(
                                ctx = appCtx,
                                title = "Đang quét HTML • $resolvedTitle",
                                detail = if (autoScanAll) {
                                    "Đã tải $fetchedCount chương • ${extracted.title}"
                                } else {
                                    "Chương $fetchedCount/$expectedCount • ${extracted.title}"
                                },
                                current = fetchedCount,
                                total = if (autoScanAll) 0 else expectedCount
                            )
                        }

                        cursorUrl = extracted.nextChapterUrl.takeIf { it.isNotBlank() }
                        if (!cursorUrl.isNullOrBlank() && fetchedCount < expectedCount) {
                            delay(CHAPTER_DELAY_MS)
                        }
                    }
                }

                if (scrapedChapters.isEmpty()) {
                    throw IllegalStateException(
                        "Không trích xuất được nội dung chương nào từ mã nguồn HTML. " +
                            "Trang web có thể dùng bảo vệ Cloudflare/JavaScript động — hãy thử Chế độ 1 (Vuốt ngang) hoặc Chế độ 2 (Tìm nút chương)."
                    )
                }

                // 2. Đóng gói EPUB bằng ZipOutputStream thuần Java
                _state.update {
                    it.copy(
                        phase = WdePureHtmlPhase.PACKAGING,
                        statusMessage = "Đang đóng gói ${scrapedChapters.size} chương thành tệp .epub..."
                    )
                }
                postProgressNotification(
                    ctx = appCtx,
                    title = "Đang đóng gói EPUB • $resolvedTitle",
                    detail = "Đang nén ${scrapedChapters.size} chương & lưu vào Thư viện...",
                    current = 96,
                    total = 100
                )

                val coverBytes = if (appendTarget == null && resolvedCoverUrl.isNotBlank()) {
                    downloadCoverPureJsoup(resolvedCoverUrl, referer = normalizedUrl)
                } else {
                    null
                }

                val safeSlug = resolvedTitle
                    .replace(Regex("""[^\p{L}\d]+"""), "_")
                    .trim('_')
                    .take(48)
                    .ifBlank { "truyen_html" }
                val fileName = "${safeSlug}_C${safeFrom}-${safeFrom + scrapedChapters.size - 1}.epub"

                val libraryManager = LibraryManager(appCtx)
                val finalBookId: String
                val finalBookTitle: String
                val finalChapterCount: Int
                val deviceSavedPath: String

                if (appendTarget != null) {
                    val updatedBook = libraryManager.appendScrapedChaptersToExistingBook(
                        bookId = appendTarget.bookId,
                        newChapters = scrapedChapters
                    ).getOrThrow()
                    finalBookId = updatedBook.id
                    finalBookTitle = updatedBook.title
                    finalChapterCount = updatedBook.chapterCount
                    val syncedEpub = libraryManager.getOrBuildSyncableBookFile(updatedBook)
                    deviceSavedPath = if (syncedEpub != null && syncedEpub.isFile) {
                        exportEpubToDeviceStorage(appCtx, syncedEpub, "${safeSlug}_gop_${finalChapterCount}c.epub")
                    } else {
                        "Thư viện sách (${updatedBook.title})"
                    }
                } else {
                    val internalDir = File(appCtx.filesDir, "wde_pure_html_epubs").apply { mkdirs() }
                    val tempEpubFile = File(internalDir, "${safeSlug}_${System.currentTimeMillis()}.epub")

                    packagePureEpubWithZip(
                        outputFile = tempEpubFile,
                        bookTitle = resolvedTitle,
                        author = resolvedAuthor,
                        genre = resolvedGenre,
                        chapters = scrapedChapters,
                        coverImageBytes = coverBytes
                    )

                    // Lưu bản sao trực tiếp vào bộ nhớ máy (Downloads/BookTiflo/)
                    deviceSavedPath = exportEpubToDeviceStorage(appCtx, tempEpubFile, fileName)

                    // Nhập thẳng vào Thư viện sách của app để đọc/nghe ngay
                    val imported = libraryManager.importCleanedEpubFromFile(
                        context = appCtx,
                        cleanedEpubFile = tempEpubFile,
                        fallbackTitle = resolvedTitle
                    ).getOrThrow()

                    val coverBitmap = coverBytes?.let { raw ->
                        runCatching { android.graphics.BitmapFactory.decodeByteArray(raw, 0, raw.size) }.getOrNull()
                    }
                    libraryManager.updateBookMetadataAndCover(
                        context = appCtx,
                        bookId = imported.id,
                        newTitle = resolvedTitle,
                        newAuthor = resolvedAuthor,
                        newGenre = resolvedGenre,
                        generatedCoverBitmap = coverBitmap,
                        customCoverUri = null
                    )
                    val marked = libraryManager.markBookAsWebScraped(
                        bookId = imported.id,
                        timestampMillis = System.currentTimeMillis()
                    ) ?: imported

                    finalBookId = marked.id
                    finalBookTitle = marked.title
                    finalChapterCount = marked.chapterCount
                }

                _state.update {
                    it.copy(
                        phase = WdePureHtmlPhase.COMPLETED,
                        bookTitle = finalBookTitle,
                        savedDeviceDisplayPath = deviceSavedPath,
                        savedBookId = finalBookId,
                        savedBookTitle = finalBookTitle,
                        savedChapterCount = finalChapterCount,
                        statusMessage = if (appendTarget != null) {
                            "Đã gộp thêm ${scrapedChapters.size} chương vào \"$finalBookTitle\" (tổng $finalChapterCount chương)."
                        } else {
                            "Đã tạo xong EPUB \"$finalBookTitle\" ($finalChapterCount chương) và lưu vào máy + Thư viện."
                        },
                        errorMessage = null
                    )
                }

                WdeScraperEngine.recordExternalRecentBook(
                    context = appCtx,
                    bookId = finalBookId,
                    title = finalBookTitle,
                    sourceHost = extractHost(normalizedUrl),
                    chapterCount = finalChapterCount
                )
                postCompletedNotification(
                    ctx = appCtx,
                    title = "Quét HTML hoàn tất • $finalBookTitle",
                    detail = if (appendTarget != null) {
                        "Đã gộp thêm ${scrapedChapters.size} chương (tổng $finalChapterCount chương)."
                    } else {
                        "Đã tải xong $finalChapterCount chương và lưu vào Thư viện."
                    }
                )

                withContext(Dispatchers.Main) {
                    onBookImported?.invoke(finalBookId)
                }
            } catch (ce: CancellationException) {
                cancelProgressNotification(appCtx)
                _state.update {
                    it.copy(
                        phase = WdePureHtmlPhase.CANCELLED,
                        statusMessage = "Đã hủy tiến trình quét HTML.",
                        errorMessage = null
                    )
                }
            } catch (t: Throwable) {
                val friendlyErr = formatFriendlyError(t)
                cancelProgressNotification(appCtx)
                postCompletedNotification(
                    ctx = appCtx,
                    title = "Quét HTML không thành công",
                    detail = friendlyErr
                )
                _state.update {
                    it.copy(
                        phase = WdePureHtmlPhase.ERROR,
                        errorMessage = friendlyErr,
                        statusMessage = ""
                    )
                }
            }
        }
    }

    fun cancelScraping() {
        activeJob?.cancel()
        activeJob = null
        lastAppContext?.let { cancelProgressNotification(it) }
        _state.update {
            if (it.isBusy) {
                it.copy(
                    phase = WdePureHtmlPhase.CANCELLED,
                    statusMessage = "Đã hủy tải truyện HTML."
                )
            } else {
                it
            }
        }
    }

    fun resetStatus() {
        if (!_state.value.isBusy) {
            lastAppContext?.let { cancelProgressNotification(it) }
            _state.update {
                it.copy(
                    phase = WdePureHtmlPhase.IDLE,
                    errorMessage = null,
                    statusMessage = ""
                )
            }
        }
    }

    private fun canPostNotifications(ctx: Context): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            return ContextCompat.checkSelfPermission(
                ctx,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        }
        return true
    }

    private fun ensureNotificationChannels(ctx: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        if (nm.getNotificationChannel(HTML_PROGRESS_CHANNEL_ID) == null) {
            nm.createNotificationChannel(
                NotificationChannel(
                    HTML_PROGRESS_CHANNEL_ID,
                    "Tiến trình quét truyện HTML",
                    NotificationManager.IMPORTANCE_LOW
                ).apply {
                    description = "Hiển thị thanh tiến trình tải chương truyện HTML nền."
                    setShowBadge(false)
                }
            )
        }
        if (nm.getNotificationChannel(HTML_DONE_CHANNEL_ID) == null) {
            nm.createNotificationChannel(
                NotificationChannel(
                    HTML_DONE_CHANNEL_ID,
                    "Hoàn tất quét truyện HTML",
                    NotificationManager.IMPORTANCE_DEFAULT
                ).apply {
                    description = "Thông báo khi quá trình quét truyện HTML hoàn tất hoặc gặp lỗi."
                }
            )
        }
    }

    private fun buildOpenAppPendingIntent(ctx: Context): PendingIntent {
        val intent = Intent(ctx, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        return PendingIntent.getActivity(
            ctx,
            5400,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun postProgressNotification(
        ctx: Context,
        title: String,
        detail: String,
        current: Int,
        total: Int
    ) {
        if (!canPostNotifications(ctx)) return
        runCatching {
            ensureNotificationChannels(ctx)
            val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
            val indeterminate = total <= 0
            val builder = NotificationCompat.Builder(ctx, HTML_PROGRESS_CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_launcher_foreground)
                .setContentTitle(title)
                .setContentText(detail)
                .setStyle(NotificationCompat.BigTextStyle().bigText(detail))
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setSilent(true)
                .setContentIntent(buildOpenAppPendingIntent(ctx))
                .setProgress(
                    if (indeterminate) 0 else total.coerceAtLeast(1),
                    if (indeterminate) 0 else current.coerceIn(0, total.coerceAtLeast(1)),
                    indeterminate
                )
            nm.notify(HTML_PROGRESS_NOTIF_ID, builder.build())
        }
    }

    private fun postCompletedNotification(
        ctx: Context,
        title: String,
        detail: String
    ) {
        cancelProgressNotification(ctx)
        if (!canPostNotifications(ctx)) return
        runCatching {
            ensureNotificationChannels(ctx)
            val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
            val builder = NotificationCompat.Builder(ctx, HTML_DONE_CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_launcher_foreground)
                .setContentTitle(title)
                .setContentText(detail)
                .setStyle(NotificationCompat.BigTextStyle().bigText(detail))
                .setAutoCancel(true)
                .setContentIntent(buildOpenAppPendingIntent(ctx))
            nm.notify(HTML_DONE_NOTIF_ID, builder.build())
        }
    }

    private fun cancelProgressNotification(ctx: Context) {
        runCatching {
            val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            nm?.cancel(HTML_PROGRESS_NOTIF_ID)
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
            throw IllegalStateException("Trang web bật chống bot Cloudflare. Hãy chuyển sang Chế độ Vuốt ngang hoặc Tìm nút chương trên WebView.")
        }
        val finalUrl = response.url()?.toString().orEmpty().ifBlank { url }
        return Jsoup.parse(html, finalUrl)
    }

    private suspend fun fetchTocLinksWithJsoup(
        tocUrl: String,
        desiredMaxChapters: Int,
        onPageProgress: (pageNum: Int, foundCount: Int) -> Unit
    ): Pair<WdeDetectedStory, List<WdeChapterLink>> {
        val firstDoc = fetchDocumentPureJsoup(tocUrl)
        val firstBaseUrl = firstDoc.location().ifBlank { tocUrl }
        val baseStory = WdeContentCleaner.extractStoryAndTocFromHtml(firstDoc.outerHtml(), firstBaseUrl)

        val seenUrls = LinkedHashSet<String>()
        val collected = mutableListOf<WdeChapterLink>()

        fun appendLinks(links: List<WdeChapterLink>) {
            for (link in links) {
                val key = link.url.substringBefore('#').trimEnd('/').lowercase(Locale.ROOT)
                if (seenUrls.add(key)) {
                    collected.add(link.copy(index = collected.size + 1))
                }
            }
        }

        appendLinks(extractTocLinksFromDoc(firstDoc, firstBaseUrl))
        onPageProgress(1, collected.size)

        // Tự động lần theo phân trang của trang Mục lục (trang-2, ?page=2...) nếu cần thêm chương
        if (collected.size in 3 until desiredMaxChapters) {
            val visitedTocPages = HashSet<String>().apply {
                add(firstBaseUrl.substringBefore('#').trimEnd('/').lowercase(Locale.ROOT))
            }
            var currentDoc = firstDoc
            var currentPageUrl = firstBaseUrl
            var pageNum = 1

            while (pageNum < MAX_TOC_PAGES_TO_SCAN && collected.size < desiredMaxChapters) {
                val nextTocUrl = findNextTocPageUrl(currentDoc, currentPageUrl, visitedTocPages) ?: break
                visitedTocPages.add(nextTocUrl.substringBefore('#').trimEnd('/').lowercase(Locale.ROOT))
                delay(CHAPTER_DELAY_MS)
                val nextDoc = runCatching {
                    fetchDocumentPureJsoup(url = nextTocUrl, referer = currentPageUrl)
                }.getOrNull() ?: break

                val beforeCount = collected.size
                val resolvedNextUrl = nextDoc.location().ifBlank { nextTocUrl }
                appendLinks(extractTocLinksFromDoc(nextDoc, resolvedNextUrl))
                pageNum++
                onPageProgress(pageNum, collected.size)
                if (collected.size == beforeCount) break
                currentDoc = nextDoc
                currentPageUrl = resolvedNextUrl
            }
        }

        return baseStory.copy(chapters = collected) to collected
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
            if (txt.length <= 32 && nextRegex.matches(txt)) {
                val href = validHref(a)
                if (href.isNotEmpty()) return href
            }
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
        coverImageBytes: ByteArray? = null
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
            val coverMeta = if (hasCover) "    <meta name=\"cover\" content=\"cover-image\"/>\n" else ""
            val contentOpf = """<?xml version="1.0" encoding="utf-8"?>
<package xmlns="http://www.idpf.org/2007/opf" version="3.0" unique-identifier="BookId">
  <metadata xmlns:dc="http://purl.org/dc/elements/1.1/">
    <dc:identifier id="BookId">${escapeXml(bookUuid)}</dc:identifier>
    <dc:title>${escapeXml(safeTitle)}</dc:title>
    <dc:creator>${escapeXml(safeAuthor)}</dc:creator>
    <dc:language>vi</dc:language>
$genreTag$coverMeta    <meta property="dcterms:modified">$modifiedIso</meta>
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
