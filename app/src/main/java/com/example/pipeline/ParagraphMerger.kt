package com.example.pipeline

import org.jsoup.nodes.Document
import org.jsoup.nodes.Element
import org.jsoup.nodes.TextNode

data class ParagraphMergeResult(
    val mergedCount: Int
)

/**
 * 100% Offline Smart Paragraph Merger (Upgrade 1.2):
 * Automatically rejoins consecutive `<p>` tags that were erroneously split mid-sentence
 * (very common in PDF-converted ebooks and OCR/scanned EPUBs).
 *
 * A pair `(p[i], p[i+1])` within the same chapter is merged into one `<p>` separated by
 * a single space ONLY when ALL conditions hold simultaneously:
 * 1. Both elements are direct sibling `<p>` tags (never headings `h1`–`h3`, never containing `<img>`).
 * 2. `p[i]` does NOT end with sentence-ending punctuation (`.`, `?`, `!`, `:`, `…`, `”`, `"`).
 * 3. `p[i+1]` is NOT a dialogue line starting with a dash (`-`, `–`, `—`) and either starts with a
 *    lowercase letter / comma / semicolon, or `p[i]` is a long line that clearly stops mid-sentence.
 * Blank spacer lines between the two halves are removed.
 */
object ParagraphMerger {

    private val sentenceEndChars = setOf('.', '?', '!', ':', '…', '”', '"')
    private val dialogueDashChars = setOf('-', '–', '—')
    private val continuationPunctChars = setOf(',', ';')
    private val headingTags = setOf("h1", "h2", "h3", "h4", "h5", "h6")
    private val chapterHeading = Regex("""(?iu)^\s*(chương|chuong|chapter|hồi|quyển|phần|tập)\s+\S+""")
    private val whitespace = Regex("""\s+""")
    private const val MIN_WORDS_FOR_WRAPPED_LINE = 6

    private fun isBlankSpacer(el: Element): Boolean {
        val tag = el.tagName().lowercase()
        if (tag == "br") return true
        if (tag != "p" && tag != "div") return false
        if (el.select("img, svg, table, video, audio, hr").isNotEmpty()) return false
        return el.text().replace('\u00a0', ' ').isBlank()
    }

    fun mergeBrokenParagraphs(doc: Document): ParagraphMergeResult {
        val body = doc.body() ?: return ParagraphMergeResult(0)
        var mergedCount = 0

        // <br> nằm giữa câu trong cùng một đoạn
        body.select("p br").toList().forEach { br ->
            val before = (br.previousSibling() as? TextNode)?.text()?.trim().orEmpty()
            val after = (br.nextSibling() as? TextNode)?.text()?.trim().orEmpty()
            if (shouldMerge(before, after)) {
                br.replaceWith(TextNode(" "))
                mergedCount++
            }
        }

        // Snapshot all <p> elements; track removed nodes to handle chains of 3+ broken lines cleanly
        val paragraphs = body.select("p").toList()
        val removed = HashSet<Element>()

        for (current in paragraphs) {
            if (current in removed) continue
            if (!isMergeableParagraphElement(current)) continue

            while (true) {
                // Bỏ qua các dòng trống / <br> chen giữa hai nửa câu
                val gap = mutableListOf<Element>()
                var candidate = current.nextElementSibling()
                while (candidate != null && isBlankSpacer(candidate)) {
                    gap.add(candidate)
                    candidate = candidate.nextElementSibling()
                }
                val next = candidate ?: break
                if (next in removed) break
                if (!isMergeableParagraphElement(next)) break

                val firstText = current.text().trim()
                val secondText = next.text().trim()
                if (!shouldMerge(firstText, secondText)) break

                // Join with exactly 1 space (or directly before comma/semicolon for clean punctuation)
                val joined = if (secondText.first() in continuationPunctChars) {
                    "$firstText$secondText"
                } else {
                    "$firstText $secondText"
                }

                gap.forEach { it.remove() }
                current.text(joined)
                next.remove()
                removed.add(next)
                mergedCount++
            }
        }

        return ParagraphMergeResult(mergedCount = mergedCount)
    }

    /**
     * Pure text rule check (also unit-testable directly without DOM).
     */
    fun shouldMerge(firstRaw: String, secondRaw: String): Boolean {
        val first = firstRaw.trim()
        val second = secondRaw.trim()
        if (first.isEmpty() || second.isEmpty()) return false

        // 1. First paragraph must NOT end with sentence-ending punctuation
        val lastChar = first.last()
        if (lastChar in sentenceEndChars) return false

        // 2. Second paragraph must NOT start with a dialogue dash (-, –, —)
        val firstCharOfNext = second.first()
        if (firstCharOfNext in dialogueDashChars) return false

        // 3. Lowercase letter or comma/semicolon: always a continuation
        if (Character.isLowerCase(firstCharOfNext) || firstCharOfNext in continuationPunctChars) return true

        // 4. Uppercase (tên riêng...): chỉ nối khi dòng trước đủ dài, dở dang hẳn (kết bằng chữ, số, phẩy)
        //    và không phải tên chương
        if (!lastChar.isLetterOrDigit() && lastChar != ',') return false
        if (!firstCharOfNext.isLetter()) return false
        if (chapterHeading.containsMatchIn(first) || chapterHeading.containsMatchIn(second)) return false
        if (first.none { it.isLowerCase() } || second.none { it.isLowerCase() }) return false
        return first.split(whitespace).size >= MIN_WORDS_FOR_WRAPPED_LINE
    }

    private fun isMergeableParagraphElement(el: Element): Boolean {
        val tag = el.tagName().lowercase()
        if (tag != "p" || tag in headingTags) return false
        if (el.select("img, svg, table, video, audio").isNotEmpty()) return false
        return el.text().isNotBlank()
    }
}
