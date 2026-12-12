package com.example

import com.example.wde.ChapterScanResult
import com.example.wde.NextChapterTrigger
import com.example.wde.WdeEpubBuilder
import com.example.wde.WdeEpubChapterScanFilter
import com.example.wde.WdeHeaderCutCacheKey
import com.example.wde.WdeOcrBlock
import com.example.wde.WdeOcrRect
import com.example.wde.WdeRollCaptureStep
import com.example.wde.WdeSwipeCapturePage
import com.example.wde.WdeSwipeHeaderCutCache
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Bộ kiểm thử đơn vị JUnit4 cho bộ lọc quét gom EPUB (`WdeEpubChapterScanFilter` + `WdeEpubBuilder`)
 * ở cả hai chế độ:
 * (A) Cuộn xuống tìm nút chương sau (Roll)
 * (B) Vuốt sang trang (Swipe)
 */
class WdeEpubChapterScanFilterUnitTest {

    private val vpW = 1080f
    private val vpH = 2200f
    private val readingRect = WdeOcrRect(0f, 0f, vpW, vpH)

    @Test
    fun rollMode_stripsUiAboveChapter5_doesNotDuplicateTitle_removesNextButtonAndReturnsValidClickPoint() {
        val step0 = WdeRollCaptureStep(
            scrollY = 0,
            viewportWidth = vpW,
            viewportHeight = vpH,
            blocks = listOf(
                // Thanh dính & UI phía trên mốc Chương 5 -> phải bị xóa sạch
                WdeOcrBlock("← Quay lại", WdeOcrRect(24f, 20f, 220f, 64f)),
                WdeOcrBlock("Mục lục", WdeOcrRect(860f, 20f, 1040f, 64f)),
                WdeOcrBlock("Trang chủ > Tiên Hiệp > Phàm Nhân", WdeOcrRect(40f, 92f, 780f, 128f)),
                // Mốc tiêu đề chương + 1 dòng tên chương ngay dưới (gap = 20px <= 1.2 * 40px)
                WdeOcrBlock("Chương 5", WdeOcrRect(380f, 190f, 700f, 230f)),
                WdeOcrBlock("Đêm Mưa Cổ Tháp", WdeOcrRect(300f, 250f, 780f, 290f)),
                // Thân bài (có dòng bị gãy giữa câu ở cuối nhịp 0 để kiểm tra nối đoạn EPUB)
                WdeOcrBlock("Hắn bước vào cổ tháp. Gió lạnh thổi qua hành lang.", WdeOcrRect(60f, 400f, 1020f, 440f)),
                WdeOcrBlock("— Đi.", WdeOcrRect(60f, 480f, 220f, 520f)),
                WdeOcrBlock("— Ừ!", WdeOcrRect(60f, 550f, 220f, 590f)),
                WdeOcrBlock("Ánh đèn leo lét hắt bóng dài xuống nền đá", WdeOcrRect(60f, 1960f, 1010f, 2000f))
            )
        )

        val step1Bottom = WdeRollCaptureStep(
            scrollY = 1720,
            viewportWidth = vpW,
            viewportHeight = vpH,
            blocks = listOf(
                // Thanh dính đầu trang lặp ở nhịp 1 -> chỉ cắt dải sticky header
                WdeOcrBlock("← Quay lại", WdeOcrRect(24f, 20f, 220f, 64f)),
                WdeOcrBlock("Mục lục", WdeOcrRect(860f, 20f, 1040f, 64f)),
                // Gối đầu từ nhịp 0 + phần nối tiếp của câu
                WdeOcrBlock("Ánh đèn leo lét hắt bóng dài xuống nền đá", WdeOcrRect(60f, 220f, 1010f, 260f)),
                WdeOcrBlock("khiến ai nấy đều bất giác rùng mình.", WdeOcrRect(60f, 280f, 960f, 320f)),
                WdeOcrBlock("Đột nhiên, một tiếng chuông trầm vang lên.", WdeOcrRect(60f, 380f, 980f, 420f)),
                // Cụm điều hướng cuối chương -> phải lấy ClickPoint TRƯỚC khi xóa khỏi paragraphs
                WdeOcrBlock("Ấn để sang trang", WdeOcrRect(320f, 1920f, 760f, 1980f)),
                WdeOcrBlock("12/30", WdeOcrRect(480f, 2120f, 600f, 2152f))
            )
        )

        val result = WdeEpubChapterScanFilter.filterRollChapter(listOf(step0, step1Bottom))

        assertEquals("chuong 5", result.chapterKey)
        assertEquals("Chương 5: Đêm Mưa Cổ Tháp", result.chapterTitle)

        // Không còn UI trên, không lặp tiêu đề, không còn nút "Ấn để sang trang" hay footer "12/30"
        val joinedBody = result.paragraphs.joinToString("\n")
        assertFalse(joinedBody.contains("Quay lại"))
        assertFalse(joinedBody.contains("Mục lục"))
        assertFalse(joinedBody.contains("Trang chủ"))
        assertFalse(joinedBody.contains("Chương 5"))
        assertFalse(joinedBody.contains("Đêm Mưa Cổ Tháp"))
        assertFalse(joinedBody.contains("Ấn để sang trang"))
        assertFalse(joinedBody.contains("12/30"))

        // Đúng chuẩn đoạn EPUB: không tách vụn câu, không gộp 2 đoạn thoại ngắn, nối dòng gãy qua nhịp
        assertEquals(
            listOf(
                "Hắn bước vào cổ tháp. Gió lạnh thổi qua hành lang.",
                "— Đi.",
                "— Ừ!",
                "Ánh đèn leo lét hắt bóng dài xuống nền đá khiến ai nấy đều bất giác rùng mình.",
                "Đột nhiên, một tiếng chuông trầm vang lên."
            ),
            result.paragraphs
        )

        // Phải trả về ClickPoint hợp lệ với đúng tọa độ tâm nút & bottomScrollY
        assertTrue(result.nextTrigger is NextChapterTrigger.ClickPoint)
        val click = result.nextTrigger as NextChapterTrigger.ClickPoint
        assertEquals(540f, click.x, 0.5f)
        assertEquals(1950f, click.y, 0.5f)
        assertEquals(1720, click.bottomScrollY)
        assertEquals(0, click.lastPageIndex)
    }

