package com.example.wde

import java.text.Normalizer
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Cơ chế chuyển sang chương tiếp theo được trích xuất TRƯỚC khi xóa cụm điều hướng cuối chương,
 * giúp bộ quét EPUB quét liên tiếp nhiều chương mà không bị rác UI lọt vào nội dung XHTML.
 */
sealed class NextChapterTrigger {
    data class ClickPoint(
        val x: Float,
        val y: Float,
        val bottomScrollY: Int,
        val lastPageIndex: Int,
        val relX: Float = 0.5f,
        val relY: Float = 0.9f,
        val labelText: String = ""
    ) : NextChapterTrigger()

    data object HorizontalSwipe : NextChapterTrigger()
    data object AlreadyAtNextBoundary : NextChapterTrigger()
}

/**
 * Đầu ra chuẩn tách bạch cho mỗi chương EPUB sau khi lọc sạch phần trên, phần dưới
 * và ghép đoạn theo chuẩn XHTML/EPUB (không tách vụn câu như TTS).
 */
data class ChapterScanResult(
    val chapterKey: String,
    val chapterTitle: String,
    val paragraphs: List<String>,
    val nextTrigger: NextChapterTrigger
)

/**
 * Bộ lọc quét gom EPUB dùng cho cả hai chế độ trong WDE:
 * - (A) Cuộn xuống tìm nút chương sau (`filterRollChapter`)
 * - (B) Vuốt sang trang (`filterSwipeChapter`)
 *
 * Đặc điểm:
 * - Loại bỏ tiêu đề lặp trên cùng, rác UI phía trên chương, chân trang số trang/% và dòng điều hướng cuối chương.
 * - Lưu riêng `chapterTitle` (không nhét vào `paragraphs`, khử đoạn đầu nếu trùng tiêu đề/chapterKey).
 * - Bảo toàn `nextTrigger` (tọa độ nút bấm / vuốt ngang / ranh giới chương kế) để quét liên tiếp.
 * - Ghép đoạn chuẩn EPUB: khử trùng gối đầu, nối dòng cuối/đầu chỉ khi dòng trước chưa kết thúc bằng
 *   `. ! ? … " ”`, KHÔNG gộp nhiều đoạn ngắn và KHÔNG tách vụn theo câu.
 */
object WdeEpubChapterScanFilter {

    private val CHAPTER_ANCHOR_REGEX = Regex(
        """^(Chương|Hồi|Phần|Quyển)\s+(\d+|[IVXLCDM]+)(\b|[.:–—-]).*""",
        setOf(RegexOption.IGNORE_CASE)
    )

    private val SENTENCE_END_CHARS = setOf('.', '!', '?', '…', '"', '”')

    private val NEXT_CHAPTER_PHRASES = listOf(
        "chương sau",
        "chương tiếp",
        "ấn để sang trang",
        "chạm để chuyển",
        "chương kế",
        "tiếp theo",
        "next chapter",
        "chap sau",
        "trang sau"
    )

    private val BOTTOM_UI_ONLY_PHRASES = listOf(
        "chương trước",
        "bình luận",
        "mục lục",
        "danh sách chương",
        "báo lỗi",
        "đề cử",
        "cài đặt"
    )

    private val ALL_BOTTOM_NAV_PHRASES = NEXT_CHAPTER_PHRASES + BOTTOM_UI_ONLY_PHRASES

    private val STICKY_TOP_CHROME_REGEX = Regex(
        """^(quay lại|trở về|mục lục|trang chủ|menu|cài đặt|đăng nhập|tìm kiếm|chia sẻ|theo dõi|←|‹|<|☰|⋮|•••|\d{1,2}:\d{2})$""",
        setOf(RegexOption.IGNORE_CASE)
    )

    private val PAGE_FOOTER_REGEX = Regex(
        """^((trang|page|p\.?)\s*)?\d{1,4}\s*/\s*\d{1,4}(\s*[•·|-]\s*\d{1,3}([.,]\d+)?%)?$|^\d{1,3}([.,]\d+)?%$|^(trang|page)\s+\d{1,4}$|^\d{1,4}\s*[•·|-]\s*\d{1,3}([.,]\d+)?%$|^\d{1,3}$""",
        setOf(RegexOption.IGNORE_CASE)
    )

    // =========================================================================
    // (A) CHẾ ĐỘ CUỘN XUỐNG TÌM NÚT CHƯƠNG SAU (ROLL)
    // =========================================================================

