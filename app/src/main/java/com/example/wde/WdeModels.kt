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
        subtitle = "Ưu tiên điểm đã chọn / Chương sau, dự phòng chạm cạnh phải"
    ),
    TAP_RIGHT_EDGE(
        label = "Chạm cạnh phải (Đọc sách lật trang)",
        shortLabel = "Chạm cạnh phải",
        subtitle = "Tự động chạm cạnh phải màn hình như máy đọc sách web"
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
 * Cấu hình đầy đủ cho 1 phiên quét trực tiếp trên WebView (Quét mới hoặc Quét tiếp nối chương).
 */
data class WdeScanConfig(
    val turnMode: WdePageTurnMode = WdePageTurnMode.AUTO,
    val unit: WdeScanUnit = WdeScanUnit.CHAPTERS,
    val targetCount: Int = 50,
    val runInBackground: Boolean = false,
    val appendTarget: WdeAppendTarget? = null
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
 * Chế độ chọn phạm vi gom chương nhanh từ web.
 */
enum class WdeCollectRangeMode {
    ALL,
    CUSTOM_RANGE,
    NEXT_50,
    NEXT_100
}

/**
 * Cấu hình phạm vi gom chương gốc (không qua CleanBook).
 */
data class WdeCollectRangeConfig(
    val mode: WdeCollectRangeMode = WdeCollectRangeMode.ALL,
    val fromChapter: Int = 1,
    val toChapter: Int = 50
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
    val scrapedAtMillis: Long = System.currentTimeMillis()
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
    val isAppendCompleted: Boolean = false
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
