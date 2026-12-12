package com.example.wde

import java.util.Locale
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Dữ liệu OCR thu được trên mỗi trang lật ngang `(pageIndex, List<WdeOcrBlock>)`.
 */
data class WdeSwipeCapturePage(
    val pageIndex: Int,
    val readingRect: WdeOcrRect,
    val viewportWidth: Float,
    val viewportHeight: Float,
    val blocks: List<WdeOcrBlock>
)

/**
 * Tọa độ nút chuyển chương đã lưu (quy đổi theo hệ tọa độ tương đối 0..1 của WebView)
 * kèm `lastPageIndex` TRƯỚC khi xóa chữ của cụm điều hướng cuối trang khỏi danh sách đọc.
 */
data class WdeSavedSwipeNextButton(
    val lastPageIndex: Int,
    val relX: Float,
    val relY: Float,
    val labelText: String
)

/**
 * Một câu sạch đã tách trong chương N ở chế độ Vuốt ngang, gắn kèm `index (0..total-1)` và `sourcePageIndex`.
 */
data class WdeSwipeSentence(
    val index: Int,
    val text: String,
    val sourcePageIndex: Int
)

/**
 * Kết quả gom trọn 1 chương theo từng trang ở chế độ Vuốt ngang trước khi đưa vào hàng đợi TTS.
 */
data class WdeAssembledSwipeChapter(
    val chapterTitle: String,
    val chapterKey: String,
    val headerCutY: Float,
    val lastPageIndex: Int,
    val sentences: List<WdeSwipeSentence>,
    val nextButtonTarget: WdeSavedSwipeNextButton?,
    val headFingerprint: String
)

/**
 * Khóa cache của `headerCutY` — tự động reset khi đổi domain hoặc đổi cỡ chữ/font.
 */
data class WdeHeaderCutCacheKey(
    val domain: String,
    val fontSignature: String
)

/**
 * Bộ quản lý cache `headerCutY` tách biệt theo `(domain, fontSignature)`.
 */
class WdeSwipeHeaderCutCache {
    private var activeKey: WdeHeaderCutCacheKey? = null
    private var cachedHeaderCutY: Float = 0f

    @Synchronized
    fun getIfMatches(key: WdeHeaderCutCacheKey): Float? {
        return if (activeKey == key && cachedHeaderCutY > 0f) cachedHeaderCutY else null
    }

    @Synchronized
    fun update(key: WdeHeaderCutCacheKey, headerCutY: Float) {
        if (activeKey != key) {
            activeKey = key
            cachedHeaderCutY = 0f
        }
        if (headerCutY > 0f) {
            cachedHeaderCutY = headerCutY
        }
    }

    @Synchronized
    fun resetIfContextChanged(key: WdeHeaderCutCacheKey): Boolean {
        if (activeKey != null && activeKey != key) {
            activeKey = key
            cachedHeaderCutY = 0f
            return true
        }
        activeKey = key
        return false
    }

    @Synchronized
    fun clear() {
        activeKey = null
        cachedHeaderCutY = 0f
    }
}

/**
 * Bộ ghép, tìm `headerCutY` lặp đỉnh, cắt 3 phần (Trên - Giữa - Dưới), và phát hiện ranh giới chương mới
 * dành riêng cho CHẾ ĐỘ VUỐT NGANG sang chương sau trên 1 WebView trực tiếp.
 */
object WdeSwipeChapterAssembler {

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

    private val FOOTER_PROGRESS_REGEX = Regex(
        """^(?:(?:trang|page|p\.?)\s*)?\d{1,4}\s*/\s*\d{1,4}$|^\d{1,3}(?:[.,]\d{1,2})?\s*%$|^\d{1,4}$|^\d{1,2}:\d{2}(?:\s+\d{1,3}%)?$""",
        setOf(RegexOption.IGNORE_CASE)
    )

    private data class TrackedPageLine(
        val text: String,
        val sourcePageIndex: Int,
        val isChapterTitle: Boolean = false
    )

