package com.example

import com.example.wde.WdeChapterTransitionGuard
import com.example.wde.WdeHeaderCutCacheKey
import com.example.wde.WdeOcrBlock
import com.example.wde.WdeOcrRect
import com.example.wde.WdeSwipeCapturePage
import com.example.wde.WdeSwipeChapterAssembler
import com.example.wde.WdeSwipeHeaderCutCache
import com.example.wde.WdeSwipeSentence
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Unit test cho chế độ "Nghe web" VUỐT NGANG sang chương sau:
 * 1) Trang 2 và 3 có header lặp cùng chữ và cùng top (|top2 - top3| <= 6px) -> xác định đúng headerCutY và cắt sạch từ trang 2 trở đi.
 * 2) Trang 1 có "Chương 12: ..." nằm ngay vùng đỉnh (trên cả headerCutY) -> đọc đúng 1 lần, bỏ nút/breadcrumb phía trên, giữ câu thoại ngắn ở thân bài.
 * 3) Lật sang trang mới đã thấy "Chương 13" -> dừng gom chương 12 đúng ranh giới, không nuốt chương 13.
 * 4) Chưa đủ 75% số câu thì không kích hoạt chuyển chương; khóa isTransitioningToNextChapter chặn bấm/vuốt đúp.
 */
class WdeSwipeChapterAssemblerUnitTest {

    private val viewportW = 1080f
    private val viewportH = 2200f
    private val fullReadingRect = WdeOcrRect(0f, 0f, viewportW, viewportH)

    @Test
    fun pages2And3RepeatedTopHeader_computesExactHeaderCutY_andStripsFromPage2Onward() {
        val cache = WdeSwipeHeaderCutCache()
        val cacheKey = WdeHeaderCutCacheKey(domain = "truyen.example.com", fontSignature = "Serif|18|1.5|100")

        // Trang 1 (pageIndex = 0)
        val page1 = WdeSwipeCapturePage(
            pageIndex = 0,
            readingRect = fullReadingRect,
            viewportWidth = viewportW,
            viewportHeight = viewportH,
            blocks = listOf(
                WdeOcrBlock("Chương 5: Bão tuyết", WdeOcrRect(120f, 120f, 960f, 174f)),
                WdeOcrBlock("Gió bắc gào thét suốt đêm đông lạnh buốt.", WdeOcrRect(60f, 320f, 1020f, 368f)),
                WdeOcrBlock("1/3", WdeOcrRect(920f, 2080f, 1040f, 2120f))
            )
        )

        // Trang 2 (pageIndex = 1): header lặp ở top = 42, bottom = 84 (trong dải 12% = 264px)
        val page2 = WdeSwipeCapturePage(
            pageIndex = 1,
            readingRect = fullReadingRect,
            viewportWidth = viewportW,
            viewportHeight = viewportH,
            blocks = listOf(
                WdeOcrBlock("Phàm Nhân Tu Tiên • Chương 5", WdeOcrRect(48f, 42f, 760f, 84f)),
                WdeOcrBlock("Hắn quấn chặt tấm áo choàng rồi bước ra khỏi lều.", WdeOcrRect(60f, 300f, 1020f, 348f)),
                WdeOcrBlock("34%", WdeOcrRect(920f, 2080f, 1040f, 2120f))
            )
        )

        // Trang 3 (pageIndex = 2): header lặp cùng chữ, top = 46 (|42 - 46| = 4 <= 6px), bottom = 88 -> headerCutY = 88
        val page3 = WdeSwipeCapturePage(
            pageIndex = 2,
            readingRect = fullReadingRect,
            viewportWidth = viewportW,
            viewportHeight = viewportH,
            blocks = listOf(
                WdeOcrBlock("Phàm Nhân Tu Tiên • Chương 5", WdeOcrRect(48f, 46f, 760f, 88f)),
                WdeOcrBlock("Ánh lửa trại phía xa dần tắt ngấm trong màn tuyết trắng.", WdeOcrRect(60f, 300f, 1020f, 348f)),
                WdeOcrBlock("Chương sau", WdeOcrRect(380f, 1760f, 700f, 1824f)),
                WdeOcrBlock("12/30", WdeOcrRect(900f, 2080f, 1040f, 2120f))
            )
        )

        val assembled = WdeSwipeChapterAssembler.assembleChapter(
            rawPages = listOf(page1, page2, page3),
            headerCutCache = cache,
            cacheKey = cacheKey
        )

        // Xác định chính xác headerCutY = max(84, 88) = 88
        assertEquals(88f, assembled.headerCutY, 0.01f)

        val spokenText = assembled.sentences.joinToString("\n") { it.text }
        // Cắt sạch header lặp ở trang 2 & 3 và footer số trang/%
        assertFalse(spokenText.contains("Phàm Nhân Tu Tiên"))
        assertFalse(spokenText.contains("1/3"))
        assertFalse(spokenText.contains("34%"))
        assertFalse(spokenText.contains("12/30"))
        assertFalse(spokenText.contains("Chương sau"))

        // Giữ nguyên thân bài của cả 3 trang và lưu tọa độ nút chuyển chương
        assertTrue(spokenText.contains("Gió bắc gào thét suốt đêm đông lạnh buốt."))
        assertTrue(spokenText.contains("Hắn quấn chặt tấm áo choàng rồi bước ra khỏi lều."))
        assertTrue(spokenText.contains("Ánh lửa trại phía xa dần tắt ngấm trong màn tuyết trắng."))
        assertNotNull(assembled.nextButtonTarget)
        assertEquals(2, assembled.nextButtonTarget!!.lastPageIndex)
        assertEquals("Chương sau", assembled.nextButtonTarget!!.labelText)

        // Reset cache headerCutY khi đổi domain hoặc đổi cỡ chữ/font
        assertEquals(88f, cache.getIfMatches(cacheKey))
        val differentDomainKey = WdeHeaderCutCacheKey(domain = "other.example.com", fontSignature = "Serif|18|1.5|100")
        assertTrue(cache.resetIfContextChanged(differentDomainKey))
        assertNull(cache.getIfMatches(differentDomainKey))
    }

