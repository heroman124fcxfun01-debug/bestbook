package com.example

import com.example.wde.WdeChapterTransitionGuard
import com.example.wde.WdeOcrBlock
import com.example.wde.WdeOcrRect
import com.example.wde.WdeRollCaptureStep
import com.example.wde.WdeRollChapterAssembler
import com.example.wde.WdeRollSentence
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Unit test cho chế độ "Nghe web" cuộn xuống (Roll) tìm chương sau:
 * 1) Cắt sạch phần trên mốc "Chương ...", giữ thân bài (kể cả câu thoại ngắn),
 *    bỏ dòng nút cuối nhưng giữ lại tọa độ bấm & bottomScrollY.
 * 2) Ghép gối đầu liền mạch giữa các nhịp cuộn (khử trùng 2–3 dòng cuối/đầu, nối câu bị ngắt).
 * 3) Chưa đủ 75% số câu thì KHÔNG kích hoạt chuyển chương sớm (kể cả chương ngắn <= 3 câu còn lại).
 * 4) Khóa `isTransitioningToNextChapter` không cho bấm chuyển chương 2 lần liên tiếp.
 */
class WdeRollChapterAssemblerUnitTest {

    @Test
    fun trimTopAboveChapterAnchor_keepsBodyAndShortDialogue_dropsBottomNavButPreservesTapCoordinates() {
        val viewportW = 1080f
        val viewportH = 2200f
        val spokenKeys = mutableSetOf<String>()

        // Nhịp 1 (đầu chương, scrollY = 0): có thanh điều hướng/breadcrumb phía trên mốc "Chương 12"
        val step1 = WdeRollCaptureStep(
            scrollY = 0,
            viewportWidth = viewportW,
            viewportHeight = viewportH,
            blocks = listOf(
                WdeOcrBlock("← Quay lại", WdeOcrRect(24f, 40f, 240f, 92f)),
                WdeOcrBlock("Trang chủ > Tiên Hiệp > Phàm Nhân", WdeOcrRect(40f, 110f, 820f, 152f)),
                WdeOcrBlock("Mục lục • Cài đặt", WdeOcrRect(700f, 165f, 1040f, 205f)),
                // Mốc tiêu đề chương + 1 dòng tên chương ngay dưới (khoảng cách dọc = 20 <= 1.2 * 48 = 57.6)
                WdeOcrBlock("Chương 12", WdeOcrRect(340f, 260f, 740f, 308f)),
                WdeOcrBlock("Đêm mưa ở cổ trấn", WdeOcrRect(280f, 328f, 800f, 372f)),
                // Thân bài (có cả câu thoại ngắn & dòng bị cắt giữa câu ở cuối nhịp 1)
                WdeOcrBlock("Trời đổ mưa nặng hạt suốt cả buổi tối.", WdeOcrRect(60f, 460f, 1020f, 504f)),
                WdeOcrBlock("— Đi.", WdeOcrRect(60f, 540f, 210f, 584f)),
                WdeOcrBlock("— Ừ!", WdeOcrRect(60f, 610f, 200f, 654f)),
                WdeOcrBlock("Hắn bước nhanh qua con hẻm nhỏ", WdeOcrRect(60f, 690f, 980f, 734f))
            )
        )

        // Nhịp 2 (chạm đáy, scrollY = 1716): có 2 dòng gối đầu từ nhịp 1 + phần tiếp theo + cụm nút cuối trang
        val step2 = WdeRollCaptureStep(
            scrollY = 1716,
            viewportWidth = viewportW,
            viewportHeight = viewportH,
            blocks = listOf(
                WdeOcrBlock("— Ừ!", WdeOcrRect(60f, 140f, 200f, 184f)),
                WdeOcrBlock("Hắn bước nhanh qua con hẻm nhỏ", WdeOcrRect(60f, 210f, 980f, 254f)),
                WdeOcrBlock("rồi dừng lại trước cánh cổng gỗ mục nát.", WdeOcrRect(60f, 280f, 1010f, 324f)),
                WdeOcrBlock("Ánh đèn lồng lay lắt trong gió đêm.", WdeOcrRect(60f, 360f, 990f, 404f)),
                // Cụm nút điều hướng cuối trang (cách đoạn trên > 1.8x chiều cao dòng)
                WdeOcrBlock("Chương trước", WdeOcrRect(80f, 560f, 440f, 616f)),
                WdeOcrBlock("Chương sau", WdeOcrRect(620f, 560f, 980f, 616f))
            )
        )

        val assembled = WdeRollChapterAssembler.assembleChapter(
            steps = listOf(step1, step2),
            spokenChapterKeys = spokenKeys
        )

        val allJoinedText = assembled.sentences.joinToString("\n") { it.text }

        // 1) Đã cắt sạch toàn bộ phần trên mốc "Chương 12"
        assertFalse(allJoinedText.contains("Quay lại"))
        assertFalse(allJoinedText.contains("Trang chủ"))
        assertFalse(allJoinedText.contains("Mục lục"))

        // 2) Gộp đúng tiêu đề chương + 1 dòng tên chương ngay dưới
        assertEquals("Chương 12: Đêm mưa ở cổ trấn", assembled.chapterTitle)
        assertEquals("Chương 12: Đêm mưa ở cổ trấn", assembled.sentences.first().text)
        assertTrue(spokenKeys.contains(assembled.chapterKey))

        // 3) Giữ nguyên thân bài, kể cả câu thoại ngắn "— Đi.", "— Ừ!" và nối liền câu bị cắt giữa nhịp 1 & 2
        assertTrue(assembled.sentences.any { it.text.contains("Trời đổ mưa nặng hạt suốt cả buổi tối.") })
        assertTrue(assembled.sentences.any { it.text == "— Đi." })
        assertTrue(assembled.sentences.any { it.text == "— Ừ!" })
        assertTrue(
            assembled.sentences.any {
                it.text == "Hắn bước nhanh qua con hẻm nhỏ rồi dừng lại trước cánh cổng gỗ mục nát."
            }
        )
        assertTrue(assembled.sentences.any { it.text == "Ánh đèn lồng lay lắt trong gió đêm." })

        // 4) Bỏ chữ nút cuối trang khỏi danh sách đọc nhưng GIỮ LẠI tọa độ bấm nút "Chương sau" & bottomScrollY
        assertFalse(allJoinedText.contains("Chương trước"))
        assertFalse(allJoinedText.contains("Chương sau"))

        val savedTarget = assembled.nextButtonTarget
        assertNotNull("Phải giữ lại tọa độ nút chuyển chương trước khi xóa chữ", savedTarget)
        assertEquals(1716, savedTarget!!.bottomScrollY)
        assertEquals("Chương sau", savedTarget.labelText)
        assertEquals((620f + 980f) * 0.5f / viewportW, savedTarget.relX, 0.005f)
        assertEquals((560f + 616f) * 0.5f / viewportH, savedTarget.relY, 0.005f)

        // 5) Chỉ đọc tiêu đề chương 1 lần cho cùng chapterKey
        val reassembledSameChapter = WdeRollChapterAssembler.assembleChapter(
            steps = listOf(step1, step2),
            spokenChapterKeys = spokenKeys
        )
        assertFalse(
            "Không được đọc lại tiêu đề chương lần 2 cho cùng chapterKey",
            reassembledSameChapter.sentences.any { it.text.startsWith("Chương 12") }
        )
    }