    @Test
    fun swipeMode_pages2And3RepeatedTopHeader_computesExactHeaderCutYAndRemovesFromPage2Onward() {
        val cache = WdeSwipeHeaderCutCache()
        val cacheKey = WdeHeaderCutCacheKey(domain = "truyen.example.com", fontSignature = "serif|18|sepia")

        val page1 = WdeSwipeCapturePage(
            pageIndex = 0,
            readingRect = readingRect,
            viewportWidth = vpW,
            viewportHeight = vpH,
            blocks = listOf(
                // Dải trên headerCutY ở trang 1 không khớp tiêu đề chương -> phải bị xóa
                WdeOcrBlock("Phàm Nhân Tu Tiên", WdeOcrRect(40f, 24f, 460f, 52f)),
                // Tiêu đề chương nằm trên trang 1 -> tách vào chapterTitle
                WdeOcrBlock("Chương 12: Tĩnh Tâm Quyết", WdeOcrRect(120f, 180f, 920f, 226f)),
                // Thân bài trang 1 (chiều cao dòng chuẩn = 40px)
                WdeOcrBlock("Hàn Lập ngồi xếp bằng trên phiến đá xanh.", WdeOcrRect(60f, 340f, 1020f, 380f)),
                WdeOcrBlock("Linh khí xung quanh từ từ hội tụ về phía", WdeOcrRect(60f, 420f, 1010f, 460f)),
                WdeOcrBlock("1/3", WdeOcrRect(940f, 2120f, 1030f, 2150f))
            )
        )

        val page2 = WdeSwipeCapturePage(
            pageIndex = 1,
            readingRect = readingRect,
            viewportWidth = vpW,
            viewportHeight = vpH,
            blocks = listOf(
                // Header lặp ở trang 2 (top = 24 <= 12% của 2200 = 264, bottom = 52)
                WdeOcrBlock("Phàm Nhân Tu Tiên", WdeOcrRect(40f, 24f, 460f, 52f)),
                WdeOcrBlock("đan điền của hắn như dòng suối mát.", WdeOcrRect(60f, 140f, 980f, 180f)),
                WdeOcrBlock("Sau ba canh giờ, hắn khẽ mở mắt.", WdeOcrRect(60f, 240f, 950f, 280f)),
                WdeOcrBlock("2/3 • 66%", WdeOcrRect(880f, 2120f, 1030f, 2150f))
            )
        )

        val page3 = WdeSwipeCapturePage(
            pageIndex = 2,
            readingRect = readingRect,
            viewportWidth = vpW,
            viewportHeight = vpH,
            blocks = listOf(
                // Header lặp ở trang 3 (|top2 - top3| = 3px <= 6px, bottom = 55 -> headerCutY = max(52, 55) = 55)
                WdeOcrBlock("Phàm Nhân Tu Tiên", WdeOcrRect(40f, 27f, 460f, 55f)),
                WdeOcrBlock("Sắc trời bên ngoài đã hửng sáng.", WdeOcrRect(60f, 140f, 940f, 180f)),
                WdeOcrBlock("3/3 • 100%", WdeOcrRect(870f, 2120f, 1030f, 2150f))
            )
        )

        val detectedCutY = WdeEpubChapterScanFilter.detectRepeatedTopHeaderCutY(listOf(page1, page2, page3))
        assertEquals(55f, detectedCutY, 0.01f)

        val result = WdeEpubChapterScanFilter.filterSwipeChapter(
            rawPages = listOf(page1, page2, page3),
            headerCutCache = cache,
            cacheKey = cacheKey
        )

        assertEquals(55f, cache.getIfMatches(cacheKey) ?: 0f, 0.01f)
        assertEquals("chuong 12", result.chapterKey)
        assertEquals("Chương 12: Tĩnh Tâm Quyết", result.chapterTitle)
        assertEquals(NextChapterTrigger.HorizontalSwipe, result.nextTrigger)

        assertEquals(
            listOf(
                "Hàn Lập ngồi xếp bằng trên phiến đá xanh.",
                "Linh khí xung quanh từ từ hội tụ về phía đan điền của hắn như dòng suối mát.",
                "Sau ba canh giờ, hắn khẽ mở mắt.",
                "Sắc trời bên ngoài đã hửng sáng."
            ),
            result.paragraphs
        )

        // Kiểm tra không còn header lặp & không còn footer số trang/%
        val allText = result.paragraphs.joinToString("\n")
        assertFalse(allText.contains("Phàm Nhân Tu Tiên"))
        assertFalse(allText.contains("1/3"))
        assertFalse(allText.contains("2/3"))
        assertFalse(allText.contains("3/3"))

        // Đổi cỡ chữ hoặc domain phải reset headerCutY về 0
        val newFontKey = WdeHeaderCutCacheKey(domain = "truyen.example.com", fontSignature = "serif|22|sepia")
        assertTrue(cache.resetIfContextChanged(newFontKey))
        assertEquals(null, cache.getIfMatches(newFontKey))
    }

