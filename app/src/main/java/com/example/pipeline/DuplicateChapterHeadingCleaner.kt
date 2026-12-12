package com.example.pipeline

import org.jsoup.nodes.Document
import org.jsoup.nodes.Element
import java.text.Normalizer
import java.util.Locale

data class DuplicateChapterHeadingRemoval(
    val blockIndex: Int,
    val removedText: String,
    val keptText: String
)

data class DuplicateChapterHeadingCleanResult(
    val removedCount: Int,
    val removals: List<DuplicateChapterHeadingRemoval> = emptyList()
)

/**
 * CleanBook Lớp 1 — Bộ phát hiện & xóa tên chương lặp lại trong cùng một chương.
 *
 * Xử lý triệt để các dạng lặp tên chương thường gặp trong EPUB / TXT / sách gom từ web:
 * - Lặp nguyên văn hoặc khác viết hoa / viết thường (`Chương 2: Người đã đến` vs `CHƯƠNG 2: NGƯỜI ĐÃ ĐẾN`)
 * - Lặp khác dấu câu / ký tự ngăn cách (`Chương 2 - Người đã đến.` vs `Chương 2: Người đã đến`)
 * - Lặp khác định dạng số nhưng đồng âm / đồng nghĩa (`Chương 02`, `Chương II`, `Chương hai`, `Chapter 2` -> cùng là `chapter 2`)
 * - Lặp bản rút gọn / cắt đuôi hoặc chỉ lặp nhãn chương (`Chương 2: Người đã...` lặp ngay cạnh `Chương 2: Người đã đến` hoặc `Chương 2` lặp ngay trước `Chương 2: Người đã đến`)
 * - Lặp tiêu đề mở đầu không có chữ "Chương" ngay sau thẻ `<h1>..<h4>` mở đầu chương
 *
 * Luôn giữ lại duy nhất 1 bản tiêu đề chuẩn nhất (ưu tiên bản đầy đủ nếu có bản rút gọn)
 * và tuyệt đối không xóa đoạn văn kể chuyện hay lời thoại.
 */
object DuplicateChapterHeadingCleaner {

    private const val MAX_HEADING_LENGTH = 180
    private const val OPENING_WINDOW_BLOCKS = 6

    private val HEADING_TAGS = setOf("h1", "h2", "h3", "h4", "h5", "h6")
    private val MEDIA_SELECTOR = "img, svg, table, video, audio"
    private val NESTED_BLOCK_SELECTOR = "p, div, h1, h2, h3, h4, h5, h6, ul, ol, blockquote, table"
    private val DIALOGUE_START_CHARS = setOf('-', '–', '—', '"', '“', '”', '\'', '‘', '«')
    private val COMBINING_MARKS_REGEX = Regex("\\p{InCombiningDiacriticalMarks}+")
    private val NON_WORD_REGEX = Regex("[^\\p{L}\\p{N}]+")
    private val MULTI_SPACE_REGEX = Regex("\\s+")
    private val INTERNAL_SENTENCE_BREAK_REGEX = Regex("[.!?…]\\s+\\p{Lu}")
    // Dấu chấm ngay sau số chương ("Chương 2. Ra đi") không phải là hết câu
    private val NUMBERED_LABEL_DOT_REGEX = Regex("""(?iu)^((?:chương|chuong|chapter|hồi)\s+\d+)\.\s+""")
    private val ROMAN_NUMERAL_REGEX = Regex("^[ivxlcdm]+$")

    private val CHAPTER_PREFIX_GROUP: Map<String, String> = mapOf(
        "chuong" to "chapter",
        "chapter" to "chapter",
        "chap" to "chapter",
        "ch" to "chapter",
        "hoi" to "hoi",
        "tiet" to "tiet",
        "phan" to "phan",
        "part" to "phan",
        "quyen" to "quyen",
        "book" to "quyen",
        "tap" to "tap",
        "vol" to "tap",
        "volume" to "tap",
        "muc" to "muc",
        "ngoai" to "ngoai",
        "phien" to "phien"
    )