    /**
     * Lọc trọn 1 chương thu được ở chế độ cuộn xuống (`VERTICAL_SCROLL_NEXT`) thành `ChapterScanResult`:
     * - Nhịp 0: tìm mốc tiêu đề chương (gộp tối đa 1 dòng tên chương ngay dưới nếu gap <= 1.2x),
     *   xóa mọi block có `rect.bottom <= chapterTitleRect.top`, tách tiêu đề ra `chapterTitle` (không đưa vào `paragraphs`).
     * - Từ nhịp 1 trở đi: KHÔNG chạy lại luật tìm chương; chỉ cắt dải `stickyHeaderHeight` cố định.
     * - Nhịp chạm đáy: bỏ footer số trang/% và nhận diện cụm điều hướng cuối trang (1–2 block cuối),
     *   trích `NextChapterTrigger.ClickPoint` TRƯỚC khi xóa khỏi `paragraphs`.
     * - Ghép đoạn chuẩn EPUB (khử trùng gối đầu, nối dòng khi chưa kết thúc bằng `. ! ? … " ”`,
     *   không gộp đoạn ngắn, không tách câu).
     */
    fun filterRollChapter(
        steps: List<WdeRollCaptureStep>,
        fallbackTitle: String = "",
        fixedStickyHeaderHeight: Float? = null
    ): ChapterScanResult {
        if (steps.isEmpty()) {
            val cleanFallback = fallbackTitle.trim()
            return ChapterScanResult(
                chapterKey = buildChapterKey(cleanFallback),
                chapterTitle = cleanFallback,
                paragraphs = emptyList(),
                nextTrigger = NextChapterTrigger.HorizontalSwipe
            )
        }

        val stickyHeaderHeight = fixedStickyHeaderHeight?.coerceAtLeast(0f)
            ?: detectFixedStickyTopHeaderCutoff(steps)
        val perStepLines = ArrayList<List<String>>(steps.size)

        var detectedChapterTitle = ""
        var detectedChapterKey = ""
        var savedClickPoint: NextChapterTrigger.ClickPoint? = null
        val finalStepIndex = steps.lastIndex

        for ((stepIndex, step) in steps.withIndex()) {
            val sorted = step.blocks
                .mapNotNull { blk ->
                    val cleaned = cleanOcrLineText(blk.text)
                    if (cleaned.isEmpty()) null else blk.copy(text = cleaned)
                }
                .sortedWith(compareBy<WdeOcrBlock> { it.rect.top }.thenBy { it.rect.left })

            if (sorted.isEmpty()) continue
            var working = sorted

            // 1. LỌC PHẦN TRÊN
            if (stepIndex == 0) {
                val maxTopAnchorY = if (step.viewportHeight > 0f) step.viewportHeight * 0.65f else Float.MAX_VALUE
                val candidateAnchorIdx = working.indexOfFirst { blk ->
                    CHAPTER_ANCHOR_REGEX.matches(blk.text) &&
                        !isExplicitBottomNavPhrase(blk.text) &&
                        blk.rect.top <= maxTopAnchorY
                }
                val anchorIdx = if (candidateAnchorIdx >= 0) {
                    val anchorBlk = working[candidateAnchorIdx]
                    val linesAbove = working.count {
                        it.rect.bottom <= anchorBlk.rect.top + 0.5f && it.text.length >= 18
                    }
                    val linesBelow = working.count {
                        it.rect.top >= anchorBlk.rect.bottom - 0.5f && !isExplicitBottomNavPhrase(it.text)
                    }
                    if (steps.size == 1 && linesAbove >= 3 && linesBelow == 0) -1 else candidateAnchorIdx
                } else {
                    -1
                }

                if (anchorIdx >= 0) {
                    val anchorBlock = working[anchorIdx]
                    val anchorTop = anchorBlock.rect.top
                    val titleHeight = anchorBlock.rect.height.coerceAtLeast(1f)

                    // Xóa mọi block có rect.bottom <= chapterTitleRect.top
                    val belowOrAtTitle = working.filter { it.rect.bottom > anchorTop + 0.5f }.toMutableList()
                    val newAnchorIdx = belowOrAtTitle.indexOfFirst { it === anchorBlock }
                        .takeIf { it >= 0 }
                        ?: belowOrAtTitle.indexOfFirst { CHAPTER_ANCHOR_REGEX.matches(it.text) }

                    if (newAnchorIdx >= 0) {
                        val titleBlk = belowOrAtTitle[newAnchorIdx]
                        val nextBlk = belowOrAtTitle.getOrNull(newAnchorIdx + 1)
                        val verticalGap = if (nextBlk != null) nextBlk.rect.top - titleBlk.rect.bottom else Float.MAX_VALUE
                        val shouldMergeSubtitle = nextBlk != null &&
                            WdeOcrBlockNormalizer.isBareChapterHeading(titleBlk.text) &&
                            verticalGap >= -titleHeight * 0.25f &&
                            verticalGap <= 1.2f * titleHeight &&
                            !CHAPTER_ANCHOR_REGEX.matches(nextBlk.text) &&
                            nextBlk.text.length <= 80 &&
                            !endsWithSentencePunctuation(nextBlk.text) &&
                            !isExplicitBottomNavPhrase(nextBlk.text) &&
                            !isPageFooterBlock(nextBlk, WdeOcrRect(0f, 0f, step.viewportWidth, step.viewportHeight))

                        if (shouldMergeSubtitle && nextBlk != null) {
                            detectedChapterTitle = joinChapterTitleAndSubtitle(titleBlk.text, nextBlk.text)
                            // Tách tiêu đề (và dòng tên chương đã gộp) ra khỏi body, KHÔNG đưa vào paragraphs
                            belowOrAtTitle.removeAt(newAnchorIdx + 1)
                            belowOrAtTitle.removeAt(newAnchorIdx)
                        } else {
                            detectedChapterTitle = titleBlk.text
                            belowOrAtTitle.removeAt(newAnchorIdx)
                        }
                        detectedChapterKey = buildChapterKey(detectedChapterTitle)
                    }
                    working = belowOrAtTitle
                } else {
                    // Nhịp 0 không có mốc "Chương ...": chỉ cắt dải stickyHeaderHeight cố định
                    working = stripFixedStickyTopOnly(working, step.viewportHeight, stickyHeaderHeight)
                }
            } else {
                // Từ nhịp 1 trở đi: KHÔNG chạy lại luật tìm chương; chỉ cắt dải stickyHeaderHeight cố định
                working = stripFixedStickyTopOnly(working, step.viewportHeight, stickyHeaderHeight)
            }

            // 2. LỌC PHẦN DƯỚI (CHỈ XÉT Ở NHỊP CHẠM ĐÁY)
            if (stepIndex == finalStepIndex && working.isNotEmpty()) {
                val readingRect = WdeOcrRect(0f, 0f, step.viewportWidth, step.viewportHeight)
                val withoutFooter = stripBottomFooterBlocks(working, readingRect)
                val (trimmedBlocks, clickPoint) = extractAndTrimBottomNav(
                    blocks = withoutFooter,
                    readingRect = readingRect,
                    viewportWidth = step.viewportWidth,
                    viewportHeight = step.viewportHeight,
                    bottomScrollY = step.scrollY,
                    lastPageIndex = 0
                )
                savedClickPoint = clickPoint
                working = trimmedBlocks
            }

            val lines = working.map { it.text }.filter { it.isNotBlank() }
            if (lines.isNotEmpty()) {
                perStepLines.add(lines)
            }
        }

        val resolvedTitle = detectedChapterTitle.ifBlank { fallbackTitle.trim() }
        val resolvedKey = detectedChapterKey.ifBlank { buildChapterKey(resolvedTitle) }
        val joinedParagraphs = assembleEpubParagraphs(
            perStepOrPageLines = perStepLines,
            chapterTitle = resolvedTitle,
            chapterKey = resolvedKey
        )
        val cleanParagraphs = stripLeadingDuplicateTitle(
            paragraphs = joinedParagraphs,
            chapterTitle = resolvedTitle,
            chapterKey = resolvedKey
        )

        return ChapterScanResult(
            chapterKey = resolvedKey,
            chapterTitle = resolvedTitle,
            paragraphs = cleanParagraphs,
            nextTrigger = savedClickPoint ?: NextChapterTrigger.HorizontalSwipe
        )
    }