    @Test
    fun duplicateTitleInFirstBodyParagraph_xhtmlHasExactlyOneH1AndNoDuplicateTitleParagraph() {
        val rollStep = WdeRollCaptureStep(
            scrollY = 0,
            viewportWidth = vpW,
            viewportHeight = vpH,
            blocks = listOf(
                WdeOcrBlock("Chương 8: Bí Mật Ngọc Bội", WdeOcrRect(160f, 120f, 920f, 168f)),
                // Đoạn đầu thân bài lặp lại đúng tiêu đề chương
                WdeOcrBlock("Chương 8: Bí Mật Ngọc Bội", WdeOcrRect(60f, 260f, 920f, 300f)),
                WdeOcrBlock("Miếng ngọc bội phát ra ánh sáng xanh dịu nhẹ.", WdeOcrRect(60f, 360f, 1000f, 400f)),
                WdeOcrBlock("Hắn vội nắm chặt nó trong lòng bàn tay.", WdeOcrRect(60f, 450f, 960f, 490f))
            )
        )

        val scanResult = WdeEpubChapterScanFilter.filterRollChapter(listOf(rollStep))
        assertEquals("Chương 8: Bí Mật Ngọc Bội", scanResult.chapterTitle)
        assertEquals(
            listOf(
                "Miếng ngọc bội phát ra ánh sáng xanh dịu nhẹ.",
                "Hắn vội nắm chặt nó trong lòng bàn tay."
            ),
            scanResult.paragraphs
        )

        // Trường hợp caller truyền trực tiếp ChapterScanResult có đoạn đầu lặp tiêu đề vào WdeEpubBuilder
        val rawWithDuplicate = ChapterScanResult(
            chapterKey = "chuong 8",
            chapterTitle = "Chương 8: Bí Mật Ngọc Bội",
            paragraphs = listOf(
                "Chương 8: Bí Mật Ngọc Bội",
                "Miếng ngọc bội phát ra ánh sáng xanh dịu nhẹ.",
                "Hắn vội nắm chặt nó trong lòng bàn tay."
            ),
            nextTrigger = NextChapterTrigger.HorizontalSwipe
        )
        val xhtml = WdeEpubBuilder.buildChapterXhtml(rawWithDuplicate)

        val h1Count = Regex("""<h1\b[^>]*>""").findAll(xhtml).count()
        assertEquals(1, h1Count)
        assertTrue(xhtml.contains("<h1>Chương 8: Bí Mật Ngọc Bội</h1>"))
        assertFalse(xhtml.contains("<p>Chương 8: Bí Mật Ngọc Bội</p>"))
        assertTrue(xhtml.contains("<p>Miếng ngọc bội phát ra ánh sáng xanh dịu nhẹ.</p>"))
        assertTrue(xhtml.contains("<p>Hắn vội nắm chặt nó trong lòng bàn tay.</p>"))
    }