    /**
     * Phát hiện mốc tiêu đề chương khớp `^(Chương|Hồi|Phần|Quyển)\s+(\d+|[IVXLCDM]+)(\b|[.:–—-]).*`
     * (không phân biệt hoa/thường) trên 1 trang.
     */
    fun findChapterAnchorBlock(
        blocks: List<WdeOcrBlock>,
        readingRect: WdeOcrRect,
        allowOnlyUpperRegion: Boolean = false
    ): WdeOcrBlock? {
        val sorted = blocks
            .mapNotNull { blk ->
                val cleaned = cleanOcrLineText(blk.text)
                if (cleaned.isEmpty()) null else blk.copy(text = cleaned)
            }
            .sortedWith(compareBy<WdeOcrBlock> { it.rect.top }.thenBy { it.rect.left })

        val upperLimitY = readingRect.top + readingRect.height * 0.60f
        return sorted.firstOrNull { blk ->
            if (allowOnlyUpperRegion && readingRect.height > 0f && blk.rect.top > upperLimitY) {
                false
            } else {
                CHAPTER_ANCHOR_REGEX.matches(blk.text) && !isExplicitBottomNavPhrase(blk.text)
            }
        }
    }

    /**
     * Kiểm tra xem 1 trang mới lật tới có phải là mốc mở đầu của chương N+1 hay không
     * (dùng để dừng gom chương N đúng ranh giới và lùi lại 1 trang, tuyệt đối không nuốt N+1 vào N).
     */
    fun isNewChapterStartPage(
        pageBlocks: List<WdeOcrBlock>,
        readingRect: WdeOcrRect,
        currentChapterKey: String
    ): Boolean {
        val anchor = findChapterAnchorBlock(
            blocks = pageBlocks,
            readingRect = readingRect,
            allowOnlyUpperRegion = true
        ) ?: return false

        val candidateKey = buildChapterKey(anchor.text)
        if (candidateKey.isEmpty()) return false
        if (currentChapterKey.isEmpty()) return true
        return candidateKey != currentChapterKey
    }

    /**
     * Cắt danh sách trang thô ngay TRƯỚC trang đầu tiên xuất hiện mốc mở đầu chương N+1
     * để đảm bảo ranh giới cuối của chương N chính xác, không nuốt chương N+1 vào N.
     */
    fun trimPagesBeforeNextChapterBoundary(
        rawPages: List<WdeSwipeCapturePage>
    ): List<WdeSwipeCapturePage> {
        if (rawPages.size <= 1) return rawPages
        val page0 = rawPages.first()
        val page0Anchor = findChapterAnchorBlock(page0.blocks, page0.readingRect, allowOnlyUpperRegion = false)
        val currentChapterKey = page0Anchor?.let { buildChapterKey(it.text) }.orEmpty()

        for (i in 1 until rawPages.size) {
            val page = rawPages[i]
            if (isNewChapterStartPage(page.blocks, page.readingRect, currentChapterKey)) {
                return rawPages.subList(0, i)
            }
        }
        return rawPages
    }

    /**
     * Kiểm tra nhanh khi đang quét từng trang xem trang hiện tại đã xuất hiện nút chuyển chương ở đáy chưa
     * (nếu có thì đây là trang cuối của chương N -> dừng lật!).
     */
    fun hasBottomNextChapterButton(page: WdeSwipeCapturePage): Boolean {
        val cleaned = page.blocks
            .mapNotNull { blk ->
                val txt = cleanOcrLineText(blk.text)
                if (txt.isEmpty()) null else blk.copy(text = txt)
            }
            .sortedWith(compareBy<WdeOcrBlock> { it.rect.top }.thenBy { it.rect.left })
        if (cleaned.isEmpty()) return false
        val medianH = computeMedianBodyHeight(listOf(page))
        val withoutFooter = stripBottomFooterStrip(cleaned, page.readingRect)
        val (_, target) = extractAndTrimBottomNav(
            blocks = withoutFooter,
            readingRect = page.readingRect,
            viewportWidth = page.viewportWidth,
            viewportHeight = page.viewportHeight,
            lastPageIndex = page.pageIndex,
            medianBodyHeight = medianH,
            protectedTitleIndex = -1
        )
        return target != null
    }