    @Test
    fun page1Chapter12InTopRegion_readsOnce_stripsBreadcrumbAbove_keepsShortDialogue() {
        val spokenKeys = mutableSetOf<String>()

        // Trang 1: "Chương 12: Bóng đêm" nằm ngay vùng đỉnh (top = 80, bottom = 128 — nằm trên headerCutY = 140 của trang 2&3!)
        val page1 = WdeSwipeCapturePage(
            pageIndex = 0,
            readingRect = fullReadingRect,
            viewportWidth = viewportW,
            viewportHeight = viewportH,
            blocks = listOf(
                WdeOcrBlock("← Quay lại", WdeOcrRect(24f, 18f, 220f, 54f)),
                WdeOcrBlock("Trang chủ > Kiếm Hiệp > Tuyết Trung", WdeOcrRect(240f, 18f, 920f, 54f)),
                WdeOcrBlock("Chương 12: Bóng đêm", WdeOcrRect(100f, 80f, 840f, 128f)),
                WdeOcrBlock("Cửa gỗ khẽ mở trong yên lặng.", WdeOcrRect(60f, 260f, 980f, 308f)),
                WdeOcrBlock("— Ai?", WdeOcrRect(60f, 340f, 220f, 388f)),
                WdeOcrBlock("— Là ta.", WdeOcrRect(60f, 410f, 260f, 458f))
            )
        )

        val page2 = WdeSwipeCapturePage(
            pageIndex = 1,
            readingRect = fullReadingRect,
            viewportWidth = viewportW,
            viewportHeight = viewportH,
            blocks = listOf(
                WdeOcrBlock("Chương 12: Bóng đêm", WdeOcrRect(60f, 92f, 700f, 140f)),
                WdeOcrBlock("Hắn nhẹ nhàng đặt thanh kiếm xuống bàn đá.", WdeOcrRect(60f, 300f, 1000f, 348f))
            )
        )

        val page3 = WdeSwipeCapturePage(
            pageIndex = 2,
            readingRect = fullReadingRect,
            viewportWidth = viewportW,
            viewportHeight = viewportH,
            blocks = listOf(
                WdeOcrBlock("Chương 12: Bóng đêm", WdeOcrRect(60f, 95f, 700f, 140f)),
                WdeOcrBlock("Ngoài sân chỉ còn tiếng côn trùng rả rích.", WdeOcrRect(60f, 300f, 1000f, 348f))
            )
        )

        val assembled = WdeSwipeChapterAssembler.assembleChapter(
            rawPages = listOf(page1, page2, page3),
            spokenChapterKeys = spokenKeys
        )

        val joined = assembled.sentences.joinToString("\n") { it.text }

        // Bỏ nút quay lại & breadcrumb phía trên tiêu đề chương
        assertFalse(joined.contains("Quay lại"))
        assertFalse(joined.contains("Trang chủ"))

        // Đọc "Chương 12: Bóng đêm" ĐÚNG 1 LẦN (dù nó nằm trên headerCutY = 140 ở trang 1 và lặp lại ở trang 2 & 3!)
        val titleOccurrences = assembled.sentences.count { it.text.contains("Chương 12") }
        assertEquals("Tiêu đề chương phải được giữ và đọc đúng 1 lần", 1, titleOccurrences)
        assertEquals("Chương 12: Bóng đêm", assembled.sentences.first().text)

        // Giữ nguyên câu thoại ngắn ở thân bài
        assertTrue(assembled.sentences.any { it.text == "— Ai?" })
        assertTrue(assembled.sentences.any { it.text == "— Là ta." })
        assertTrue(assembled.sentences.any { it.text == "Hắn nhẹ nhàng đặt thanh kiếm xuống bàn đá." })
        assertTrue(assembled.sentences.any { it.text == "Ngoài sân chỉ còn tiếng côn trùng rả rích." })
    }