    // =========================================================================
    // (B) CHẾ ĐỘ VUỐT SANG TRANG (SWIPE)
    // =========================================================================

    /**
     * Lọc trọn 1 chương thu được ở chế độ vuốt ngang (`HORIZONTAL_SWIPE`) thành `ChapterScanResult`:
     * - Nếu trang `i >= 1` xuất hiện mốc mở đầu chương kế tiếp (ví dụ `"Chương 6"`), cắt ranh giới chương hiện tại
     *   ngay TRƯỚC trang `i` (không gộp hai chương) và trả `NextChapterTrigger.AlreadyAtNextBoundary`.
     * - Tính `medianBodyHeight` từ thân bài.
     * - Khi có >= 3 trang: so dải `top <= readingRect.top + 12%` giữa trang 2 và trang 3;
     *   block trùng chữ chuẩn hóa và `|top2 - top3| <= 6px` -> `headerCutY = max(block2.bottom, block3.bottom)`.
     * - Trang 1: kiểm tra vùng trên `headerCutY` TRƯỚC; nếu khớp tiêu đề chương thì tách vào `chapterTitle`,
     *   không khớp thì bỏ. Xóa mọi block phía trên tiêu đề chương.
     * - Từ trang 2 trở đi: cắt mọi block có `rect.bottom <= headerCutY`.
     * - Fallback 1–2 trang: bỏ block sát đỉnh khi `rect.height < 0.9 * medianBodyHeight`, dài `<= 45` ký tự,
     *   không kết thúc bằng `(. ! ? … " ”)`.
     * - Reset `headerCutY` trong `headerCutCache` khi đổi domain hoặc đổi cỡ chữ/font.
     * - Bỏ footer số trang / % / `12/30`; ở trang cuối lọc cụm điều hướng cuối trang nhưng lưu `ClickPoint` trước khi xóa.
     */
    fun filterSwipeChapter(
        rawPages: List<WdeSwipeCapturePage>,
        headerCutCache: WdeSwipeHeaderCutCache? = null,
        cacheKey: WdeHeaderCutCacheKey? = null,
        fallbackTitle: String = ""
    ): ChapterScanResult {
        if (rawPages.isEmpty()) {
            val cleanFallback = fallbackTitle.trim()
            return ChapterScanResult(
                chapterKey = buildChapterKey(cleanFallback),
                chapterTitle = cleanFallback,
                paragraphs = emptyList(),
                nextTrigger = NextChapterTrigger.HorizontalSwipe
            )
        }

        if (headerCutCache != null && cacheKey != null) {
            headerCutCache.resetIfContextChanged(cacheKey)
        }

        // Bước 0: Cắt ranh giới nếu danh sách trang có chạm sang đầu chương kế tiếp (ví dụ "Chương 6")
        val (pages, hitNextBoundary) = trimPagesBeforeNextChapterBoundary(rawPages)
        if (pages.isEmpty()) {
            val cleanFallback = fallbackTitle.trim()
            return ChapterScanResult(
                chapterKey = buildChapterKey(cleanFallback),
                chapterTitle = cleanFallback,
                paragraphs = emptyList(),
                nextTrigger = if (hitNextBoundary) {
                    NextChapterTrigger.AlreadyAtNextBoundary
                } else {
                    NextChapterTrigger.HorizontalSwipe
                }
            )
        }

        val medianBodyHeight = computeMedianBodyHeight(pages)
        val detectedHeaderCutY = detectRepeatedTopHeaderCutY(pages)
        val effectiveHeaderCutY = if (detectedHeaderCutY > 0f) {
            if (headerCutCache != null && cacheKey != null) {
                headerCutCache.update(cacheKey, detectedHeaderCutY)
            }
            detectedHeaderCutY
        } else if (headerCutCache != null && cacheKey != null) {
            headerCutCache.getIfMatches(cacheKey) ?: 0f
        } else {
            0f
        }

        val perPageLines = ArrayList<List<String>>(pages.size)
        var detectedChapterTitle = ""
        var detectedChapterKey = ""
        var savedClickPoint: NextChapterTrigger.ClickPoint? = null
        val finalPagePos = pages.lastIndex

        for ((pagePos, page) in pages.withIndex()) {
            val readingRect = resolveReadingRect(page)
            val sorted = page.blocks
                .mapNotNull { blk ->
                    val cleaned = cleanOcrLineText(blk.text)
                    if (cleaned.isEmpty()) null else blk.copy(text = cleaned)
                }
                .sortedWith(compareBy<WdeOcrBlock> { it.rect.top }.thenBy { it.rect.left })

            if (sorted.isEmpty()) continue
            var working = sorted

            // 1. LỌC PHẦN TRÊN THEO TỪNG TRANG
            if (pagePos == 0) {
                val topResult = filterSwipeFirstPageTop(
                    sorted = working,
                    readingRect = readingRect,
                    headerCutY = effectiveHeaderCutY,
                    medianBodyHeight = medianBodyHeight,
                    totalPages = pages.size
                )
                working = topResult.remainingBlocks
                if (topResult.chapterTitle.isNotBlank()) {
                    detectedChapterTitle = topResult.chapterTitle
                    detectedChapterKey = topResult.chapterKey
                }
            } else {
                working = filterSwipeSubsequentPageTop(
                    sorted = working,
                    readingRect = readingRect,
                    headerCutY = effectiveHeaderCutY,
                    medianBodyHeight = medianBodyHeight,
                    totalPages = pages.size,
                    chapterKey = detectedChapterKey,
                    chapterTitle = detectedChapterTitle
                )
            }

            // 2. BỎ FOOTER SỐ TRANG / % / `12/30` Ở MỌI TRANG
            working = stripBottomFooterBlocks(working, readingRect)

            // 3. LỌC DÒNG ĐIỀU HƯỚNG CUỐI CHƯƠNG (CHỈ XÉT Ở TRANG CUỐI) & LƯU TỌA ĐỘ TRƯỚC KHI XÓA
            if (pagePos == finalPagePos && working.isNotEmpty()) {
                val (trimmedBlocks, clickPoint) = extractAndTrimBottomNav(
                    blocks = working,
                    readingRect = readingRect,
                    viewportWidth = page.viewportWidth.coerceAtLeast(readingRect.right),
                    viewportHeight = page.viewportHeight.coerceAtLeast(readingRect.bottom),
                    bottomScrollY = 0,
                    lastPageIndex = page.pageIndex,
                    medianBodyHeightOverride = medianBodyHeight
                )
                savedClickPoint = clickPoint
                working = trimmedBlocks
            }

            val lines = working.map { it.text }.filter { it.isNotBlank() }
            if (lines.isNotEmpty()) {
                perPageLines.add(lines)
            }
        }

        val resolvedTitle = detectedChapterTitle.ifBlank { fallbackTitle.trim() }
        val resolvedKey = detectedChapterKey.ifBlank { buildChapterKey(resolvedTitle) }
        val joinedParagraphs = assembleEpubParagraphs(
            perStepOrPageLines = perPageLines,
            chapterTitle = resolvedTitle,
            chapterKey = resolvedKey
        )
        val cleanParagraphs = stripLeadingDuplicateTitle(
            paragraphs = joinedParagraphs,
            chapterTitle = resolvedTitle,
            chapterKey = resolvedKey
        )

        val nextTrigger = when {
            hitNextBoundary -> NextChapterTrigger.AlreadyAtNextBoundary
            savedClickPoint != null -> savedClickPoint
            else -> NextChapterTrigger.HorizontalSwipe
        }

        return ChapterScanResult(
            chapterKey = resolvedKey,
            chapterTitle = resolvedTitle,
            paragraphs = cleanParagraphs,
            nextTrigger = nextTrigger
        )
    }

