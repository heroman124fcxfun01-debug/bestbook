package com.example

import com.example.wde.ChapterSequenceDecision
import com.example.wde.NextChapterTrigger
import com.example.wde.WdeChapterSequenceTracker
import com.example.wde.WdeEpubChapterScanFilter
import com.example.wde.WdeOcrBlock
import com.example.wde.WdeOcrRect
import com.example.wde.WdeRollCaptureStep
import com.example.wde.WdeSwipeCapturePage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Bộ unit test kiểm chứng toàn bộ 4 nhóm làm sạch EPUB khi gom trong WDE
 * (áp dụng cho cả chế độ cuộn xuống tìm nút chương sau và chế độ lướt sang ngang):
 * 1. Bỏ rác (trùng tên sách ở đỉnh mọi trang kể cả 1-2 trang, "Trang cuối của chương · x%",
 *    "Ấn để sang trang/chương" ở đáy mọi trang nhưng vẫn lưu tọa độ nút).
 * 2. Chia đoạn theo tọa độ (không ngắt sau mọi dấu câu, chỉ ngắt khi gap dọc lớn / thụt đầu dòng /
 *    dòng kết câu ngắn hơn hẳn bề rộng; nối câu bị cắt giữa 2 trang).
 * 3. Khử trùng tách riêng (Swipe không chạy overlap dòng, chỉ bỏ trang chụp trùng hoàn toàn;
 *    Roll khử trùng theo vị trí tuyệt đối scrollY + rect.top).
 * 4. Chống sót & lặp chương (trùng số + trùng nội dung -> bỏ qua; nhảy số 5 -> 7 -> tạm dừng báo sót;
 *    đánh số lại từ 1 theo Phần/Quyển mới -> hợp lệ).
 */
class WdeEpubCleaningUnitTest {

    private val vpW = 1080f
    private val vpH = 2200f
    private val readingRect = WdeOcrRect(0f, 0f, vpW, vpH)

    // =========================================================================
    // 1. BỎ RÁC
    // =========================================================================

    @Test
    fun noise_stripsTopBookTitleOnOneAndTwoPageChapters_bothSwipeAndRoll() {
        val bookTitle = "Kinh Thư Toàn Tập"

        // Swipe: chương chỉ có 1 trang, dòng tên sách ở sát đỉnh có cỡ chữ bằng thân bài (40px)
        val swipeSinglePage = WdeSwipeCapturePage(
            pageIndex = 0,
            readingRect = readingRect,
            viewportWidth = vpW,
            viewportHeight = vpH,
            blocks = listOf(
                WdeOcrBlock("Kinh Thư Toàn Tập", WdeOcrRect(60f, 30f, 520f, 70f)),
                WdeOcrBlock("Chương 1: Khang Cáo", WdeOcrRect(180f, 180f, 880f, 226f)),
                WdeOcrBlock("Nội dung mở đầu của chương thứ nhất rất rõ ràng.", WdeOcrRect(60f, 340f, 1020f, 380f))
            )
        )
        val swipe1Res = WdeEpubChapterScanFilter.filterSwipeChapter(
            rawPages = listOf(swipeSinglePage),
            bookTitle = bookTitle
        )
        assertEquals("Chương 1: Khang Cáo", swipe1Res.chapterTitle)
        assertEquals(listOf("Nội dung mở đầu của chương thứ nhất rất rõ ràng."), swipe1Res.paragraphs)

        // Swipe: chương 2 trang, cả 2 trang đều có dòng sát đỉnh trùng tên sách
        val swipePage2 = WdeSwipeCapturePage(
            pageIndex = 1,
            readingRect = readingRect,
            viewportWidth = vpW,
            viewportHeight = vpH,
            blocks = listOf(
                WdeOcrBlock("Kinh Thư Toàn Tập", WdeOcrRect(60f, 30f, 520f, 70f)),
                WdeOcrBlock("Phần tiếp theo ở trang thứ hai của chương ngắn.", WdeOcrRect(60f, 160f, 1020f, 200f))
            )
        )
        val swipe2Res = WdeEpubChapterScanFilter.filterSwipeChapter(
            rawPages = listOf(swipeSinglePage, swipePage2),
            bookTitle = bookTitle
        )
        assertFalse(swipe2Res.paragraphs.joinToString("\n").contains("Kinh Thư Toàn Tập"))
        assertEquals(2, swipe2Res.paragraphs.size)

        // Roll: chương 2 nhịp, dòng sát đỉnh trùng tên sách ở cả nhịp 0 lẫn nhịp 1 (kể cả không có mốc Chương)
        val rollStep0 = WdeRollCaptureStep(
            scrollY = 0,
            viewportWidth = vpW,
            viewportHeight = vpH,
            blocks = listOf(
                WdeOcrBlock("Kinh Thư Toàn Tập", WdeOcrRect(60f, 28f, 520f, 68f)),
                WdeOcrBlock("Đoạn mở đầu không có tiêu đề chương trên nhịp một.", WdeOcrRect(60f, 220f, 1020f, 260f))
            )
        )
        val rollStep1 = WdeRollCaptureStep(
            scrollY = 1700,
            viewportWidth = vpW,
            viewportHeight = vpH,
            blocks = listOf(
                WdeOcrBlock("Kinh Thư Toàn Tập", WdeOcrRect(60f, 28f, 520f, 68f)),
                WdeOcrBlock("Đoạn tiếp theo sau khi cuộn xuống dưới trang.", WdeOcrRect(60f, 260f, 1020f, 300f))
            )
        )
        val rollRes = WdeEpubChapterScanFilter.filterRollChapter(
            steps = listOf(rollStep0, rollStep1),
            bookTitle = bookTitle
        )
        assertFalse(rollRes.paragraphs.joinToString("\n").contains("Kinh Thư Toàn Tập"))
        assertEquals(2, rollRes.paragraphs.size)
    }

