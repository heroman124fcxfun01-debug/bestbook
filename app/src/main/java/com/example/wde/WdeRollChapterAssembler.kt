package com.example.wde

import java.text.Normalizer
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Tọa độ hình chữ nhật OCR (tính theo hệ tọa độ khung nhìn WebView, không phụ thuộc Android SDK
 * để kiểm thử đơn vị thuần JVM).
 */
data class WdeOcrRect(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float
) {
    val width: Float get() = (right - left).coerceAtLeast(0f)
    val height: Float get() = (bottom - top).coerceAtLeast(0f)
    val centerX: Float get() = (left + right) * 0.5f
    val centerY: Float get() = (top + bottom) * 0.5f
}

/**
 * Một dòng/khối chữ thu được từ OCR kèm khung tọa độ trên màn hình WebView tại nhịp chụp đó.
 */
data class WdeOcrBlock(
    val text: String,
    val rect: WdeOcrRect
)

/**
 * Dữ liệu thu được ở mỗi nhịp chụp cuộn dọc trong chế độ Roll tìm chương sau.
 */
data class WdeRollCaptureStep(
    val scrollY: Int,
    val viewportWidth: Float,
    val viewportHeight: Float,
    val blocks: List<WdeOcrBlock>
)

/**
 * Tọa độ nút chuyển chương đã lưu TRƯỚC khi xóa cụm điều hướng cuối trang khỏi nội dung đọc.
 */
data class WdeSavedNextButtonTarget(
    val bottomScrollY: Int,
    val relX: Float,
    val relY: Float,
    val labelText: String
)

/**
 * Một câu sạch đã tách trong chương N, gắn kèm chỉ số (0..total-1) và mốc `sourceScrollY`.
 */
data class WdeRollSentence(
    val index: Int,
    val text: String,
    val sourceScrollY: Int
)

/**
 * Kết quả gom trọn 1 chương trong chế độ Roll OCR trước khi đưa vào hàng đợi TTS.
 */
data class WdeAssembledRollChapter(
    val chapterTitle: String,
    val chapterKey: String,
    val sentences: List<WdeRollSentence>,
    val nextButtonTarget: WdeSavedNextButtonTarget?,
    val bottomScrollY: Int,
    val headFingerprint: String
)

/**
 * Khóa chống bấm đúp & điều kiện kích hoạt chuyển chương sát đuôi (N -> N+1):
 * - Đặt `isTransitioningToNextChapter = false` ở đầu mỗi chương.
 * - Chỉ kích hoạt khi ĐỦ cả 3 điều kiện:
 *   1) `!isTransitioningToNextChapter`
 *   2) Đã đọc >= 75% số câu của chương N (chống kích hoạt sớm với chương ngắn)
 *   3) Số câu còn lại <= 3 VÀ tổng ký tự còn lại <= 180
 */
class WdeChapterTransitionGuard {
    @Volatile
    var isTransitioningToNextChapter: Boolean = false
        private set

    private val lock = Any()

    fun resetForNewChapter() {
        synchronized(lock) {
            isTransitioningToNextChapter = false
        }
    }

    fun unlock() {
        synchronized(lock) {
            isTransitioningToNextChapter = false
        }
    }

    fun shouldTriggerTransition(
        currentSentenceIndex: Int,
        sentences: List<WdeRollSentence>
    ): Boolean {
        return shouldTriggerTransitionByLengths(
            currentSentenceIndex = currentSentenceIndex,
            sentenceLengths = sentences.map { it.text.length }
        )
    }

    fun shouldTriggerTransitionForSwipe(
        currentSentenceIndex: Int,
        sentences: List<WdeSwipeSentence>
    ): Boolean {
        return shouldTriggerTransitionByLengths(
            currentSentenceIndex = currentSentenceIndex,
            sentenceLengths = sentences.map { it.text.length }
        )
    }