    /**
     * Phiên bản công khai để kiểm tra trực tiếp `headerCutY` từ trang 2 & trang 3 (hoặc bộ đệm).
     */
    fun detectRepeatedTopHeaderCutY(pages: List<WdeSwipeCapturePage>): Float {
        if (pages.size < 3) return 0f
        val page2 = pages[1]
        val page3 = pages[2]
        val rect2 = resolveReadingRect(page2)
        val rect3 = resolveReadingRect(page3)
        if (rect2.height <= 0f || rect3.height <= 0f) return 0f

        val topLimit2 = rect2.top + rect2.height * 0.12f
        val topLimit3 = rect3.top + rect3.height * 0.12f

        val band2 = page2.blocks
            .mapNotNull { b -> cleanOcrLineText(b.text).takeIf { it.isNotEmpty() }?.let { b.copy(text = it) } }
            .filter { it.rect.top <= topLimit2 }
        val band3 = page3.blocks
            .mapNotNull { b -> cleanOcrLineText(b.text).takeIf { it.isNotEmpty() }?.let { b.copy(text = it) } }
            .filter { it.rect.top <= topLimit3 }

        if (band2.isEmpty() || band3.isEmpty()) return 0f

        var maxCutY = 0f
        for (b2 in band2) {
            val n2 = normalizeForCompare(b2.text)
            if (n2.isEmpty()) continue
            for (b3 in band3) {
                val n3 = normalizeForCompare(b3.text)
                if (n3.isEmpty()) continue
                if (n2 == n3 && abs(b2.rect.top - b3.rect.top) <= 6f) {
                    maxCutY = max(maxCutY, max(b2.rect.bottom, b3.rect.bottom))
                }
            }
        }
        return maxCutY
    }

    /**
     * Kiểm tra trang `page` có phải trang mở đầu chương kế tiếp (ví dụ `"Chương 6"`) hay không,
     * dựa vào `currentChapterKey` của chương hiện tại.
     */
    fun isNextChapterBoundaryPage(
        page: WdeSwipeCapturePage,
        currentChapterKey: String
    ): Boolean {
        val readingRect = resolveReadingRect(page)
        val sorted = page.blocks
            .mapNotNull { b -> cleanOcrLineText(b.text).takeIf { it.isNotEmpty() }?.let { b.copy(text = it) } }
            .sortedWith(compareBy<WdeOcrBlock> { it.rect.top }.thenBy { it.rect.left })
        if (sorted.isEmpty()) return false

        val upperLimitY = readingRect.top + readingRect.height * 0.48f
        val anchor = sorted.firstOrNull { blk ->
            blk.rect.top <= upperLimitY &&
                CHAPTER_ANCHOR_REGEX.matches(blk.text) &&
                !isExplicitBottomNavPhrase(blk.text)
        } ?: return false

        val newKey = buildChapterKey(anchor.text)
        if (newKey.isEmpty()) return false
        if (currentChapterKey.isNotEmpty()) {
            if (newKey == currentChapterKey) return false
            return true
        }
        // Khi trang đầu chương N không có tiêu đề rõ ràng:
        // chỉ coi là mốc sang chương mới nếu block tiêu đề nằm rõ dưới dải header nhỏ (hoặc cỡ chữ bình thường trở lên)
        val topBandLimit = readingRect.top + readingRect.height * 0.08f
        val medianH = computeTypicalLineHeight(sorted)
        val isLikelySmallRunningHeader = anchor.rect.top <= topBandLimit && anchor.rect.height < medianH * 0.9f
        return !isLikelySmallRunningHeader
    }

    // =========================================================================
    // CHỐNG LẶP TIÊU ĐỀ KHI ĐÓNG GÓI EPUB (Dùng chung với WdeEpubBuilder)
    // =========================================================================

    /**
     * Khử đoạn mở đầu (nếu có) trùng `chapterTitle` hoặc `chapterKey` sau chuẩn hóa
     * để đảm bảo mỗi file XHTML chỉ có đúng 1 thẻ `<h1>{chapterTitle}</h1>` và không bị lặp trong `<p>`.
     */
    fun stripLeadingDuplicateTitle(
        paragraphs: List<String>,
        chapterTitle: String,
        chapterKey: String = buildChapterKey(chapterTitle)
    ): List<String> {
        if (paragraphs.isEmpty()) return emptyList()
        val normTitle = normalizeForCompare(chapterTitle)
        val normKey = normalizeForCompare(chapterKey.ifBlank { buildChapterKey(chapterTitle) })
        if (normTitle.isEmpty() && normKey.isEmpty()) return paragraphs

        var startIdx = 0
        while (startIdx < paragraphs.size) {
            val candidate = paragraphs[startIdx].trim()
            val normCand = normalizeForCompare(candidate)
            if (normCand.isEmpty()) {
                startIdx++
                continue
            }
            val exactTitleMatch = normTitle.isNotEmpty() && normCand == normTitle
            val exactKeyMatch = normKey.isNotEmpty() && normCand == normKey
            val nearTitleMatch = normTitle.isNotEmpty() &&
                normKey.isNotEmpty() &&
                normCand.startsWith(normKey) &&
                normCand.length <= normTitle.length + 14 &&
                !endsWithSentencePunctuation(candidate) &&
                computeTokenSimilarity(normCand, normTitle) >= 0.85f

            if (exactTitleMatch || exactKeyMatch || nearTitleMatch) {
                startIdx++
            } else {
                break
            }
        }
        return if (startIdx == 0) paragraphs else paragraphs.drop(startIdx)
    }

