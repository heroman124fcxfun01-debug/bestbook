package com.example.wde

import android.util.Log
import com.example.pipeline.VietnameseSyllableValidator
import java.text.Normalizer
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Bộ chuẩn hóa chung cho danh sách [WdeOcrBlock] ngay sau bước OCR trong `captureViewportFrame`
 * của cả [WdeRollOcrCollector] (cuộn xuống tìm nút chương sau) và [WdeSwipeOcrCollector] (lướt sang ngang),
 * chạy TRƯỚC mọi bước lọc, nhận tên chương và khử trùng.
 *
 * Xử lý 2 lỗi OCR phổ biến trên trang đọc sách:
 * 1. Tên chương in giãn chữ / mất dấu (ví dụ `"C H Ư Ơ N G  2"`, `"CHUONG 2"` + dòng tên `"Khang Cáo"`
 *    và các dòng chỉ có ký hiệu trang trí `◆`, `———`) -> chuẩn hóa thành `"Chương 2: Khang Cáo"`.
 * 2. Chữ cái đầu đoạn viết to (drop-cap):
 *    - Khối riêng gồm 1 chữ in hoa cao >= 1.8x dòng thường (ví dụ `"K"` bên trái `"hang Cáo..."`) ->
 *      ghép liền vào đầu dòng trên cùng nằm bên phải và chồng theo chiều dọc, rồi xóa khối `"K"`.
 *    - Dạng tách trong cùng dòng (`"K hang"`) ở dòng nội dung đầu tiên của chương -> ghép khi từ sau
 *      viết thường, chữ đầu không tự là một từ (Ở, Ô, Ý, À...) và ghép lại thành âm tiết tiếng Việt hợp lệ.
 */
object WdeOcrBlockNormalizer {

    private const val DROP_CAP_MIN_HEIGHT_RATIO = 1.8f
    private const val MAX_SPACED_HEADING_RAW_LEN = 48

    private val BARE_HEADING_COMPACT_REGEX = Regex(
        """^(chuong|hoi|phan|quyen)(\d+|[ivxlcdm]+)$""",
        setOf(RegexOption.IGNORE_CASE)
    )

    private val VALID_ROMAN_REGEX = Regex(
        """^(M{0,3})(CM|CD|D?C{0,3})(XC|XL|L?X{0,3})(IX|IV|V?I{0,3})$""",
        setOf(RegexOption.IGNORE_CASE)
    )

    private val STANDARD_CHAPTER_ANCHOR_REGEX = Regex(
        """^(Chương|Hồi|Phần|Quyển)\s+(\d+|[IVXLCDM]+)(\b|[.:–—-]).*""",
        setOf(RegexOption.IGNORE_CASE)
    )

    private val BARE_STANDARD_CHAPTER_REGEX = Regex(
        """^(Chương|Hồi|Phần|Quyển)\s+(\d+|[IVXLCDM]+)[.:–—-]?$""",
        setOf(RegexOption.IGNORE_CASE)
    )

    private val INLINE_DROP_CAP_REGEX = Regex("""^(\p{Lu})\s+(\p{Ll}\p{L}*)(.*)$""")

    private val PAGE_FOOTER_REGEX = Regex(
        """^((trang|page|p\.?)\s*)?\d{1,4}\s*/\s*\d{1,4}(\s*[•·|-]\s*\d{1,3}([.,]\d+)?%)?$|^\d{1,3}([.,]\d+)?%$|^(trang|page)\s+\d{1,4}$|^\d{1,4}\s*[•·|-]\s*\d{1,3}([.,]\d+)?%$|^\d{1,3}$""",
        setOf(RegexOption.IGNORE_CASE)
    )

    private val STICKY_TOP_CHROME_REGEX = Regex(
        """^(quay lại|trở về|mục lục|trang chủ|menu|cài đặt|đăng nhập|tìm kiếm|chia sẻ|theo dõi|←|‹|<|☰|⋮|•••|\d{1,2}:\d{2})$""",
        setOf(RegexOption.IGNORE_CASE)
    )

    private val BOTTOM_NAV_PHRASES = listOf(
        "chương sau",
        "chương tiếp",
        "ấn để sang trang",
        "chạm để chuyển",
        "chương kế",
        "tiếp theo",
        "next chapter",
        "chap sau",
        "trang sau",
        "chương trước",
        "bình luận",
        "mục lục",
        "danh sách chương",
        "báo lỗi",
        "đề cử",
        "cài đặt"
    )