    @Test
    fun noise_stripsLastPageOfChapterMarker_andSignalsEndOfChapterInSwipe() {
        assertTrue(WdeEpubChapterScanFilter.isLastPageOfChapterMarker("Trang cuối của chương · 45%"))
        assertTrue(WdeEpubChapterScanFilter.isLastPageOfChapterMarker("Trang cuối của chương · 100%"))
        assertTrue(WdeEpubChapterScanFilter.isLastPageOfChapterMarker("Trang cuoi cua chuong • 12.5%"))
        assertFalse(WdeEpubChapterScanFilter.isLastPageOfChapterMarker("Hắn đọc đến trang cuối của chương rồi gấp sách lại."))

        val page1 = WdeSwipeCapturePage(
            pageIndex = 0,
            readingRect = readingRect,
            viewportWidth = vpW,
            viewportHeight = vpH,
            blocks = listOf(
                WdeOcrBlock("Chương 4: Gió Núi", WdeOcrRect(200f, 150f, 880f, 196f)),
                WdeOcrBlock("Hắn bước chậm dọc theo sườn núi phủ sương.", WdeOcrRect(60f, 320f, 1020f, 360f)),
                WdeOcrBlock("1/2", WdeOcrRect(940f, 2120f, 1030f, 2152f))
            )
        )
        val page2Last = WdeSwipeCapturePage(
            pageIndex = 1,
            readingRect = readingRect,
            viewportWidth = vpW,
            viewportHeight = vpH,
            blocks = listOf(
                WdeOcrBlock("Ánh nắng chiều dần tắt phía sau đỉnh núi.", WdeOcrRect(60f, 180f, 1000f, 220f)),
                WdeOcrBlock("Trang cuối của chương · 48%", WdeOcrRect(280f, 2100f, 800f, 2138f))
            )
        )

        assertFalse(WdeEpubChapterScanFilter.hasLastPageOfChapterMarker(page1))
        assertTrue(WdeEpubChapterScanFilter.hasLastPageOfChapterMarker(page2Last))

        val swipeRes = WdeEpubChapterScanFilter.filterSwipeChapter(rawPages = listOf(page1, page2Last))
        val joined = swipeRes.paragraphs.joinToString("\n")
        assertFalse(joined.contains("Trang cuối của chương"))
        assertFalse(joined.contains("48%"))
        assertEquals(
            listOf(
                "Hắn bước chậm dọc theo sườn núi phủ sương.",
                "Ánh nắng chiều dần tắt phía sau đỉnh núi."
            ),
            swipeRes.paragraphs
        )
        // Không có nút bấm -> nextTrigger là HorizontalSwipe để bộ quét lật tiếp ĐÚNG 1 lần
        assertEquals(NextChapterTrigger.HorizontalSwipe, swipeRes.nextTrigger)
    }