    fun buildChapterKey(title: String): String {
        val normalized = normalizeForCompare(title)
        if (normalized.isEmpty()) return ""
        val match = Regex("""^(chuong|hoi|phan|quyen)\s+(\d+|[ivxlcdm]+)""").find(normalized)
        return match?.value ?: normalized.take(80)
    }

    fun normalizeForCompare(input: String): String {
        if (input.isBlank()) return ""
        val decomposed = Normalizer.normalize(input, Normalizer.Form.NFD)
        val noDiacritics = decomposed
            .replace(Regex("""\p{InCombiningDiacriticalMarks}+"""), "")
            .replace('đ', 'd')
            .replace('Đ', 'd')
        return noDiacritics
            .lowercase(Locale.ROOT)
            .replace(Regex("""[^a-z0-9\s]"""), " ")
            .replace(Regex("""\s+"""), " ")
            .trim()
    }

    fun endsWithSentencePunctuation(text: String): Boolean {
        val trimmed = text.trimEnd()
        if (trimmed.isEmpty()) return false
        val last = trimmed.last()
        if (last in SENTENCE_END_CHARS) return true
        if (trimmed.length >= 2 && (last == ')' || last == '»' || last == '\'')) {
            return trimmed[trimmed.length - 2] in SENTENCE_END_CHARS
        }
        return false
    }

    // =========================================================================
    // INTERNAL: SWIPE BOUNDARY & TOP FILTER HELPERS
    // =========================================================================

    private data class FirstPageTopResult(
        val chapterTitle: String,
        val chapterKey: String,
        val remainingBlocks: List<WdeOcrBlock>
    )

    private fun trimPagesBeforeNextChapterBoundary(
        rawPages: List<WdeSwipeCapturePage>
    ): Pair<List<WdeSwipeCapturePage>, Boolean> {
        if (rawPages.size <= 1) return rawPages to false

        val firstPage = rawPages.first()
        val firstReadingRect = resolveReadingRect(firstPage)
        val firstSorted = firstPage.blocks
            .mapNotNull { b -> cleanOcrLineText(b.text).takeIf { it.isNotEmpty() }?.let { b.copy(text = it) } }
            .sortedWith(compareBy<WdeOcrBlock> { it.rect.top }.thenBy { it.rect.left })

        val firstAnchor = firstSorted.firstOrNull { blk ->
            blk.rect.top <= firstReadingRect.top + firstReadingRect.height * 0.65f &&
                CHAPTER_ANCHOR_REGEX.matches(blk.text) &&
                !isExplicitBottomNavPhrase(blk.text)
        }
        val currentChapterKey = firstAnchor?.let { buildChapterKey(it.text) }.orEmpty()

        for (i in 1 until rawPages.size) {
            if (isNextChapterBoundaryPage(rawPages[i], currentChapterKey)) {
                return rawPages.subList(0, i) to true
            }
        }
        return rawPages to false
    }

    private fun filterSwipeFirstPageTop(
        sorted: List<WdeOcrBlock>,
        readingRect: WdeOcrRect,
        headerCutY: Float,
        medianBodyHeight: Float,
        totalPages: Int
    ): FirstPageTopResult {
        if (sorted.isEmpty()) return FirstPageTopResult("", "", emptyList())

        val maxTopAnchorY = readingRect.top + readingRect.height * 0.65f
        val aboveHeaderBlocks = if (headerCutY > 0f) {
            sorted.filter { it.rect.bottom <= headerCutY + 0.5f }
        } else {
            emptyList()
        }

        // Bước 1: Kiểm tra vùng nằm trên headerCutY ở trang 1 TRƯỚC KHI CẮT
        val aboveAnchor = aboveHeaderBlocks.firstOrNull { blk ->
            CHAPTER_ANCHOR_REGEX.matches(blk.text) && !isExplicitBottomNavPhrase(blk.text)
        }

        val workingAfterHeaderCut = if (aboveAnchor != null) {
            // Khớp tiêu đề chương ngay trong vùng trên headerCutY -> giữ lại từ anchor trở xuống để tách tiêu đề
            sorted.filter { it.rect.bottom > aboveAnchor.rect.top + 0.5f }
        } else if (headerCutY > 0f) {
            // Vùng trên headerCutY KHÔNG khớp tiêu đề chương -> cắt bỏ
            sorted.filter { it.rect.bottom > headerCutY + 0.5f }
        } else if (totalPages <= 2) {
            // Fallback 1–2 trang: kiểm tra từng block sát đỉnh; nếu không khớp tiêu đề chương mà thỏa điều kiện header lặp thì bỏ
            val topBandLimit = readingRect.top + readingRect.height * 0.12f
            sorted.filter { blk ->
                val inTopBand = blk.rect.top <= topBandLimit
                if (!inTopBand) {
                    true
                } else if (CHAPTER_ANCHOR_REGEX.matches(blk.text) && !isExplicitBottomNavPhrase(blk.text)) {
                    true
                } else {
                    !isFallbackSmallTopHeader(blk, medianBodyHeight)
                }
            }
        } else {
            sorted
        }

        // Bước 2: Tìm mốc tiêu đề chương trên trang 1
        val anchorIdx = workingAfterHeaderCut.indexOfFirst { blk ->
            CHAPTER_ANCHOR_REGEX.matches(blk.text) &&
                !isExplicitBottomNavPhrase(blk.text) &&
                blk.rect.top <= maxTopAnchorY
        }

        if (anchorIdx < 0) {
            return FirstPageTopResult("", "", workingAfterHeaderCut)
        }

        val anchorBlock = workingAfterHeaderCut[anchorIdx]
        val titleHeight = anchorBlock.rect.height.coerceAtLeast(1f)
        val belowOrAtTitle = workingAfterHeaderCut
            .filter { it.rect.bottom > anchorBlock.rect.top + 0.5f }
            .toMutableList()
        val newAnchorIdx = belowOrAtTitle.indexOfFirst { it === anchorBlock }
            .takeIf { it >= 0 }
            ?: belowOrAtTitle.indexOfFirst { CHAPTER_ANCHOR_REGEX.matches(it.text) }

        if (newAnchorIdx < 0) {
            return FirstPageTopResult("", "", belowOrAtTitle)
        }

        val titleBlk = belowOrAtTitle[newAnchorIdx]
        val nextBlk = belowOrAtTitle.getOrNull(newAnchorIdx + 1)
        val verticalGap = if (nextBlk != null) nextBlk.rect.top - titleBlk.rect.bottom else Float.MAX_VALUE
        val shouldMergeSubtitle = nextBlk != null &&
            WdeOcrBlockNormalizer.isBareChapterHeading(titleBlk.text) &&
            verticalGap >= -titleHeight * 0.25f &&
            verticalGap <= 1.2f * titleHeight &&
            !CHAPTER_ANCHOR_REGEX.matches(nextBlk.text) &&
            nextBlk.text.length <= 80 &&
            !endsWithSentencePunctuation(nextBlk.text) &&
            !isExplicitBottomNavPhrase(nextBlk.text) &&
            !isPageFooterBlock(nextBlk, readingRect)

        val chapterTitle = if (shouldMergeSubtitle && nextBlk != null) {
            belowOrAtTitle.removeAt(newAnchorIdx + 1)
            belowOrAtTitle.removeAt(newAnchorIdx)
            joinChapterTitleAndSubtitle(titleBlk.text, nextBlk.text)
        } else {
            belowOrAtTitle.removeAt(newAnchorIdx)
            titleBlk.text
        }

        return FirstPageTopResult(
            chapterTitle = chapterTitle,
            chapterKey = buildChapterKey(chapterTitle),
            remainingBlocks = belowOrAtTitle
        )
    }