    private val VIET_DIGIT_WORDS: Map<String, Int> = mapOf(
        "khong" to 0,
        "linh" to 0,
        "le" to 0,
        "mot" to 1,
        "nhat" to 1,
        "hai" to 2,
        "nhi" to 2,
        "ba" to 3,
        "tam" to 3,
        "bon" to 4,
        "tu" to 4,
        "nam" to 5,
        "lam" to 5,
        "ngu" to 5,
        "sau" to 6,
        "luc" to 6,
        "bay" to 7,
        "that" to 7,
        "tam8" to 8,
        "bat" to 8,
        "chin" to 9,
        "cuu" to 9,
        "muoi" to 10,
        "thap" to 10
    )

    internal data class HeadingSignature(
        val rawText: String,
        val isHtmlHeading: Boolean,
        val hasChapterPrefix: Boolean,
        val prefixGroup: String?,
        val chapterNumber: String?,
        val subtitleAccentedTokens: List<String>,
        val subtitlePhoneticTokens: List<String>,
        val fullAccentedKey: String,
        val fullPhoneticKey: String,
        val isTruncatedEllipsis: Boolean
    ) {
        val subtitleWordCount: Int get() = subtitlePhoneticTokens.size
    }

    /**
     * Quét và xóa toàn bộ tên chương bị lặp trong một `Document` chương EPUB (chỉ giữ 1 bản duy nhất).
     */
    fun cleanDocument(
        doc: Document,
        chapterTitle: String? = null
    ): DuplicateChapterHeadingCleanResult {
        val body = doc.body() ?: return DuplicateChapterHeadingCleanResult(0)
        val blocks = collectCleanableBlocks(body)
        if (blocks.size < 2) return DuplicateChapterHeadingCleanResult(0)

        val chapterTitleSig = chapterTitle
            ?.takeIf { it.isNotBlank() }
            ?.let { buildSignature(it, isHtmlHeading = true) }

        data class KeptEntry(
            val element: Element,
            val blockIndex: Int,
            val signature: HeadingSignature
        )

        val keptHeadings = mutableListOf<KeptEntry>()
        val removals = mutableListOf<DuplicateChapterHeadingRemoval>()

        for ((idx, el) in blocks.withIndex()) {
            val rawText = normalizeSpaces(el.text())
            if (rawText.isEmpty()) continue
            if (!isPotentialHeadingBlock(rawText, el, idx)) continue

            val sig = buildSignature(rawText, isHtmlHeading = el.tagName().lowercase(Locale.ROOT) in HEADING_TAGS)
            if (sig.fullPhoneticKey.isEmpty()) continue

            val isEligibleHeading = sig.hasChapterPrefix ||
                sig.isHtmlHeading ||
                (idx < OPENING_WINDOW_BLOCKS && (
                    keptHeadings.any { areHeadingsEquivalent(it.signature, sig, allowOpeningNonPrefixed = true) } ||
                        (chapterTitleSig != null && areHeadingsEquivalent(chapterTitleSig, sig, allowOpeningNonPrefixed = true))
                    ))

            if (!isEligibleHeading) continue

            val matchIndex = keptHeadings.indexOfFirst { existing ->
                // Đầu chương: cùng loại và cùng số chương thì chỉ giữ 1, dù phần tên đọc khác nhau
                sameNumberAtOpening(existing.signature, existing.blockIndex, sig, idx) || areHeadingsEquivalent(
                    first = existing.signature,
                    second = sig,
                    allowOpeningNonPrefixed = idx < OPENING_WINDOW_BLOCKS && existing.blockIndex < OPENING_WINDOW_BLOCKS
                )
            }

            if (matchIndex < 0) {
                keptHeadings.add(KeptEntry(el, idx, sig))
            } else {
                val existing = keptHeadings[matchIndex]
                val preferNewOverExisting = shouldPreferSecondHeading(existing.signature, sig)
                if (preferNewOverExisting) {
                    // Ví dụ dòng 1 chỉ ghi "Chương 2" (hoặc bản cắt "..."), dòng 2 ghi đủ "Chương 2: Người đã đến"
                    // -> xóa dòng cụt, giữ duy nhất bản đầy đủ.
                    existing.element.remove()
                    removals.add(
                        DuplicateChapterHeadingRemoval(
                            blockIndex = existing.blockIndex,
                            removedText = existing.signature.rawText,
                            keptText = sig.rawText
                        )
                    )
                    keptHeadings[matchIndex] = KeptEntry(el, idx, sig)
                } else {
                    el.remove()
                    removals.add(
                        DuplicateChapterHeadingRemoval(
                            blockIndex = idx,
                            removedText = sig.rawText,
                            keptText = existing.signature.rawText
                        )
                    )
                }
            }
        }

        return DuplicateChapterHeadingCleanResult(
            removedCount = removals.size,
            removals = removals
        )
    }