    @Test
    fun noise_stripsTapToTurnPromptOnEveryPage_whilePreservingClickPointCoordinates() {
        // Swipe: cả trang 1 (giữa chương) lẫn trang 2 (cuối chương) đều có cụm "Ấn để sang trang/chương" ở vùng đáy
        val swipePage1 = WdeSwipeCapturePage(
            pageIndex = 0,
            readingRect = readingRect,
            viewportWidth = vpW,
            viewportHeight = vpH,
            blocks = listOf(
                WdeOcrBlock("Chương 9: Sông Dài", WdeOcrRect(200f, 160f, 880f, 206f)),
                WdeOcrBlock("Con thuyền nhỏ lướt êm trên mặt nước phẳng lặng.", WdeOcrRect(60f, 340f, 1020f, 380f)),
                WdeOcrBlock("Ấn để sang trang", WdeOcrRect(300f, 1980f, 780f, 2040f))
            )
        )
        val swipePage2 = WdeSwipeCapturePage(
            pageIndex = 1,
            readingRect = readingRect,
            viewportWidth = vpW,
            viewportHeight = vpH,
            blocks = listOf(
                WdeOcrBlock("Đèn từ bến đò phía xa hắt xuống mặt sông lấp lánh.", WdeOcrRect(60f, 180f, 1020f, 220f)),
                WdeOcrBlock("Ấn để sang chương", WdeOcrRect(320f, 2000f, 760f, 2060f))
            )
        )

        val swipeRes = WdeEpubChapterScanFilter.filterSwipeChapter(rawPages = listOf(swipePage1, swipePage2))
        val swipeBody = swipeRes.paragraphs.joinToString("\n")
        assertFalse(swipeBody.contains("Ấn để sang trang"))
        assertFalse(swipeBody.contains("Ấn để sang chương"))
        assertTrue(swipeRes.nextTrigger is NextChapterTrigger.ClickPoint)
        val swipeClick = swipeRes.nextTrigger as NextChapterTrigger.ClickPoint
        assertEquals(540f, swipeClick.x, 0.5f)
        assertEquals(2030f, swipeClick.y, 0.5f)
        assertEquals(1, swipeClick.lastPageIndex)

        // Roll: cả nhịp 0 lẫn nhịp 1 đều có cụm "Ấn để sang trang/chương" ở đáy -> xóa sạch nhưng lưu tọa độ nút cuối
        val rollStep0 = WdeRollCaptureStep(
            scrollY = 0,
            viewportWidth = vpW,
            viewportHeight = vpH,
            blocks = listOf(
                WdeOcrBlock("Chương 9: Sông Dài", WdeOcrRect(200f, 160f, 880f, 206f)),
                WdeOcrBlock("Con thuyền nhỏ lướt êm trên mặt nước phẳng lặng.", WdeOcrRect(60f, 340f, 1020f, 380f)),
                WdeOcrBlock("Ấn để sang trang", WdeOcrRect(300f, 1980f, 780f, 2040f))
            )
        )
        val rollStep1 = WdeRollCaptureStep(
            scrollY = 1650,
            viewportWidth = vpW,
            viewportHeight = vpH,
            blocks = listOf(
                WdeOcrBlock("Đèn từ bến đò phía xa hắt xuống mặt sông lấp lánh.", WdeOcrRect(60f, 220f, 1020f, 260f)),
                WdeOcrBlock("Ấn để sang chương", WdeOcrRect(320f, 1960f, 760f, 2020f))
            )
        )
        val rollRes = WdeEpubChapterScanFilter.filterRollChapter(steps = listOf(rollStep0, rollStep1))
        val rollBody = rollRes.paragraphs.joinToString("\n")
        assertFalse(rollBody.contains("Ấn để sang trang"))
        assertFalse(rollBody.contains("Ấn để sang chương"))
        assertTrue(rollRes.nextTrigger is NextChapterTrigger.ClickPoint)
        val rollClick = rollRes.nextTrigger as NextChapterTrigger.ClickPoint
        assertEquals(540f, rollClick.x, 0.5f)
        assertEquals(1990f, rollClick.y, 0.5f)
        assertEquals(1650, rollClick.bottomScrollY)
    }