    private fun filterSwipeSubsequentPageTop(
        sorted: List<WdeOcrBlock>,
        readingRect: WdeOcrRect,
        headerCutY: Float,
        medianBodyHeight: Float,
        totalPages: Int,
        chapterKey: String,
        chapterTitle: String
    ): List<WdeOcrBlock> {
        val topBandLimit = readingRect.top + readingRect.height * 0.12f
        val normTitle = normalizeForCompare(chapterTitle)

        return sorted.filter { blk ->
            // Từ trang 2 trở đi: cắt mọi block có rect.bottom <= headerCutY
            if (headerCutY > 0f && blk.rect.bottom <= headerCutY + 0.5f) {
                return@filter false
            }
            // Fallback 1–2 trang (khi không xác định được headerCutY từ trang 2-3)
            if (headerCutY <= 0f && totalPages <= 2 && blk.rect.top <= topBandLimit) {
                if (isFallbackSmallTopHeader(blk, medianBodyHeight)) {
                    return@filter false
                }
            }
            // Khử tiêu đề chạy lặp lại cùng chương ngay sát đỉnh trang 2+
            if (blk.rect.top <= topBandLimit && !endsWithSentencePunctuation(blk.text)) {
                val n = normalizeForCompare(blk.text)
                if (n.isNotEmpty() && ((normTitle.isNotEmpty() && n == normTitle) ||
                        (chapterKey.isNotEmpty() && (n == chapterKey || buildChapterKey(blk.text) == chapterKey)))
                ) {
                    return@filter false
                }
            }
            true
        }
    }

    private fun isFallbackSmallTopHeader(
        blk: WdeOcrBlock,
        medianBodyHeight: Float
    ): Boolean {
        val text = blk.text.trim()
        if (text.isEmpty() || text.length > 45) return false
        if (endsWithSentencePunctuation(text)) return false
        if (medianBodyHeight <= 0f) return false
        return blk.rect.height < 0.9f * medianBodyHeight
    }

    private fun computeMedianBodyHeight(pages: List<WdeSwipeCapturePage>): Float {
        val bodyHeights = ArrayList<Float>(64)
        val fallbackHeights = ArrayList<Float>(64)

        for (page in pages) {
            val rect = resolveReadingRect(page)
            val topExclude = rect.top + rect.height * 0.12f
            val bottomExclude = rect.bottom - rect.height * 0.12f
            for (blk in page.blocks) {
                val h = blk.rect.height
                if (h <= 1f) continue
                fallbackHeights.add(h)
                if (blk.rect.top >= topExclude && blk.rect.bottom <= bottomExclude) {
                    bodyHeights.add(h)
                }
            }
        }

        val source = (if (bodyHeights.isNotEmpty()) bodyHeights else fallbackHeights).sorted()
        if (source.isEmpty()) return 24f
        return source[source.size / 2]
    }

    private fun resolveReadingRect(page: WdeSwipeCapturePage): WdeOcrRect {
        return if (page.readingRect.width > 0f && page.readingRect.height > 0f) {
            page.readingRect
        } else {
            WdeOcrRect(0f, 0f, page.viewportWidth.coerceAtLeast(1f), page.viewportHeight.coerceAtLeast(1f))
        }
    }

    // =========================================================================
    // INTERNAL: ROLL STICKY HEADER HELPERS
    // =========================================================================

    private fun detectFixedStickyTopHeaderCutoff(steps: List<WdeRollCaptureStep>): Float {
        if (steps.size < 2) return 0f
        val first = steps[0]
        val second = steps[1]
        if (first.viewportHeight <= 0f || second.viewportHeight <= 0f) return 0f
        val maxTopBandY = first.viewportHeight * 0.14f

        val topCandidates0 = first.blocks.filter {
            it.rect.bottom <= maxTopBandY && cleanOcrLineText(it.text).isNotEmpty()
        }
        val topCandidates1 = second.blocks.filter {
            it.rect.bottom <= maxTopBandY && cleanOcrLineText(it.text).isNotEmpty()
        }
        if (topCandidates0.isEmpty() || topCandidates1.isEmpty()) return 0f

        var stickyMaxBottom = 0f
        for (b0 in topCandidates0) {
            val n0 = normalizeForCompare(b0.text)
            if (n0.isEmpty()) continue
            val matchedInStep1 = topCandidates1.any { b1 ->
                abs(b0.rect.top - b1.rect.top) <= 14f &&
                    abs(b0.rect.bottom - b1.rect.bottom) <= 14f &&
                    (normalizeForCompare(b1.text) == n0 ||
                        computeTokenSimilarity(n0, normalizeForCompare(b1.text)) >= 0.85f)
            }
            if (matchedInStep1) {
                stickyMaxBottom = max(stickyMaxBottom, b0.rect.bottom)
            }
        }
        return stickyMaxBottom
    }

