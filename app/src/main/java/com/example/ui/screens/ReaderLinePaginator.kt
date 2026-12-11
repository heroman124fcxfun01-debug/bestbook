package com.example.ui.screens

import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Constraints
import com.example.data.ReaderMediaToken
import com.example.data.ReaderTranslationMode
import com.example.translation.BookTranslationLogic

/**
 * Một lát cắt đoạn văn bản (hoặc hình ảnh minh họa) hiển thị trên một trang đọc sách.
 * - [isParagraphStart] = true khi lát cắt là phần mở đầu của đoạn văn -> áp dụng thụt đầu dòng 24dp.
 * - [isParagraphStart] = false khi lát cắt là phần tiếp nối từ trang trước -> căn thẳng mép trái (không thụt dòng).
 * - [startCharInParagraph]..[endCharInParagraph] giữ chính xác tọa độ ký tự trong đoạn gốc để
 *   vệt sáng từng chữ (PHẦN 5), chạm nhảy từ và tự động lật trang khớp tuyệt đối 100%.
 */
data class ReaderPageSlice(
    val paragraphIndex: Int,
    val text: String,
    val translatedText: String? = null,
    val startCharInParagraph: Int = 0,
    val endCharInParagraph: Int = text.length,
    val isParagraphStart: Boolean = true
)

data class ReaderPageData(
    val isFirstPageOfChapter: Boolean,
    val slices: List<ReaderPageSlice>
) {
    val firstParagraphIndex: Int
        get() = slices.firstOrNull()?.paragraphIndex ?: 0
}

/**
 * Kết quả đo dòng chính xác cho một khối văn bản, tách biệt giao diện để kiểm thử đơn vị (JVM)
 * và kết nối trực tiếp với Jetpack Compose [TextMeasurer] khi chạy trên thiết bị.
 */
data class MeasuredTextLines(
    val totalHeightPx: Int,
    val lineBottomsPx: IntArray,
    val lineEndOffsets: IntArray
) {
    val lineCount: Int
        get() = lineBottomsPx.size
}

fun interface ReaderTextLineMeasurer {
    fun measure(text: String, isParagraphStart: Boolean, isTranslationSubtext: Boolean): MeasuredTextLines
}

/**
 * Bộ đo dòng chính xác bằng Jetpack Compose [TextMeasurer] dựa đúng trên font chữ, cỡ chữ,
 * độ đậm (300..700), giãn dòng, giãn chữ, căn đều hai bên và thụt đầu dòng 24dp.
 */
fun createComposeTextLineMeasurer(
    textMeasurer: TextMeasurer,
    contentWidthPx: Int,
    bodyStyleWithIndent: TextStyle,
    bodyStyleNoIndent: TextStyle,
    viStyleWithIndent: TextStyle,
    viStyleNoIndent: TextStyle
): ReaderTextLineMeasurer {
    val safeWidth = contentWidthPx.coerceAtLeast(64)
    val constraints = Constraints(maxWidth = safeWidth)
    return ReaderTextLineMeasurer { text, isParagraphStart, isTranslationSubtext ->
        val style = when {
            isTranslationSubtext && isParagraphStart -> viStyleWithIndent
            isTranslationSubtext -> viStyleNoIndent
            isParagraphStart -> bodyStyleWithIndent
            else -> bodyStyleNoIndent
        }
        val result = textMeasurer.measure(
            text = text,
            style = style,
            constraints = constraints
        )
        val count = result.lineCount.coerceAtLeast(1)
        val bottoms = IntArray(count)
        val ends = IntArray(count)
        for (i in 0 until count) {
            bottoms[i] = kotlin.math.ceil(result.getLineBottom(i).toDouble()).toInt()
            ends[i] = result.getLineEnd(i, visibleEnd = true).coerceIn(1, text.length.coerceAtLeast(1))
        }
        MeasuredTextLines(
            totalHeightPx = result.size.height.coerceAtLeast(bottoms.lastOrNull() ?: 1),
            lineBottomsPx = bottoms,
            lineEndOffsets = ends
        )
    }
}

/**
 * Thuật toán chia trang chính xác theo từng dòng (Line-by-Line Pagination):
 * - Lấp đầy văn bản kín đều xuống sát mép lề dưới của mọi trang (loại bỏ khoảng trống lớn thừa ở nửa dưới trang).
 * - Nếu đoạn văn dài tràn quá mép dưới, tự động ngắt chính xác tại dòng cuối cùng còn nằm gọn trên trang hiện tại
 *   và đẩy các dòng còn lại lên đầu trang kế tiếp (không thụt đầu dòng cho phần nối tiếp).
 */
