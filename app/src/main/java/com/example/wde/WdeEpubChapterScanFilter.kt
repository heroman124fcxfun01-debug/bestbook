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
 * và ghép đoạn theo tọa độ hình học chuẩn XHTML/EPUB (không tách vụn câu như TTS).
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
 * - Bỏ rác: tiêu đề lặp trên cùng, dòng sát đỉnh trùng tên sách trên MỌI trang (kể cả 1–2 trang),
 *   rác UI phía trên chương, chân trang số trang / % / "Trang cuối của chương · x%",
 *   và cụm "Ấn để sang trang/chương" ở vùng đáy MỌI trang (lưu tọa độ `ClickPoint` trước khi xóa).
 * - Khử trùng tách riêng theo chế độ:
 *   * Swipe: KHÔNG chạy overlap dòng giữa các trang, chỉ bỏ trang chụp trùng hoàn toàn.
 *   * Roll : khử trùng theo vị trí tuyệt đối `(scrollY + rect.top)`, giữ nguyên câu trùng chữ ở vị trí khác.
 * - Chia đoạn theo tọa độ (`WdeOcrRect`): chỉ ngắt đoạn mới khi khoảng cách dọc lớn hơn rõ rệt,
 *   dòng sau thụt đầu dòng, dòng sau mở lời thoại, hoặc dòng trước kết thúc câu và ngắn hơn hẳn bề rộng cột đọc;
 *   tự động nối câu bị cắt giữa 2 trang.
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
        "ấn để sang chương",
        "chạm để sang trang",
        "chạm để sang chương",
        "nhấn để sang trang",
        "nhấn để sang chương",
        "bấm để sang trang",
        "bấm để sang chương",
        "chạm để chuyển",
        "chương kế",
        "tiếp theo",
        "next chapter",
        "chap sau",
        "trang sau"
    )

    private val TAP_TO_TURN_NORM_PHRASES = listOf(
        "an de sang trang",
        "an de sang chuong",
        "cham de sang trang",
        "cham de sang chuong",
        "nhan de sang trang",
        "nhan de sang chuong",
        "bam de sang trang",
        "bam de sang chuong",
        "cham de chuyen trang",
        "cham de chuyen chuong",
        "cham de chuyen",
        "an de chuyen trang",
        "an de chuyen chuong"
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

    private val LAST_PAGE_OF_CHAPTER_NORM_REGEX = Regex(
        """^trang\s+cuoi(\s+cua)?\s+chuong(\s+\d{1,4}(\s+\d{1,4})?)?$"""
    )

    private data class PositionedOcrLine(
        val text: String,
        val rect: WdeOcrRect,
        val containerIndex: Int,
        val scrollY: Int,
        val readingRect: WdeOcrRect
    )

    // =========================================================================
    // (A) CHẾ ĐỘ CUỘN XUỐNG TÌM NÚT CHƯƠNG SAU (ROLL)
    // =========================================================================

    private fun findOriginalRollNextButton(steps: List<WdeRollCaptureStep>): NextChapterTrigger.ClickPoint? {
        val step = steps.lastOrNull() ?: return null
        val readingRect = WdeOcrRect(0f, 0f, step.viewportWidth.coerceAtLeast(1f), step.viewportHeight.coerceAtLeast(1f))
        val sorted = step.blocks
            .mapNotNull { blk ->
                val cleaned = cleanOcrLineText(blk.text)
                if (cleaned.isEmpty()) null else blk.copy(text = cleaned)
            }
            .sortedWith(compareBy<WdeOcrBlock> { it.rect.top }.thenBy { it.rect.left })
        if (sorted.isEmpty()) return null
        return extractAndTrimBottomNav(
            blocks = stripBottomFooterBlocks(sorted, readingRect),
            readingRect = readingRect,
            viewportWidth = step.viewportWidth,
            viewportHeight = step.viewportHeight,
            bottomScrollY = step.scrollY,
            lastPageIndex = 0,
            strictLabel = false
        ).second
    }

    fun filterRollChapter(
        steps: List<WdeRollCaptureStep>,
        fallbackTitle: String = "",
        fixedStickyHeaderHeight: Float? = null,
        bookTitle: String = ""
    ): ChapterScanResult {
        // Nút sang chương tìm trên chữ GỐC theo đúng cách cũ, để việc lọc chữ không làm mất nút
        val originalTrigger = findOriginalRollNextButton(steps)
        @Suppress("NAME_SHADOWING")
        val steps = WdeRepeatedChromeFilter.clean(steps.map { it.blocks }, steps.map { it.viewportHeight })
            .mapIndexed { i, blocks -> steps[i].copy(blocks = blocks) }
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
        val normBookTitle = normalizeForCompare(bookTitle)
        val perStepPositioned = ArrayList<List<PositionedOcrLine>>(steps.size)

        var detectedChapterTitle = ""
        var detectedChapterKey = ""
        var savedClickPoint: NextChapterTrigger.ClickPoint? = null
        val finalStepIndex = steps.lastIndex

        for ((stepIndex, step) in steps.withIndex()) {
            val readingRect = WdeOcrRect(0f, 0f, step.viewportWidth.coerceAtLeast(1f), step.viewportHeight.coerceAtLeast(1f))
            val sorted = step.blocks
                .mapNotNull { blk ->
                    val cleaned = cleanOcrLineText(blk.text)
                    if (cleaned.isEmpty()) null else blk.copy(text = cleaned)
                }
                .sortedWith(compareBy<WdeOcrBlock> { it.rect.top }.thenBy { it.rect.left })

            if (sorted.isEmpty()) continue
            var working = sorted

            // 1. LỌC PHẦN TRÊN (bỏ tên sách sát đỉnh trên MỌI nhịp + mốc tiêu đề chương ở nhịp 0)
            working = stripTopBookTitleBlocks(working, readingRect, normBookTitle)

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
                            !isPageFooterBlock(nextBlk, readingRect)

                        if (shouldMergeSubtitle && nextBlk != null) {
                            detectedChapterTitle = joinChapterTitleAndSubtitle(titleBlk.text, nextBlk.text)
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
                    working = stripFixedStickyTopOnly(working, step.viewportHeight, stickyHeaderHeight)
                }
            } else {
                working = stripFixedStickyTopOnly(working, step.viewportHeight, stickyHeaderHeight)
            }

            // 2. BỎ FOOTER SỐ TRANG / % / "Trang cuối của chương · x%" Ở MỌI NHỊP
            working = stripBottomFooterBlocks(working, readingRect)

            // 3. LỌC "Ấn để sang trang/chương" Ở VÙNG ĐÁY MỌI NHỊP (VẪN LƯU TỌA ĐỘ NÚT TRƯỚC KHI XÓA)
            if (working.isNotEmpty()) {
                val (afterTapFilter, stepTapClick) = extractAndTrimBottomTapPromptBlocks(
                    blocks = working,
                    readingRect = readingRect,
                    viewportWidth = step.viewportWidth,
                    viewportHeight = step.viewportHeight,
                    bottomScrollY = step.scrollY,
                    lastPageIndex = 0
                )
                if (stepTapClick != null) {
                    savedClickPoint = stepTapClick
                }
                working = afterTapFilter
            }

            // 4. LỌC CỤM ĐIỀU HƯỚNG CUỐI CHƯƠNG ĐẦY ĐỦ Ở NHỊP CHẠM ĐÁY
            if (stepIndex == finalStepIndex && working.isNotEmpty()) {
                val (trimmedBlocks, clickPoint) = extractAndTrimBottomNav(
                    blocks = working,
                    readingRect = readingRect,
                    viewportWidth = step.viewportWidth,
                    viewportHeight = step.viewportHeight,
                    bottomScrollY = step.scrollY,
                    lastPageIndex = 0
                )
                if (clickPoint != null) {
                    savedClickPoint = clickPoint
                }
                working = trimmedBlocks
            }

            val positioned = working
                .filter { it.text.isNotBlank() }
                .map { blk ->
                    PositionedOcrLine(
                        text = blk.text,
                        rect = blk.rect,
                        containerIndex = stepIndex,
                        scrollY = step.scrollY,
                        readingRect = readingRect
                    )
                }
            if (positioned.isNotEmpty()) {
                perStepPositioned.add(positioned)
            }
        }

        val resolvedTitle = detectedChapterTitle.ifBlank { fallbackTitle.trim() }
        val resolvedKey = detectedChapterKey.ifBlank { buildChapterKey(resolvedTitle) }
        val dedupedRollLines = deduplicateRollStepsByPosition(perStepPositioned)
        val joinedParagraphs = assembleEpubParagraphs(
            lines = dedupedRollLines,
            isRollMode = true,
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
            nextTrigger = originalTrigger ?: savedClickPoint ?: NextChapterTrigger.HorizontalSwipe
        )
    }

    // =========================================================================
    // (B) CHẾ ĐỘ VUỐT SANG TRANG (SWIPE)
    // =========================================================================

    fun filterSwipeChapter(
        rawPages: List<WdeSwipeCapturePage>,
        headerCutCache: WdeSwipeHeaderCutCache? = null,
        cacheKey: WdeHeaderCutCacheKey? = null,
        fallbackTitle: String = "",
        bookTitle: String = ""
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

        @Suppress("NAME_SHADOWING")
        val rawPages = WdeRepeatedChromeFilter.clean(rawPages.map { it.blocks }, rawPages.map { it.viewportHeight })
            .mapIndexed { i, blocks -> rawPages[i].copy(blocks = blocks) }

        // Bước 0: Cắt ranh giới nếu danh sách trang có chạm sang đầu chương kế tiếp (ví dụ "Chương 6")
        val (boundedPages, hitNextBoundary) = trimPagesBeforeNextChapterBoundary(rawPages)
        if (boundedPages.isEmpty()) {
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

        // Khử trang bị chụp trùng hoàn toàn TRƯỚC khi tính headerCutY giữa trang 2 và trang 3
        // để tránh 2 ảnh chụp trùng của cùng 1 trang bị hiểu nhầm là header lặp ở đỉnh trang!
        val pages = dropExactDuplicateRawSwipePages(boundedPages)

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

        val normBookTitle = normalizeForCompare(bookTitle)
        val perPagePositioned = ArrayList<List<PositionedOcrLine>>(pages.size)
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

            // 1. LỌC PHẦN TRÊN THEO TỪNG TRANG (bao gồm bỏ dòng sát đỉnh trùng tên sách ở MỌI trang kể cả 1–2 trang)
            if (pagePos == 0) {
                val topResult = filterSwipeFirstPageTop(
                    sorted = working,
                    readingRect = readingRect,
                    headerCutY = effectiveHeaderCutY,
                    medianBodyHeight = medianBodyHeight,
                    totalPages = pages.size,
                    normBookTitle = normBookTitle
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
                    chapterTitle = detectedChapterTitle,
                    normBookTitle = normBookTitle
                )
            }

            // 2. BỎ FOOTER SỐ TRANG / % / `12/30` / "Trang cuối của chương · x%" Ở MỌI TRANG
            working = stripBottomFooterBlocks(working, readingRect)

            // 3. LỌC "Ấn để sang trang/chương" Ở VÙNG ĐÁY MỌI TRANG (LƯU TỌA ĐỘ NÚT TRƯỚC KHI XÓA)
            if (working.isNotEmpty()) {
                val (afterTapFilter, pageTapClick) = extractAndTrimBottomTapPromptBlocks(
                    blocks = working,
                    readingRect = readingRect,
                    viewportWidth = page.viewportWidth.coerceAtLeast(readingRect.right),
                    viewportHeight = page.viewportHeight.coerceAtLeast(readingRect.bottom),
                    bottomScrollY = 0,
                    lastPageIndex = page.pageIndex
                )
                if (pageTapClick != null) {
                    savedClickPoint = pageTapClick
                }
                working = afterTapFilter
            }

            // 4. LỌC DÒNG ĐIỀU HƯỚNG CUỐI CHƯƠNG ĐẦY ĐỦ Ở TRANG CUỐI & LƯU TỌA ĐỘ TRƯỚC KHI XÓA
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
                if (clickPoint != null) {
                    savedClickPoint = clickPoint
                }
                working = trimmedBlocks
            }

            val positioned = working
                .filter { it.text.isNotBlank() }
                .map { blk ->
                    PositionedOcrLine(
                        text = blk.text,
                        rect = blk.rect,
                        containerIndex = pagePos,
                        scrollY = 0,
                        readingRect = readingRect
                    )
                }
            if (positioned.isNotEmpty()) {
                perPagePositioned.add(positioned)
            }
        }

        val resolvedTitle = detectedChapterTitle.ifBlank { fallbackTitle.trim() }
        val resolvedKey = detectedChapterKey.ifBlank { buildChapterKey(resolvedTitle) }
        // Chế độ lướt ngang: KHÔNG chạy findLineOverlapCount giữa các trang; chỉ bỏ trang chụp trùng hoàn toàn!
        val dedupedSwipeLines = deduplicateSwipePagesExactOnly(perPagePositioned)
        val joinedParagraphs = assembleEpubParagraphs(
            lines = dedupedSwipeLines,
            isRollMode = false,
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
     * Nhận diện dòng chân trang báo kết thúc chương dạng `"Trang cuối của chương · x%"` (chấp nhận OCR mất dấu).
     */
    fun isLastPageOfChapterMarker(text: String): Boolean {
        val trimmed = text.trim()
        if (trimmed.isEmpty() || trimmed.length > 64) return false
        val norm = normalizeForCompare(trimmed)
        return LAST_PAGE_OF_CHAPTER_NORM_REGEX.matches(norm)
    }

    /**
     * Kiểm tra trang vuốt ngang hiện tại có hiển thị `"Trang cuối của chương · x%"` ở vùng đáy không.
     * Khi gặp dòng này ở chế độ lướt ngang -> coi như hết chương, dừng lật trong chương để bước chuyển chương
     * sau đó chỉ lật tiếp đúng 1 lần sang đầu chương kế tiếp.
     */
    fun hasLastPageOfChapterMarker(page: WdeSwipeCapturePage): Boolean {
        val readingRect = resolveReadingRect(page)
        val bottomBandTop = readingRect.bottom - readingRect.height * 0.22f
        return page.blocks.any { blk ->
            val inBottom = readingRect.height <= 0f || blk.rect.top >= bottomBandTop
            inBottom && isLastPageOfChapterMarker(blk.text)
        }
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
        val topBandLimit = readingRect.top + readingRect.height * 0.08f
        val medianH = computeTypicalLineHeight(sorted)
        val isLikelySmallRunningHeader = anchor.rect.top <= topBandLimit && anchor.rect.height < medianH * 0.9f
        return !isLikelySmallRunningHeader
    }

    // =========================================================================
    // CHỐNG LẶP TIÊU ĐỀ KHI ĐÓNG GÓI EPUB (Dùng chung với WdeEpubBuilder)
    // =========================================================================

    fun stripLeadingDuplicateTitle(
        paragraphs: List<String>,
        chapterTitle: String,
        chapterKey: String = buildChapterKey(chapterTitle)
    ): List<String> {
        val dropCount = countLeadingDuplicateTitleLines(paragraphs, chapterTitle, chapterKey)
        return if (dropCount == 0) paragraphs else paragraphs.drop(dropCount)
    }

    private fun countLeadingDuplicateTitleLines(
        lines: List<String>,
        chapterTitle: String,
        chapterKey: String = buildChapterKey(chapterTitle)
    ): Int {
        if (lines.isEmpty()) return 0
        val normTitle = normalizeForCompare(chapterTitle)
        val normKey = normalizeForCompare(chapterKey.ifBlank { buildChapterKey(chapterTitle) })
        if (normTitle.isEmpty() && normKey.isEmpty()) return 0

        var startIdx = 0
        while (startIdx < lines.size) {
            val candidate = lines[startIdx].trim()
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
        return startIdx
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
    // INTERNAL: TOP BOOK TITLE & SWIPE BOUNDARY / TOP FILTER HELPERS
    // =========================================================================

    private fun stripTopBookTitleBlocks(
        blocks: List<WdeOcrBlock>,
        readingRect: WdeOcrRect,
        normBookTitle: String
    ): List<WdeOcrBlock> {
        if (normBookTitle.length < 2 || blocks.isEmpty()) return blocks
        return blocks.filterNot { isTopEdgeBookTitleMatch(it, readingRect, normBookTitle) }
    }

    private fun isTopEdgeBookTitleMatch(
        block: WdeOcrBlock,
        readingRect: WdeOcrRect,
        normBookTitle: String
    ): Boolean {
        if (normBookTitle.length < 2) return false
        val inTopBand = readingRect.height <= 0f ||
            block.rect.top <= readingRect.top + readingRect.height * 0.14f
        if (!inTopBand) return false
        if (CHAPTER_ANCHOR_REGEX.matches(block.text)) return false
        if (endsWithSentencePunctuation(block.text)) return false

        val normBlock = normalizeForCompare(block.text)
        if (normBlock.length < 2) return false
        if (normBlock == normBookTitle) return true

        val minLen = min(normBlock.length, normBookTitle.length)
        val maxLen = max(normBlock.length, normBookTitle.length)
        if (minLen >= 6 && minLen.toFloat() / maxLen.toFloat() >= 0.55f) {
            if (normBookTitle.startsWith(normBlock) || normBlock.startsWith(normBookTitle)) {
                return true
            }
            if (computeTokenSimilarity(normBlock, normBookTitle) >= 0.85f) {
                return true
            }
        }
        return false
    }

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
        totalPages: Int,
        normBookTitle: String
    ): FirstPageTopResult {
        if (sorted.isEmpty()) return FirstPageTopResult("", "", emptyList())

        // Luôn bỏ dòng sát đỉnh trùng tên sách ở trang 1 (kể cả chương chỉ có 1–2 trang)
        val withoutTopBookTitle = stripTopBookTitleBlocks(sorted, readingRect, normBookTitle)
        if (withoutTopBookTitle.isEmpty()) return FirstPageTopResult("", "", emptyList())

        val maxTopAnchorY = readingRect.top + readingRect.height * 0.65f
        val aboveHeaderBlocks = if (headerCutY > 0f) {
            withoutTopBookTitle.filter { it.rect.bottom <= headerCutY + 0.5f }
        } else {
            emptyList()
        }

        // Bước 1: Kiểm tra vùng nằm trên headerCutY ở trang 1 TRƯỚC KHI CẮT
        val aboveAnchor = aboveHeaderBlocks.firstOrNull { blk ->
            CHAPTER_ANCHOR_REGEX.matches(blk.text) && !isExplicitBottomNavPhrase(blk.text)
        }

        val workingAfterHeaderCut = if (aboveAnchor != null) {
            withoutTopBookTitle.filter { it.rect.bottom > aboveAnchor.rect.top + 0.5f }
        } else if (headerCutY > 0f) {
            withoutTopBookTitle.filter { it.rect.bottom > headerCutY + 0.5f }
        } else if (totalPages <= 2) {
            val topBandLimit = readingRect.top + readingRect.height * 0.12f
            withoutTopBookTitle.filter { blk ->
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
            withoutTopBookTitle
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
        chapterTitle: String,
        normBookTitle: String
    ): List<WdeOcrBlock> {
        val topBandLimit = readingRect.top + readingRect.height * 0.12f
        val normTitle = normalizeForCompare(chapterTitle)

        return sorted.filter { blk ->
            // Luôn bỏ dòng sát đỉnh trùng tên sách ở MỌI trang (kể cả chương chỉ có 1–2 trang)
            if (isTopEdgeBookTitleMatch(blk, readingRect, normBookTitle)) {
                return@filter false
            }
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
        if (text.isEmpty()) return false
        val inLastChapterFooterBand = readingRect.height <= 0f ||
            block.rect.top >= readingRect.bottom - readingRect.height * 0.22f
        if (inLastChapterFooterBand && isLastPageOfChapterMarker(text)) {
            return true
        }
        if (text.length > 28) return false
        val inBottomBand = readingRect.height <= 0f ||
            block.rect.top >= readingRect.bottom - readingRect.height * 0.14f
        if (!inBottomBand) return false
        return PAGE_FOOTER_REGEX.matches(text)
    }

    /**
     * Lọc cụm `"Ấn để sang trang/chương"` (và các biến thể chạm/nhấn/bấm) ở vùng đáy MỌI trang/nhịp,
     * đồng thời lưu tọa độ nút (`ClickPoint`) TRƯỚC khi xóa khỏi danh sách khối.
     */
    private fun extractAndTrimBottomTapPromptBlocks(
        blocks: List<WdeOcrBlock>,
        readingRect: WdeOcrRect,
        viewportWidth: Float,
        viewportHeight: Float,
        bottomScrollY: Int,
        lastPageIndex: Int
    ): Pair<List<WdeOcrBlock>, NextChapterTrigger.ClickPoint?> {
        if (blocks.isEmpty()) return blocks to null
        val bottomBandTop = readingRect.bottom - readingRect.height * 0.18f
        var capturedClick: NextChapterTrigger.ClickPoint? = null
        val kept = ArrayList<WdeOcrBlock>(blocks.size)

        val safeVpW = viewportWidth.coerceAtLeast(readingRect.right).coerceAtLeast(1f)
        val safeVpH = viewportHeight.coerceAtLeast(readingRect.bottom).coerceAtLeast(1f)

        for (blk in blocks) {
            val inBottomBand = readingRect.height <= 0f || blk.rect.top >= bottomBandTop
            if (inBottomBand && isBottomTapToTurnPrompt(blk.text)) {
                capturedClick = NextChapterTrigger.ClickPoint(
                    x = blk.rect.centerX,
                    y = blk.rect.centerY,
                    bottomScrollY = bottomScrollY,
                    lastPageIndex = lastPageIndex,
                    relX = (blk.rect.centerX / safeVpW).coerceIn(0.05f, 0.95f),
                    relY = (blk.rect.centerY / safeVpH).coerceIn(0.05f, 0.95f),
                    labelText = blk.text
                )
            } else {
                kept.add(blk)
            }
        }
        return kept to capturedClick
    }

    private fun isBottomTapToTurnPrompt(text: String): Boolean {
        val trimmed = text.trim()
        if (trimmed.isEmpty() || trimmed.length > 52) return false
        if (endsWithSentencePunctuation(trimmed)) return false
        val norm = normalizeForCompare(trimmed)
        if (norm.isEmpty()) return false
        return TAP_TO_TURN_NORM_PHRASES.any { norm.contains(it) }
    }

    private fun extractAndTrimBottomNav(
        blocks: List<WdeOcrBlock>,
        readingRect: WdeOcrRect,
        viewportWidth: Float,
        viewportHeight: Float,
        bottomScrollY: Int,
        lastPageIndex: Int,
        medianBodyHeightOverride: Float? = null,
        strictLabel: Boolean = true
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
            val isLikelyNavButtonText = !strictLabel ||
                (candidate.text.length <= 42 && !endsWithSentencePunctuation(candidate.text))
            val matchesKeyword = isLikelyNavButtonText && isExplicitBottomNavPhrase(candidate.text)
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
        if (isBottomTapToTurnPrompt(text)) return true
        val low = text.lowercase(Locale.ROOT)
        return NEXT_CHAPTER_PHRASES.any { low.contains(it) }
    }

    private fun isNonNextUiOnlyPhrase(text: String): Boolean {
        val low = text.lowercase(Locale.ROOT)
        return BOTTOM_UI_ONLY_PHRASES.any { low.contains(it) }
    }

    private fun isExplicitBottomNavPhrase(text: String): Boolean {
        if (isBottomTapToTurnPrompt(text)) return true
        val low = text.lowercase(Locale.ROOT)
        return ALL_BOTTOM_NAV_PHRASES.any { low.contains(it) }
    }

    // =========================================================================
    // INTERNAL: KHỬ TRÙNG TÁCH RIÊNG CHO SWIPE & ROLL
    // =========================================================================

    /**
     * Khử trang bị chụp trùng hoàn toàn ở tầng raw pages trước khi so khớp `headerCutY`
     * (chỉ loại trang có toàn bộ các dòng chữ chuẩn hóa khớp 100% với trang liền trước).
     */
    private fun dropExactDuplicateRawSwipePages(
        pages: List<WdeSwipeCapturePage>
    ): List<WdeSwipeCapturePage> {
        if (pages.size <= 1) return pages
        val kept = ArrayList<WdeSwipeCapturePage>(pages.size)
        var prevNormalizedLines: List<String>? = null

        for (page in pages) {
            val curNormalizedLines = page.blocks
                .mapNotNull { blk -> cleanOcrLineText(blk.text).takeIf { it.isNotEmpty() } }
            val isExactDup = prevNormalizedLines != null &&
                prevNormalizedLines.size == curNormalizedLines.size &&
                curNormalizedLines.isNotEmpty() &&
                prevNormalizedLines.indices.all { i ->
                    areOcrLinesEquivalent(prevNormalizedLines[i], curNormalizedLines[i])
                }
            if (isExactDup) continue
            kept.add(page)
            prevNormalizedLines = curNormalizedLines
        }
        return kept
    }

    /**
     * Lướt ngang (Swipe): KHÔNG chạy `findLineOverlapCount` giữa các trang.
     * Chỉ bỏ trang bị chụp trùng hoàn toàn so với trang liền trước.
     */
    private fun deduplicateSwipePagesExactOnly(
        perPageLines: List<List<PositionedOcrLine>>
    ): List<PositionedOcrLine> {
        if (perPageLines.isEmpty()) return emptyList()
        val result = ArrayList<PositionedOcrLine>(perPageLines.sumOf { it.size })
        var prevPage: List<PositionedOcrLine>? = null

        for (page in perPageLines) {
            if (page.isEmpty()) continue
            if (prevPage != null && isCompleteDuplicateSwipePage(prevPage, page)) {
                continue
            }
            result.addAll(page)
            prevPage = page
        }
        return result
    }

    private fun isCompleteDuplicateSwipePage(
        prevPage: List<PositionedOcrLine>,
        curPage: List<PositionedOcrLine>
    ): Boolean {
        if (prevPage.size != curPage.size || prevPage.isEmpty()) return false
        for (i in prevPage.indices) {
            if (!areOcrLinesEquivalent(prevPage[i].text, curPage[i].text)) {
                return false
            }
        }
        return true
    }

    /**
     * Cuộn dọc (Roll): khử trùng theo tọa độ tuyệt đối trong tài liệu `(scrollY + rect.top)`,
     * KHÔNG chỉ so chữ giống nhau — nên hai câu giống hệt nhau ở hai vị trí dọc khác nhau vẫn được giữ lại.
     */
    private fun deduplicateRollStepsByPosition(
        perStepLines: List<List<PositionedOcrLine>>
    ): List<PositionedOcrLine> {
        if (perStepLines.isEmpty()) return emptyList()
        val kept = ArrayList<PositionedOcrLine>(perStepLines.sumOf { it.size })
        kept.addAll(perStepLines.first())

        var prevStep = perStepLines.first()
        for (s in 1 until perStepLines.size) {
            val curStep = perStepLines[s]
            if (curStep.isEmpty()) continue

            val prevScrollY = prevStep.first().scrollY
            val curScrollY = curStep.first().scrollY

            if (curScrollY == prevScrollY) {
                // Trường hợp trang dùng khung cuộn nội bộ làm scrollY không đổi:
                // bỏ nếu trùng hoàn toàn cả nhịp; nếu nội dung mới hơn thì dùng overlap an toàn.
                if (isCompleteDuplicateSwipePage(prevStep, curStep)) {
                    continue
                }
                val overlap = findLineOverlapCount(kept.map { it.text }, curStep.map { it.text })
                val toAdd = if (overlap > 0) curStep.drop(overlap) else curStep
                kept.addAll(toAdd)
                prevStep = curStep
                continue
            }

            // So khớp theo vị trí tuyệt đối (scrollY + rect.top / centerY)
            val newlyKept = ArrayList<PositionedOcrLine>(curStep.size)
            for (curLine in curStep) {
                val curDocTop = curLine.scrollY + curLine.rect.top
                val curDocBottom = curLine.scrollY + curLine.rect.bottom
                val curDocCenterY = (curDocTop + curDocBottom) * 0.5f
                val lineH = curLine.rect.height.coerceAtLeast(24f)
                val posTolerance = max(lineH * 1.25f, 38f)

                val overlapsExistingAtSameDocPos = kept.any { prevLine ->
                    val prevDocTop = prevLine.scrollY + prevLine.rect.top
                    val prevDocBottom = prevLine.scrollY + prevLine.rect.bottom
                    val prevDocCenterY = (prevDocTop + prevDocBottom) * 0.5f
                    val yClose = abs(curDocCenterY - prevDocCenterY) <= posTolerance ||
                        abs(curDocTop - prevDocTop) <= posTolerance
                    yClose && areOcrLinesEquivalent(prevLine.text, curLine.text)
                }

                if (!overlapsExistingAtSameDocPos) {
                    newlyKept.add(curLine)
                }
            }

            if (newlyKept.isNotEmpty()) {
                kept.addAll(newlyKept)
            }
            prevStep = curStep
        }

        return kept
    }

    // =========================================================================
    // INTERNAL: GHÉP ĐOẠN CHUẨN EPUB THEO TỌA ĐỘ HÌNH HỌC
    // =========================================================================

    private fun assembleEpubParagraphs(
        lines: List<PositionedOcrLine>,
        isRollMode: Boolean,
        chapterTitle: String = "",
        chapterKey: String = ""
    ): List<String> {
        if (lines.isEmpty()) return emptyList()

        // Khử dòng mở đầu trùng tiêu đề chương TRƯỚC khi ghép đoạn (giữ nguyên tọa độ cho các dòng còn lại)
        val dropCount = countLeadingDuplicateTitleLines(
            lines = lines.map { it.text },
            chapterTitle = chapterTitle,
            chapterKey = chapterKey
        )
        val sanitized = if (dropCount > 0) lines.drop(dropCount) else lines
        if (sanitized.isEmpty()) return emptyList()

        // Thống kê bố cục cột đọc của chương
        val heights = sanitized.map { it.rect.height }.filter { it > 1f }.sorted()
        val typicalLineHeight = if (heights.isNotEmpty()) heights[heights.size / 2] else 24f

        val leftSamples = (sanitized.filter { it.text.length >= 12 }.ifEmpty { sanitized })
            .map { it.rect.left }
            .sorted()
        val bodyLeftEdge = leftSamples[(leftSamples.size * 0.20f).toInt().coerceIn(0, leftSamples.lastIndex)]

        val rightSamples = (sanitized.filter { it.text.length >= 16 }.ifEmpty { sanitized })
            .map { it.rect.right }
            .sorted()
        val bodyRightEdge = rightSamples[(rightSamples.size * 0.80f).toInt().coerceIn(0, rightSamples.lastIndex)]
        val typicalLineWidth = (bodyRightEdge - bodyLeftEdge).coerceAtLeast(100f)

        // Khoảng cách dòng bình thường trong cùng đoạn (thu thập các gap wrapped bình thường <= 0.58x chiều cao dòng)
        val intraGaps = ArrayList<Float>(sanitized.size)
        for (i in 1 until sanitized.size) {
            val prev = sanitized[i - 1]
            val cur = sanitized[i]
            val gap = if (cur.containerIndex == prev.containerIndex) {
                cur.rect.top - prev.rect.bottom
            } else if (isRollMode && cur.scrollY != prev.scrollY) {
                (cur.scrollY + cur.rect.top) - (prev.scrollY + prev.rect.bottom)
            } else {
                continue
            }
            if (gap >= -typicalLineHeight * 0.2f && gap <= typicalLineHeight * 0.58f) {
                intraGaps.add(gap.coerceAtLeast(0f))
            }
        }
        val typicalLineGap = if (intraGaps.isNotEmpty()) {
            intraGaps.sort()
            intraGaps[(intraGaps.size * 0.35f).toInt().coerceIn(0, intraGaps.lastIndex)]
                .coerceIn(2f, typicalLineHeight * 0.55f)
        } else {
            typicalLineHeight * 0.35f
        }

        val largeGapThreshold = max(typicalLineGap * 1.45f, typicalLineHeight * 0.68f)
        val indentThreshold = max(typicalLineHeight * 0.65f, typicalLineWidth * 0.045f)

        val paragraphs = ArrayList<String>(sanitized.size)
        var prevLine: PositionedOcrLine? = null

        for (curLine in sanitized) {
            val text = curLine.text.trim()
            if (text.isEmpty()) continue

            if (paragraphs.isEmpty() || prevLine == null) {
                paragraphs.add(text)
                prevLine = curLine
                continue
            }

            val prev = prevLine
            val prevEndsSentence = endsWithSentencePunctuation(prev.text)
            val curIsIndented = (curLine.rect.left - bodyLeftEdge) >= indentThreshold
            val curStartsDialogue = startsWithDialogueDash(text)
            val prevWidth = prev.rect.width.coerceAtLeast(0f)
            val prevIsSignificantlyShorter =
                (prev.rect.right < bodyRightEdge - typicalLineWidth * 0.14f) ||
                    (prevWidth < typicalLineWidth * 0.84f)

            val shouldStartNewParagraph = if (curLine.containerIndex == prev.containerIndex) {
                val verticalGap = curLine.rect.top - prev.rect.bottom
                val hasLargeGap = verticalGap > largeGapThreshold
                hasLargeGap ||
                    curIsIndented ||
                    curStartsDialogue ||
                    (prevEndsSentence && prevIsSignificantlyShorter)
            } else if (isRollMode) {
                // Chuyển nhịp cuộn dọc
                if (!prevEndsSentence) {
                    false
                } else {
                    val docGap = if (curLine.scrollY != prev.scrollY) {
                        (curLine.scrollY + curLine.rect.top) - (prev.scrollY + prev.rect.bottom)
                    } else {
                        0f
                    }
                    val hasLargeDocGap = curLine.scrollY != prev.scrollY && docGap > largeGapThreshold
                    hasLargeDocGap ||
                        curIsIndented ||
                        curStartsDialogue ||
                        prevIsSignificantlyShorter
                }
            } else {
                // Chuyển sang trang mới (Swipe):
                // - Câu bị cắt giữa 2 trang (!prevEndsSentence) -> LUÔN nối lại!
                // - Dòng cuối trang trước đã kết câu: chỉ nối chung đoạn nếu nó chạy sát mép phải ở vùng dưới trang
                //   và dòng đầu trang sau không thụt đầu dòng / không mở thoại.
                if (!prevEndsSentence) {
                    false
                } else {
                    val prevEndedEarlyOnPage = prev.readingRect.height > 0f &&
                        prev.rect.bottom < prev.readingRect.top + prev.readingRect.height * 0.60f
                    curIsIndented ||
                        curStartsDialogue ||
                        prevIsSignificantlyShorter ||
                        prevEndedEarlyOnPage
                }
            }

            if (shouldStartNewParagraph) {
                paragraphs.add(text)
            } else {
                paragraphs[paragraphs.lastIndex] = "${paragraphs.last().trimEnd()} ${text.trimStart()}"
            }
            prevLine = curLine
        }

        return paragraphs
    }

    private fun startsWithDialogueDash(text: String): Boolean {
        val t = text.trimStart()
        if (t.isEmpty()) return false
        return t.startsWith("—") || t.startsWith("–") || t.startsWith("- ")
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