    private val SENTENCE_END_CHARS = setOf('.', '!', '?', '…', '"', '”')
    private val DIALOGUE_LEAD_CHARS = setOf('—', '–', '-', '"', '“', '«')

    private data class WorkingBlock(
        val text: String,
        val rect: WdeOcrRect,
        val wasDropCapMerged: Boolean = false
    )

    /**
     * Hàm chung chuẩn hóa [blocks] OCR cho cả chế độ cuộn xuống (Roll) và lướt sang ngang (Swipe).
     *
     * @param blocks Danh sách khối OCR thô từ ML Kit hoặc DOM fallback.
     * @param isFirstPageOfChapter `true` cho trang/nhịp đầu của chương (cho phép xử lý tách `"K hang"`
     *   khi trang đầu không có mốc tiêu đề `"Chương ..."`). Khi trang có mốc tiêu đề chương, dòng nội dung
     *   ngay sau tiêu đề luôn được xử lý bất kể cờ này.
     */
    fun normalizeOcrBlocks(
        blocks: List<WdeOcrBlock>,
        isFirstPageOfChapter: Boolean = true
    ): List<WdeOcrBlock> {
        if (blocks.isEmpty()) return emptyList()

        // Bước 1: Chuẩn hóa NFC, dọn khoảng trắng, sắp xếp theo (top, left) và loại dòng chỉ có ký hiệu trang trí.
        val cleanedSorted = blocks
            .mapNotNull { blk ->
                val clean = normalizeBasicText(blk.text)
                if (clean.isEmpty()) null else blk.copy(text = clean)
            }
            .sortedWith(compareBy<WdeOcrBlock> { it.rect.top }.thenBy { it.rect.left })

        if (cleanedSorted.isEmpty()) return emptyList()

        val decorativeRects = ArrayList<WdeOcrRect>(4)
        val nonDecorative = ArrayList<WorkingBlock>(cleanedSorted.size)
        for (blk in cleanedSorted) {
            if (isDecorativeOnlyLine(blk.text)) {
                decorativeRects.add(blk.rect)
            } else {
                nonDecorative.add(WorkingBlock(text = blk.text, rect = blk.rect))
            }
        }
        if (nonDecorative.isEmpty()) return emptyList()

        // Bước 2: Gộp mảnh cùng hàng ngang nếu ghép lại tạo thành tiêu đề chương giãn chữ (ví dụ "C H Ư Ơ N G" + "2"),
        // rồi chuẩn hóa dòng ngắn dạng "C H Ư Ơ N G  2" / "CHUONG 2" -> "Chương 2".
        val afterHeadingNorm = normalizeSpacedChapterHeadings(nonDecorative)

        // Bước 3: Lỗi 2a — Ghép khối drop-cap riêng (1 chữ in hoa cao >= 1.8x dòng thường) vào dòng trên cùng
        // nằm bên phải và chồng theo chiều dọc với nó, rồi xóa khối drop-cap.
        val afterBlockDropCap = mergeSeparateDropCapBlocks(afterHeadingNorm)

        // Bước 4: Lỗi 1b — Ghép dòng tên chương ngay dưới mốc "Chương 2" thành "Chương 2: Khang Cáo"
        // để tên chương chỉ làm tiêu đề và không lặp lại trong nội dung.
        val afterSubtitleMerge = mergeChapterSubtitleLines(afterBlockDropCap, decorativeRects)

        // Bước 5: Lỗi 2b — Ghép dạng tách trong cùng dòng ("K hang" -> "Khang") CHỈ ở dòng nội dung
        // đầu tiên của chương, khi từ sau viết thường, chữ đầu không tự là 1 từ và ghép thành âm tiết hợp lệ.
        val afterInlineDropCap = mergeInlineDropCapOnFirstContentLine(
            blocks = afterSubtitleMerge,
            isFirstPageOfChapter = isFirstPageOfChapter
        )

        return afterInlineDropCap.map { WdeOcrBlock(text = it.text, rect = it.rect) }
    }