    private fun stripFixedStickyTopOnly(
        blocks: List<WdeOcrBlock>,
        viewportHeight: Float,
        stickyTopCutoffY: Float
    ): List<WdeOcrBlock> {
        val topChromeLimit = viewportHeight * 0.08f
        return blocks.filter { blk ->
            if (stickyTopCutoffY > 0f && blk.rect.bottom <= stickyTopCutoffY + 4f) {
                false
            } else if (
                stickyTopCutoffY <= 0f &&
                viewportHeight > 0f &&
                blk.rect.bottom <= topChromeLimit &&
                STICKY_TOP_CHROME_REGEX.matches(blk.text.trim())
            ) {
                false
            } else {
                true
            }
        }
    }

    // =========================================================================
    // INTERNAL: FOOTER & BOTTOM NAVIGATION EXTRACTION (SHARED BY ROLL & SWIPE)
    // =========================================================================

    private fun stripBottomFooterBlocks(
        blocks: List<WdeOcrBlock>,
        readingRect: WdeOcrRect
    ): List<WdeOcrBlock> {
        if (blocks.isEmpty()) return blocks
        return blocks.filterNot { isPageFooterBlock(it, readingRect) }
    }

    private fun isPageFooterBlock(block: WdeOcrBlock, readingRect: WdeOcrRect): Boolean {
        val text = block.text.trim()
        if (text.isEmpty() || text.length > 28) return false
        val inBottomBand = readingRect.height <= 0f ||
            block.rect.top >= readingRect.bottom - readingRect.height * 0.14f
        if (!inBottomBand) return false
        return PAGE_FOOTER_REGEX.matches(text)
    }

    private fun extractAndTrimBottomNav(
        blocks: List<WdeOcrBlock>,
        readingRect: WdeOcrRect,
        viewportWidth: Float,
        viewportHeight: Float,
        bottomScrollY: Int,
        lastPageIndex: Int,
        medianBodyHeightOverride: Float? = null
    ): Pair<List<WdeOcrBlock>, NextChapterTrigger.ClickPoint?> {
        if (blocks.isEmpty()) return blocks to null

        val typicalLineHeight = medianBodyHeightOverride?.coerceAtLeast(1f)
            ?: computeTypicalLineHeight(blocks)
        val removedIndices = LinkedHashSet<Int>()

        val lastIdx = blocks.lastIndex
        val minInspectIdx = max(0, lastIdx - 3)
        var inspectedRows = 0
        var idx = lastIdx

        while (idx >= minInspectIdx && inspectedRows < 2) {
            val candidate = blocks[idx]
            val prevBlock = findBlockStrictlyAbove(blocks, idx)
            val matchesKeyword = isExplicitBottomNavPhrase(candidate.text)
            val matchesCenteredDetachedShort = isCenteredShortDetachedBottomNav(
                block = candidate,
                prevBlockAbove = prevBlock,
                readingRect = readingRect,
                typicalLineHeight = typicalLineHeight
            )
            val sameRowAsRemoved = removedIndices.any { remIdx ->
                val rem = blocks[remIdx]
                abs(rem.rect.centerY - candidate.rect.centerY) <= typicalLineHeight * 0.65f
            }

            if (matchesKeyword ||
                matchesCenteredDetachedShort ||
                (sameRowAsRemoved && candidate.text.length <= 35 && !endsWithSentencePunctuation(candidate.text))
            ) {
                removedIndices.add(idx)
                if (!sameRowAsRemoved) {
                    inspectedRows++
                }
                idx--
            } else {
                break
            }
        }

        if (removedIndices.isEmpty()) {
            return blocks to null
        }

        // Trích xuất tọa độ bấm chuyển chương TRƯỚC khi xóa chữ của cụm điều hướng khỏi nội dung EPUB
        val navBlocks = removedIndices.sorted().map { blocks[it] }
        val chosenButton = navBlocks.firstOrNull { isNextChapterActionPhrase(it.text) }
            ?: navBlocks.firstOrNull { !isNonNextUiOnlyPhrase(it.text) }

        val safeVpW = viewportWidth.coerceAtLeast(readingRect.right).coerceAtLeast(1f)
        val safeVpH = viewportHeight.coerceAtLeast(readingRect.bottom).coerceAtLeast(1f)

        val clickPoint = chosenButton?.let { btn ->
            NextChapterTrigger.ClickPoint(
                x = btn.rect.centerX,
                y = btn.rect.centerY,
                bottomScrollY = bottomScrollY,
                lastPageIndex = lastPageIndex,
                relX = (btn.rect.centerX / safeVpW).coerceIn(0.05f, 0.95f),
                relY = (btn.rect.centerY / safeVpH).coerceIn(0.05f, 0.95f),
                labelText = btn.text
            )
        }

        val kept = blocks.filterIndexed { i, _ -> i !in removedIndices }
        return kept to clickPoint
    }

    private fun findBlockStrictlyAbove(blocks: List<WdeOcrBlock>, idx: Int): WdeOcrBlock? {
        val target = blocks[idx]
        for (i in idx - 1 downTo 0) {
            val prev = blocks[i]
            if (prev.rect.bottom <= target.rect.top + 4f) {
                return prev
            }
        }
        return blocks.getOrNull(idx - 1)
    }

    private fun isCenteredShortDetachedBottomNav(
        block: WdeOcrBlock,
        prevBlockAbove: WdeOcrBlock?,
        readingRect: WdeOcrRect,
        typicalLineHeight: Float
    ): Boolean {
        val text = block.text.trim()
        if (text.isEmpty() || text.length > 35) return false
        if (endsWithSentencePunctuation(text)) return false
        if (readingRect.width <= 0f) return false

        val centerDelta = abs(block.rect.centerX - readingRect.centerX)
        val isCentered = centerDelta <= readingRect.width * 0.16f
        if (!isCentered) return false

        if (prevBlockAbove == null) return false
        val verticalGap = block.rect.top - prevBlockAbove.rect.bottom
        val refLineHeight = typicalLineHeight.coerceAtLeast(block.rect.height).coerceAtLeast(1f)
        return verticalGap >= 1.8f * refLineHeight
    }

