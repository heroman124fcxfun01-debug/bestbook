package com.example.wde

import com.example.ui.components.BookCoverTemplate

/**
 * Trạng thái vòng đời của tiến trình quét truyện Web -> EPUB (WDE).
 */
enum class WdeScrapePhase {
    IDLE,
    RUNNING,
    PAUSED_OBSTACLE,
    READY_TO_SAVE,
    BUILDING_EPUB,
    COMPLETED,
    ERROR
}

/**
 * Chế độ bộ máy quét hợp nhất trong hộp thoại "Quét" & "Quét tiếp" (PHẦN 7):
 * - SOURCE_TOC_FAST: Quét theo trang nguồn / Mục lục siêu tốc (trích DOM/Mục lục + tải HTML bằng Cookie & UA WebView).
 * - WEBVIEW_DIRECT_TURN: Quét lật trang trực tiếp ngay trên màn hình WebView (Tự động / Chạm cạnh phải / Bấm Chương sau).
 */
enum class WdeScanEngineMode(
    val title: String,
    val badge: String,
    val subtitle: String
) {
    SOURCE_TOC_FAST(
        title = "Trang nguồn (Mục lục)",
        badge = "Siêu tốc",
        subtitle = "Quét DOM/Mục lục & tải HTML bằng Cookie WebView"
    ),
    WEBVIEW_DIRECT_TURN(
        title = "Lật trang trực tiếp",
        badge = "WebView",
        subtitle = "Lấy chữ trực tiếp & tự lật trang ngay trên màn hình"
    ),
    PURE_HTML_JSOUP(
        title = "Quét HTML (Jsoup)",
        badge = "Thuần HTML",
        subtitle = "Tải thuần HTML bằng Jsoup không dùng WebView, tự đóng gói EPUB"
    )
}

/**
 * Kiểu lật trang / chuyển chương khi tự động quét trực tiếp trên màn hình WebView (PHẦN 7).
 */
enum class WdePageTurnMode(
    val label: String,
    val shortLabel: String,
    val subtitle: String
) {
    AUTO(
        label = "Tự động",
        shortLabel = "Tự động",
        subtitle = "Ưu tiên điểm đã chọn / Chương sau, dự phòng lướt phải → trái"
    ),
    TAP_RIGHT_EDGE(
        label = "Lướt phải → trái (Đọc sách lật trang)",
        shortLabel = "Lướt phải → trái",
        subtitle = "Tự động lướt từ phải qua trái màn hình để sang trang quét, hạn chế lỗi chạm nhầm"
    ),
    CLICK_NEXT_CHAPTER(
        label = "Bấm Chương sau",
        shortLabel = "Bấm Chương sau",
        subtitle = "Tìm & bấm nút/liên kết Chương sau, Next, »"
    )
}

/**
 * Đơn vị giới hạn số lượng muốn quét trong 1 phiên.
 */
enum class WdeScanUnit(
    val label: String,
    val titleLabel: String
) {
    CHAPTERS(label = "chương", titleLabel = "Chương"),
    PAGES(label = "trang", titleLabel = "Trang")
}

/**
 * Thông tin cuốn sách đích đã có sẵn trong Thư viện (PHẦN 1) khi dùng chức năng "Quét tiếp".
 */
data class WdeAppendTarget(
    val bookId: String,
    val bookTitle: String,
    val existingChapterCount: Int
)

/**
 * Cấu hình đầy đủ cho 1 phiên quét hợp nhất (Chế độ 1: Trang nguồn Mục lục siêu tốc, hoặc Chế độ 2: Lật trang WebView).
 */
data class WdeScanConfig(
    val engineMode: WdeScanEngineMode = WdeScanEngineMode.SOURCE_TOC_FAST,
    val sourceRangeConfig: WdeCollectRangeConfig = WdeCollectRangeConfig(),
    val turnMode: WdePageTurnMode = WdePageTurnMode.AUTO,
    val unit: WdeScanUnit = WdeScanUnit.CHAPTERS,
    val targetCount: Int = 50,
    val runInBackground: Boolean = false,
    val appendTarget: WdeAppendTarget? = null,
    /** Thời gian chạy ẩn tối đa (phút). 0 = Không giới hạn. */
    val maxBackgroundMinutes: Int = 30,
    /** Độ trễ tối thiểu giữa 2 trang/chương (ms), từ 200ms (0.2s) đến 3000ms (3.0s). */
    val minPageDelayMs: Long = 300L,
    /** Bật chế độ Quét siêu tốc (tắt ảnh, chặn tài nguyên nặng, tắt hiệu ứng CSS, bắt chữ DOM 150ms). */
    val turboModeEnabled: Boolean = true
)