    internal fun buildSignature(rawText: String, isHtmlHeading: Boolean): HeadingSignature {
        val cleaned = normalizeSpaces(rawText)
        val nfcLower = Normalizer.normalize(cleaned, Normalizer.Form.NFC).lowercase(Locale.ROOT)
        val isEllipsis = cleaned.endsWith("...") || cleaned.endsWith("…")

        val rawTokens = NON_WORD_REGEX.split(nfcLower).filter { it.isNotBlank() }
        if (rawTokens.isEmpty()) {
            return HeadingSignature(
                rawText = cleaned,
                isHtmlHeading = isHtmlHeading,
                hasChapterPrefix = false,
                prefixGroup = null,
                chapterNumber = null,
                subtitleAccentedTokens = emptyList(),
                subtitlePhoneticTokens = emptyList(),
                fullAccentedKey = "",
                fullPhoneticKey = "",
                isTruncatedEllipsis = isEllipsis
            )
        }

        val phoneticTokens = rawTokens.map { stripDiacritics(it) }

        // Kiểm tra định dạng "Đệ <số> chương/hồi ..." hoặc "<Chương/Hồi/Chapter/...> <số> ..."
        var prefixGroup: String? = null
        var chapterNumber: String? = null
        var subtitleStartIndex = 0

        if (phoneticTokens.size >= 3 && phoneticTokens[0] == "de") {
            val parsedNum = parseChapterNumberTokens(rawTokens, phoneticTokens, 1)
            if (parsedNum != null && parsedNum.second < phoneticTokens.size) {
                val group = CHAPTER_PREFIX_GROUP[phoneticTokens[parsedNum.second]]
                if (group != null) {
                    prefixGroup = group
                    chapterNumber = parsedNum.first
                    subtitleStartIndex = parsedNum.second + 1
                }
            }
        }

        if (prefixGroup == null) {
            val firstGroup = CHAPTER_PREFIX_GROUP[phoneticTokens[0]]
            if (firstGroup != null) {
                // Hỗ trợ cả "Chương thứ 2 ..." hoặc "Chương 2 ..."
                var numStart = 1
                if (numStart < phoneticTokens.size && phoneticTokens[numStart] in setOf("thu", "so")) {
                    numStart++
                }
                val parsedNum = parseChapterNumberTokens(rawTokens, phoneticTokens, numStart)
                if (parsedNum != null) {
                    prefixGroup = firstGroup
                    chapterNumber = parsedNum.first
                    subtitleStartIndex = parsedNum.second
                }
            }
        }

        val hasChapterPrefix = prefixGroup != null && chapterNumber != null
        val subAccented = if (hasChapterPrefix) rawTokens.drop(subtitleStartIndex) else rawTokens
        val subPhonetic = if (hasChapterPrefix) phoneticTokens.drop(subtitleStartIndex) else phoneticTokens

        val fullAccentedKey = if (hasChapterPrefix) {
            (listOf(prefixGroup!!, chapterNumber!!) + subAccented).joinToString(" ")
        } else {
            rawTokens.joinToString(" ")
        }
        val fullPhoneticKey = if (hasChapterPrefix) {
            (listOf(prefixGroup!!, chapterNumber!!) + subPhonetic).joinToString(" ")
        } else {
            phoneticTokens.joinToString(" ")
        }

        return HeadingSignature(
            rawText = cleaned,
            isHtmlHeading = isHtmlHeading,
            hasChapterPrefix = hasChapterPrefix,
            prefixGroup = prefixGroup,
            chapterNumber = chapterNumber,
            subtitleAccentedTokens = subAccented,
            subtitlePhoneticTokens = subPhonetic,
            fullAccentedKey = fullAccentedKey,
            fullPhoneticKey = fullPhoneticKey,
            isTruncatedEllipsis = isEllipsis
        )
    }

