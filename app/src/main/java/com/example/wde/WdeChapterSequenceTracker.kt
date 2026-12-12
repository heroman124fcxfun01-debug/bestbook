package com.example.wde

import java.util.Locale

/**
 * Thông tin số chương & ngữ cảnh Phần/Quyển trích xuất từ tiêu đề chương.
 */
data class ParsedChapterRef(
    val partOrVolumeKey: String = "",
    val chapterKind: String = "",
    val chapterNumber: Int? = null
)

/**
 * Kết quả thẩm định thứ tự chương khi gom EPUB trong WDE.
 */
sealed class ChapterSequenceDecision {
    /** Hợp lệ, tiếp tục lưu bình thường. */
    data class Accepted(val ref: ParsedChapterRef) : ChapterSequenceDecision()

    /** Hợp lệ do đổi sang Phần/Quyển/Tập mới và đánh số lại từ chương 1. */
    data class AcceptedPartReset(
        val previousPartKey: String,
        val newPartKey: String,
        val ref: ParsedChapterRef
    ) : ChapterSequenceDecision()

    /** Trùng số chương trong cùng Phần/Quyển VÀ trùng nội dung -> bỏ qua, không ghi lặp. */
    data class DuplicateSkip(
        val chapterNumber: Int,
        val title: String
    ) : ChapterSequenceDecision()

    /** Nhảy số chương (ví dụ Chương 5 -> Chương 7, thiếu Chương 6) -> tạm dừng và cảnh báo người dùng. */
    data class SkippedGap(
        val previousNumber: Int,
        val currentNumber: Int,
        val missingFrom: Int,
        val missingTo: Int,
        val partOrVolumeKey: String
    ) : ChapterSequenceDecision() {
        fun buildUserAlertMessage(): String {
            val partPrefix = if (partOrVolumeKey.isNotBlank()) " (${partOrVolumeKey.uppercase(Locale.ROOT)})" else ""
            val missingLabel = if (missingFrom == missingTo) {
                "Chương $missingFrom"
            } else {
                "Chương $missingFrom–$missingTo"
            }
            return "Phát hiện nhảy số chương$partPrefix: từ Chương $previousNumber sang Chương $currentNumber (thiếu $missingLabel). Hãy kiểm tra lại trang web rồi bấm Tiếp tục quét."
        }
    }
}

/**
 * Bộ theo dõi thứ tự số chương và ngữ cảnh Phần/Quyển khi gom EPUB:
 * - Trùng số chương + trùng nội dung -> bỏ qua (`DuplicateSkip`).
 * - Nhảy số chương trong cùng Phần/Quyển (ví dụ 5 -> 7) -> tạm dừng báo sót (`SkippedGap`).
 * - Đánh số lại từ 1 khi sang Phần/Quyển/Tập mới -> hợp lệ (`AcceptedPartReset`), không báo lỗi.
 */