    /**
     * Tính `medianBodyHeight` từ các dòng thân bài ở giữa trang (15%..85% chiều cao `readingRect`).
     */
    fun computeMedianBodyHeight(pages: List<WdeSwipeCapturePage>): Float {
        val middleHeights = ArrayList<Float>(64)
        val allHeights = ArrayList<Float>(96)

        for (page in pages) {
            val topBand = page.readingRect.top + page.readingRect.height * 0.15f
            val bottomBand = page.readingRect.bottom - page.readingRect.height * 0.15f
            for (blk in page.blocks) {
                val h = blk.rect.height
                if (h <= 1f) continue
                allHeights.add(h)
                if (blk.rect.top >= topBand && blk.rect.bottom <= bottomBand) {
                    middleHeights.add(h)
                }
            }
        }

        val source = if (middleHeights.isNotEmpty()) middleHeights else allHeights
        if (source.isEmpty()) return 28f
        source.sort()
        val mid = source.size / 2
        return if (source.size % 2 == 1) {
            source[mid]
        } else {
            (source[mid - 1] + source[mid]) * 0.5f
        }
    }

    /**
     * Tự động tìm `headerCutY` cắt header lặp trên cùng:
     * - Nếu chương có >= 3 trang: so dải trên cùng (`rect.top <= readingRect.top + 12% chiều cao readingRect`)
     *   giữa trang 2 (`pages[1]`) và trang 3 (`pages[2]`). Block nào trùng chữ (sau chuẩn hóa)
     *   và `|top2 - top3| <= 6 px` là header lặp -> `headerCutY = max(block2.bottom, block3.bottom)`.
     * - Nếu chương chỉ có 1–2 trang (fallback): coi block sát đỉnh là header lặp khi
     *   `rect.height < 0.9 * medianBodyHeight`, dài `<= 45` ký tự và không kết thúc bằng `(. ! ? … " ”)`.
     */
    fun computeHeaderCutY(
        pages: List<WdeSwipeCapturePage>,
        medianBodyHeight: Float,
        cachedHeaderCutY: Float? = null
    ): Float {
        if (pages.isEmpty()) return 0f

        if (pages.size >= 3) {
            val p2 = pages[1]
            val p3 = pages[2]
            val limitY2 = p2.readingRect.top + p2.readingRect.height * 0.12f
            val limitY3 = p3.readingRect.top + p3.readingRect.height * 0.12f

            val top2 = p2.blocks
                .mapNotNull { b -> cleanOcrLineText(b.text).takeIf { it.isNotEmpty() }?.let { b.copy(text = it) } }
                .filter { it.rect.top <= limitY2 }
            val top3 = p3.blocks
                .mapNotNull { b -> cleanOcrLineText(b.text).takeIf { it.isNotEmpty() }?.let { b.copy(text = it) } }
                .filter { it.rect.top <= limitY3 }

            var maxCutY = 0f
            for (b2 in top2) {
                val norm2 = normalizeForCompare(b2.text)
                if (norm2.isEmpty()) continue
                for (b3 in top3) {
                    val norm3 = normalizeForCompare(b3.text)
                    if (norm2 == norm3 && abs(b2.rect.top - b3.rect.top) <= 6f) {
                        maxCutY = max(maxCutY, max(b2.rect.bottom, b3.rect.bottom))
                    }
                }
            }
            return maxCutY
        }

        // Fallback cho chương chỉ có 1–2 trang
        if (cachedHeaderCutY != null && cachedHeaderCutY > 0f) {
            return cachedHeaderCutY
        }

        var fallbackCutY = 0f
        for (page in pages) {
            val topLimitY = page.readingRect.top + page.readingRect.height * 0.12f
            val topCandidates = page.blocks
                .mapNotNull { b -> cleanOcrLineText(b.text).takeIf { it.isNotEmpty() }?.let { b.copy(text = it) } }
                .filter { it.rect.top <= topLimitY }

            for (blk in topCandidates) {
                // Không nhận nhầm chính tiêu đề chương là header fallback
                if (CHAPTER_ANCHOR_REGEX.matches(blk.text)) continue
                val isShort = blk.text.length <= 45
                val isSmaller = blk.rect.height < 0.9f * medianBodyHeight
                val noEndPunct = !endsWithSentencePunctuation(blk.text)
                if (isShort && isSmaller && noEndPunct) {
                    fallbackCutY = max(fallbackCutY, blk.rect.bottom)
                }
            }
        }
        return fallbackCutY
    }