    // =========================================================================
    // 2. CHIA ĐOẠN THEO TỌA ĐỘ
    // =========================================================================

    @Test
    fun paragraphs_geometryAwareSplittingAndCrossPageSentenceJoining() {
        val page1 = WdeSwipeCapturePage(
            pageIndex = 0,
            readingRect = readingRect,
            viewportWidth = vpW,
            viewportHeight = vpH,
            blocks = listOf(
                WdeOcrBlock("Chương 3: Mưa Đêm", WdeOcrRect(220f, 140f, 860f, 186f)),
                // Đoạn 1: dòng 1 kết thúc dấu chấm nhưng chạy FULL bề rộng (right=1020) và dòng 2 sát ngay dưới (gap=14px) -> KHÔNG được tách!
                WdeOcrBlock("Cơn mưa rào bất chợt đổ xuống mái hiên cổ kính.", WdeOcrRect(60f, 300f, 1020f, 340f)),
                WdeOcrBlock("Tiếng nước chảy róc rách nghe thật bình yên giữa đêm khuya.", WdeOcrRect(60f, 354f, 1018f, 394f)),
                // Dòng kết đoạn 1 ngắn hơn hẳn bề rộng cột (right=620 vs bodyRight=1020) và kết thúc câu -> ngắt đoạn 2!
                WdeOcrBlock("Hắn đứng lặng bên cửa sổ.", WdeOcrRect(60f, 408f, 620f, 448f)),
                // Đoạn 2: ngay dưới với gap bình thường 14px, nhưng vì dòng trên kết câu & ngắn -> tách sang đoạn mới!
                WdeOcrBlock("Trong căn phòng nhỏ chỉ còn lại ánh nến lập lòe trên bàn gỗ.", WdeOcrRect(60f, 462f, 1020f, 502f)),
                // Đoạn 3: khoảng cách dọc lớn hơn rõ rệt (gap = 56px >> 14px) -> ngắt đoạn mới!
                WdeOcrBlock("Ngoài sân, cánh cổng gỗ khẽ kẽo kẹt trong gió lạnh.", WdeOcrRect(60f, 558f, 1020f, 598f)),
                // Đoạn 4: dòng sau thụt đầu dòng rõ rệt (left=140 vs bodyLeft=60, gap=14px) -> ngắt đoạn mới!
                WdeOcrBlock("Một bóng người khoác áo tơi bước nhanh vào hiên nhà", WdeOcrRect(140f, 612f, 1015f, 652f))
            )
        )
        // Trang 2: nối tiếp câu bị cắt giữa 2 trang từ cuối trang 1
        val page2 = WdeSwipeCapturePage(
            pageIndex = 1,
            readingRect = readingRect,
            viewportWidth = vpW,
            viewportHeight = vpH,
            blocks = listOf(
                WdeOcrBlock("rồi nhẹ nhàng rũ những giọt nước mưa đọng trên vai áo.", WdeOcrRect(60f, 140f, 920f, 180f))
            )
        )

        val result = WdeEpubChapterScanFilter.filterSwipeChapter(rawPages = listOf(page1, page2))
        assertEquals(
            listOf(
                "Cơn mưa rào bất chợt đổ xuống mái hiên cổ kính. Tiếng nước chảy róc rách nghe thật bình yên giữa đêm khuya. Hắn đứng lặng bên cửa sổ.",
                "Trong căn phòng nhỏ chỉ còn lại ánh nến lập lòe trên bàn gỗ.",
                "Ngoài sân, cánh cổng gỗ khẽ kẽo kẹt trong gió lạnh.",
                "Một bóng người khoác áo tơi bước nhanh vào hiên nhà rồi nhẹ nhàng rũ những giọt nước mưa đọng trên vai áo."
            ),
            result.paragraphs
        )
    }