    @Test
    fun flippingOntoChapter13_stopsChapter12AtExactBoundary_withoutSwallowingChapter13() {
        val page0Chap12 = WdeSwipeCapturePage(
            pageIndex = 0,
            readingRect = fullReadingRect,
            viewportWidth = viewportW,
            viewportHeight = viewportH,
            blocks = listOf(
                WdeOcrBlock("Chương 12: Hồi kết", WdeOcrRect(120f, 140f, 880f, 192f)),
                WdeOcrBlock("Đoạn mở đầu của chương mười hai.", WdeOcrRect(60f, 300f, 980f, 348f))
            )
        )

        val page1Chap12 = WdeSwipeCapturePage(
            pageIndex = 1,
            readingRect = fullReadingRect,
            viewportWidth = viewportW,
            viewportHeight = viewportH,
            blocks = listOf(
                WdeOcrBlock("Đoạn kết thúc hoàn toàn chương mười hai.", WdeOcrRect(60f, 260f, 980f, 308f))
            )
        )

        // Trang lật tới tiếp theo đã xuất hiện mốc mở đầu "Chương 13: Hành trình mới"
        val page2Chap13 = WdeSwipeCapturePage(
            pageIndex = 2,
            readingRect = fullReadingRect,
            viewportWidth = viewportW,
            viewportHeight = viewportH,
            blocks = listOf(
                WdeOcrBlock("Chương 13: Hành trình mới", WdeOcrRect(120f, 140f, 920f, 192f)),
                WdeOcrBlock("Bình minh ló rạng trên đỉnh núi phía đông.", WdeOcrRect(60f, 300f, 980f, 348f))
            )
        )

        // 1) Kiểm tra trực tiếp hàm phát hiện trang mở đầu chương mới
        assertTrue(
            WdeSwipeChapterAssembler.isNewChapterStartPage(
                pageBlocks = page2Chap13.blocks,
                readingRect = fullReadingRect,
                currentChapterKey = "chuong 12"
            )
        )

        // 2) Kiểm tra assembleChapter dừng đúng ở pageIndex = 1 (cuối chương 12), tuyệt đối không nuốt chương 13
        val assembled = WdeSwipeChapterAssembler.assembleChapter(
            rawPages = listOf(page0Chap12, page1Chap12, page2Chap13)
        )
        assertEquals(1, assembled.lastPageIndex)
        val spoken = assembled.sentences.joinToString("\n") { it.text }
        assertTrue(spoken.contains("Đoạn kết thúc hoàn toàn chương mười hai."))
        assertFalse("Không được nuốt tiêu đề Chương 13 vào Chương 12", spoken.contains("Chương 13"))
        assertFalse("Không được nuốt nội dung Chương 13 vào Chương 12", spoken.contains("Bình minh ló rạng"))
    }

    @Test
    fun transitionBefore75PercentBlocked_andLockPreventsDoubleTriggerSwipeOrTap() {
        val guard = WdeChapterTransitionGuard()

        // Chương ngắn 3 câu: ở câu 0 (33%) và câu 1 (66.7%) chưa đủ 75% -> KHÔNG kích hoạt
        val shortSwipeChapter = listOf(
            WdeSwipeSentence(0, "Câu một.", 0),
            WdeSwipeSentence(1, "Câu hai.", 0),
            WdeSwipeSentence(2, "Câu ba.", 1)
        )
        assertFalse(guard.shouldTriggerTransitionForSwipe(0, shortSwipeChapter))
        assertFalse(guard.shouldTriggerTransitionForSwipe(1, shortSwipeChapter))
        assertTrue(guard.shouldTriggerTransitionForSwipe(2, shortSwipeChapter))

        // Chương 8 câu: ở câu 5 (6/8 = 75%), còn lại 2 câu <= 3 và < 180 ký tự -> lấy khóa thành công 1 lần duy nhất
        val chapter8 = (0 until 8).map { i ->
            WdeSwipeSentence(i, "Câu số $i trong chương.", i / 3)
        }
        assertFalse(guard.shouldTriggerTransitionForSwipe(4, chapter8)) // 5/8 = 62.5% < 75%
        assertTrue(guard.tryAcquireTransitionForSwipe(5, chapter8))     // 6/8 = 75% -> khóa true
        assertTrue(guard.isTransitioningToNextChapter)

        // Chặn bấm/vuốt đúp ở cùng câu hoặc các câu kế tiếp
        assertFalse(guard.tryAcquireTransitionForSwipe(5, chapter8))
        assertFalse(guard.tryAcquireTransitionForSwipe(6, chapter8))
        assertFalse(guard.tryAcquireTransitionForSwipe(7, chapter8))

        // Reset sang chương mới -> mở khóa
        guard.resetForNewChapter()
        assertFalse(guard.isTransitioningToNextChapter)
        assertTrue(guard.tryAcquireTransitionForSwipe(5, chapter8))
    }
}
