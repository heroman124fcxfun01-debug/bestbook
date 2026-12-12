package com.example

import com.example.wde.WdeOcrBlock
import com.example.wde.WdeOcrRect
import com.example.wde.WdeRepeatedChromeFilter
import org.junit.Assert.assertEquals
import org.junit.Test

class WdeRepeatedChromeFilterTest {

    private fun block(text: String, y: Float) = WdeOcrBlock(text, WdeOcrRect(0f, y, 100f, y + 20f))

    @Test
    fun removesHeaderAndFooterButKeepsFirstHeadingAndBody() {
        val pages = (1..3).map { page ->
            listOf(
                block("Chương 2: Khang Cáo", 10f),
                block("Nội dung riêng của trang $page", 400f),
                block("Tứ Thư - Trang $page/3", 960f)
            )
        }
        val result = WdeRepeatedChromeFilter.clean(pages, List(3) { 1000f }).map { p -> p.map { it.text } }
        assertEquals(listOf("Chương 2: Khang Cáo", "Nội dung riêng của trang 1"), result[0])
        assertEquals(listOf("Nội dung riêng của trang 2"), result[1])
        assertEquals(listOf("Nội dung riêng của trang 3"), result[2])
    }

    @Test
    fun keepsTextThatMovesBetweenPages() {
        val pages = listOf(listOf(block("Hắn nói", 30f)), listOf(block("Hắn nói", 160f)))
        assertEquals(pages, WdeRepeatedChromeFilter.clean(pages, listOf(1000f, 1000f)))
    }
}