    private fun computeTypicalLineHeight(blocks: List<WdeOcrBlock>): Float {
        val heights = blocks.map { it.rect.height }.filter { it > 1f }.sorted()
        if (heights.isEmpty()) return 24f
        return heights[heights.size / 2]
    }

    private fun isNextChapterActionPhrase(text: String): Boolean {
        val low = text.lowercase(Locale.ROOT)
        return NEXT_CHAPTER_PHRASES.any { low.contains(it) }
    }

    private fun isNonNextUiOnlyPhrase(text: String): Boolean {
        val low = text.lowercase(Locale.ROOT)
        return BOTTOM_UI_ONLY_PHRASES.any { low.contains(it) }
    }

    private fun isExplicitBottomNavPhrase(text: String): Boolean {
        val low = text.lowercase(Locale.ROOT)
        return ALL_BOTTOM_NAV_PHRASES.any { low.contains(it) }
    }

    // =========================================================================
    // INTERNAL: GHÉP ĐOẠN CHUẨN EPUB (KHÔNG GỘP ĐOẠN NGẮN, KHÔNG TÁCH CÂU)
    // =========================================================================

    private fun assembleEpubParagraphs(
        perStepOrPageLines: List<List<String>>,
        chapterTitle: String = "",
        chapterKey: String = ""
    ): List<String> {
        if (perStepOrPageLines.isEmpty()) return emptyList()

        // Bước 1: Khử trùng dòng gối đầu giữa các nhịp cuộn / trang liên tiếp
        val dedupedLines = ArrayList<String>(perStepOrPageLines.sumOf { it.size })
        dedupedLines.addAll(perStepOrPageLines.first())

        for (i in 1 until perStepOrPageLines.size) {
            val nextLines = perStepOrPageLines[i]
            if (nextLines.isEmpty()) continue

            val overlapCount = findLineOverlapCount(dedupedLines, nextLines)
            val remaining = if (overlapCount > 0) nextLines.drop(overlapCount) else nextLines
            dedupedLines.addAll(remaining)
        }

        if (dedupedLines.isEmpty()) return emptyList()

        // Khử dòng mở đầu trùng tiêu đề chương TRƯỚC khi nối dòng (tránh tiêu đề không dấu chấm bị dính vào đoạn 1)
        val sanitizedLines = stripLeadingDuplicateTitle(
            paragraphs = dedupedLines,
            chapterTitle = chapterTitle,
            chapterKey = chapterKey
        )
        if (sanitizedLines.isEmpty()) return emptyList()

        // Bước 2: Nối dòng trước với dòng kế tiếp bằng 1 khoảng trắng CHỈ KHI
        // dòng trước CHƯA kết thúc bằng (. ! ? … " ”).
        // Không gộp nhiều đoạn ngắn đã kết câu và KHÔNG tách vụn theo câu!
        val paragraphs = ArrayList<String>(sanitizedLines.size)
        for (rawLine in sanitizedLines) {
            val line = rawLine.trim()
            if (line.isEmpty()) continue
            if (paragraphs.isEmpty()) {
                paragraphs.add(line)
                continue
            }
            val prev = paragraphs.last()
            if (!endsWithSentencePunctuation(prev)) {
                paragraphs[paragraphs.lastIndex] = "${prev.trimEnd()} ${line.trimStart()}"
            } else {
                paragraphs.add(line)
            }
        }
        return paragraphs
    }

    private fun findLineOverlapCount(prev: List<String>, next: List<String>): Int {
        if (prev.isEmpty() || next.isEmpty()) return 0
        val maxWindow = min(min(prev.size, next.size), 6)

        for (len in maxWindow downTo 2) {
            var allMatch = true
            for (k in 0 until len) {
                val a = prev[prev.size - len + k]
                val b = next[k]
                if (!areOcrLinesEquivalent(a, b)) {
                    allMatch = false
                    break
                }
            }
            if (allMatch) return len
        }

        if (areOcrLinesEquivalent(prev.last(), next.first())) {
            return 1
        }

        val searchTail = min(prev.size, 4)
        for (backOffset in 2..searchTail) {
            val prevIdx = prev.size - backOffset
            if (areOcrLinesEquivalent(prev[prevIdx], next.first())) {
                var matched = 1
                while (matched < backOffset && matched < next.size &&
                    areOcrLinesEquivalent(prev[prevIdx + matched], next[matched])
                ) {
                    matched++
                }
                if (matched == backOffset) return matched
            }
        }

        return 0
    }

    private fun areOcrLinesEquivalent(a: String, b: String): Boolean {
        val na = normalizeForCompare(a)
        val nb = normalizeForCompare(b)
        if (na.isEmpty() || nb.isEmpty()) return false
        if (na == nb) return true
        if (na.length >= 12 && nb.length >= 12 && (na.contains(nb) || nb.contains(na))) {
            val minLen = min(na.length, nb.length).toFloat()
            val maxLen = max(na.length, nb.length).toFloat()
            if (minLen / maxLen >= 0.80f) return true
        }
        return computeTokenSimilarity(na, nb) >= 0.85f
    }

    private fun joinChapterTitleAndSubtitle(title: String, subtitle: String): String {
        val t = title.trim()
        val s = subtitle.trim()
        if (s.isEmpty()) return t
        val lastChar = t.lastOrNull()
        return if (lastChar != null && lastChar in setOf(':', '.', '-', '–', '—')) {
            "$t $s"
        } else {
            "$t: $s"
        }
    }

    private fun cleanOcrLineText(raw: String): String {
        return raw.replace('\u00A0', ' ')
            .replace(Regex("""[ \t\r\n]+"""), " ")
            .trim()
    }

    private fun computeTokenSimilarity(a: String, b: String): Float {
        if (a == b) return 1f
        val tokensA = a.split(' ').filter { it.isNotEmpty() }.toSet()
        val tokensB = b.split(' ').filter { it.isNotEmpty() }.toSet()
        if (tokensA.isEmpty() || tokensB.isEmpty()) return 0f
        val inter = tokensA.intersect(tokensB).size
        val union = tokensA.union(tokensB).size
        return if (union == 0) 0f else inter.toFloat() / union.toFloat()
    }
}