    /**
     * Gom danh sách các trang quét ngang của chương N thành danh sách câu sạch:
     * 1) Dừng đúng ranh giới nếu trang cuối vô tình chứa mốc chương N+1 (không nuốt N+1 vào N).
     * 2) Tính `medianBodyHeight` và `headerCutY` tự động (hỗ trợ cache theo domain + font).
     * 3) Cắt mục thừa theo bố cục 3 phần:
     *    - Trang 1: kiểm tra cả vùng trên `headerCutY` tìm mốc "Chương ...", gộp 1 dòng tên chương (gap <= 1.2x),
     *      xóa toàn bộ block phía trên tiêu đề chương, chỉ đọc 1 lần theo `spokenChapterKeys`.
     *    - Từ trang 2 trở đi: cắt thẳng mọi block `rect.bottom <= headerCutY`, loại dòng lặp `chapterKey` sát đỉnh,
     *      giữ nguyên toàn bộ thân bài & câu thoại ngắn.
     *    - Trang cuối: bỏ dải footer sát đáy (số trang, %, `12/30`), lưu tọa độ nút chuyển chương + `lastPageIndex`
     *      TRƯỚC khi xóa cụm điều hướng cuối trang khỏi danh sách đọc.
     * 4) Ghép trang liền mạch (khử trùng 1–2 dòng lặp, nối khoảng trắng nếu cuối trang trước chưa kết câu)
     *    và tách thành `WdeSwipeSentence(index, text, sourcePageIndex)`.
     */
    fun assembleChapter(
        rawPages: List<WdeSwipeCapturePage>,
        spokenChapterKeys: MutableSet<String> = mutableSetOf(),
        headerCutCache: WdeSwipeHeaderCutCache? = null,
        cacheKey: WdeHeaderCutCacheKey? = null,
        fallbackTitle: String = ""
    ): WdeAssembledSwipeChapter {
        if (rawPages.isEmpty()) {
            return WdeAssembledSwipeChapter(
                chapterTitle = fallbackTitle.trim(),
                chapterKey = buildChapterKey(fallbackTitle),
                headerCutY = 0f,
                lastPageIndex = 0,
                sentences = emptyList(),
                nextButtonTarget = null,
                headFingerprint = ""
            )
        }

        // Phòng vệ ranh giới chương: cắt ngay trước trang mở đầu chương N+1 (nếu có)
        val pages = trimPagesBeforeNextChapterBoundary(rawPages)
        if (cacheKey != null) {
            headerCutCache?.resetIfContextChanged(cacheKey)
        }

        val medianBodyHeight = computeMedianBodyHeight(pages)
        val cachedCut = if (cacheKey != null) headerCutCache?.getIfMatches(cacheKey) else null
        val headerCutY = computeHeaderCutY(
            pages = pages,
            medianBodyHeight = medianBodyHeight,
            cachedHeaderCutY = cachedCut
        )
        if (cacheKey != null && pages.size >= 3 && headerCutY > 0f) {
            headerCutCache?.update(cacheKey, headerCutY)
        }

        val perPageLines = ArrayList<List<TrackedPageLine>>(pages.size)
        var detectedChapterTitle = ""
        var detectedChapterKey = ""
        var savedNextButton: WdeSavedSwipeNextButton? = null
        val lastIdx = pages.lastIndex
        val lastPageIndex = pages.last().pageIndex

        for ((idxInList, page) in pages.withIndex()) {
            val sorted = page.blocks
                .mapNotNull { blk ->
                    val cleaned = cleanOcrLineText(blk.text)
                    if (cleaned.isEmpty()) null else blk.copy(text = cleaned)
                }
                .sortedWith(compareBy<WdeOcrBlock> { it.rect.top }.thenBy { it.rect.left })

            if (sorted.isEmpty()) continue

            var working = sorted
            var mergedTitleBlockIdx = -1
            var skipTitleInSpeech = false

            // =================================================================
            // PHẦN TRÊN: TRANG 1 vs TỪ TRANG 2 TRỞ ĐI
            // =================================================================
            if (idxInList == 0) {
                // Trang 1: kiểm tra CẢ vùng nằm trên headerCutY trước khi cắt!
                val anchorIdx = working.indexOfFirst {
                    CHAPTER_ANCHOR_REGEX.matches(it.text) && !isExplicitBottomNavPhrase(it.text)
                }
                if (anchorIdx >= 0) {
                    val anchorBlock = working[anchorIdx]
                    val anchorTop = anchorBlock.rect.top
                    val titleHeight = anchorBlock.rect.height.coerceAtLeast(1f)

                    // Xóa toàn bộ block phía trên tiêu đề chương (nút quay lại, mục lục, breadcrumb, tên truyện)
                    val belowOrAtTitle = working.filter { it.rect.bottom > anchorTop + 0.5f }
                    val newAnchorIdx = belowOrAtTitle.indexOfFirst { it === anchorBlock }
                        .takeIf { it >= 0 }
                        ?: belowOrAtTitle.indexOfFirst { CHAPTER_ANCHOR_REGEX.matches(it.text) }

                    if (newAnchorIdx >= 0) {
                        val titleBlk = belowOrAtTitle[newAnchorIdx]
                        val nextBlk = belowOrAtTitle.getOrNull(newAnchorIdx + 1)
                        val verticalGap = if (nextBlk != null) nextBlk.rect.top - titleBlk.rect.bottom else Float.MAX_VALUE
                        val shouldMergeSubtitle = nextBlk != null &&
                            verticalGap >= -titleHeight * 0.25f &&
                            verticalGap <= 1.2f * titleHeight &&
                            !CHAPTER_ANCHOR_REGEX.matches(nextBlk.text) &&
                            nextBlk.text.length <= 100 &&
                            !isExplicitBottomNavPhrase(nextBlk.text) &&
                            !isDialogueStart(nextBlk.text)

                        val mutable = belowOrAtTitle.toMutableList()
                        val fullTitle = if (shouldMergeSubtitle && nextBlk != null) {
                            val joined = joinChapterTitleAndSubtitle(titleBlk.text, nextBlk.text)
                            val mergedRect = WdeOcrRect(
                                left = min(titleBlk.rect.left, nextBlk.rect.left),
                                top = min(titleBlk.rect.top, nextBlk.rect.top),
                                right = max(titleBlk.rect.right, nextBlk.rect.right),
                                bottom = max(titleBlk.rect.bottom, nextBlk.rect.bottom)
                            )
                            mutable[newAnchorIdx] = WdeOcrBlock(joined, mergedRect)
                            mutable.removeAt(newAnchorIdx + 1)
                            joined
                        } else {
                            titleBlk.text
                        }

                        detectedChapterTitle = fullTitle
                        detectedChapterKey = buildChapterKey(fullTitle)
                        if (detectedChapterKey.isNotEmpty() && !spokenChapterKeys.add(detectedChapterKey)) {
                            skipTitleInSpeech = true
                            mutable.removeAt(newAnchorIdx)
                            mergedTitleBlockIdx = -1
                        } else {
                            mergedTitleBlockIdx = newAnchorIdx
                        }
                        working = mutable
                    } else {
                        working = belowOrAtTitle
                    }
                } else {
                    // Trang 1 không thấy mốc tiêu đề chương -> cắt vùng nằm trên headerCutY (nếu có)
                    if (headerCutY > 0f) {
                        working = working.filter { it.rect.bottom > headerCutY + 0.5f }
                    }
                }
            } else {
                // Từ trang 2 trở đi: cắt thẳng mọi block có rect.bottom <= headerCutY
                if (headerCutY > 0f) {
                    working = working.filter { it.rect.bottom > headerCutY + 0.5f }
                }
                // Nếu vẫn lọt dòng trùng chapterKey ở sát đỉnh thì bỏ
                if (detectedChapterKey.isNotEmpty() && working.isNotEmpty()) {
                    val topRegionLimit = page.readingRect.top + page.readingRect.height * 0.20f
                    working = working.filterNot { blk ->
                        blk.rect.top <= topRegionLimit && matchesChapterKeyLine(blk.text, detectedChapterKey, detectedChapterTitle)
                    }
                }
            }

            // =================================================================
            // PHẦN DƯỚI: DẢI FOOTER SỐ TRANG/% & CỤM ĐIỀU HƯỚNG TRANG CUỐI
            // =================================================================
            // Bỏ dải footer sát đáy (số trang, %, `12/30`) để không đọc xen giữa các trang
            working = stripBottomFooterStrip(working, page.readingRect, protectedTitleIndex = mergedTitleBlockIdx)

            // Trang cuối chương N: xác định 1–2 block điều hướng cuối trang, lưu tọa độ TRƯỚC khi xóa chữ
            if (idxInList == lastIdx && working.isNotEmpty()) {
                val (trimmedBlocks, extractedBtn) = extractAndTrimBottomNav(
                    blocks = working,
                    readingRect = page.readingRect,
                    viewportWidth = page.viewportWidth,
                    viewportHeight = page.viewportHeight,
                    lastPageIndex = page.pageIndex,
                    medianBodyHeight = medianBodyHeight,
                    protectedTitleIndex = mergedTitleBlockIdx
                )
                savedNextButton = extractedBtn
                working = trimmedBlocks
            }

            val pageLines = working.mapIndexed { blockIdx, blk ->
                TrackedPageLine(
                    text = blk.text,
                    sourcePageIndex = page.pageIndex,
                    isChapterTitle = (!skipTitleInSpeech && idxInList == 0 && blockIdx == mergedTitleBlockIdx)
                )
            }
            if (pageLines.isNotEmpty()) {
                perPageLines.add(pageLines)
            }
        }

        // =====================================================================
        // GHÉP TRANG LIỀN MẠCH & TÁCH CÂU KÈM sourcePageIndex
        // =====================================================================
        val mergedLines = mergeConsecutivePages(perPageLines)
        val sentences = splitTrackedPageLinesToSentences(mergedLines)
        val resolvedTitle = detectedChapterTitle.ifBlank { fallbackTitle.trim() }
        val resolvedKey = detectedChapterKey.ifBlank { buildChapterKey(resolvedTitle) }
        val headFingerprint = buildHeadFingerprint(resolvedTitle, sentences)

        return WdeAssembledSwipeChapter(
            chapterTitle = resolvedTitle,
            chapterKey = resolvedKey,
            headerCutY = headerCutY,
            lastPageIndex = lastPageIndex,
            sentences = sentences,
            nextButtonTarget = savedNextButton,
            headFingerprint = headFingerprint
        )
    }