    // =========================================================================
    // 3. KHỬ TRÙNG TÁCH RIÊNG SWIPE & ROLL
    // =========================================================================

    @Test
    fun dedup_swipeModeDoesNotRunLineOverlap_andDropsOnlyCompleteDuplicatePage() {
        val page1 = WdeSwipeCapturePage(
            pageIndex = 0,
            readingRect = readingRect,
            viewportWidth = vpW,
            viewportHeight = vpH,
            blocks = listOf(
                WdeOcrBlock("Chương 7: Tiếng Vọng", WdeOcrRect(220f, 140f, 860f, 186f)),
                WdeOcrBlock("Cả hội trường bỗng chốc im phăng phắc.", WdeOcrRect(60f, 320f, 980f, 360f)),
                WdeOcrBlock("— Không sao đâu.", WdeOcrRect(60f, 410f, 440f, 450f))
            )
        )
        // Trang 2 mở đầu bằng đúng câu thoại giống dòng cuối trang 1 -> Swipe KHÔNG chạy overlap nên phải giữ CẢ HAI!
        val page2 = WdeSwipeCapturePage(
            pageIndex = 1,
            readingRect = readingRect,
            viewportWidth = vpW,
            viewportHeight = vpH,
            blocks = listOf(
                WdeOcrBlock("— Không sao đâu.", WdeOcrRect(60f, 160f, 440f, 200f)),
                WdeOcrBlock("Lão nhân mỉm cười vỗ nhẹ vai tiểu đồ đệ.", WdeOcrRect(60f, 250f, 960f, 290f))
            )
        )
        // Trang 3 là bản chụp trùng hoàn toàn trang 2 -> phải bị loại bỏ!
        val page3ExactDuplicate = WdeSwipeCapturePage(
            pageIndex = 2,
            readingRect = readingRect,
            viewportWidth = vpW,
            viewportHeight = vpH,
            blocks = listOf(
                WdeOcrBlock("— Không sao đâu.", WdeOcrRect(60f, 160f, 440f, 200f)),
                WdeOcrBlock("Lão nhân mỉm cười vỗ nhẹ vai tiểu đồ đệ.", WdeOcrRect(60f, 250f, 960f, 290f))
            )
        )

        val result = WdeEpubChapterScanFilter.filterSwipeChapter(
            rawPages = listOf(page1, page2, page3ExactDuplicate)
        )

        assertEquals(
            listOf(
                "Cả hội trường bỗng chốc im phăng phắc.",
                "— Không sao đâu.",
                "— Không sao đâu.",
                "Lão nhân mỉm cười vỗ nhẹ vai tiểu đồ đệ."
            ),
            result.paragraphs
        )
    }

    @Test
    fun dedup_rollModeDeduplicatesByScrollPosition_keepsIdenticalSentenceAtDifferentDocY() {
        val step0 = WdeRollCaptureStep(
            scrollY = 0,
            viewportWidth = vpW,
            viewportHeight = vpH,
            blocks = listOf(
                WdeOcrBlock("Chương 10: Lời Hẹn", WdeOcrRect(220f, 140f, 860f, 186f)),
                // Câu lặp ở vị trí docTop = 320
                WdeOcrBlock("Hắn khẽ gật đầu không nói một lời nào.", WdeOcrRect(60f, 320f, 960f, 360f)),
                // Dòng ở vùng đáy nhịp 0 (docTop = 1920) sẽ gối đầu sang nhịp 1
                WdeOcrBlock("Gió lạnh thổi qua khung cửa sổ cũ kỹ.", WdeOcrRect(60f, 1920f, 980f, 1960f))
            )
        )

        val step1 = WdeRollCaptureStep(
            scrollY = 1700,
            viewportWidth = vpW,
            viewportHeight = vpH,
            blocks = listOf(
                // Gối đầu từ nhịp 0: scrollY(1700) + rect.top(225) = docTop(1925), trùng vị trí docTop=1920 -> BỎ!
                WdeOcrBlock("Gió lạnh thổi qua khung cửa sổ cũ kỹ.", WdeOcrRect(60f, 225f, 980f, 265f)),
                // Câu giống hệt dòng đầu chương nhưng nằm ở docTop = 1700 + 360 = 2060 (vị trí khác hẳn!) -> GIỮ!
                WdeOcrBlock("Hắn khẽ gật đầu không nói một lời nào.", WdeOcrRect(60f, 360f, 960f, 400f)),
                WdeOcrBlock("Sau đó hắn xoay người bước thẳng ra sân.", WdeOcrRect(60f, 450f, 980f, 490f))
            )
        )

        val result = WdeEpubChapterScanFilter.filterRollChapter(steps = listOf(step0, step1))
        assertEquals(
            listOf(
                "Hắn khẽ gật đầu không nói một lời nào.",
                "Gió lạnh thổi qua khung cửa sổ cũ kỹ.",
                "Hắn khẽ gật đầu không nói một lời nào.",
                "Sau đó hắn xoay người bước thẳng ra sân."
            ),
            result.paragraphs
        )
    }