    internal fun areHeadingsEquivalent(
        first: HeadingSignature,
        second: HeadingSignature,
        allowOpeningNonPrefixed: Boolean
    ): Boolean {
        // 1. Cả hai đều có nhãn chương (Chương / Hồi / Chapter / Phần / Quyển / Tập...)
        if (first.hasChapterPrefix && second.hasChapterPrefix) {
            if (first.prefixGroup != second.prefixGroup || first.chapterNumber != second.chapterNumber) {
                return false
            }

            // Khớp chính xác ngữ nghĩa / âm đọc (bỏ qua hoa thường, dấu câu, định dạng số 02/II/hai)
            if (first.fullAccentedKey == second.fullAccentedKey || first.fullPhoneticKey == second.fullPhoneticKey) {
                return true
            }

            val a = first.subtitlePhoneticTokens
            val b = second.subtitlePhoneticTokens

            // Một dòng chỉ có "Chương 2", dòng kia có "Chương 2: Người đã đến"
            if (a.isEmpty() || b.isEmpty()) {
                return true
            }

            // Một dòng là bản rút gọn tiền tố của dòng kia (VD: "Chương 2: Người đã..." vs "Chương 2: Người đã đến")
            val shorter = if (a.size <= b.size) a else b
            val longer = if (a.size <= b.size) b else a
            if (shorter.size >= 2 && longer.take(shorter.size) == shorter) {
                return true
            }

            // Độ tương đồng từ ngữ / cách đọc cao (>= 80% trên phần tên chương cùng số thứ tự)
            val jaccard = tokenJaccard(a, b)
            if (jaccard >= 0.80) {
                return true
            }

            return false
        }

        // 2. Một dòng có "Chương N: <tên>" còn dòng liền kề chỉ lặp lại đúng "<tên>" (trong vùng đầu chương)
        if (allowOpeningNonPrefixed && (first.hasChapterPrefix != second.hasChapterPrefix)) {
            val prefixed = if (first.hasChapterPrefix) first else second
            val plain = if (first.hasChapterPrefix) second else first
            if (prefixed.subtitlePhoneticTokens.size >= 2) {
                val subKey = prefixed.subtitlePhoneticTokens.joinToString(" ")
                if (subKey == plain.fullPhoneticKey) return true
                val shorter = if (prefixed.subtitlePhoneticTokens.size <= plain.subtitlePhoneticTokens.size) {
                    prefixed.subtitlePhoneticTokens
                } else {
                    plain.subtitlePhoneticTokens
                }
                val longer = if (prefixed.subtitlePhoneticTokens.size <= plain.subtitlePhoneticTokens.size) {
                    plain.subtitlePhoneticTokens
                } else {
                    prefixed.subtitlePhoneticTokens
                }
                if (shorter.size >= 3 && longer.take(shorter.size) == shorter) return true
            }
        }

        // 3. Cả hai đều là tiêu đề đầu chương không có chữ "Chương" (ví dụ: <h1>Lời mở đầu</h1> + <p>LỜI MỞ ĐẦU</p>)
        if (allowOpeningNonPrefixed && !first.hasChapterPrefix && !second.hasChapterPrefix) {
            if (first.fullPhoneticKey.length >= 3 && first.fullPhoneticKey == second.fullPhoneticKey) {
                return true
            }
        }

        return false
    }