class WdeChapterSequenceTracker(
    private val duplicateContentMatcher: (String, String) -> Boolean = { a, b ->
        defaultIsDuplicateContent(a, b)
    }
) {
    private var currentPartKey: String = ""
    private var lastChapterNumber: Int? = null
    private val seenFingerprintsByPartAndNum = HashMap<Pair<String, Int>, MutableList<String>>()
    private var bypassedGapKey: Pair<String, Int>? = null

    fun reset() {
        currentPartKey = ""
        lastChapterNumber = null
        seenFingerprintsByPartAndNum.clear()
        bypassedGapKey = null
    }

    /**
     * Nạp sẵn lịch sử các chương đã thu (khi bấm Quét tiếp / Tiếp tục từ checkpoint).
     */
    fun seedFromChapters(chapters: List<WdeScrapedChapter>) {
        reset()
        for (ch in chapters) {
            val fp = buildNormalizedContentFingerprint(ch.paragraphs.joinToString("\n"))
            val ref = parseChapterRef(ch.title, ch.paragraphs.take(2))
            recordAccepted(ref, fp)
        }
    }

    /**
     * Đánh dấu bỏ qua cảnh báo nhảy số cho đúng cặp `(partKey, chapterNumber)` nếu người dùng
     * đã xem cảnh báo và vẫn quyết định bấm Tiếp tục ngay tại chương đó.
     */
    fun allowResumingAtGapTarget(partOrVolumeKey: String, chapterNumber: Int) {
        bypassedGapKey = partOrVolumeKey to chapterNumber
    }

    /**
     * Đánh giá chương vừa quét được TRƯỚC khi lưu vào `collectedChapters`.
     * Không tự thay đổi trạng thái nếu trả về `DuplicateSkip` hoặc `SkippedGap`.
     */
    fun evaluate(
        title: String,
        normalizedContentFp: String,
        leadingParagraphs: List<String> = emptyList()
    ): ChapterSequenceDecision {
        val rawRef = parseChapterRef(title, leadingParagraphs)
        val explicitPart = rawRef.partOrVolumeKey
        val partChanged = explicitPart.isNotBlank() && explicitPart != currentPartKey
        val effectivePart = if (explicitPart.isNotBlank()) explicitPart else currentPartKey
        val resolvedRef = rawRef.copy(partOrVolumeKey = effectivePart)
        val curNum = resolvedRef.chapterNumber

        if (curNum != null) {
            // 1. Trùng số chương trong cùng Phần/Quyển + trùng nội dung -> bỏ qua
            val existingFps = seenFingerprintsByPartAndNum[effectivePart to curNum]
            if (!existingFps.isNullOrEmpty() &&
                normalizedContentFp.isNotBlank() &&
                existingFps.any { prevFp -> duplicateContentMatcher(prevFp, normalizedContentFp) }
            ) {
                return ChapterSequenceDecision.DuplicateSkip(
                    chapterNumber = curNum,
                    title = title
                )
            }

            // 2. Đổi Phần/Quyển/Tập mới và đánh số lại từ đầu (Chương 1) -> hợp lệ, không báo lỗi
            if (partChanged && curNum == 1) {
                return ChapterSequenceDecision.AcceptedPartReset(
                    previousPartKey = currentPartKey,
                    newPartKey = effectivePart,
                    ref = resolvedRef
                )
            }

            // 3. Nhảy số chương trong cùng Phần/Quyển (ví dụ 5 -> 7, thiếu 6) -> tạm dừng báo sót
            val prevNum = lastChapterNumber
            if (!partChanged && prevNum != null && curNum > prevNum + 1) {
                val gapTarget = effectivePart to curNum
                if (bypassedGapKey != gapTarget) {
                    return ChapterSequenceDecision.SkippedGap(
                        previousNumber = prevNum,
                        currentNumber = curNum,
                        missingFrom = prevNum + 1,
                        missingTo = curNum - 1,
                        partOrVolumeKey = effectivePart
                    )
                }
            }
        }

        return ChapterSequenceDecision.Accepted(resolvedRef)
    }

    /**
     * Ghi nhận chương đã được chấp nhận vào lịch sử theo dõi.
     */
    fun recordAccepted(ref: ParsedChapterRef, normalizedContentFp: String) {
        val explicitPart = ref.partOrVolumeKey
        val partChanged = explicitPart.isNotBlank() && explicitPart != currentPartKey
        if (partChanged) {
            currentPartKey = explicitPart
            // Khi đổi Phần/Quyển mà chưa kèm số chương, reset mốc số chương để Chương 1 kế tiếp hợp lệ
            if (ref.chapterNumber == null) {
                lastChapterNumber = null
            }
        }
        val effectivePart = currentPartKey
        val num = ref.chapterNumber
        if (num != null) {
            lastChapterNumber = num
            if (normalizedContentFp.isNotBlank()) {
                val bucket = seenFingerprintsByPartAndNum.getOrPut(effectivePart to num) { ArrayList() }
                bucket.add(normalizedContentFp)
            }
            if (bypassedGapKey == (effectivePart to num)) {
                bypassedGapKey = null
            }
        }
    }

    companion object {
        private val PART_VOLUME_REGEX = Regex(
            """\b(phan|quyen|tap|bo)\s+(\d+|[ivxlcdm]+)\b""",
            setOf(RegexOption.IGNORE_CASE)
        )

        private val CHAPTER_NUMBER_REGEX = Regex(
            """\b(chuong|hoi|chapter|chap)\s*\.?\s*(\d+|[ivxlcdm]+)\b""",
            setOf(RegexOption.IGNORE_CASE)
        )

        private val ROMAN_VALID_REGEX = Regex(
            """^m{0,3}(cm|cd|d?c{0,3})(xc|xl|l?x{0,3})(ix|iv|v?i{0,3})$""",
            setOf(RegexOption.IGNORE_CASE)
        )

        fun parseChapterRef(
            title: String,
            leadingParagraphs: List<String> = emptyList()
        ): ParsedChapterRef {
            val normTitle = WdeEpubChapterScanFilter.normalizeForCompare(title)

            // 1. Tìm nhãn Phần / Quyển / Tập trong tiêu đề (hoặc dòng tiêu đề phụ ngắn mở đầu)
            var partKey = extractPartVolumeKey(normTitle)
            if (partKey.isEmpty() && leadingParagraphs.isNotEmpty()) {
                for (p in leadingParagraphs.take(2)) {
                    val trimmed = p.trim()
                    if (trimmed.length <= 64 && !WdeEpubChapterScanFilter.endsWithSentencePunctuation(trimmed)) {
                        val candidate = extractPartVolumeKey(WdeEpubChapterScanFilter.normalizeForCompare(trimmed))
                        if (candidate.isNotEmpty()) {
                            partKey = candidate
                            break
                        }
                    }
                }
            }

            // 2. Tìm số Chương / Hồi / Chapter trong tiêu đề
            val chMatch = CHAPTER_NUMBER_REGEX.find(normTitle)
            if (chMatch != null) {
                val kind = chMatch.groupValues[1].lowercase(Locale.ROOT)
                val num = parseArabicOrRoman(chMatch.groupValues[2])
                if (num != null && num > 0) {
                    return ParsedChapterRef(
                        partOrVolumeKey = partKey,
                        chapterKind = kind,
                        chapterNumber = num
                    )
                }
            }

            return ParsedChapterRef(
                partOrVolumeKey = partKey,
                chapterKind = "",
                chapterNumber = null
            )
        }

        private fun extractPartVolumeKey(normalizedText: String): String {
            val m = PART_VOLUME_REGEX.find(normalizedText) ?: return ""
            val kind = m.groupValues[1].lowercase(Locale.ROOT)
            val num = parseArabicOrRoman(m.groupValues[2]) ?: return ""
            if (num <= 0) return ""
            return "$kind $num"
        }

        fun parseArabicOrRoman(token: String): Int? {
            val clean = token.trim().lowercase(Locale.ROOT)
            if (clean.isEmpty()) return null
            clean.toIntOrNull()?.let { return it }
            if (!ROMAN_VALID_REGEX.matches(clean)) return null
            val values = mapOf(
                'i' to 1,
                'v' to 5,
                'x' to 10,
                'l' to 50,
                'c' to 100,
                'd' to 500,
                'm' to 1000
            )
            var total = 0
            var prev = 0
            for (i in clean.length - 1 downTo 0) {
                val cur = values[clean[i]] ?: return null
                if (cur < prev) total -= cur else total += cur
                prev = cur
            }
            return total.takeIf { it > 0 }
        }

        fun buildNormalizedContentFingerprint(rawText: String): String {
            return WdeEpubChapterScanFilter.normalizeForCompare(rawText).take(800)
        }

        private fun defaultIsDuplicateContent(a: String, b: String): Boolean {
            if (a.isBlank() || b.isBlank()) return false
            if (a == b) return true
            val minLen = minOf(a.length, b.length)
            val maxLen = maxOf(a.length, b.length)
            if (minLen >= 40 && (a.contains(b) || b.contains(a)) && minLen.toFloat() / maxLen.toFloat() >= 0.78f) {
                return true
            }
            val tokensA = a.split(' ').filter { it.isNotEmpty() }.toSet()
            val tokensB = b.split(' ').filter { it.isNotEmpty() }.toSet()
            if (tokensA.isEmpty() || tokensB.isEmpty()) return false
            val inter = tokensA.intersect(tokensB).size
            val union = tokensA.union(tokensB).size
            return union > 0 && (inter.toFloat() / union.toFloat()) >= 0.80f
        }
    }
}