    private fun shouldTriggerTransitionByLengths(
        currentSentenceIndex: Int,
        sentenceLengths: List<Int>
    ): Boolean {
        if (isTransitioningToNextChapter) return false
        val total = sentenceLengths.size
        if (total <= 0) return false
        if (currentSentenceIndex !in 0 until total) return false

        val spokenCount = currentSentenceIndex + 1
        val spokenRatio = spokenCount.toDouble() / total.toDouble()
        if (spokenRatio < 0.75) return false

        val remainingStart = currentSentenceIndex + 1
        val remainingCount = (total - remainingStart).coerceAtLeast(0)
        if (remainingCount > 3) return false

        var remainingChars = 0
        for (i in remainingStart until total) {
            remainingChars += sentenceLengths[i]
        }
        return remainingChars <= 180
    }

    /**
     * Kiểm tra điều kiện và khóa `isTransitioningToNextChapter = true` nguyên tử
     * để tuyệt đối không cho bấm chuyển chương 2 lần liên tiếp.
     */
    fun tryAcquireTransition(
        currentSentenceIndex: Int,
        sentences: List<WdeRollSentence>
    ): Boolean {
        synchronized(lock) {
            if (!shouldTriggerTransition(currentSentenceIndex, sentences)) {
                return false
            }
            isTransitioningToNextChapter = true
            return true
        }
    }

    fun tryAcquireTransitionForSwipe(
        currentSentenceIndex: Int,
        sentences: List<WdeSwipeSentence>
    ): Boolean {
        synchronized(lock) {
            if (!shouldTriggerTransitionForSwipe(currentSentenceIndex, sentences)) {
                return false
            }
            isTransitioningToNextChapter = true
            return true
        }
    }
}

/**
 * Bộ ghép & làm sạch trọn chương OCR theo bố cục 3 phần (Trên - Giữa - Dưới) cho chế độ
 * "Nghe web" cuộn xuống (Roll) tìm chương sau trên 1 WebView trực tiếp.
 */
object WdeRollChapterAssembler {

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

    private data class TrackedLine(
        val text: String,
        val sourceScrollY: Int,
        val isChapterTitle: Boolean = false
    )

