package com.example

import com.example.audio.TtsWordHighlightTracker
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TtsWordHighlightTrackerUnitTest {

    @Test
    fun extractSuffixFromTappedCharOffset_midWordSnapsToExactWordStart() {
        val paragraph = "Ánh trăng chiếu xuống mặt hồ yên tĩnh giữa đêm khuya."
        val targetIndex = paragraph.indexOf("chiếu") + 2 // tap inside "chiếu"

        val result = TtsWordHighlightTracker.extractSuffixFromTappedCharOffset(paragraph, targetIndex)

        assertEquals(paragraph.indexOf("chiếu"), result.snappedCharOffset)
        assertTrue(result.remainingText.startsWith("chiếu xuống mặt hồ"))
    }

    @Test
    fun extractSuffixFromTappedCharOffset_spaceBetweenWordsSnapsToNextWord() {
        val paragraph = "Mùa xuân về trên sườn núi."
        val spaceBeforeTren = paragraph.indexOf(" trên")

        val result = TtsWordHighlightTracker.extractSuffixFromTappedCharOffset(paragraph, spaceBeforeTren)

        assertEquals(paragraph.indexOf("trên"), result.snappedCharOffset)
        assertEquals("trên sườn núi.", result.remainingText)
    }

    @Test
    fun extractSuffixFromTappedCharOffset_trailingPunctuationFallsBackToLastWord() {
        val paragraph = "Một câu kết thúc rõ ràng."
        val dotIndex = paragraph.length - 1

        val result = TtsWordHighlightTracker.extractSuffixFromTappedCharOffset(paragraph, dotIndex)

        assertEquals(paragraph.indexOf("ràng"), result.snappedCharOffset)
        assertEquals("ràng.", result.remainingText)
    }

    @Test
    fun locateClauseInParagraph_advancesMonotonicallyAcrossRepeatedClauses() {
        val paragraph = "Tí tách, tí tách ngoài hiên. Lại tí tách rơi trên mái lá."
        val first = TtsWordHighlightTracker.locateClauseInParagraph(paragraph, "tí tách", 0)
        assertNotNull(first)
        assertEquals(0, first!!.first)

        val second = TtsWordHighlightTracker.locateClauseInParagraph(paragraph, "tí tách", first.last + 1)
        assertNotNull(second)
        assertTrue(second!!.first > first.last)
        assertEquals(paragraph.indexOf("tí tách", startIndex = first.last + 1), second.first)

        val third = TtsWordHighlightTracker.locateClauseInParagraph(paragraph, "tí tách", second.last + 1)
        assertNotNull(third)
        assertTrue(third!!.first > second.last)
        assertEquals(paragraph.lastIndexOf("tí tách"), third.first)
    }

    @Test
    fun extractWordSpans_andResolveWordSpanAtProgress_sweepsWordByWord() {
        val paragraph = "Gió thổi nhẹ, lá vàng rơi."
        val spans = TtsWordHighlightTracker.extractWordSpans(paragraph)

        assertEquals(listOf("Gió", "thổi", "nhẹ", "lá", "vàng", "rơi"), spans.map { it.text })
        // Word followed by comma should carry higher duration weight than plain short word
        val nheSpan = spans.first { it.text == "nhẹ" }
        val laSpan = spans.first { it.text == "lá" }
        assertTrue(nheSpan.weight > laSpan.weight)

        val firstResolved = TtsWordHighlightTracker.resolveWordSpanAtProgress(spans, 0.0f)
        val lastResolved = TtsWordHighlightTracker.resolveWordSpanAtProgress(spans, 0.99f)
        assertEquals("Gió", firstResolved?.text)
        assertEquals("rơi", lastResolved?.text)

        // Sweeping progress from 0 to 1 should touch multiple distinct words monotonically
        val visitedIndices = (0..20).map { step ->
            val p = step / 20f
            val w = TtsWordHighlightTracker.resolveWordSpanAtProgress(spans, p)!!
            w.startInParagraph
        }
        assertEquals(visitedIndices.sorted(), visitedIndices)
        assertTrue(visitedIndices.distinct().size >= 5)
    }

    @Test
    fun resolveWordSpanByRelativeCharIndex_mapsSystemTtsRangeToExactWord() {
        val paragraph = "Hôm nay trời rất trong xanh."
        val sentenceStart = paragraph.indexOf("trời")
        val spans = TtsWordHighlightTracker.extractWordSpans(paragraph, sentenceStart, paragraph.length)

        val relTrong = "trời rất trong xanh.".indexOf("trong")
        val resolved = TtsWordHighlightTracker.resolveWordSpanByRelativeCharIndex(
            spans = spans,
            sentenceStartInParagraph = sentenceStart,
            relativeCharStart = relTrong
        )

        assertNotNull(resolved)
        assertEquals("trong", resolved!!.text)
        assertEquals(paragraph.indexOf("trong"), resolved.startInParagraph)
    }
}