    // =========================================================================
    // 4. CHỐNG SÓT VÀ LẶP CHƯƠNG (WdeChapterSequenceTracker)
    // =========================================================================

    @Test
    fun sequence_sameChapterNumberAndDuplicateContent_isSkipped() {
        val tracker = WdeChapterSequenceTracker()
        val fp5 = WdeChapterSequenceTracker.buildNormalizedContentFingerprint(
            "Hắn đứng trên đỉnh núi nhìn xuống thung lũng mây mù bao phủ suốt cả buổi sáng."
        )

        val d1 = tracker.evaluate("Chương 5: Đỉnh Núi Mây Mù", fp5)
        assertTrue(d1 is ChapterSequenceDecision.Accepted)
        tracker.recordAccepted((d1 as ChapterSequenceDecision.Accepted).ref, fp5)

        val dDup = tracker.evaluate("Chương 5: Đỉnh Núi Mây Mù", fp5)
        assertTrue(dDup is ChapterSequenceDecision.DuplicateSkip)
        assertEquals(5, (dDup as ChapterSequenceDecision.DuplicateSkip).chapterNumber)
    }

    @Test
    fun sequence_chapterNumberJump5To7_triggersSkippedGapAndAllowsRecoveryOrBypass() {
        val tracker = WdeChapterSequenceTracker()
        val fp5 = WdeChapterSequenceTracker.buildNormalizedContentFingerprint(
            "Nội dung đầy đủ của chương số năm với các tình tiết hoàn toàn riêng biệt."
        )
        val fp6 = WdeChapterSequenceTracker.buildNormalizedContentFingerprint(
            "Nội dung chương số sáu kể về cuộc gặp gỡ bất ngờ tại quán trà ven đường."
        )
        val fp7 = WdeChapterSequenceTracker.buildNormalizedContentFingerprint(
            "Nội dung chương số bảy khi cả nhóm bắt đầu lên đường tiến về kinh thành."
        )

        val d5 = tracker.evaluate("Chương 5: Mở Màn", fp5) as ChapterSequenceDecision.Accepted
        tracker.recordAccepted(d5.ref, fp5)

        // Nhảy thẳng từ 5 -> 7 (thiếu chương 6) -> phải trả về SkippedGap để tạm dừng báo người dùng
        val dJump = tracker.evaluate("Chương 7: Lên Đường", fp7)
        assertTrue(dJump is ChapterSequenceDecision.SkippedGap)
        val gap = dJump as ChapterSequenceDecision.SkippedGap
        assertEquals(5, gap.previousNumber)
        assertEquals(7, gap.currentNumber)
        assertEquals(6, gap.missingFrom)
        assertEquals(6, gap.missingTo)
        assertTrue(gap.buildUserAlertMessage().contains("Chương 5"))
        assertTrue(gap.buildUserAlertMessage().contains("Chương 7"))
        assertTrue(gap.buildUserAlertMessage().contains("Chương 6"))

        // Người dùng quay lại Chương 6 rồi bấm Tiếp tục -> chấp nhận Chương 6, rồi Chương 7 nối tiếp mượt
        val d6 = tracker.evaluate("Chương 6: Quán Trà", fp6)
        assertTrue(d6 is ChapterSequenceDecision.Accepted)
        tracker.recordAccepted((d6 as ChapterSequenceDecision.Accepted).ref, fp6)

        val d7After6 = tracker.evaluate("Chương 7: Lên Đường", fp7)
        assertTrue(d7After6 is ChapterSequenceDecision.Accepted)
        tracker.recordAccepted((d7After6 as ChapterSequenceDecision.Accepted).ref, fp7)

        // Trường hợp người dùng cố ý bỏ qua Chương 8 để tiếp tục ngay ở Chương 9 sau khi đã thấy cảnh báo
        val fp9 = WdeChapterSequenceTracker.buildNormalizedContentFingerprint(
            "Nội dung chương số chín sau khi trang gốc thực sự bị thiếu mất chương tám."
        )
        val dGap9 = tracker.evaluate("Chương 9: Kinh Thành", fp9)
        assertTrue(dGap9 is ChapterSequenceDecision.SkippedGap)
        val gap9 = dGap9 as ChapterSequenceDecision.SkippedGap
        tracker.allowResumingAtGapTarget(gap9.partOrVolumeKey, gap9.currentNumber)

        val d9Resumed = tracker.evaluate("Chương 9: Kinh Thành", fp9)
        assertTrue(d9Resumed is ChapterSequenceDecision.Accepted)
    }