    /**
     * Gom danh sách các nhịp chụp dọc `(scrollY, List<WdeOcrBlock>)` thành 1 chương hoàn chỉnh:
     * 1) Phần trên (CHỈ xét ở nhịp 0): cắt sạch phía trên mốc "Chương ...", gộp tên chương 1 dòng nếu gap <= 1.2x,
     *    chỉ đọc tiêu đề chương 1 lần theo `spokenChapterKeys`. Nếu không thấy mốc "Chương ..." thì chỉ cắt thanh dính đầu trang.
     * 2) Phần giữa (nhịp >= 1 và thân bài): giữ nguyên, KHÔNG xóa câu thoại ngắn, chỉ cắt thanh dính đầu trang cố định.
     * 3) Phần dưới (CHỈ xét ở nhịp chạm đáy): nhận diện cụm điều hướng cuối trang (1–2 block cuối),
     *    LƯU tọa độ nút chuyển chương & `bottomScrollY` TRƯỚC khi xóa chữ của cụm này khỏi danh sách đọc.
     * 4) Ghép gối đầu liền mạch (khử trùng 2–3 dòng cuối nhịp trước với đầu nhịp sau, nối khoảng trắng nếu câu bị cắt giữa chừng)
     *    và tách thành danh sách `WdeRollSentence(index, text, sourceScrollY)`.
     */
    fun assembleChapter(
        steps: List<WdeRollCaptureStep>,
        spokenChapterKeys: MutableSet<String> = mutableSetOf(),
        fallbackTitle: String = ""
    ): WdeAssembledRollChapter {
        if (steps.isEmpty()) {
            return WdeAssembledRollChapter(
                chapterTitle = fallbackTitle.trim(),
                chapterKey = normalizeForCompare(fallbackTitle),
                sentences = emptyList(),
                nextButtonTarget = null,
                bottomScrollY = 0,
                headFingerprint = ""
            )
        }

        val stickyTopCutoffY = detectFixedStickyTopHeaderCutoff(steps)
        val perStepKeptLines = ArrayList<List<TrackedLine>>(steps.size)

        var detectedChapterTitle = ""
        var detectedChapterKey = ""
        var savedNextTarget: WdeSavedNextButtonTarget? = null
        val finalStepIndex = steps.lastIndex
        val bottomScrollY = steps.last().scrollY

        for ((stepIndex, step) in steps.withIndex()) {
            val sorted = step.blocks
                .mapNotNull { blk ->
                    val cleaned = cleanOcrLineText(blk.text)
                    if (cleaned.isEmpty()) null else blk.copy(text = cleaned)
                }
                .sortedWith(compareBy<WdeOcrBlock> { it.rect.top }.thenBy { it.rect.left })

            if (sorted.isEmpty()) continue

            var working = sorted
            var mergedTitleBlockIndex = -1
            var mergedTitleText = ""
            var skipTitleInSpeech = false

            // =================================================================
            // PHẦN TRÊN: CHỈ XÉT Ở NHỊP CHỤP ĐẦU TIÊN (stepIndex == 0)
            // =================================================================
            if (stepIndex == 0) {
                val maxTopAnchorY = if (step.viewportHeight > 0f) step.viewportHeight * 0.65f else Float.MAX_VALUE
                val candidateAnchorIdx = working.indexOfFirst { blk ->
                    CHAPTER_ANCHOR_REGEX.matches(blk.text) &&
                        !isExplicitBottomNavPhrase(blk.text) &&
                        blk.rect.top <= maxTopAnchorY
                }
                val anchorIdx = if (candidateAnchorIdx >= 0) {
                    val anchorBlk = working[candidateAnchorIdx]
                    val linesAbove = working.count { it.rect.bottom <= anchorBlk.rect.top + 0.5f && it.text.length >= 18 }
                    val linesBelow = working.count { it.rect.top >= anchorBlk.rect.bottom - 0.5f && !isExplicitBottomNavPhrase(it.text) }
                    // Tránh trường hợp trang ngắn có link "Chương N+1" ở đáy bị nhận nhầm làm tiêu đề đầu chương và xóa sạch thân bài phía trên
                    if (steps.size == 1 && linesAbove >= 3 && linesBelow == 0) -1 else candidateAnchorIdx
                } else {
                    -1
                }
                if (anchorIdx >= 0) {
                    val anchorBlock = working[anchorIdx]
                    val anchorTop = anchorBlock.rect.top
                    val titleHeight = anchorBlock.rect.height.coerceAtLeast(1f)

                    // Xóa toàn bộ block có rect.bottom <= chapterTitleRect.top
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
                            !isExplicitBottomNavPhrase(nextBlk.text)

                        val mutableList = belowOrAtTitle.toMutableList()
                        if (shouldMergeSubtitle && nextBlk != null) {
                            mergedTitleText = joinChapterTitleAndSubtitle(titleBlk.text, nextBlk.text)
                            val mergedRect = WdeOcrRect(
                                left = min(titleBlk.rect.left, nextBlk.rect.left),
                                top = min(titleBlk.rect.top, nextBlk.rect.top),
                                right = max(titleBlk.rect.right, nextBlk.rect.right),
                                bottom = max(titleBlk.rect.bottom, nextBlk.rect.bottom)
                            )
                            mutableList[newAnchorIdx] = WdeOcrBlock(mergedTitleText, mergedRect)
                            mutableList.removeAt(newAnchorIdx + 1)
                        } else {
                            mergedTitleText = titleBlk.text
                        }

                        detectedChapterTitle = mergedTitleText
                        detectedChapterKey = buildChapterKey(mergedTitleText)
                        if (detectedChapterKey.isNotEmpty() && !spokenChapterKeys.add(detectedChapterKey)) {
                            // Chương này đã đọc tiêu đề trước đó -> không đọc lại tiêu đề lần 2
                            skipTitleInSpeech = true
                            mutableList.removeAt(newAnchorIdx)
                            mergedTitleBlockIndex = -1
                        } else {
                            mergedTitleBlockIndex = newAnchorIdx
                        }
                        working = mutableList
                    } else {
                        working = belowOrAtTitle
                    }
                } else {
                    // Nhịp 1 không thấy mốc "Chương ...": CHỈ cắt dải thanh dính đầu trang cố định, KHÔNG xóa thân bài
                    working = stripFixedStickyTopOnly(working, step.viewportHeight, stickyTopCutoffY)
                }
            } else {
                // Từ nhịp chụp thứ 2 trở đi: chỉ cắt dải thanh dính đầu trang cố định (nếu có),
                // KHÔNG chạy lại luật tìm chương và KHÔNG xóa câu thoại ngắn.
                working = stripFixedStickyTopOnly(working, step.viewportHeight, stickyTopCutoffY)
            }

            // =================================================================
            // PHẦN DƯỚI: CHỈ XÉT Ở NHỊP CHẠM ĐÁY (stepIndex == finalStepIndex)
            // =================================================================
            if (stepIndex == finalStepIndex && working.isNotEmpty()) {
                val (trimmedBlocks, extractedTarget) = extractAndTrimBottomNav(
                    blocks = working,
                    viewportWidth = step.viewportWidth,
                    viewportHeight = step.viewportHeight,
                    bottomScrollY = step.scrollY,
                    protectedTitleIndex = mergedTitleBlockIndex
                )
                savedNextTarget = extractedTarget
                working = trimmedBlocks
            }

            val stepLines = working.mapIndexed { idx, blk ->
                TrackedLine(
                    text = blk.text,
                    sourceScrollY = step.scrollY,
                    isChapterTitle = (!skipTitleInSpeech && stepIndex == 0 && idx == mergedTitleBlockIndex)
                )
            }
            if (stepLines.isNotEmpty()) {
                perStepKeptLines.add(stepLines)
            }
        }

