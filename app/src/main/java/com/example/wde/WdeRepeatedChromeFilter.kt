package com.example.wde

import kotlin.math.abs

/**
 * Bỏ header/footer lặp của trang đọc mà không cần biết trước nội dung: dòng nằm ở dải trên/dưới,
 * đứng yên đúng một vị trí và giống chữ trên phần lớn các trang (số trang, % được coi là giống nhau).
 * Chữ truyện trôi theo trang nên không thể vừa giống vừa đứng yên.
 */
object WdeRepeatedChromeFilter {

    private const val EDGE_BAND = 0.22f
    private const val Y_TOLERANCE = 0.02f
    private const val MIN_PAGE_SHARE = 0.6f
    private const val MAX_LINE_LENGTH = 90

    private val DIGITS = Regex("""\d+""")
    private val NOT_WORD = Regex("""[^\p{L}#]+""")
    private val CHAPTER_HEADING = Regex("""(?iu)^\s*(chương|chuong|chapter|hồi)\s*[\dIVXLC]+.*""")
    private val NEXT_BUTTON = Regex("""(?iu).*(chương\s*(sau|tiếp|kế)|sang\s*(trang|chương)|ấn để|chạm để|nhấn để|bấm để|next).*|^\W*(sau|tiếp|tiếp theo|kế tiếp)\W*$""")

    private data class Line(val key: String, val y: Float)

    private fun lineOf(block: WdeOcrBlock, viewportHeight: Float): Line? {
        if (viewportHeight <= 0f) return null
        val text = block.text.trim()
        if (text.length > MAX_LINE_LENGTH || NEXT_BUTTON.matches(text)) return null
        // Câu truyện kết thúc bằng dấu câu; header/footer thì không. Tránh xóa nhầm câu lặp.
        if (text.isEmpty() || text.last() in ".!?…\"”") return null
        val y = block.rect.centerY / viewportHeight
        if (y > EDGE_BAND && y < 1f - EDGE_BAND) return null
        val key = text.lowercase().replace(DIGITS, "#").replace(NOT_WORD, " ").trim()
        return if (key.isEmpty()) null else Line(key, y)
    }

    /** [pages] là các khối chữ của từng trang/nhịp, [heights] là chiều cao vùng chụp tương ứng. */
    fun clean(pages: List<List<WdeOcrBlock>>, heights: List<Float>): List<List<WdeOcrBlock>> {
        if (pages.size < 2) return pages
        val lines = pages.mapIndexed { i, blocks -> blocks.map { lineOf(it, heights[i]) } }
        val needed = maxOf(2, kotlin.math.ceil(pages.size * MIN_PAGE_SHARE).toInt())

        fun isChrome(line: Line): Boolean = lines.count { page ->
            page.any { it != null && it.key == line.key && abs(it.y - line.y) <= Y_TOLERANCE }
        } >= needed

        return pages.mapIndexed { i, blocks ->
            blocks.filterIndexed { j, block ->
                val line = lines[i][j] ?: return@filterIndexed true
                // Giữ tiêu đề chương ở trang đầu để còn đặt tên chương
                val keepHeading = i == 0 && CHAPTER_HEADING.matches(block.text)
                keepHeading || !isChrome(line)
            }
        }
    }
}