/**
 * Bản lưu điểm dừng tự động (wde_scan_checkpoint.json) khi đang quét web dở hoặc hết hẹn giờ chạy ẩn.
 */
data class WdeScanCheckpoint(
    val bookTitle: String,
    val bookAuthor: String,
    val bookGenre: String,
    val bookCoverUrl: String,
    val resumeUrl: String,
    val lastChapterTitle: String,
    val chapters: List<WdeScrapedChapter>,
    val visitedUrls: List<String>,
    val config: WdeScanConfig,
    val savedAtMillis: Long,
    val stopReason: String = "",
    /** Hàng đợi liên kết chương còn lại (dùng cho Chế độ 1: Quét theo trang nguồn/Mục lục để tiếp tục chính xác). */
    val remainingChapterLinks: List<WdeChapterLink> = emptyList(),
    /** Mục lục tự động được tạo sẵn ngay trên bản lưu tạm (nhận diện Chương, Phần, chữ to mục đề đầu). */
    val autoTocEntries: List<WdeAutoTocItem> = emptyList()
) {
    val chapterCount: Int get() = chapters.size
}

/**
 * Một mục trong Mục lục tự động của WDE (dùng cho cả bản lưu tạm lẫn EPUB khi ấn Lưu).
 */
data class WdeAutoTocItem(
    val index: Int,
    val title: String,
    val sourceChapterIndex: Int,
    val paragraphIndex: Int = 0,
    val kind: String = "chapter" // "part" | "chapter" | "heading"
)

/**
 * Loại trang web truyện được tự động nhận diện theo thời gian thực.
 */
enum class WdeDetectedPageType {
    UNKNOWN,
    TOC,
    CHAPTER
}

/**
 * Một liên kết chương được nhận diện từ trang Mục lục hoặc thanh điều hướng.
 */
data class WdeChapterLink(
    val index: Int,
    val title: String,
    val url: String
)

/**
 * Thông tin truyện & danh sách chương tự động phát hiện theo thời gian thực trên WebView.
 */
data class WdeDetectedStory(
    val pageType: WdeDetectedPageType = WdeDetectedPageType.UNKNOWN,
    val pageUrl: String = "",
    val bookTitle: String = "",
    val author: String = "",
    val genre: String = "",
    val coverUrl: String = "",
    val tocUrl: String = "",
    val chapters: List<WdeChapterLink> = emptyList(),
    val currentChapterTitle: String = "",
    val nextChapterUrl: String = "",
    val prevChapterUrl: String = "",
    val hasNextButton: Boolean = false,
    val hasPrevButton: Boolean = false
) {
    val isDetected: Boolean
        get() = pageType != WdeDetectedPageType.UNKNOWN && bookTitle.isNotBlank()

    val summaryBadgeText: String
        get() = when {
            chapters.isNotEmpty() -> "${chapters.size} chương"
            pageType == WdeDetectedPageType.CHAPTER && currentChapterTitle.isNotBlank() -> currentChapterTitle.take(28)
            pageType == WdeDetectedPageType.CHAPTER -> "Trang đọc chương"
            else -> "Mục lục"
        }
}

/**
 * Chế độ chọn phạm vi gom chương nhanh từ trang nguồn / Mục lục.
 */
enum class WdeCollectRangeMode {
    ALL,
    CUSTOM_RANGE,
    NEXT_N,
    NEXT_50,
    NEXT_100
}

/**
 * Cấu hình phạm vi gom chương gốc (không qua CleanBook).
 */