        // =====================================================================
        // GHÉP GỐI ĐẦU LIỀN MẠCH GIỮA CÁC NHỊP CHỤP
        // =====================================================================
        val mergedLines = mergeOverlappingSteps(perStepKeptLines)

        // =====================================================================
        // TÁCH THÀNH TỪNG CÂU CÓ INDEX (0..total-1) VÀ sourceScrollY
        // =====================================================================
        var sentences = splitTrackedLinesToSentences(mergedLines)

        // Chốt an toàn: nếu quá trình lọc bố cục vô tình làm rỗng hoàn toàn dù các nhịp chụp có chữ thật,
        // khôi phục các dòng văn bản (chỉ loại cụm điều hướng đáy) để hộp thoại OCR & TTS không bao giờ trắng trơn.
        if (sentences.isEmpty()) {
            val rescuedPerStep = steps.mapNotNull { st ->
                val kept = st.blocks
                    .mapNotNull { blk ->
                        val c = cleanOcrLineText(blk.text)
                        if (c.isEmpty() || isExplicitBottomNavPhrase(c)) null else blk.copy(text = c)
                    }
                    .sortedWith(compareBy<WdeOcrBlock> { it.rect.top }.thenBy { it.rect.left })
                    .map { TrackedLine(text = it.text, sourceScrollY = st.scrollY, isChapterTitle = false) }
                kept.takeIf { it.isNotEmpty() }
            }
            if (rescuedPerStep.isNotEmpty()) {
                sentences = splitTrackedLinesToSentences(mergeOverlappingSteps(rescuedPerStep))
            }
        }

        val resolvedTitle = detectedChapterTitle.ifBlank { fallbackTitle.trim() }
        val resolvedKey = detectedChapterKey.ifBlank { buildChapterKey(resolvedTitle) }
        val headFingerprint = buildHeadFingerprint(
            chapterTitle = resolvedTitle,
            sentences = sentences
        )