    @Test
    fun sequence_partOrVolumeResetToChapter1_isValidAndDoesNotPause() {
        val tracker = WdeChapterSequenceTracker()

        val fpP1C19 = WdeChapterSequenceTracker.buildNormalizedContentFingerprint(
            "Trận chiến cuối cùng của phần một diễn ra ác liệt suốt ba ngày đêm."
        )
        val fpP1C20 = WdeChapterSequenceTracker.buildNormalizedContentFingerprint(
            "Khép lại phần một khi mọi bí mật ban đầu tạm thời được hé lộ."
        )
        val fpP2C1 = WdeChapterSequenceTracker.buildNormalizedContentFingerprint(
            "Mười năm sau, phần hai mở ra tại một vùng đất hoàn toàn xa lạ."
        )
        val fpQ2C1 = WdeChapterSequenceTracker.buildNormalizedContentFingerprint(
            "Quyển hai bắt đầu hành trình mới vượt biển tiến vào trung nguyên."
        )

        val d19 = tracker.evaluate("Phần 1 - Chương 19: Trận Chiến", fpP1C19) as ChapterSequenceDecision.Accepted
        tracker.recordAccepted(d19.ref, fpP1C19)

        val d20 = tracker.evaluate("Phần 1 - Chương 20: Khép Lại", fpP1C20) as ChapterSequenceDecision.Accepted
        tracker.recordAccepted(d20.ref, fpP1C20)

        // Sang Phần 2 và đánh số lại từ Chương 1 -> HỢP LỆ (AcceptedPartReset), không báo lỗi nhảy/sót!
        val dP2C1 = tracker.evaluate("Phần 2 - Chương 1: Khởi Đầu Mới", fpP2C1)
        assertTrue(dP2C1 is ChapterSequenceDecision.AcceptedPartReset)
        val resetP2 = dP2C1 as ChapterSequenceDecision.AcceptedPartReset
        assertEquals("phan 1", resetP2.previousPartKey)
        assertEquals("phan 2", resetP2.newPartKey)
        tracker.recordAccepted(resetP2.ref, fpP2C1)

        // Sang Quyển II và đánh số lại từ Chương 1 -> HỢP LỆ (AcceptedPartReset)
        val dQ2C1 = tracker.evaluate("Quyển II: Chương 1: Vượt Biển", fpQ2C1)
        assertTrue(dQ2C1 is ChapterSequenceDecision.AcceptedPartReset)
        val resetQ2 = dQ2C1 as ChapterSequenceDecision.AcceptedPartReset
        assertEquals("quyen 2", resetQ2.newPartKey)
    }
}