    fun buildHeadFingerprintFromBlocks(blocks: List<WdeOcrBlock>): String {
        val text = blocks
            .sortedWith(compareBy<WdeOcrBlock> { it.rect.top }.thenBy { it.rect.left })
            .take(8)
            .joinToString(" ") { cleanOcrLineText(it.text) }
        return normalizeForCompare(text).take(220)
    }

    fun isDistinctChapterHead(oldHeadFp: String, newHeadFp: String): Boolean {
        return WdeRollChapterAssembler.isDistinctChapterHead(oldHeadFp, newHeadFp)
    }

    // =========================================================================
    // Internal Footer, Bottom Nav & Page Merge Helpers
    // =========================================================================

    private fun stripBottomFooterStrip(
        blocks: List<WdeOcrBlock>,
        readingRect: WdeOcrRect,
        protectedTitleIndex: Int = -1
    ): List<WdeOcrBlock> {
        if (blocks.isEmpty() || readingRect.height <= 0f) return blocks
        val footerTopLimit = readingRect.bottom - readingRect.height * 0.12f
        return blocks.filterIndexed { idx, blk ->
            if (idx == protectedTitleIndex) {
                true
            } else if (blk.rect.top >= footerTopLimit && FOOTER_PROGRESS_REGEX.matches(blk.text.trim())) {
                false
            } else {
                true
            }
        }
    }