    @Test
    fun swipeMode_encountersChapter6Boundary_stopsChapter5CleanlyWithoutMerging() {
        val page1OfCh5 = WdeSwipeCapturePage(
            pageIndex = 0,
            readingRect = readingRect,
            viewportWidth = vpW,
            viewportHeight = vpH,
            blocks = listOf(
                WdeOcrBlock("Chương 5: Khởi Hành", WdeOcrRect(180f, 140f, 900f, 186f)),
                WdeOcrBlock("Bình minh ló rạng phía chân trời đông.", WdeOcrRect(60f, 300f, 980f, 340f)),
                WdeOcrBlock("Đoàn người lặng lẽ rời khỏi sơn trang.", WdeOcrRect(60f, 380f, 980f, 420f))
            )
        )

        val page2OfCh5 = WdeSwipeCapturePage(
            pageIndex = 1,
            readingRect = readingRect,
            viewportWidth = vpW,
            viewportHeight = vpH,
            blocks = listOf(
                WdeOcrBlock("Chương 5: Khởi Hành", WdeOcrRect(40f, 24f, 440f, 50f)),
                WdeOcrBlock("Trước mặt họ là dãy núi trùng điệp.", WdeOcrRect(60f, 140f, 960f, 180f)),
                WdeOcrBlock("Mọi chuyện từ đây mới thực sự bắt đầu.", WdeOcrRect(60f, 230f, 980f, 270f))
            )
        )

        // Trang 3 đã bước sang mốc mở đầu Chương 6 -> phải dừng ở cuối Chương 5, KHÔNG nuốt Chương 6
        val page1OfCh6 = WdeSwipeCapturePage(
            pageIndex = 2,
            readingRect = readingRect,
            viewportWidth = vpW,
            viewportHeight = vpH,
            blocks = listOf(
                WdeOcrBlock("Chương 6: Gặp Gỡ Trên Đường", WdeOcrRect(160f, 140f, 920f, 186f)),
                WdeOcrBlock("Giữa rừng trúc xuất hiện một lão nhân áo xám.", WdeOcrRect(60f, 300f, 1000f, 340f))
            )
        )

        val result = WdeEpubChapterScanFilter.filterSwipeChapter(
            rawPages = listOf(page1OfCh5, page2OfCh5, page1OfCh6)
        )

        assertEquals("chuong 5", result.chapterKey)
        assertEquals("Chương 5: Khởi Hành", result.chapterTitle)
        assertEquals(NextChapterTrigger.AlreadyAtNextBoundary, result.nextTrigger)

        assertEquals(
            listOf(
                "Bình minh ló rạng phía chân trời đông.",
                "Đoàn người lặng lẽ rời khỏi sơn trang.",
                "Trước mặt họ là dãy núi trùng điệp.",
                "Mọi chuyện từ đây mới thực sự bắt đầu."
            ),
            result.paragraphs
        )

        val joined = result.paragraphs.joinToString("\n")
        assertFalse(joined.contains("Chương 6"))
        assertFalse(joined.contains("lão nhân áo xám"))
    }
}