    /**
     * Trả về `true` khi [text] chỉ là nhãn chương trần chưa kèm tên phụ (ví dụ `"Chương 2"`, `"Phần IV"`).
     * Dùng để tránh bộ lọc hạ nguồn ghép nhầm dòng thân bài đầu tiên vào tiêu đề đã có sẵn tên phụ
     * (`"Chương 2: Khang Cáo"`).
     */
    fun isBareChapterHeading(text: String): Boolean {
        val clean = normalizeBasicText(text)
        if (clean.isEmpty()) return false
        return BARE_STANDARD_CHAPTER_REGEX.matches(clean) ||
            normalizeSpacedBareChapterHeading(clean) != null
    }

    /**
     * Ghi log chữ và tọa độ OCR thô của trang đầu chương để dễ kiểm tra chất lượng nhận diện thực tế.
     */
    fun logRawFirstPageBlocks(
        tag: String,
        blocks: List<WdeOcrBlock>,
        usedDomFallback: Boolean
    ) {
        val header = formatRawBlocksForLog(blocks, usedDomFallback)
        runCatching { Log.d(tag, header) }
    }

    /**
     * Định dạng danh sách OCR thô (chữ + tọa độ `[left,top,right,bottom] w×h`) thành chuỗi log gọn, thuần JVM.
     */
    fun formatRawBlocksForLog(
        blocks: List<WdeOcrBlock>,
        usedDomFallback: Boolean = false
    ): String {
        val sb = StringBuilder(blocks.size * 64 + 64)
        sb.append("Raw first-page OCR blocks (count=").append(blocks.size)
            .append(", domFallback=").append(usedDomFallback).append("):")
        for ((index, blk) in blocks.withIndex()) {
            val r = blk.rect
            sb.append("\n  [").append(index).append("] ")
                .append('[')
                .append(r.left.toInt()).append(',')
                .append(r.top.toInt()).append(',')
                .append(r.right.toInt()).append(',')
                .append(r.bottom.toInt()).append("] ")
                .append(r.width.toInt()).append('x').append(r.height.toInt())
                .append(" | \"").append(blk.text.replace("\n", "\\n")).append('"')
        }
        return sb.toString()
    }

    /**
     * Chuẩn hóa 1 dòng tiêu đề chương giãn chữ / mất dấu (chỉ khi CẢ dòng là
     * `Chương/Hồi/Phần/Quyển` + số hoặc số La Mã). Trả về `null` nếu không khớp.
     */
    internal fun normalizeSpacedBareChapterHeading(rawText: String): String? {
        val trimmed = normalizeBasicText(rawText)
        if (trimmed.isEmpty() || trimmed.length > MAX_SPACED_HEADING_RAW_LEN) return null

        // Bỏ toàn bộ khoảng trắng và dấu câu nhẹ ở cuối (:, ., -, –, —)
        val withoutSpaces = buildString(trimmed.length) {
            for (ch in trimmed) {
                if (!ch.isWhitespace()) append(ch)
            }
        }.trimEnd(':', '.', '-', '–', '—')

        if (withoutSpaces.length < 4 || withoutSpaces.length > 24) return null

        val asciiLower = stripVietnameseDiacritics(withoutSpaces).lowercase(Locale.ROOT)
        val match = BARE_HEADING_COMPACT_REGEX.matchEntire(asciiLower) ?: return null

        val prefixKey = match.groupValues[1]
        val rawNumber = match.groupValues[2]

        val canonicalPrefix = when (prefixKey) {
            "chuong" -> "Chương"
            "hoi" -> "Hồi"
            "phan" -> "Phần"
            "quyen" -> "Quyển"
            else -> return null
        }

        val canonicalNumber = if (rawNumber.all { it.isDigit() }) {
            rawNumber
        } else {
            val upperRoman = rawNumber.uppercase(Locale.ROOT)
            if (!VALID_ROMAN_REGEX.matches(upperRoman)) return null
            upperRoman
        }

        return "$canonicalPrefix $canonicalNumber"
    }

    /**
     * Nhận diện dòng chỉ có ký hiệu trang trí (`◆`, `———`, `— ◆ —`, `***`, `• • •`...),
     * không chứa chữ cái hay chữ số và không xóa mũi tên điều hướng (`←`, `→`, `<`, `>`).
     */
    internal fun isDecorativeOnlyLine(rawText: String): Boolean {
        val trimmed = rawText.trim()
        if (trimmed.isEmpty()) return true
        var sawDecorative = false
        for (ch in trimmed) {
            if (ch.isWhitespace()) continue
            if (ch.isLetter() || ch.isDigit()) return false
            if (isDecorativeSymbolChar(ch)) {
                sawDecorative = true
            } else {
                return false
            }
        }
        return sawDecorative
    }