        return WdeAssembledRollChapter(
            chapterTitle = resolvedTitle,
            chapterKey = resolvedKey,
            sentences = sentences,
            nextButtonTarget = savedNextTarget,
            bottomScrollY = bottomScrollY,
            headFingerprint = headFingerprint
        )
    }

    /**
     * Dựng dấu vân tay phần đầu chương để so sánh khi chuyển sang N+1 (chờ nội dung đầu N+1 khác hẳn N).
     */
    fun buildHeadFingerprintFromBlocks(blocks: List<WdeOcrBlock>): String {
        val text = blocks
            .sortedWith(compareBy<WdeOcrBlock> { it.rect.top }.thenBy { it.rect.left })
            .take(8)
            .joinToString(" ") { cleanOcrLineText(it.text) }
        return normalizeForCompare(text).take(220)
    }

    /**
     * Kiểm tra xem nội dung đầu trang N+1 đã khác hẳn đầu chương N hay chưa.
     */
    fun isDistinctChapterHead(oldHeadFp: String, newHeadFp: String): Boolean {
        val a = oldHeadFp.trim()
        val b = newHeadFp.trim()
        if (b.length < 18) return false
        if (a.isEmpty()) return true
        if (a == b) return false
        val similarity = computeTokenSimilarity(a, b)
        return similarity < 0.45f
    }

    // =========================================================================
    // Internal 3-Part Layout Helpers
    // =========================================================================

    private fun detectFixedStickyTopHeaderCutoff(steps: List<WdeRollCaptureStep>): Float {
        if (steps.size < 2) return 0f
        val first = steps[0]
        val second = steps[1]
        if (first.viewportHeight <= 0f || second.viewportHeight <= 0f) return 0f
        val maxTopBandY = first.viewportHeight * 0.14f

        val topCandidates0 = first.blocks.filter { it.rect.bottom <= maxTopBandY && cleanOcrLineText(it.text).isNotEmpty() }
        val topCandidates1 = second.blocks.filter { it.rect.bottom <= maxTopBandY && cleanOcrLineText(it.text).isNotEmpty() }
        if (topCandidates0.isEmpty() || topCandidates1.isEmpty()) return 0f

        var stickyMaxBottom = 0f
        for (b0 in topCandidates0) {
            val n0 = normalizeForCompare(b0.text)
            if (n0.isEmpty()) continue
            val matchedInStep1 = topCandidates1.any { b1 ->
                abs(b0.rect.top - b1.rect.top) <= 14f &&
                    abs(b0.rect.bottom - b1.rect.bottom) <= 14f &&
                    (normalizeForCompare(b1.text) == n0 || computeTokenSimilarity(n0, normalizeForCompare(b1.text)) >= 0.85f)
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

    private fun extractAndTrimBottomNav(
        blocks: List<WdeOcrBlock>,
        viewportWidth: Float,
        viewportHeight: Float,
        bottomScrollY: Int,
        protectedTitleIndex: Int
    ): Pair<List<WdeOcrBlock>, WdeSavedNextButtonTarget?> {
        if (blocks.isEmpty()) return blocks to null

        val typicalLineHeight = computeTypicalLineHeight(blocks)
        val removedIndices = LinkedHashSet<Int>()

        // Xét tối đa cụm điều hướng cuối trang (1–2 block cuối, hoặc cùng 1 hàng ngang dưới cùng)
        val lastIdx = blocks.lastIndex
        val minInspectIdx = max(0, lastIdx - 2)
        var inspectedCount = 0

        var idx = lastIdx
        while (idx >= minInspectIdx && inspectedCount < 2) {
            if (idx == protectedTitleIndex) break
            val candidate = blocks[idx]
            val prevBlock = findBlockStrictlyAbove(blocks, idx)
            val matchesKeyword = isExplicitBottomNavPhrase(candidate.text)
            val matchesCenteredDetachedShort = isCenteredShortDetachedBottomNav(
                block = candidate,
                prevBlockAbove = prevBlock,
                viewportWidth = viewportWidth,
                typicalLineHeight = typicalLineHeight
            )
            // Nếu cùng 1 hàng ngang với block vừa bị đánh dấu xóa ở dưới cùng (ví dụ "Chương trước" | "Chương sau")
            val sameRowAsRemoved = removedIndices.any { remIdx ->
                val rem = blocks[remIdx]
                abs(rem.rect.centerY - candidate.rect.centerY) <= typicalLineHeight * 0.65f
            }

            if (matchesKeyword || matchesCenteredDetachedShort || (sameRowAsRemoved && candidate.text.length <= 35 && !endsWithSentencePunctuation(candidate.text))) {
                removedIndices.add(idx)
                if (!sameRowAsRemoved) {
                    inspectedCount++
                }
                idx--
            } else {
                break
            }
        }

        if (removedIndices.isEmpty()) {
            return blocks to null
        }

        // LƯU TỌA ĐỘ NÚT CHUYỂN CHƯƠNG TRƯỚC KHI XÓA CHỮ KHỎI DANH SÁCH ĐỌC
        val navBlocks = removedIndices.sorted().map { blocks[it] }
        val chosenButton = navBlocks.firstOrNull { isNextChapterActionPhrase(it.text) }
            ?: navBlocks.firstOrNull { !isNonNextUiOnlyPhrase(it.text) }
            ?: navBlocks.lastOrNull()

        val savedTarget = if (chosenButton != null && viewportWidth > 0f && viewportHeight > 0f) {
            WdeSavedNextButtonTarget(
                bottomScrollY = bottomScrollY,
                relX = (chosenButton.rect.centerX / viewportWidth).coerceIn(0.05f, 0.95f),
                relY = (chosenButton.rect.centerY / viewportHeight).coerceIn(0.05f, 0.95f),
                labelText = chosenButton.text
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
            if (prev.rect.bottom <= target.rect.top + 4f) {
                return prev
            }
        }
        return blocks.getOrNull(idx - 1)
    }

    private fun isCenteredShortDetachedBottomNav(
        block: WdeOcrBlock,
        prevBlockAbove: WdeOcrBlock?,
        viewportWidth: Float,
        typicalLineHeight: Float
    ): Boolean {
        val text = block.text.trim()
        if (text.isEmpty() || text.length > 35) return false
        if (endsWithSentencePunctuation(text)) return false
        if (viewportWidth <= 0f) return false

        val centerDelta = abs(block.rect.centerX - viewportWidth * 0.5f)
        val isCentered = centerDelta <= viewportWidth * 0.16f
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
    // Overlap Deduplication & Seamless Line Joining
    // =========================================================================

    private fun mergeOverlappingSteps(stepLinesList: List<List<TrackedLine>>): List<TrackedLine> {
        if (stepLinesList.isEmpty()) return emptyList()
        val acc = ArrayList<TrackedLine>(stepLinesList.sumOf { it.size })
        acc.addAll(stepLinesList.first())

        for (stepIdx in 1 until stepLinesList.size) {
            val nextLines = stepLinesList[stepIdx]
            if (nextLines.isEmpty()) continue

            val overlapCount = findLineOverlapCount(acc, nextLines)
            val remaining = if (overlapCount > 0) {
                nextLines.drop(overlapCount)
            } else {
                nextLines
            }
            if (remaining.isEmpty()) continue

            // Nếu dòng cuối nhịp trước chưa kết thúc bằng (. ! ? … " ”) thì nối với dòng đầu nhịp sau bằng 1 khoảng trắng
            if (acc.isNotEmpty()) {
                val lastPrev = acc.last()
                val firstNext = remaining.first()
                if (!lastPrev.isChapterTitle && !endsWithSentencePunctuation(lastPrev.text)) {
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

    private fun findLineOverlapCount(
        prev: List<TrackedLine>,
        next: List<TrackedLine>
    ): Int {
        if (prev.isEmpty() || next.isEmpty()) return 0
        val maxWindow = min(min(prev.size, next.size), 6)

        // Ưu tiên khớp 2–3 (tối đa 6) dòng cuối nhịp trước với đầu nhịp sau
        for (len in maxWindow downTo 2) {
            var allMatch = true
            for (k in 0 until len) {
                val a = prev[prev.size - len + k].text
                val b = next[k].text
                if (!areOcrLinesEquivalent(a, b)) {
                    allMatch = false
                    break
                }
            }
            if (allMatch) return len
        }

        // Trường hợp gối đầu ít hơn 2 dòng (chỉ trùng 1 dòng cuối với dòng đầu)
        if (areOcrLinesEquivalent(prev.last().text, next.first().text)) {
            return 1
        }

        // Trường hợp dòng cuối nhịp trước bị lệch 1 nhịp ngắn trong 3 dòng cuối của `prev`
        val searchTail = min(prev.size, 4)
        for (backOffset in 2..searchTail) {
            val prevIdx = prev.size - backOffset
            if (areOcrLinesEquivalent(prev[prevIdx].text, next.first().text)) {
                var matched = 1
                while (matched < backOffset && matched < next.size &&
                    areOcrLinesEquivalent(prev[prevIdx + matched].text, next[matched].text)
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

    // =========================================================================
    // Sentence Splitting with sourceScrollY Preservation
    // =========================================================================

    private fun splitTrackedLinesToSentences(lines: List<TrackedLine>): List<WdeRollSentence> {
        if (lines.isEmpty()) return emptyList()

        // Gộp các dòng wrapped cùng đoạn (chưa kết câu) để tách câu tự nhiên mà không giữ gãy dòng OCR giữa câu
        val logicalParagraphs = ArrayList<TrackedLine>(lines.size)
        for (line in lines) {
            val text = line.text.trim()
            if (text.isEmpty()) continue
            if (line.isChapterTitle || logicalParagraphs.isEmpty()) {
                logicalParagraphs.add(line.copy(text = text))
                continue
            }
            val prev = logicalParagraphs.last()
            val startsDialogue = text.startsWith("-") || text.startsWith("—") || text.startsWith("–") ||
                text.startsWith("\"") || text.startsWith("“")
            if (!prev.isChapterTitle && !startsDialogue && !endsWithSentencePunctuation(prev.text)) {
                logicalParagraphs[logicalParagraphs.lastIndex] = prev.copy(
                    text = "${prev.text.trimEnd()} $text"
                )
            } else {
                logicalParagraphs.add(line.copy(text = text))
            }
        }

        val out = ArrayList<WdeRollSentence>(logicalParagraphs.size * 2)
        val sentenceBoundaryRegex = Regex("""(?<=[.!?…]["”»)\]]*)\s+""")

        for (para in logicalParagraphs) {
            if (para.isChapterTitle) {
                out.add(WdeRollSentence(index = out.size, text = para.text, sourceScrollY = para.sourceScrollY))
                continue
            }
            val parts = para.text
                .split(sentenceBoundaryRegex)
                .map { it.trim() }
                .filter { it.isNotEmpty() }

            for (part in parts) {
                out.add(WdeRollSentence(index = out.size, text = part, sourceScrollY = para.sourceScrollY))
            }
        }

        return out
    }

    // =========================================================================
    // Text Utilities
    // =========================================================================

    fun endsWithSentencePunctuation(text: String): Boolean {
        val trimmed = text.trimEnd()
        if (trimmed.isEmpty()) return false
        val last = trimmed.last()
        if (last in SENTENCE_END_CHARS) return true
        // Hỗ trợ trường hợp kết bằng dấu ngoặc sau dấu câu như `.)` hoặc `!»`
        if (trimmed.length >= 2 && (last == ')' || last == '»' || last == '\'')) {
            return trimmed[trimmed.length - 2] in SENTENCE_END_CHARS
        }
        return false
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

    private fun buildChapterKey(title: String): String {
        val normalized = normalizeForCompare(title)
        if (normalized.isEmpty()) return ""
        val m = Regex("""^(chuong|hoi|phan|quyen)\s+(\d+|[ivxlcdm]+)""").find(normalized)
        return m?.value ?: normalized.take(80)
    }

    private fun buildHeadFingerprint(
        chapterTitle: String,
        sentences: List<WdeRollSentence>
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