    @Test
    fun bottomCenteredShortDetachedButton_removedFromSpeechButSavedAsTapTarget() {
        val viewportW = 1000f
        val viewportH = 2000f

        val step = WdeRollCaptureStep(
            scrollY = 920,
            viewportWidth = viewportW,
            viewportHeight = viewportH,
            blocks = listOf(
                WdeOcrBlock("Hồi 3: Khởi hành", WdeOcrRect(250f, 180f, 750f, 224f)),
                WdeOcrBlock("Con thuyền rời bến trong sương sớm.", WdeOcrRect(60f, 300f, 940f, 344f)),
                // Cụm ngắn <= 35 ký tự, căn giữa, không dấu kết câu, cách đoạn trên 136px >= 1.8 * 44 = 79.2px
                WdeOcrBlock("Đọc tiếp phần kế", WdeOcrRect(340f, 480f, 660f, 524f))
            )
        )

        val assembled = WdeRollChapterAssembler.assembleChapter(listOf(step))
        val spoken = assembled.sentences.joinToString(" ") { it.text }
        assertFalse(spoken.contains("Đọc tiếp phần kế"))
        assertTrue(spoken.contains("Con thuyền rời bến trong sương sớm."))
        assertNotNull(assembled.nextButtonTarget)
        assertEquals(920, assembled.nextButtonTarget!!.bottomScrollY)
        assertEquals(0.5f, assembled.nextButtonTarget!!.relX, 0.01f)
    }