    private fun isDecorativeSymbolChar(ch: Char): Boolean {
        if (ch in setOf(
                '-', '–', '—', '―', '‒', '_', '=', '~', '*', '·', '•', '∙', '⋅', '◦',
                '◆', '◇', '❖', '♦', '♣', '♠', '♥', '✦', '✧', '★', '☆', '✪', '✫', '✬', '✭', '✮', '✯',
                '●', '○', '■', '□', '▪', '▫', '▲', '△', '▼', '▽', '※', '§', '❦', '❧', '❀', '✿', '❁', '❃',
                '─', '━', '═', '┄', '┈', '…', '.'
            )
        ) {
            return true
        }
        val code = ch.code
        // Box Drawing (2500..257F), Geometric Shapes (25A0..25FF), Dingbats (2700..27BF)
        return code in 0x2500..0x257F || code in 0x25A0..0x25FF || code in 0x2700..0x27BF
    }

    // =========================================================================
    // Bước 2: Chuẩn hóa tiêu đề chương giãn chữ / mất dấu
    // =========================================================================

    private fun normalizeSpacedChapterHeadings(blocks: List<WorkingBlock>): List<WorkingBlock> {
        val out = ArrayList<WorkingBlock>(blocks.size)
        var i = 0
        while (i < blocks.size) {
            val cur = blocks[i]

            // Trường hợp ML Kit tách chữ giãn và số chương thành 2 khối cùng hàng ngang (ví dụ "C H Ư Ơ N G" + "2")
            if (i + 1 < blocks.size && cur.text.length <= 32) {
                val next = blocks[i + 1]
                val sameRow = abs(cur.rect.centerY - next.rect.centerY) <=
                    max(min(cur.rect.height, next.rect.height) * 0.6f, 10f)
                if (sameRow && next.text.length <= 16) {
                    val combinedNormalized = normalizeSpacedBareChapterHeading("${cur.text} ${next.text}")
                    if (combinedNormalized != null && normalizeSpacedBareChapterHeading(cur.text) == null) {
                        out.add(
                            WorkingBlock(
                                text = combinedNormalized,
                                rect = unionRect(cur.rect, next.rect)
                            )
                        )
                        i += 2
                        continue
                    }
                }
            }

            val normalized = normalizeSpacedBareChapterHeading(cur.text)
            if (normalized != null) {
                out.add(cur.copy(text = normalized))
            } else {
                out.add(cur)
            }
            i++
        }
        return out
    }

    // =========================================================================
    // Bước 3: Lỗi 2a — Chữ cái đầu đoạn viết to thành khối riêng
    // =========================================================================

    private fun mergeSeparateDropCapBlocks(blocks: List<WorkingBlock>): List<WorkingBlock> {
        if (blocks.size < 2) return blocks

        val normalLineHeight = computeNormalLineHeight(blocks)
        if (normalLineHeight <= 1f) return blocks

        val mutable = blocks.toMutableList()
        val removedIndices = HashSet<Int>()

        for (i in mutable.indices) {
            if (i in removedIndices) continue
            val dc = mutable[i]
            if (!isSingleUppercaseLetter(dc.text)) continue
            if (dc.rect.height < DROP_CAP_MIN_HEIGHT_RATIO * normalLineHeight) continue

            // Tìm dòng TRÊN CÙNG nằm bên phải và chồng theo chiều dọc với khối drop-cap
            val maxRightGap = max(dc.rect.width * 2.5f, normalLineHeight * 3.5f)
            var bestTargetIdx = -1
            var bestTargetTop = Float.MAX_VALUE
            var bestTargetLeft = Float.MAX_VALUE

            for (j in mutable.indices) {
                if (j == i || j in removedIndices) continue
                val cand = mutable[j]
                if (isSingleUppercaseLetter(cand.text)) continue

                val toTheRight = cand.rect.left >= dc.rect.right - dc.rect.width * 0.35f &&
                    cand.rect.centerX > dc.rect.centerX &&
                    (cand.rect.left - dc.rect.right) <= maxRightGap
                if (!toTheRight) continue

                val verticalOverlap = min(dc.rect.bottom, cand.rect.bottom) - max(dc.rect.top, cand.rect.top)
                if (verticalOverlap <= 0f) continue

                if (cand.rect.top < bestTargetTop ||
                    (abs(cand.rect.top - bestTargetTop) <= 1f && cand.rect.left < bestTargetLeft)
                ) {
                    bestTargetIdx = j
                    bestTargetTop = cand.rect.top
                    bestTargetLeft = cand.rect.left
                }
            }

            if (bestTargetIdx >= 0) {
                val target = mutable[bestTargetIdx]
                val mergedText = joinDropCapWithTargetLine(dc.text, target.text)
                val mergedRect = WdeOcrRect(
                    left = min(dc.rect.left, target.rect.left),
                    top = target.rect.top,
                    right = max(dc.rect.right, target.rect.right),
                    bottom = target.rect.bottom
                )
                mutable[bestTargetIdx] = WorkingBlock(
                    text = mergedText,
                    rect = mergedRect,
                    wasDropCapMerged = true
                )
                removedIndices.add(i)
            }
        }

        if (removedIndices.isEmpty()) return blocks
        return mutable.filterIndexed { idx, _ -> idx !in removedIndices }
    }