    private fun sameNumberAtOpening(
        first: HeadingSignature,
        firstIndex: Int,
        second: HeadingSignature,
        secondIndex: Int
    ): Boolean = firstIndex < OPENING_WINDOW_BLOCKS && secondIndex < OPENING_WINDOW_BLOCKS &&
        first.hasChapterPrefix && second.hasChapterPrefix &&
        first.prefixGroup == second.prefixGroup && first.chapterNumber == second.chapterNumber &&
        // Câu văn mở đầu bằng "Chương 2 ..." không phải tên chương
        listOf(first, second).none { it.rawText.length > 100 || it.rawText.trimEnd().endsWith('.') && it.subtitleWordCount > 8 }

    private fun shouldPreferSecondHeading(first: HeadingSignature, second: HeadingSignature): Boolean {
        // Nếu dòng đầu chỉ có nhãn số cụt ("Chương 2") mà dòng sau có tên chương đầy đủ ("Chương 2: Người đã đến")
        // -> ưu tiên giữ dòng đầy đủ.
        if (first.hasChapterPrefix && second.hasChapterPrefix) {
            if (first.subtitleWordCount == 0 && second.subtitleWordCount > 0) return true
            if (first.isTruncatedEllipsis && !second.isTruncatedEllipsis && second.subtitleWordCount > first.subtitleWordCount) {
                return true
            }
        }
        // Nếu dòng đầu là bản chỉ có tên ngắn không có "Chương N", dòng sau có đầy đủ "Chương N: Tên"
        if (!first.hasChapterPrefix && second.hasChapterPrefix && second.subtitleWordCount >= first.subtitleWordCount) {
            return true
        }
        // Mặc định luôn giữ bản xuất hiện đầu tiên!
        return false
    }

    private fun isPotentialHeadingBlock(text: String, el: Element, blockIndex: Int): Boolean {
        if (text.length > MAX_HEADING_LENGTH) return false
        val firstChar = text.first()
        if (firstChar in DIALOGUE_START_CHARS) return false

        val isHeadingTag = el.tagName().lowercase(Locale.ROOT) in HEADING_TAGS
        if (!isHeadingTag) {
            // Không bao giờ đụng vào đoạn văn có nhiều câu kể chuyện
            if (INTERNAL_SENTENCE_BREAK_REGEX.containsMatchIn(text.replaceFirst(NUMBERED_LABEL_DOT_REGEX, "$1 "))) return false
            // Sau vùng đầu chương, chỉ xét các dòng ngắn gọn mang cấu trúc tên chương
            if (blockIndex >= OPENING_WINDOW_BLOCKS && text.length > 130) return false
        }
        return true
    }

    private fun collectCleanableBlocks(body: Element): List<Element> {
        val result = ArrayList<Element>(64)
        for (el in body.select("h1, h2, h3, h4, h5, h6, p, div")) {
            val tag = el.tagName().lowercase(Locale.ROOT)
            if (tag == "div" && el.select(NESTED_BLOCK_SELECTOR).any { it !== el }) {
                continue
            }
            if (el.select(MEDIA_SELECTOR).isNotEmpty()) continue
            if (el.text().isBlank()) continue
            result.add(el)
        }
        return result
    }

    /**
     * Trích xuất số chương chuẩn hóa thành chuỗi số Ả Rập không có số 0 đứng đầu
     * (hỗ trợ `02`, `2`, `II`, `XIV`, `một`, `hai`, `mười hai`, `hai mươi ba`, `một trăm linh năm`).
     */
    private fun parseChapterNumberTokens(
        rawTokens: List<String>,
        phoneticTokens: List<String>,
        startIndex: Int
    ): Pair<String, Int>? {
        if (startIndex >= phoneticTokens.size) return null
        val tok = phoneticTokens[startIndex]

        // 1. Số Ả Rập thuần (02 -> 2, 001 -> 1)
        if (tok.all { it.isDigit() }) {
            val normalized = tok.trimStart('0').ifEmpty { "0" }
            return normalized to (startIndex + 1)
        }

        // 2. Số La Mã (I..MMMCMXCIX) — tránh nhầm chữ cái tiếng Việt thường nếu đi kèm dấu
        if (rawTokens[startIndex] == tok && ROMAN_NUMERAL_REGEX.matches(tok)) {
            val romanVal = parseRomanNumeral(tok)
            if (romanVal != null && romanVal in 1..3999) {
                return romanVal.toString() to (startIndex + 1)
            }
        }

        // 3. Số đếm bằng chữ tiếng Việt (VD: "Chương hai", "Chương mười lăm", "Chương hai mươi ba")
        return parseVietnameseNumberWords(rawTokens, phoneticTokens, startIndex)
    }

