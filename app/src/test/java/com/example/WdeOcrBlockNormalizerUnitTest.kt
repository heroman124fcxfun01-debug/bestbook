package com.example

import com.example.wde.WdeEpubChapterScanFilter
import com.example.wde.WdeOcrBlock
import com.example.wde.WdeOcrBlockNormalizer
import com.example.wde.WdeOcrRect
import com.example.wde.WdeRollCaptureStep
import com.example.wde.WdeSwipeCapturePage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Unit test cho [WdeOcrBlockNormalizer] xử lý 2 lỗi OCR dùng chung cho cả 2 chế độ quét WDE
 * (Cuộn xuống tìm nút chương sau & Lướt sang ngang):
 * 1. Tên chương in giãn chữ / mất dấu + ghép dòng tên ngay dưới + bỏ dòng ký hiệu trang trí.
 * 2. Chữ cái đầu đoạn viết to (drop-cap khối riêng & dạng tách trong dòng `"K hang"`),
 *    không ghép nhầm các từ đơn hợp lệ như `"Ở đây"`, `"Ô"`, `"Ý"`, `"À"`.
 */
class WdeOcrBlockNormalizerUnitTest {

    private val vpW = 1080f
    private val vpH = 2200f
    private val readingRect = WdeOcrRect(0f, 0f, vpW, vpH)

    @Test
    fun spacedChapterHeading_andSubtitle_andDecorativeSymbols_normalizeCleanlyForBothRollAndSwipe() {
        val rawBlocks = listOf(
            WdeOcrBlock("← Quay lại", WdeOcrRect(24f, 20f, 220f, 60f)),
            WdeOcrBlock("C H Ư Ơ N G  2", WdeOcrRect(330f, 140f, 750f, 182f)),
            WdeOcrBlock("◆", WdeOcrRect(520f, 196f, 560f, 218f)),
            WdeOcrBlock("Khang Cáo", WdeOcrRect(410f, 228f, 670f, 272f)),
            WdeOcrBlock("————————", WdeOcrRect(360f, 286f, 720f, 298f)),
            WdeOcrBlock("Khang Cáo là một thiên thư cổ đại bàn về đạo trị quốc.", WdeOcrRect(60f, 360f, 1020f, 400f)),
            WdeOcrBlock("Nội dung chương này nhấn mạnh đức độ và sự khoan dung.", WdeOcrRect(60f, 430f, 1000f, 470f))
        )

        val normalized = WdeOcrBlockNormalizer.normalizeOcrBlocks(rawBlocks)

        // Dòng trang trí ◆ và ———————— bị xóa sạch; tiêu đề ghép thành đúng "Chương 2: Khang Cáo"
        assertTrue(normalized.none { it.text.contains("◆") || it.text.contains("————") })
        assertTrue(normalized.any { it.text == "Chương 2: Khang Cáo" })
        assertTrue(normalized.none { it.text == "Khang Cáo" })
        assertTrue(normalized.none { it.text == "C H Ư Ơ N G 2" })

        // Kiểm tra xuyên suốt bộ lọc EPUB chế độ (A) Roll: tiêu đề tách riêng, không lặp lại trong nội dung
        val rollResult = WdeEpubChapterScanFilter.filterRollChapter(
            steps = listOf(WdeRollCaptureStep(0, vpW, vpH, normalized))
        )
        assertEquals("chuong 2", rollResult.chapterKey)
        assertEquals("Chương 2: Khang Cáo", rollResult.chapterTitle)
        assertEquals(
            listOf(
                "Khang Cáo là một thiên thư cổ đại bàn về đạo trị quốc.",
                "Nội dung chương này nhấn mạnh đức độ và sự khoan dung."
            ),
            rollResult.paragraphs
        )

        // Kiểm tra xuyên suốt bộ lọc EPUB chế độ (B) Swipe: kết quả đồng nhất, không lặp tiêu đề
        val swipeResult = WdeEpubChapterScanFilter.filterSwipeChapter(
            rawPages = listOf(WdeSwipeCapturePage(0, readingRect, vpW, vpH, normalized))
        )
        assertEquals("chuong 2", swipeResult.chapterKey)
        assertEquals("Chương 2: Khang Cáo", swipeResult.chapterTitle)
        assertEquals(rollResult.paragraphs, swipeResult.paragraphs)
    }

    @Test
    fun spacedChapterHeading_supportsMissingDiacritics_romanNumerals_andAllPrefixes() {
        assertEquals("Chương 2", WdeOcrBlockNormalizer.normalizeSpacedBareChapterHeading("C H U O N G  2"))
        assertEquals("Chương IV", WdeOcrBlockNormalizer.normalizeSpacedBareChapterHeading("c h ư ơ n g   i v"))
        assertEquals("Hồi 12", WdeOcrBlockNormalizer.normalizeSpacedBareChapterHeading("H O I  1 2"))
        assertEquals("Phần II", WdeOcrBlockNormalizer.normalizeSpacedBareChapterHeading("P H Ầ N  I I"))
        assertEquals("Quyển IX", WdeOcrBlockNormalizer.normalizeSpacedBareChapterHeading("Q U Y E N  I X"))
        // Câu dài chứa chữ "Chương 2" không được rút gọn thành tiêu đề trần
        assertEquals(
            null,
            WdeOcrBlockNormalizer.normalizeSpacedBareChapterHeading("Chương 2 kể về hành trình của nhân vật chính")
        )
    }