    private fun extractAndTrimBottomNav(
        blocks: List<WdeOcrBlock>,
        readingRect: WdeOcrRect,
        viewportWidth: Float,
        viewportHeight: Float,
        lastPageIndex: Int,
        medianBodyHeight: Float,
        protectedTitleIndex: Int
    ): Pair<List<WdeOcrBlock>, WdeSavedSwipeNextButton?> {
        if (blocks.isEmpty()) return blocks to null

        val removedIndices = LinkedHashSet<Int>()
        val lastIdx = blocks.lastIndex
        val minInspectIdx = max(0, lastIdx - 2)
        var inspectedCount = 0

        var idx = lastIdx
        while (idx >= minInspectIdx && inspectedCount < 2) {
            if (idx == protectedTitleIndex) break
            val candidate = blocks[idx]
            val prevBlock = findBlockStrictlyAbove(blocks, idx)
            val matchesKeyword = isExplicitBottomNavPhrase(candidate.text)
            val matchesCenteredShort = isCenteredShortDetachedBottomNav(
                block = candidate,
                prevBlockAbove = prevBlock,
                readingRect = readingRect,
                medianBodyHeight = medianBodyHeight
            )
            val sameRowAsRemoved = removedIndices.any { remIdx ->
                val rem = blocks[remIdx]
                abs(rem.rect.centerY - candidate.rect.centerY) <= medianBodyHeight * 0.65f
            }

            if (matchesKeyword || matchesCenteredShort || (sameRowAsRemoved && candidate.text.length <= 35 && !endsWithSentencePunctuation(candidate.text))) {
                removedIndices.add(idx)
                if (!sameRowAsRemoved) {
                    inspectedCount++
                }
                idx--
            } else {
                break
            }
        }

        if (removedIndices.isEmpty()) return blocks to null

        // Lưu tọa độ nút chuyển chương (quy đổi về hệ tọa độ WebView 0..1) TRƯỚC khi xóa chữ
        val navBlocks = removedIndices.sorted().map { blocks[it] }
        val chosenBtn = navBlocks.firstOrNull { isNextChapterActionPhrase(it.text) }
            ?: navBlocks.firstOrNull { !isNonNextUiOnlyPhrase(it.text) }
            ?: navBlocks.lastOrNull()

        val savedTarget = if (chosenBtn != null && viewportWidth > 0f && viewportHeight > 0f) {
            WdeSavedSwipeNextButton(
                lastPageIndex = lastPageIndex,
                relX = (chosenBtn.rect.centerX / viewportWidth).coerceIn(0.05f, 0.95f),
                relY = (chosenBtn.rect.centerY / viewportHeight).coerceIn(0.05f, 0.95f),
                labelText = chosenBtn.text
            )
        } else {
            null
        }

        val kept = blocks.filterIndexed { i, _ -> i !in removedIndices }
        return kept to savedTarget
    }