    @Test
    fun chapterTransition_doesNotTriggerBefore75PercentSpokenEvenOnShortChapter() {
        val guard = WdeChapterTransitionGuard()

        // Chương ngắn chỉ có 3 câu (mỗi câu rất ngắn -> số câu còn lại <= 3 và ký tự <= 180 ngay từ câu 0!)
        val shortChapter = listOf(
            WdeRollSentence(0, "Câu một ngắn.", 0),
            WdeRollSentence(1, "Câu hai ngắn.", 0),
            WdeRollSentence(2, "Câu ba ngắn.", 0)
        )

        // Đang ở câu 0 (1/3 = 33.3% < 75%) -> TUYỆT ĐỐI không kích hoạt sớm
        assertFalse(guard.shouldTriggerTransition(0, shortChapter))
        // Đang ở câu 1 (2/3 = 66.7% < 75%) -> vẫn chưa đủ 75% -> không kích hoạt sớm
        assertFalse(guard.shouldTriggerTransition(1, shortChapter))
        // Đang ở câu 2 (3/3 = 100% >= 75%, còn lại 0 <= 3, ký tự 0 <= 180) -> ĐƯỢC kích hoạt
        assertTrue(guard.shouldTriggerTransition(2, shortChapter))

        // Chương 10 câu: kiểm tra ranh giới 75% và giới hạn <= 180 ký tự còn lại
        val normalChapter = (0 until 10).map { i ->
            WdeRollSentence(i, "Đây là câu số $i ngắn gọn.", i * 100)
        }
        // Câu 6 -> 7/10 = 70% < 75% (dù còn lại 3 câu & < 180 ký tự) -> KHÔNG kích hoạt
        assertFalse(guard.shouldTriggerTransition(6, normalChapter))
        // Câu 7 -> 8/10 = 80% >= 75%, còn lại 2 câu <= 3, tổng ký tự ~50 <= 180 -> ĐƯỢC kích hoạt
        assertTrue(guard.shouldTriggerTransition(7, normalChapter))

        // Nếu tổng ký tự còn lại > 180 -> KHÔNG kích hoạt
        val longTailChapter = listOf(
            WdeRollSentence(0, "Câu một.", 0),
            WdeRollSentence(1, "Câu hai.", 100),
            WdeRollSentence(2, "Câu ba.", 200),
            WdeRollSentence(3, "A".repeat(190), 300)
        )
        // Câu 2 -> 3/4 = 75%, còn lại 1 câu nhưng 190 ký tự > 180 -> KHÔNG kích hoạt
        assertFalse(guard.shouldTriggerTransition(2, longTailChapter))
        // Câu 3 -> 4/4 = 100%, còn lại 0 câu, 0 ký tự -> ĐƯỢC kích hoạt
        assertTrue(guard.shouldTriggerTransition(3, longTailChapter))
    }