data class WdeCollectRangeConfig(
    val mode: WdeCollectRangeMode = WdeCollectRangeMode.ALL,
    val fromChapter: Int = 1,
    val toChapter: Int = 50,
    val nextCount: Int = 50
) {
    companion object {
        /**
         * Cắt danh sách liên kết chương theo phạm vi người dùng chọn (1-based inclusive).
         */
        fun sliceChapterLinks(
            links: List<WdeChapterLink>,
            config: WdeCollectRangeConfig,
            startOffsetIndex: Int = 0
        ): List<WdeChapterLink> {
            if (links.isEmpty()) return emptyList()
            val safeStart = startOffsetIndex.coerceIn(0, links.lastIndex)
            return when (config.mode) {
                WdeCollectRangeMode.ALL -> links
                WdeCollectRangeMode.CUSTOM_RANGE -> {
                    val startIdx = (config.fromChapter - 1).coerceIn(0, links.lastIndex)
                    val endIdx = (config.toChapter - 1).coerceIn(startIdx, links.lastIndex)
                    links.subList(startIdx, endIdx + 1)
                }
                WdeCollectRangeMode.NEXT_N -> links.drop(safeStart).take(config.nextCount.coerceIn(1, 2000))
                WdeCollectRangeMode.NEXT_50 -> links.drop(safeStart).take(50)
                WdeCollectRangeMode.NEXT_100 -> links.drop(safeStart).take(100)
            }
        }
    }
}

/**
 * Lựa chọn nguồn ảnh bìa khi lưu truyện vào Thư viện (PHẦN 1 + PHẦN 4).
 */
sealed interface WdeCoverChoice {
    data object WebOriginal : WdeCoverChoice
    data class BuiltInTemplate(val template: BookCoverTemplate) : WdeCoverChoice
    data object DeviceGallery : WdeCoverChoice
}

/**
 * Một chương truyện đã được trích xuất từ trang web.
 */
data class WdeScrapedChapter(
    val index: Int,
    val sourceUrl: String,
    val title: String,
    val paragraphs: List<String>,
    val scrapedAtMillis: Long = System.currentTimeMillis(),
    /** Các dòng chữ to / thẻ tiêu đề (h1..h4, cỡ chữ nổi bật) phát hiện từ DOM của trang để tự tạo mục lục. */
    val detectedHeadings: List<String> = emptyList()
)

/**
 * Tóm tắt gọn một chương đã quét để hiển thị trong bảng kết quả bên dưới trình duyệt WDE.
 */
data class WdeScrapedChapterSummary(
    val index: Int,
    val title: String,
    val paragraphCount: Int,
    val previewSnippet: String = ""
)

/**
 * Điểm/nút sang trang mà người dùng đã chỉ định thủ công trên một trang web truyện.
 * Lưu bền vững theo tên miền (host) để về sau chương trình tự nhận diện nút đó và tự bấm sang trang.
 */
data class WdeCustomNextTarget(
    val host: String,
    val cssSelector: String = "",
    val elementId: String = "",
    val tagName: String = "",
    val className: String = "",
    val textLabel: String = "",
    val hrefSample: String = "",
    val relX: Float = 0.5f,
    val relY: Float = 0.5f,
    val savedAtMillis: Long = System.currentTimeMillis()
) {
    val displayLabel: String
        get() = textLabel.trim().takeIf { it.isNotEmpty() }?.take(36)
            ?: elementId.trim().takeIf { it.isNotEmpty() }?.let { "#$it" }
            ?: cssSelector.trim().takeIf { it.isNotEmpty() }?.take(36)
            ?: "Vị trí (${(relX * 100).toInt()}%, ${(relY * 100).toInt()}%)"
}

/**
 * Bản ghi lịch sử truyện đã quét xong để mở nhanh trên giao diện WDE.
 */
data class WdeRecentBookRecord(
    val bookId: String,
    val title: String,
    val sourceHost: String,
    val chapterCount: Int,
    val createdAtMillis: Long
)

data class WdeBrowserTab(
    val id: String,
    val url: String = WdeSessionState.DEFAULT_HOME_URL,
    val title: String = "Tab mới",
    val isLoading: Boolean = false,
    val loadProgress: Int = 0
)

/**
 * Ảnh chụp trạng thái trình duyệt WebView + tiến trình Auto-Scraper theo thời gian thực.
 */