    @Test
    fun separateDropCapBlock_mergesWithoutSpaceIntoTopmostRightOverlappingLine_andDeletesDropCapBlock() {
        val rawBlocks = listOf(
            WdeOcrBlock("C H U O N G  2", WdeOcrRect(340f, 120f, 740f, 160f)),
            WdeOcrBlock("Khang Cáo", WdeOcrRect(420f, 180f, 660f, 222f)),
            WdeOcrBlock("— ◆ —", WdeOcrRect(440f, 236f, 640f, 254f)),
            // Khối "K" cao 92px >= 1.8 * 40px (72px), nằm bên trái và chồng dọc với 2 dòng thân bài
            WdeOcrBlock("K", WdeOcrRect(60f, 300f, 145f, 392f)),
            WdeOcrBlock("hang Cáo là một thiên thư cổ đại", WdeOcrRect(155f, 304f, 1000f, 344f)),
            WdeOcrBlock("được ghi chép cẩn thận trong Kinh Thư.", WdeOcrRect(155f, 352f, 960f, 392f)),
            WdeOcrBlock("Đoạn tiếp theo hoàn toàn bình thường.", WdeOcrRect(60f, 430f, 920f, 470f))
        )

        val normalized = WdeOcrBlockNormalizer.normalizeOcrBlocks(rawBlocks)

        assertEquals(
            listOf(
                "Chương 2: Khang Cáo",
                "Khang Cáo là một thiên thư cổ đại",
                "được ghi chép cẩn thận trong Kinh Thư.",
                "Đoạn tiếp theo hoàn toàn bình thường."
            ),
            normalized.map { it.text }
        )
        // Khối "K" đã bị xóa, không còn tồn tại riêng lẻ
        assertFalse(normalized.any { it.text == "K" })
        // Dòng đã ghép giữ chiều cao bình thường (40px) và mở rộng mép trái tới vị trí của "K"
        val mergedLine = normalized[1]
        assertEquals(60f, mergedLine.rect.left, 0.5f)
        assertEquals(40f, mergedLine.rect.height, 0.5f)
    }

    @Test
    fun inlineDropCapSplit_K_hang_mergesOnlyOnFirstContentLineOfChapter() {
        val rawBlocks = listOf(
            WdeOcrBlock("Chương 2: Khang Cáo", WdeOcrRect(240f, 140f, 840f, 184f)),
            WdeOcrBlock("K hang Cáo là một thiên thư cổ đại.", WdeOcrRect(60f, 280f, 1000f, 320f)),
            // Dòng nội dung thứ 2 KHÔNG được áp dụng luật ghép inline
            WdeOcrBlock("T rong buổi chiều thu lặng gió.", WdeOcrRect(60f, 350f, 920f, 390f))
        )

        val normalized = WdeOcrBlockNormalizer.normalizeOcrBlocks(rawBlocks)

        assertEquals("Chương 2: Khang Cáo", normalized[0].text)
        assertEquals("Khang Cáo là một thiên thư cổ đại.", normalized[1].text)
        assertEquals("T rong buổi chiều thu lặng gió.", normalized[2].text)

        // Trường hợp trang không có tiêu đề chương nhưng là trang đầu chương vẫn ghép được "K hang"
        val singleLineResult = WdeOcrBlockNormalizer.normalizeOcrBlocks(
            listOf(WdeOcrBlock("K hang Cáo là một thiên...", WdeOcrRect(60f, 120f, 960f, 160f)))
        )
        assertEquals(listOf("Khang Cáo là một thiên..."), singleLineResult.map { it.text })

        // Từ sau viết hoa ("K Hang") KHÔNG được ghép
        val upperSecondResult = WdeOcrBlockNormalizer.normalizeOcrBlocks(
            listOf(WdeOcrBlock("K Hang Cáo là một thiên...", WdeOcrRect(60f, 120f, 960f, 160f)))
        )
        assertEquals(listOf("K Hang Cáo là một thiên..."), upperSecondResult.map { it.text })
    }

    @Test
    fun inlineDropCapSplit_doesNotMergeValidStandaloneFirstWords_likeO_O_Y_A() {
        val cases = listOf(
            "Ở đây không có ai cả.",
            "Ô cửa sổ mở ra khu vườn yên tĩnh.",
            "Ý nghĩ ấy thoáng qua trong đầu hắn.",
            "À mà thôi, chuyện cũ nhắc lại làm gì."
        )

        for (sentence in cases) {
            val raw = listOf(
                WdeOcrBlock("Chương 3: Lặng Lẽ", WdeOcrRect(260f, 140f, 820f, 184f)),
                WdeOcrBlock(sentence, WdeOcrRect(60f, 280f, 1000f, 320f))
            )
            val normalized = WdeOcrBlockNormalizer.normalizeOcrBlocks(raw)
            assertEquals("Must NOT merge standalone first word in '$sentence'", sentence, normalized[1].text)
        }
    }

    @Test
    fun rawFirstPageLogFormatter_includesRawTextAndCoordinates() {
        val raw = listOf(
            WdeOcrBlock("C H Ư Ơ N G  2", WdeOcrRect(330f, 140f, 750f, 182f)),
            WdeOcrBlock("K", WdeOcrRect(60f, 300f, 145f, 392f))
        )
        val logText = WdeOcrBlockNormalizer.formatRawBlocksForLog(raw, usedDomFallback = false)
        assertTrue(logText.contains("[330,140,750,182]"))
        assertTrue(logText.contains("C H Ư Ơ N G  2"))
        assertTrue(logText.contains("[60,300,145,392]"))
        assertTrue(logText.contains("\"K\""))
    }
}
