package com.example

import com.example.data.LibraryManager
import com.example.data.ReaderFontWeight
import com.example.data.ReaderPreferences
import com.example.ui.screens.MeasuredTextLines
import com.example.ui.screens.ReaderLinePaginator
import com.example.ui.screens.ReaderTextLineMeasurer
import com.example.ui.theme.ReaderFontRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReaderLinePaginatorUnitTest {

    /**
     * Giả lập bộ đo dòng chuẩn (lineHeight = 30px, mỗi dòng chứa tối đa [charsPerLine] ký tự,
     * dòng mở đầu đoạn có thụt lề 24dp nên ngắn hơn 4 ký tự).
     */
    private fun fakeWordWrapMeasurer(
        charsPerLine: Int = 32,
        firstLineIndentChars: Int = 4,
        lineHeightPx: Int = 30
    ): ReaderTextLineMeasurer = ReaderTextLineMeasurer { text, isParagraphStart, _ ->
        val bottoms = mutableListOf<Int>()
        val ends = mutableListOf<Int>()
        var cursor = 0
        var lineIndex = 0
        while (cursor < text.length) {
            val budget = if (lineIndex == 0 && isParagraphStart) {
                (charsPerLine - firstLineIndentChars).coerceAtLeast(8)
            } else {
                charsPerLine
            }
            val rawEnd = (cursor + budget).coerceAtMost(text.length)
            val breakIdx = if (rawEnd < text.length) {
                val space = text.lastIndexOf(' ', startIndex = rawEnd)
                if (space > cursor) space else rawEnd
            } else {
                rawEnd
            }
            lineIndex++
            bottoms.add(lineIndex * lineHeightPx)
            ends.add(breakIdx)
            cursor = breakIdx
            while (cursor < text.length && text[cursor] == ' ') cursor++
        }
        if (bottoms.isEmpty()) {
            bottoms.add(lineHeightPx)
            ends.add(text.length)
        }
        MeasuredTextLines(
            totalHeightPx = bottoms.last(),
            lineBottomsPx = bottoms.toIntArray(),
            lineEndOffsets = ends.toIntArray()
        )
    }

    @Test
    fun splitsLongParagraphExactLineByLine_andDisablesIndentOnContinuation() {
        val p0 = "Lời nói của Vương Lâm dung nhập vào trong giọt máu này, khiến giọt máu lóe sáng rực rỡ giữa bầu trời đêm."
        val p1 = "Bị Vương Lâm búng một cái liền bay thẳng về phía trước, xuyên qua tầng mây mù dày đặc rồi biến mất ở chân trời xa."
        // Chiều cao trang 180px = đúng 6 dòng (mỗi dòng 30px), không có tiêu đề trên trang 2
        val pages = ReaderLinePaginator.paginate(
            paragraphs = listOf(p0, p1),
            measurer = fakeWordWrapMeasurer(charsPerLine = 28, firstLineIndentChars = 4, lineHeightPx = 30),
            availableHeightPx = 180,
            firstPageHeaderHeightPx = 60, // Trang 1 còn 120px = vừa đúng 4 dòng
            paragraphGapPx = 12,
            imageBlockHeightPx = 200
        )

        assertTrue("Phải chia thành ít nhất 2 trang", pages.size >= 2)
        // Trang 1 phải tận dụng kín đến sát mép dưới thay vì đẩy cả đoạn sang trang sau
        val page0Slices = pages[0].slices
        assertTrue("Trang 1 phải chứa lát cắt đầu đoạn 0", page0Slices.isNotEmpty())
        assertTrue("Đoạn mở đầu phải được đánh dấu thụt đầu dòng", page0Slices.first().isParagraphStart)

        // Nếu đoạn 0 bị tách sang trang 2, lát cắt tiếp nối trên trang 2 KHÔNG được thụt đầu dòng
        val p0Continuation = pages.drop(1)
            .flatMap { it.slices }
            .firstOrNull { it.paragraphIndex == 0 }
        if (p0Continuation != null) {
            assertFalse(
                "Phần nối tiếp đoạn văn trên trang kế tiếp phải căn thẳng lề trái (không thụt dòng)",
                p0Continuation.isParagraphStart
            )
            assertTrue(
                "startCharInParagraph của lát cắt tiếp nối phải > 0",
                p0Continuation.startCharInParagraph > 0
            )
            // Khớp chính xác chuỗi gốc tại tọa độ ký tự đã lưu
            assertEquals(
                p0.substring(p0Continuation.startCharInParagraph, p0Continuation.endCharInParagraph),
                p0Continuation.text
            )
        }
    }

    @Test
    fun findPageIndexForSpokenWord_tracksSplitParagraphAcrossPages() {
        val longParagraph = buildString {
            repeat(12) { idx ->
                if (idx > 0) append(' ')
                append("Đây là câu thử nghiệm số $idx có đầy đủ dấu tiếng Việt.")
            }
        }
        val pages = ReaderLinePaginator.paginate(
            paragraphs = listOf(longParagraph),
            measurer = fakeWordWrapMeasurer(charsPerLine = 30, firstLineIndentChars = 4, lineHeightPx = 30),
            availableHeightPx = 150,
            firstPageHeaderHeightPx = 30,
            paragraphGapPx = 10,
            imageBlockHeightPx = 180
        )

        assertTrue("Đoạn văn dài phải được chia ra nhiều trang", pages.size >= 3)
        for (pageIdx in pages.indices) {
            val slice = pages[pageIdx].slices.first()
            // Từ đầu tiên của lát cắt trên trang pageIdx phải ánh xạ đúng về pageIdx
            val foundStart = ReaderLinePaginator.findPageIndexForSpokenWord(
                pages = pages,
                paragraphIndex = 0,
                wordStartCharInParagraph = slice.startCharInParagraph
            )
            assertEquals("Đầu lát cắt trang $pageIdx phải trỏ đúng trang $pageIdx", pageIdx, foundStart)

            // Từ giữa lát cắt trên trang pageIdx phải ánh xạ đúng về pageIdx
            val midChar = (slice.startCharInParagraph + slice.endCharInParagraph) / 2
            val foundMid = ReaderLinePaginator.findPageIndexForSpokenWord(
                pages = pages,
                paragraphIndex = 0,
                wordStartCharInParagraph = midChar
            )
            assertEquals("Giữa lát cắt trang $pageIdx phải trỏ đúng trang $pageIdx", pageIdx, foundMid)
        }
    }

    @Test
    fun fontRegistryHas6VietnamesePrintFonts_andAll5WeightVariants() {
        val expectedIds = listOf("literata", "noto_serif", "merriweather", "lora", "be_vietnam_pro", "roboto")
        assertEquals(expectedIds, ReaderFontRegistry.builtInFonts.map { it.id })
        assertEquals("literata", ReaderFontRegistry.DEFAULT_FONT_ID)

        val expectedWeights = listOf(300, 400, 500, 600, 700)
        assertEquals(expectedWeights, ReaderFontWeight.entries.map { it.numericWeight })
        assertEquals(ReaderFontWeight.SEMI_BOLD, ReaderFontWeight.fromKey("semibold"))
    }

    @Test
    fun repaginatesOnMarginAndParagraphSpacingChange_andPreservesExactAnchor() {
        val paragraphs = (0 until 10).map { idx ->
            "Đoạn văn số $idx trình bày rõ ràng với dấu tiếng Việt đầy đủ để kiểm tra chia lại trang khi thay đổi lề trên, lề dưới và khoảng cách đoạn."
        }
        val measurer = fakeWordWrapMeasurer(charsPerLine = 32, firstLineIndentChars = 4, lineHeightPx = 30)

        val compactPages = ReaderLinePaginator.paginate(
            paragraphs = paragraphs,
            measurer = measurer,
            availableHeightPx = 300,
            firstPageHeaderHeightPx = 60,
            paragraphGapPx = 0,
            imageBlockHeightPx = 180
        )

        val spaciousPages = ReaderLinePaginator.paginate(
            paragraphs = paragraphs,
            measurer = measurer,
            availableHeightPx = 210, // Tăng lề trên + lề dưới -> giảm chiều cao khả dụng
            firstPageHeaderHeightPx = 60,
            paragraphGapPx = 32, // Tăng khoảng cách giữa các đoạn
            imageBlockHeightPx = 180
        )

        assertTrue(
            "Tăng lề trên/dưới và khoảng cách đoạn phải làm tăng tổng số trang (${compactPages.size} -> ${spaciousPages.size})",
            spaciousPages.size > compactPages.size
        )

        // Neo vào lát cắt đầu tiên của một trang giữa chương
        val anchorPageIdx = compactPages.size / 2
        val anchorSlice = compactPages[anchorPageIdx].slices.first()
        val relocatedIdx = ReaderLinePaginator.findPageIndexForSpokenWord(
            pages = spaciousPages,
            paragraphIndex = anchorSlice.paragraphIndex,
            wordStartCharInParagraph = anchorSlice.startCharInParagraph
        )
        val relocatedPage = spaciousPages[relocatedIdx]
        assertTrue(
            "Sau khi chia lại trang, trang đích phải chứa chính xác đoạn & ký tự đang đọc",
            relocatedPage.slices.any { slice ->
                slice.paragraphIndex == anchorSlice.paragraphIndex &&
                    anchorSlice.startCharInParagraph in slice.startCharInParagraph until slice.endCharInParagraph
            }
        )
    }

    @Test
    fun readerPreferencesMarginAndParagraphSpacingDefaultsAndSnapping() {
        val defaults = ReaderPreferences()
        assertEquals(20f, defaults.topMarginDp, 0.001f)
        assertEquals(24f, defaults.bottomMarginDp, 0.001f)
        assertEquals(10f, defaults.paragraphSpacingDp, 0.001f)

        assertEquals(8f, LibraryManager.snapFloatStep(value = 2f, step = LibraryManager.STEP_TOP_MARGIN_DP, min = LibraryManager.MIN_TOP_MARGIN_DP, max = LibraryManager.MAX_TOP_MARGIN_DP), 0.001f)
        assertEquals(64f, LibraryManager.snapFloatStep(value = 80f, step = LibraryManager.STEP_TOP_MARGIN_DP, min = LibraryManager.MIN_TOP_MARGIN_DP, max = LibraryManager.MAX_TOP_MARGIN_DP), 0.001f)
        assertEquals(24f, LibraryManager.snapFloatStep(value = 23f, step = LibraryManager.STEP_TOP_MARGIN_DP, min = LibraryManager.MIN_TOP_MARGIN_DP, max = LibraryManager.MAX_TOP_MARGIN_DP), 0.001f)

        assertEquals(12f, LibraryManager.snapFloatStep(value = 5f, step = LibraryManager.STEP_BOTTOM_MARGIN_DP, min = LibraryManager.MIN_BOTTOM_MARGIN_DP, max = LibraryManager.MAX_BOTTOM_MARGIN_DP), 0.001f)
        assertEquals(72f, LibraryManager.snapFloatStep(value = 99f, step = LibraryManager.STEP_BOTTOM_MARGIN_DP, min = LibraryManager.MIN_BOTTOM_MARGIN_DP, max = LibraryManager.MAX_BOTTOM_MARGIN_DP), 0.001f)

        assertEquals(0f, LibraryManager.snapFloatStep(value = -4f, step = LibraryManager.STEP_PARAGRAPH_SPACING_DP, min = LibraryManager.MIN_PARAGRAPH_SPACING_DP, max = LibraryManager.MAX_PARAGRAPH_SPACING_DP), 0.001f)
        assertEquals(32f, LibraryManager.snapFloatStep(value = 40f, step = LibraryManager.STEP_PARAGRAPH_SPACING_DP, min = LibraryManager.MIN_PARAGRAPH_SPACING_DP, max = LibraryManager.MAX_PARAGRAPH_SPACING_DP), 0.001f)
        assertEquals(14f, LibraryManager.snapFloatStep(value = 13.4f, step = LibraryManager.STEP_PARAGRAPH_SPACING_DP, min = LibraryManager.MIN_PARAGRAPH_SPACING_DP, max = LibraryManager.MAX_PARAGRAPH_SPACING_DP), 0.001f)
    }
}
