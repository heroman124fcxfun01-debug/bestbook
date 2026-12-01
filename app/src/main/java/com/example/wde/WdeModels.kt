package com.example.wde

/**
 * Trạng thái vòng đời của tiến trình quét truyện Web -> EPUB (WDE).
 */
enum class WdeScrapePhase {
    IDLE,
    RUNNING,
    PAUSED_OBSTACLE,
    BUILDING_EPUB,
    COMPLETED,
    ERROR
}

/**
 * Một chương truyện đã được trích xuất và làm sạch từ trang web.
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
    val scrapedChapterCount: Int = 0,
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
    val savedNextTargetForHost: WdeCustomNextTarget? = null
) {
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