    private fun findBlockStrictlyAbove(blocks: List<WdeOcrBlock>, idx: Int): WdeOcrBlock? {
        val target = blocks[idx]
        for (i in idx - 1 downTo 0) {
            val prev = blocks[i]
            if (prev.rect.bottom <= target.rect.top + 4f) return prev
        }
        return blocks.getOrNull(idx - 1)
    }

    private fun isCenteredShortDetachedBottomNav(
        block: WdeOcrBlock,
        prevBlockAbove: WdeOcrBlock?,
        readingRect: WdeOcrRect,
        medianBodyHeight: Float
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
        val refHeight = medianBodyHeight.coerceAtLeast(1f)
        return verticalGap >= 1.8f * refHeight
    }

    private fun mergeConsecutivePages(pagesLines: List<List<TrackedPageLine>>): List<TrackedPageLine> {
        if (pagesLines.isEmpty()) return emptyList()
        val acc = ArrayList<TrackedPageLine>(pagesLines.sumOf { it.size })
        acc.addAll(pagesLines.first())

        for (p in 1 until pagesLines.size) {
            val nextLines = pagesLines[p]
            if (nextLines.isEmpty()) continue

            val overlap = findPageLineOverlap(acc, nextLines)
            val remaining = if (overlap > 0) nextLines.drop(overlap) else nextLines
            if (remaining.isEmpty()) continue

            // Nếu dòng cuối trang trước chưa kết thúc bằng (. ! ? … " ”) thì nối với dòng đầu trang sau bằng 1 khoảng trắng
            if (acc.isNotEmpty()) {
                val lastPrev = acc.last()
                val firstNext = remaining.first()
                if (!lastPrev.isChapterTitle && !endsWithSentencePunctuation(lastPrev.text) && !isDialogueStart(firstNext.text)) {
                    acc[acc.lastIndex] = lastPrev.copy(
                        text = "${lastPrev.text.trimEnd()} ${firstNext.text.trimStart()}"
                    )
                    acc.addAll(remaining.drop(1))
                    continue
                }
            }

            acc.addAll(remaining)
        }
        return acc
    }

    private fun findPageLineOverlap(prev: List<TrackedPageLine>, next: List<TrackedPageLine>): Int {
        if (prev.isEmpty() || next.isEmpty()) return 0
        val maxWindow = min(min(prev.size, next.size), 2)
        for (len in maxWindow downTo 1) {
            var allMatch = true
            for (k in 0 until len) {
                if (!areLinesEquivalent(prev[prev.size - len + k].text, next[k].text)) {
                    allMatch = false
                    break
                }
            }
            if (allMatch) return len
        }
        return 0
    }