data class WdeSessionState(
    val phase: WdeScrapePhase = WdeScrapePhase.IDLE,
    val isRunningInBackground: Boolean = false,
    val currentUrl: String = DEFAULT_HOME_URL,
    val currentHost: String = "",
    val pageTitle: String = "",
    val canGoBack: Boolean = false,
    val canGoForward: Boolean = false,
    val isPageLoading: Boolean = false,
    val loadProgress: Int = 0,
    val tabs: List<WdeBrowserTab> = emptyList(),
    val activeTabId: String = "",
    val bookTitle: String = "",
    val bookAuthor: String = "Sưu tầm Web",
    val bookGenre: String = "",
    val bookCoverUrl: String = "",
    val scrapedChapterCount: Int = 0,
    val collectTotalTarget: Int = 0,
    val scrapedChaptersPreview: List<WdeScrapedChapterSummary> = emptyList(),
    val lastChapterTitle: String = "",
    val statusMessage: String = "",
    val obstacleReason: String? = null,
    val completedBookId: String? = null,
    val completedBookTitle: String? = null,
    val completedChapterCount: Int = 0,
    val errorMessage: String? = null,
    val recentBooks: List<WdeRecentBookRecord> = emptyList(),
    val webReaderEnabled: Boolean = false,
    val savedNextTargetForHost: WdeCustomNextTarget? = null,
    val detectedStory: WdeDetectedStory? = null,
    val autoNextChapterEnabled: Boolean = false,
    val autoNextStatusNotice: String? = null,
    val scanTurnMode: WdePageTurnMode = WdePageTurnMode.AUTO,
    val scanUnit: WdeScanUnit = WdeScanUnit.CHAPTERS,
    val scanTargetCount: Int = 50,
    val appendTargetBookId: String? = null,
    val appendTargetBookTitle: String? = null,
    val appendExistingChapterCount: Int = 0,
    val completedAddedChapterCount: Int = 0,
    val isAppendCompleted: Boolean = false,
    /** Thời gian chạy ẩn tối đa đã cài (phút; 0 = không giới hạn). */
    val maxBackgroundMinutes: Int = 30,
    /** Số giây đếm ngược còn lại khi chạy hẹn giờ (-1 nếu không giới hạn / không đếm). */
    val remainingBackgroundSeconds: Long = -1L,
    /** Đang bật chế độ Quét siêu tốc. */
    val turboModeEnabled: Boolean = true,
    /** Độ trễ tối thiểu mỗi trang (ms). */
    val minPageDelayMs: Long = 300L,
    /** Điểm dừng quét dở chưa lưu được phát hiện từ wde_scan_checkpoint.json. */
    val pendingCheckpoint: WdeScanCheckpoint? = null,
    /** Mục lục tự động cập nhật theo thời gian thực trong lúc quét (chương, phần, tiêu đề chữ to). */
    val autoTocPreview: List<WdeAutoTocItem> = emptyList(),
    /** Đang phân tích DOM / dò Mục lục theo yêu cầu khi người dùng mở hộp thoại Quét hoặc Quét tiếp. */
    val isInspectingSourcePage: Boolean = false,
    /** Đang chụp khung hình OCR của WebView -> ẩn tức thời toàn bộ lớp phủ giao diện ứng dụng để không lọt rác vào EPUB. */
    val isCapturingScreenshot: Boolean = false
) {
    val isAppendSession: Boolean
        get() = !appendTargetBookId.isNullOrBlank()

    val isActiveJob: Boolean
        get() = phase == WdeScrapePhase.RUNNING ||
            phase == WdeScrapePhase.PAUSED_OBSTACLE ||
            phase == WdeScrapePhase.BUILDING_EPUB

    companion object {
        const val DEFAULT_HOME_URL = "https://www.google.com"
    }
}

/**
 * Lệnh điều hướng một lần khi người dùng chạm vào thông báo hệ thống hoặc banner nổi.
 */
sealed interface WdeNavigationEvent {
    data object OpenBrowser : WdeNavigationEvent
    data class OpenBook(val bookId: String) : WdeNavigationEvent
}