    @Test
    fun transitionGuardLock_preventsDoubleTriggeringNextChapterConsecutively() {
        val guard = WdeChapterTransitionGuard()
        val sentences = (0 until 8).map { i ->
            WdeRollSentence(i, "Nội dung câu thứ $i.", i * 120)
        }

        assertFalse(guard.isTransitioningToNextChapter)

        // Lần gọi đầu tiên ở câu 6 (7/8 = 87.5%, còn lại 1 câu <= 3, < 180 ký tự) -> lấy khóa thành công
        val firstAcquire = guard.tryAcquireTransition(6, sentences)
        assertTrue("Lần đầu đủ điều kiện phải kích hoạt chuyển chương", firstAcquire)
        assertTrue("Phải khóa isTransitioningToNextChapter = true ngay lập tức", guard.isTransitioningToNextChapter)

        // Lần gọi thứ 2 liên tiếp (ở cùng câu 6 hoặc sang câu 7) -> BỊ CHẶN tuyệt đối, không nhảy sang N+2
        val secondAcquireSameSentence = guard.tryAcquireTransition(6, sentences)
        val secondAcquireNextSentence = guard.tryAcquireTransition(7, sentences)
        assertFalse("Không được kích hoạt chuyển chương lần 2 liên tiếp", secondAcquireSameSentence)
        assertFalse("Không được kích hoạt chuyển chương lần 2 ở câu cuối", secondAcquireNextSentence)

        // Khi sang chương mới (resetForNewChapter) hoặc hết hạn chờ 6s (unlock) -> mở lại khóa
        guard.resetForNewChapter()
        assertFalse(guard.isTransitioningToNextChapter)
        assertTrue(guard.tryAcquireTransition(6, sentences))
    }

    @Test
    fun bottomNextChapterLinkOnStep0_doesNotWipeBodyAboveIt() {
        val viewportW = 1080f
        val viewportH = 2200f

        // Trang cuộn dở hoặc trang ngắn không có tiêu đề ở đỉnh, chỉ có link "Chương 13: Hồi kết" ở đáy trang
        val step = WdeRollCaptureStep(
            scrollY = 480,
            viewportWidth = viewportW,
            viewportHeight = viewportH,
            blocks = listOf(
                WdeOcrBlock("Đoạn văn thứ nhất kể về hành trình vượt núi dài đằng đẵng.", WdeOcrRect(60f, 180f, 1000f, 226f)),
                WdeOcrBlock("Đoạn văn thứ hai mô tả cơn bão bất ngờ ập xuống giữa đêm khuya.", WdeOcrRect(60f, 260f, 1000f, 306f)),
                WdeOcrBlock("Đoạn văn thứ ba kể lúc nhân vật tìm thấy hang đá trú ẩn.", WdeOcrRect(60f, 340f, 1000f, 386f)),
                WdeOcrBlock("Đoạn văn thứ tư khép lại chương hiện tại trong sự tĩnh lặng.", WdeOcrRect(60f, 420f, 1000f, 466f)),
                // Link chương kế ở dưới đáy viewport (> 65% chiều cao)
                WdeOcrBlock("Chương 13: Hồi kết", WdeOcrRect(320f, 1680f, 760f, 1730f)),
                WdeOcrBlock("Chương sau", WdeOcrRect(640f, 1860f, 980f, 1910f))
            )
        )

        val assembled = WdeRollChapterAssembler.assembleChapter(listOf(step))
        val joined = assembled.sentences.joinToString("\n") { it.text }
        assertTrue("Phải giữ nguyên toàn bộ thân bài phía trên", assembled.sentences.size >= 4)
        assertTrue(joined.contains("Đoạn văn thứ nhất"))
        assertTrue(joined.contains("Đoạn văn thứ tư"))
        assertFalse(joined.contains("Chương sau"))
        assertNotNull(assembled.nextButtonTarget)
    }
}