    private fun joinDropCapWithTargetLine(dropCapLetter: String, targetLine: String): String {
        val dc = dropCapLetter.trim()
        val line = targetLine.trimStart()
        if (dc.isEmpty() || line.isEmpty()) return "$dc$line"

        // Nếu chữ đầu tự nó là 1 từ hợp lệ (ví dụ "Ở") VÀ từ đầu bên phải đã là âm tiết hoàn chỉnh ("đây")
        // VÀ ghép liền ("Ởđây") KHÔNG phải âm tiết hợp lệ -> giữ khoảng trắng ("Ở đây...").
        // Mọi trường hợp drop-cap ghép âm tiết bình thường ("K" + "hang", "T" + "rong", "Ô" + "ng") -> ghép liền không cách!
        val firstTokenLetters = extractLeadingLetters(line)
        if (firstTokenLetters.isNotEmpty() &&
            VietnameseSyllableValidator.isValidSyllable(dc) &&
            VietnameseSyllableValidator.isValidSyllable(firstTokenLetters) &&
            !VietnameseSyllableValidator.isValidSyllable("$dc$firstTokenLetters")
        ) {
            return "$dc $line"
        }
        return "$dc$line"
    }

    private fun computeNormalLineHeight(blocks: List<WorkingBlock>): Float {
        val longBodyHeights = ArrayList<Float>(blocks.size)
        val multiCharHeights = ArrayList<Float>(blocks.size)

        for (blk in blocks) {
            val h = blk.rect.height
            if (h <= 1f) continue
            if (isSingleUppercaseLetter(blk.text)) continue
            if (blk.text.length >= 2) {
                multiCharHeights.add(h)
                if (blk.text.length >= 15 && !STANDARD_CHAPTER_ANCHOR_REGEX.matches(blk.text)) {
                    longBodyHeights.add(h)
                }
            }
        }

        val source = when {
            longBodyHeights.size >= 3 -> longBodyHeights
            multiCharHeights.isNotEmpty() -> multiCharHeights
            else -> blocks.map { it.rect.height }.filter { it > 1f }
        }.sorted()

        if (source.isEmpty()) return 24f
        return source[source.size / 2]
    }

    // =========================================================================
    // Bước 4: Lỗi 1b — Ghép dòng tên phụ ngay dưới mốc "Chương 2" -> "Chương 2: Khang Cáo"
    // =========================================================================

    private fun mergeChapterSubtitleLines(
        blocks: List<WorkingBlock>,
        decorativeRects: List<WdeOcrRect>
    ): List<WorkingBlock> {
        if (blocks.size < 2) return blocks

        val normalLineHeight = computeNormalLineHeight(blocks)
        val out = ArrayList<WorkingBlock>(blocks.size)
        var i = 0
        while (i < blocks.size) {
            val cur = blocks[i]
            if (i + 1 < blocks.size && BARE_STANDARD_CHAPTER_REGEX.matches(cur.text)) {
                val next = blocks[i + 1]
                val following = blocks.getOrNull(i + 2)
                if (shouldMergeSubtitleIntoBareHeading(
                        heading = cur,
                        candidateSubtitle = next,
                        followingBlock = following,
                        normalLineHeight = normalLineHeight,
                        decorativeRects = decorativeRects
                    )
                ) {
                    val mergedTitle = joinChapterTitleAndSubtitle(cur.text, next.text)
                    out.add(
                        WorkingBlock(
                            text = mergedTitle,
                            rect = unionRect(cur.rect, next.rect)
                        )
                    )
                    i += 2
                    continue
                }
            }
            out.add(cur)
            i++
        }
        return out
    }