    private fun areLinesEquivalent(a: String, b: String): Boolean {
        val na = normalizeForCompare(a)
        val nb = normalizeForCompare(b)
        if (na.isEmpty() || nb.isEmpty()) return false
        if (na == nb) return true
        val tokA = na.split(' ').filter { it.isNotEmpty() }.toSet()
        val tokB = nb.split(' ').filter { it.isNotEmpty() }.toSet()
        if (tokA.isEmpty() || tokB.isEmpty()) return false
        val inter = tokA.intersect(tokB).size
        val union = tokA.union(tokB).size
        return union > 0 && (inter.toFloat() / union.toFloat()) >= 0.85f
    }

    private fun splitTrackedPageLinesToSentences(lines: List<TrackedPageLine>): List<WdeSwipeSentence> {
        if (lines.isEmpty()) return emptyList()

        val logicalParagraphs = ArrayList<TrackedPageLine>(lines.size)
        for (line in lines) {
            val text = line.text.trim()
            if (text.isEmpty()) continue
            if (line.isChapterTitle || logicalParagraphs.isEmpty()) {
                logicalParagraphs.add(line.copy(text = text))
                continue
            }
            val prev = logicalParagraphs.last()
            if (!prev.isChapterTitle && !isDialogueStart(text) && !endsWithSentencePunctuation(prev.text)) {
                logicalParagraphs[logicalParagraphs.lastIndex] = prev.copy(
                    text = "${prev.text.trimEnd()} $text"
                )
            } else {
                logicalParagraphs.add(line.copy(text = text))
            }
        }

        val out = ArrayList<WdeSwipeSentence>(logicalParagraphs.size * 2)
        val sentenceBoundaryRegex = Regex("""(?<=[.!?…]["”»)\]]*)\s+""")

        for (para in logicalParagraphs) {
            if (para.isChapterTitle) {
                out.add(WdeSwipeSentence(index = out.size, text = para.text, sourcePageIndex = para.sourcePageIndex))
                continue
            }
            val parts = para.text
                .split(sentenceBoundaryRegex)
                .map { it.trim() }
                .filter { it.isNotEmpty() }
            for (part in parts) {
                out.add(WdeSwipeSentence(index = out.size, text = part, sourcePageIndex = para.sourcePageIndex))
            }
        }

        return out
    }

    // =========================================================================
    // Text Utilities
    // =========================================================================

    fun endsWithSentencePunctuation(text: String): Boolean {
        return WdeRollChapterAssembler.endsWithSentencePunctuation(text)
    }

    private fun isDialogueStart(text: String): Boolean {
        val t = text.trimStart()
        return t.startsWith("-") || t.startsWith("—") || t.startsWith("–") ||
            t.startsWith("\"") || t.startsWith("“")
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

    private fun matchesChapterKeyLine(
        lineText: String,
        chapterKey: String,
        fullChapterTitle: String
    ): Boolean {
        val normLine = normalizeForCompare(lineText)
        if (normLine.isEmpty()) return false
        val lineKey = buildChapterKey(lineText)
        if (lineKey.isNotEmpty() && lineKey == chapterKey) return true
        val normFull = normalizeForCompare(fullChapterTitle)
        return normFull.isNotEmpty() && (normLine == normFull || normFull.contains(normLine) && normLine.length >= 8)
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

    private fun cleanOcrLineText(raw: String): String {
        return raw.replace('\u00A0', ' ')
            .replace(Regex("""[ \t\r\n]+"""), " ")
            .trim()
    }

    fun buildChapterKey(title: String): String {
        val normalized = normalizeForCompare(title)
        if (normalized.isEmpty()) return ""
        val m = Regex("""^(chuong|hoi|phan|quyen)\s+(\d+|[ivxlcdm]+)""").find(normalized)
        return m?.value ?: normalized.take(80)
    }

    private fun buildHeadFingerprint(
        chapterTitle: String,
        sentences: List<WdeSwipeSentence>
    ): String {
        val joined = buildString {
            if (chapterTitle.isNotBlank()) {
                append(chapterTitle)
                append(' ')
            }
            for (s in sentences.take(5)) {
                append(s.text)
                append(' ')
                if (length >= 260) break
            }
        }
        return normalizeForCompare(joined).take(220)
    }

    fun normalizeForCompare(input: String): String {
        return WdeRollChapterAssembler.normalizeForCompare(input)
    }
}