    private fun parseRomanNumeral(lowerRoman: String): Int? {
        if (lowerRoman.isEmpty() || lowerRoman.length > 12) return null
        val values = mapOf('i' to 1, 'v' to 5, 'x' to 10, 'l' to 50, 'c' to 100, 'd' to 500, 'm' to 1000)
        var total = 0
        var prev = 0
        for (i in lowerRoman.length - 1 downTo 0) {
            val v = values[lowerRoman[i]] ?: return null
            if (v < prev) total -= v else {
                total += v
                prev = v
            }
        }
        return if (total > 0) total else null
    }

    private fun parseVietnameseNumberWords(
        rawTokens: List<String>,
        phoneticTokens: List<String>,
        startIndex: Int
    ): Pair<String, Int>? {
        var idx = startIndex
        var total = 0
        var current = 0
        var consumed = 0

        while (idx < phoneticTokens.size && consumed < 6) {
            val raw = rawTokens[idx]
            val p = phoneticTokens[idx]
            // Phân biệt "tám" (8) với "tam" (3 Hán-Việt) và "tư"/"tứ" (4) với "từ" (giới từ)
            if (raw == "từ" || raw == "tự" || raw == "tử" || raw == "bá" || raw == "bà" || raw == "bả") {
                break
            }
            when {
                p == "nghin" || p == "ngan" -> {
                    val mult = if (current == 0) 1 else current
                    total += mult * 1000
                    current = 0
                    idx++
                    consumed++
                }
                p == "tram" -> {
                    val mult = if (current == 0) 1 else current
                    total += mult * 100
                    current = 0
                    idx++
                    consumed++
                }
                p == "muoi" -> {
                    if (raw == "mười") {
                        current += 10
                    } else {
                        // "mươi" (VD: hai mươi -> 20)
                        current = if (current == 0) 10 else current * 10
                    }
                    idx++
                    consumed++
                }
                p == "tam" && raw == "tám" -> {
                    current += 8
                    idx++
                    consumed++
                }
                p == "mot" && (raw == "một" || raw == "mốt") -> {
                    current += 1
                    idx++
                    consumed++
                }
                p in VIET_DIGIT_WORDS && (raw in setOf(
                    "không", "linh", "lẻ", "nhất", "hai", "nhị", "ba", "tam",
                    "bốn", "tư", "tứ", "năm", "lăm", "ngũ", "sáu", "lục",
                    "bảy", "thất", "bát", "chín", "cửu", "thập"
                )) -> {
                    val v = VIET_DIGIT_WORDS.getValue(p)
                    if (p == "thap") {
                        current = if (current == 0) 10 else current * 10
                    } else {
                        current += v
                    }
                    idx++
                    consumed++
                }
                else -> break
            }
        }

        if (consumed == 0) return null
        val value = total + current
        if (value <= 0) return null
        return value.toString() to idx
    }

    private fun tokenJaccard(a: List<String>, b: List<String>): Double {
        if (a.isEmpty() && b.isEmpty()) return 1.0
        if (a.isEmpty() || b.isEmpty()) return 0.0
        val setA = a.toSet()
        val setB = b.toSet()
        val inter = setA.intersect(setB).size
        val union = setA.union(setB).size
        return if (union == 0) 0.0 else inter.toDouble() / union.toDouble()
    }

    private fun stripDiacritics(input: String): String {
        val replaced = input.replace('đ', 'd').replace('Đ', 'd')
        val decomposed = Normalizer.normalize(replaced, Normalizer.Form.NFD)
        return COMBINING_MARKS_REGEX.replace(decomposed, "")
    }

    private fun normalizeSpaces(raw: String): String {
        return MULTI_SPACE_REGEX.replace(raw.trim(), " ")
    }
}