    private fun shouldMergeSubtitleIntoBareHeading(
        heading: WorkingBlock,
        candidateSubtitle: WorkingBlock,
        followingBlock: WorkingBlock?,
        normalLineHeight: Float,
        decorativeRects: List<WdeOcrRect>
    ): Boolean {
        if (candidateSubtitle.wasDropCapMerged) return false
        val subText = candidateSubtitle.text.trim()
        if (subText.isEmpty() || subText.length > 80) return false
        if (STANDARD_CHAPTER_ANCHOR_REGEX.matches(subText)) return false
        if (endsWithSentencePunctuation(subText)) return false
        if (subText.first() in DIALOGUE_LEAD_CHARS) return false
        if (isExplicitBottomNavPhrase(subText) || PAGE_FOOTER_REGEX.matches(subText)) return false
        if (looksLikeInlineDropCapSplit(subText)) return false

        val titleHeight = heading.rect.height.coerceAtLeast(1f)
        val verticalGap = candidateSubtitle.rect.top - heading.rect.bottom
        val hadDecorativeBetween = decorativeRects.any { dec ->
            dec.centerY > heading.rect.bottom - 2f && dec.centerY < candidateSubtitle.rect.top + 2f
        }
        val maxAllowedGap = if (hadDecorativeBetween) 2.5f * titleHeight else 1.5f * titleHeight
        if (verticalGap < -titleHeight * 0.25f || verticalGap > maxAllowedGap) return false

        // Nếu dòng ngay sau candidateSubtitle nằm sát (khoảng cách dòng thân bài) và bắt đầu bằng chữ thường,
        // thì candidateSubtitle thực chất là dòng đầu của một đoạn thân bài bị xuống dòng giữa câu, KHÔNG phải tên chương.
        if (followingBlock != null) {
            val followGap = followingBlock.rect.top - candidateSubtitle.rect.bottom
            val firstFollowLetter = followingBlock.text.firstOrNull { it.isLetter() }
            if (followGap >= -4f &&
                followGap <= 0.9f * normalLineHeight &&
                firstFollowLetter != null &&
                firstFollowLetter.isLowerCase()
            ) {
                return false
            }
        }

        return true
    }

    // =========================================================================
    // Bước 5: Lỗi 2b — Ghép "K hang" -> "Khang" CHỈ ở dòng nội dung đầu tiên của chương
    // =========================================================================

    private fun mergeInlineDropCapOnFirstContentLine(
        blocks: List<WorkingBlock>,
        isFirstPageOfChapter: Boolean
    ): List<WorkingBlock> {
        if (blocks.isEmpty()) return blocks

        val firstContentIdx = findFirstChapterContentLineIndex(blocks, isFirstPageOfChapter)
        if (firstContentIdx < 0 || firstContentIdx >= blocks.size) return blocks

        val target = blocks[firstContentIdx]
        val fixed = tryMergeInlineDropCapLine(target.text) ?: return blocks

        val result = blocks.toMutableList()
        result[firstContentIdx] = target.copy(text = fixed)
        return result
    }

    private fun findFirstChapterContentLineIndex(
        blocks: List<WorkingBlock>,
        isFirstPageOfChapter: Boolean
    ): Int {
        // Ưu tiên 1: Nếu trang có mốc tiêu đề chương (ví dụ "Chương 2: Khang Cáo") ->
        // dòng nội dung đầu tiên của chương chính là khối đầu tiên ngay sau tiêu đề đó.
        val chapterHeadingIdx = blocks.indexOfFirst { blk ->
            STANDARD_CHAPTER_ANCHOR_REGEX.matches(blk.text) && !isExplicitBottomNavPhrase(blk.text)
        }
        if (chapterHeadingIdx >= 0) {
            for (i in (chapterHeadingIdx + 1) until blocks.size) {
                val cand = blocks[i].text
                if (!isExplicitBottomNavPhrase(cand) && !PAGE_FOOTER_REGEX.matches(cand)) {
                    return i
                }
            }
            return -1
        }

        // Ưu tiên 2: Không có mốc tiêu đề chương -> chỉ xét khi đây là trang đầu chương
        if (!isFirstPageOfChapter) return -1

        for (i in blocks.indices) {
            val cand = blocks[i].text
            if (STICKY_TOP_CHROME_REGEX.matches(cand)) continue
            if (isExplicitBottomNavPhrase(cand) || PAGE_FOOTER_REGEX.matches(cand)) continue
            return i
        }
        return -1
    }