object ReaderLinePaginator {

    private const val MAX_PAGINATION_CACHE_ENTRIES = 8
    private val paginationCacheLock = Any()
    private val paginationLruCache = object : LinkedHashMap<String, List<ReaderPageData>>(12, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, List<ReaderPageData>>?): Boolean {
            return size > MAX_PAGINATION_CACHE_ENTRIES
        }
    }

    /**
     * Phiên bản có bộ nhớ đệm LRU trong RAM cho kết quả phân trang.
     * Khi người dùng chạm đĩa than đang quay để quay lại màn hình đọc sách đang phát,
     * trang đã phân bổ sẵn được lấy ra ngay (< 0.1ms) thay vì đo lại toàn bộ đoạn văn trên main thread
     * ngay giữa animation chuyển màn hình.
     */
    fun paginateCached(
        cacheKey: String,
        paragraphs: List<String>,
        measurer: ReaderTextLineMeasurer,
        availableHeightPx: Int,
        firstPageHeaderHeightPx: Int,
        paragraphGapPx: Int,
        imageBlockHeightPx: Int,
        bilingualInnerGapPx: Int = 12,
        translationMode: ReaderTranslationMode = ReaderTranslationMode.OFF,
        translatedParagraphs: Map<Int, String> = emptyMap(),
        firstImageBlockHeightPx: Int = imageBlockHeightPx
    ): List<ReaderPageData> {
        synchronized(paginationCacheLock) {
            paginationLruCache[cacheKey]?.let { return it }
        }
        val computed = paginate(
            paragraphs = paragraphs,
            measurer = measurer,
            availableHeightPx = availableHeightPx,
            firstPageHeaderHeightPx = firstPageHeaderHeightPx,
            paragraphGapPx = paragraphGapPx,
            imageBlockHeightPx = imageBlockHeightPx,
            bilingualInnerGapPx = bilingualInnerGapPx,
            translationMode = translationMode,
            translatedParagraphs = translatedParagraphs,
            firstImageBlockHeightPx = firstImageBlockHeightPx
        )
        synchronized(paginationCacheLock) {
            paginationLruCache[cacheKey] = computed
        }
        return computed
    }

    fun paginate(
        paragraphs: List<String>,
        measurer: ReaderTextLineMeasurer,
        availableHeightPx: Int,
        firstPageHeaderHeightPx: Int,
        paragraphGapPx: Int,
        imageBlockHeightPx: Int,
        bilingualInnerGapPx: Int = 12,
        translationMode: ReaderTranslationMode = ReaderTranslationMode.OFF,
        translatedParagraphs: Map<Int, String> = emptyMap(),
        firstImageBlockHeightPx: Int = imageBlockHeightPx
    ): List<ReaderPageData> {
        if (paragraphs.isEmpty()) {
            return listOf(ReaderPageData(isFirstPageOfChapter = true, slices = emptyList()))
        }

        val safePageHeight = availableHeightPx.coerceAtLeast(120)
        val safeGap = paragraphGapPx.coerceAtLeast(0)
        val safeHeaderReserve = firstPageHeaderHeightPx.coerceIn(0, (safePageHeight * 0.45f).toInt())

        val pages = mutableListOf<ReaderPageData>()
        var currentSlices = mutableListOf<ReaderPageSlice>()
        var isFirstPage = true
        var usedHeightPx = safeHeaderReserve

        fun flushPage() {
            if (currentSlices.isNotEmpty() || isFirstPage) {
                pages.add(ReaderPageData(isFirstPageOfChapter = isFirstPage, slices = currentSlices))
                currentSlices = mutableListOf()
                isFirstPage = false
                usedHeightPx = 0
            }
        }

        for (paraIdx in paragraphs.indices) {
            val rawOriginal = paragraphs[paraIdx].trim()
            if (rawOriginal.isEmpty()) continue

            // Hình ảnh minh họa trong EPUB/PDF: luôn giữ nguyên khối trên 1 trang
            if (ReaderMediaToken.isImageParagraph(rawOriginal)) {
                val targetImageHeight = if (isFirstPage && currentSlices.isEmpty()) {
                    firstImageBlockHeightPx
                } else {
                    imageBlockHeightPx
                }
                val needed = targetImageHeight.coerceIn(160, safePageHeight)
                val gapBefore = if (currentSlices.isNotEmpty()) safeGap else 0
                if (usedHeightPx + gapBefore + needed > safePageHeight && currentSlices.isNotEmpty()) {
                    flushPage()
                }
                val activeGap = if (currentSlices.isNotEmpty()) safeGap else 0
                currentSlices.add(
                    ReaderPageSlice(
                        paragraphIndex = paraIdx,
                        text = rawOriginal,
                        startCharInParagraph = 0,
                        endCharInParagraph = rawOriginal.length,
                        isParagraphStart = true
                    )
                )
                usedHeightPx += activeGap + needed
                continue
            }

            val fullTranslated = translatedParagraphs[paraIdx]?.trim()?.takeIf { it.isNotEmpty() }
            val baseParagraph = if (translationMode == ReaderTranslationMode.REPLACE && fullTranslated != null) {
                fullTranslated
            } else {
                rawOriginal
            }
            val totalBaseLen = baseParagraph.length.coerceAtLeast(1)
            var consumedChars = 0

            while (consumedChars < baseParagraph.length) {
                val remaining = baseParagraph.substring(consumedChars)
                if (remaining.isEmpty()) break

                val isParagraphStart = (consumedChars == 0)
                val gapBefore = if (currentSlices.isNotEmpty()) safeGap else 0
                val spaceLeftPx = safePageHeight - usedHeightPx - gapBefore

                if (spaceLeftPx <= 0) {
                    if (currentSlices.isNotEmpty() || (isFirstPage && usedHeightPx > 0)) {
                        flushPage()
                        continue
                    }
                }

                val measuredPrimary = measurer.measure(
                    text = remaining,
                    isParagraphStart = isParagraphStart,
                    isTranslationSubtext = false
                )

                val remStartRatio = consumedChars.toFloat() / totalBaseLen.toFloat()
                val currentViSlice = if (translationMode == ReaderTranslationMode.BILINGUAL && fullTranslated != null) {
                    BookTranslationLogic.sliceTranslatedTextProportionally(fullTranslated, remStartRatio, 1f)
                } else {
                    fullTranslated
                }
                val measuredViHeightPx = if (translationMode == ReaderTranslationMode.BILINGUAL) {
                    if (!currentViSlice.isNullOrBlank()) {
                        measurer.measure(
                            text = currentViSlice,
                            isParagraphStart = isParagraphStart,
                            isTranslationSubtext = true
                        ).totalHeightPx + bilingualInnerGapPx
                    } else {
                        (measuredPrimary.totalHeightPx * 0.85f).toInt().coerceAtLeast(24) + bilingualInnerGapPx
                    }
                } else {
                    0
                }

                val totalBlockHeightPx = measuredPrimary.totalHeightPx + measuredViHeightPx

                // Trường hợp 1: Toàn bộ phần còn lại của đoạn nằm gọn trên trang hiện tại
                if (totalBlockHeightPx <= spaceLeftPx) {
                    currentSlices.add(
                        ReaderPageSlice(
                            paragraphIndex = paraIdx,
                            text = remaining,
                            translatedText = currentViSlice,
                            startCharInParagraph = consumedChars,
                            endCharInParagraph = consumedChars + remaining.length,
                            isParagraphStart = isParagraphStart
                        )
                    )
                    usedHeightPx += gapBefore + totalBlockHeightPx
                    consumedChars = baseParagraph.length
                    continue
                }

                // Trường hợp 2: Đoạn vượt quá lề dưới -> cắt chính xác tại dòng cuối cùng còn vừa khung trang
                val primaryBudgetPx = if (translationMode == ReaderTranslationMode.BILINGUAL && totalBlockHeightPx > 0) {
                    val ratio = measuredPrimary.totalHeightPx.toFloat() / totalBlockHeightPx.toFloat()
                    ((spaceLeftPx - bilingualInnerGapPx) * ratio).toInt()
                } else {
                    spaceLeftPx
                }

                var lastFitLine = -1
                for (lineIdx in 0 until measuredPrimary.lineCount) {
                    if (measuredPrimary.lineBottomsPx[lineIdx] <= primaryBudgetPx) {
                        lastFitLine = lineIdx
                    } else {
                        break
                    }
                }

                if (lastFitLine >= 0) {
                    val rawCut = measuredPrimary.lineEndOffsets[lastFitLine].coerceIn(1, remaining.length)
                    val head = remaining.substring(0, rawCut).trimEnd()
                    if (head.isNotEmpty()) {
                        val endRatio = ((consumedChars + rawCut).toFloat() / totalBaseLen.toFloat())
                            .coerceIn(remStartRatio, 1f)
                        val headVi = if (translationMode == ReaderTranslationMode.BILINGUAL && fullTranslated != null) {
                            BookTranslationLogic.sliceTranslatedTextProportionally(
                                fullTranslated,
                                remStartRatio,
                                endRatio
                            )
                        } else {
                            fullTranslated
                        }
                        currentSlices.add(
                            ReaderPageSlice(
                                paragraphIndex = paraIdx,
                                text = head,
                                translatedText = headVi,
                                startCharInParagraph = consumedChars,
                                endCharInParagraph = consumedChars + head.length,
                                isParagraphStart = isParagraphStart
                            )
                        )
                    }
                    var nextLocal = rawCut
                    while (nextLocal < remaining.length && remaining[nextLocal].isWhitespace()) {
                        nextLocal++
                    }
                    consumedChars += nextLocal.coerceAtLeast(1)
                    flushPage()
                } else {
                    // Không còn đủ chỗ cho dù chỉ 1 dòng -> sang trang mới nếu trang hiện tại đã có nội dung/tiêu đề
                    if (currentSlices.isNotEmpty() || (isFirstPage && usedHeightPx > 0)) {
                        flushPage()
                    } else {
                        // Bảo vệ chống vòng lặp vô hạn trên màn hình siêu nhỏ / cỡ chữ 48sp: ép lấy ít nhất dòng đầu tiên
                        val forcedCut = measuredPrimary.lineEndOffsets.firstOrNull()
                            ?.coerceIn(1, remaining.length)
                            ?: remaining.length
                        val head = remaining.substring(0, forcedCut).trimEnd().ifEmpty {
                            remaining.substring(0, forcedCut)
                        }
                        val endRatio = ((consumedChars + forcedCut).toFloat() / totalBaseLen.toFloat())
                            .coerceIn(remStartRatio, 1f)
                        val headVi = if (translationMode == ReaderTranslationMode.BILINGUAL && fullTranslated != null) {
                            BookTranslationLogic.sliceTranslatedTextProportionally(
                                fullTranslated,
                                remStartRatio,
                                endRatio
                            )
                        } else {
                            fullTranslated
                        }
                        currentSlices.add(
                            ReaderPageSlice(
                                paragraphIndex = paraIdx,
                                text = head,
                                translatedText = headVi,
                                startCharInParagraph = consumedChars,
                                endCharInParagraph = consumedChars + head.length,
                                isParagraphStart = isParagraphStart
                            )
                        )
                        var nextLocal = forcedCut
                        while (nextLocal < remaining.length && remaining[nextLocal].isWhitespace()) {
                            nextLocal++
                        }
                        consumedChars += nextLocal.coerceAtLeast(1)
                        flushPage()
                    }
                }
            }
        }

        if (currentSlices.isNotEmpty() || pages.isEmpty()) {
            pages.add(ReaderPageData(isFirstPageOfChapter = isFirstPage, slices = currentSlices))
        }
        return pages
    }

    /**
     * Tìm chính xác trang đang chứa từ đang phát giọng đọc (PHẦN 5), kể cả khi một đoạn văn dài
     * bị chia đôi sang 2 hoặc nhiều trang kế tiếp nhau.
     */
    fun findPageIndexForSpokenWord(
        pages: List<ReaderPageData>,
        paragraphIndex: Int,
        wordStartCharInParagraph: Int
    ): Int {
        if (pages.isEmpty()) return 0
        if (wordStartCharInParagraph >= 0) {
            // 1. Khớp chính xác lát cắt chứa ký tự bắt đầu của từ đang tô sáng
            val exactWordPage = pages.indexOfFirst { page ->
                page.slices.any { slice ->
                    slice.paragraphIndex == paragraphIndex &&
                        wordStartCharInParagraph >= slice.startCharInParagraph &&
                        wordStartCharInParagraph < slice.endCharInParagraph
                }
            }
            if (exactWordPage >= 0) return exactWordPage

            // 2. Trường hợp vị trí từ rơi sát khoảng trắng giữa hai lát cắt cùng một đoạn
            val nearestSlicePage = pages.indexOfLast { page ->
                page.slices.any { slice ->
                    slice.paragraphIndex == paragraphIndex &&
                        slice.startCharInParagraph <= wordStartCharInParagraph
                }
            }
            if (nearestSlicePage >= 0) return nearestSlicePage
        }
        return findPageIndexForParagraph(pages, paragraphIndex)
    }

    fun findPageIndexForParagraph(pages: List<ReaderPageData>, paragraphIndex: Int): Int {
        if (pages.isEmpty()) return 0
        val exact = pages.indexOfFirst { page ->
            page.slices.any { it.paragraphIndex == paragraphIndex }
        }
        if (exact >= 0) return exact
        val nearest = pages.indexOfLast { it.firstParagraphIndex <= paragraphIndex }
        return nearest.coerceAtLeast(0)
    }
}