    private fun looksLikeInlineDropCapSplit(text: String): Boolean {
        return tryMergeInlineDropCapLine(text) != null
    }

    /**
     * Ghép `"K hang ..."` -> `"Khang ..."` nếu thỏa đủ:
     * 1. Bắt đầu bằng đúng 1 chữ cái in hoa + khoảng trắng + từ bắt đầu bằng chữ thường.
     * 2. Chữ cái đầu KHÔNG tự nó là một từ hợp lệ (Ở, Ô, Ý, À, A, E, Ê, I, O, Ơ, U, Ư, Y...).
     * 3. Ghép 2 phần lại tạo thành âm tiết tiếng Việt hợp lệ theo [VietnameseSyllableValidator].
     */
    internal fun tryMergeInlineDropCapLine(line: String): String? {
        val trimmed = normalizeBasicText(line)
        val match = INLINE_DROP_CAP_REGEX.matchEntire(trimmed) ?: return null
        val firstLetter = match.groupValues[1]
        val secondWord = match.groupValues[2]
        val rest = match.groupValues[3]

        if (firstLetter.length != 1 || secondWord.isEmpty()) return null
        if (!firstLetter[0].isUpperCase() || !secondWord[0].isLowerCase()) return null

        // Không ghép nếu chữ đầu tự nó là một từ (Ở, Ô, Ý, À...)
        if (VietnameseSyllableValidator.isValidSyllable(firstLetter)) return null

        val mergedSyllable = "$firstLetter$secondWord"
        if (!VietnameseSyllableValidator.isValidSyllable(mergedSyllable)) return null

        return "$mergedSyllable$rest"
    }

    // =========================================================================
    // Helpers
    // =========================================================================

    private fun normalizeBasicText(raw: String): String {
        val nfc = if (Normalizer.isNormalized(raw, Normalizer.Form.NFC)) {
            raw
        } else {
            Normalizer.normalize(raw, Normalizer.Form.NFC)
        }
        return nfc
            .replace('\u00A0', ' ')
            .replace(Regex("""[ \t\r\n]+"""), " ")
            .trim()
    }

    private fun stripVietnameseDiacritics(input: String): String {
        val decomposed = Normalizer.normalize(input, Normalizer.Form.NFD)
        return decomposed
            .replace(Regex("""\p{InCombiningDiacriticalMarks}+"""), "")
            .replace('đ', 'd')
            .replace('Đ', 'D')
    }

    private fun isSingleUppercaseLetter(text: String): Boolean {
        val t = text.trim()
        return t.length == 1 && t[0].isLetter() && t[0].isUpperCase()
    }

    private fun extractLeadingLetters(text: String): String {
        val sb = StringBuilder()
        for (ch in text) {
            if (ch.isLetter()) {
                sb.append(ch)
            } else {
                break
            }
        }
        return sb.toString()
    }

    private fun endsWithSentencePunctuation(text: String): Boolean {
        val trimmed = text.trimEnd()
        if (trimmed.isEmpty()) return false
        val last = trimmed.last()
        if (last in SENTENCE_END_CHARS) return true
        if (trimmed.length >= 2 && (last == ')' || last == '»' || last == '\'')) {
            return trimmed[trimmed.length - 2] in SENTENCE_END_CHARS
        }
        return false
    }

    private fun isExplicitBottomNavPhrase(text: String): Boolean {
        val low = text.lowercase(Locale.ROOT)
        return BOTTOM_NAV_PHRASES.any { low.contains(it) }
    }

    private fun joinChapterTitleAndSubtitle(title: String, subtitle: String): String {
        val t = title.trim().trimEnd(':', '.', '-', '–', '—').trimEnd()
        val s = subtitle.trim()
        if (s.isEmpty()) return title.trim()
        return "$t: $s"
    }

    private fun unionRect(a: WdeOcrRect, b: WdeOcrRect): WdeOcrRect {
        return WdeOcrRect(
            left = min(a.left, b.left),
            top = min(a.top, b.top),
            right = max(a.right, b.right),
            bottom = max(a.bottom, b.bottom)
        )
    }
}
