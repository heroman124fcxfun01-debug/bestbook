package com.example.pipeline

import java.text.Normalizer

data class TextCleanResult(
    val cleanedText: String,
    val spaceCollapseCount: Int,
    val slidingSpaceFixes: Int,
    val fakeSplitFixes: Int,
    val reasons: List<String>
) {
    val totalWordFixes: Int
        get() = slidingSpaceFixes + fakeSplitFixes
}

/**
 * 100% Offline Vietnamese Spacing & Syllable Re-segmentation Cleaner.
 *
 * - Step A: Collapse all repeated spaces, &nbsp;, tabs, zero-width spaces, and normalize punctuation spacing.
 * - Step B/C: Delegates full-sentence sliding-window Unigram+Bigram Viterbi DP re-segmentation
 *   to [VietnameseSyllableFixer].
 */
class TextCleaner(
    private val dict: OfflineVietnameseDict = OfflineVietnameseDict,
    private val enDict: EnglishDictionary = EnglishDictionary,
    private val compoundDict: VietnameseCompoundDictionary = VietnameseCompoundDictionary
) {

    private val syllableFixer = VietnameseSyllableFixer(dict)
    private val fourPassScanner = OverlappingLayer1Scanner(dict, enDict, compoundDict)

    private val invisibleIntraWordRegex = Regex("""[\u00AD\u200B\u200C\u200D\u2060\uFEFF]+""")
    private val specialWhitespaceRegex = Regex("""[\u00A0\u2000-\u200A\u202F\u205F\u3000\t\r\n]+""")
    private val multiSpaceRegex = Regex(""" {2,}""")
    private val spaceBeforePunctRegex = Regex("""\s+([,.;:!?)\]»”])""")
    private val spaceAfterOpenBracketRegex = Regex("""([(\[«“])\s+""")
    private val missingSpaceAfterPunctRegex = Regex("""([,;:!?])([\p{L}])""")
    private val missingSpaceAfterPeriodRegex = Regex("""(?<!\.)\.(\p{L}{2,})""")

    /**
     * Step 1 + Step A: Strip hidden intra-word characters (`\u00AD`, `\u200B`, `\u200C`, `\u200D`, `\uFEFF`),
     * normalize Unicode NFC, and collapse all consecutive/special whitespace into strictly 1 space.
     */
    fun collapseSpaces(raw: String): Pair<String, Int> {
        if (raw.isEmpty()) return "" to 0
        val invisibleCount = invisibleIntraWordRegex.findAll(raw).count()
        val stripped = if (invisibleCount > 0) invisibleIntraWordRegex.replace(raw, "") else raw
        val nfc = if (Normalizer.isNormalized(stripped, Normalizer.Form.NFC)) {
            stripped
        } else {
            Normalizer.normalize(stripped, Normalizer.Form.NFC)
        }

        var count = invisibleCount
        if (nfc.firstOrNull()?.isWhitespace() == true || nfc.lastOrNull()?.isWhitespace() == true) {
            count++
        }
        count += specialWhitespaceRegex.findAll(nfc).count()
        count += multiSpaceRegex.findAll(nfc).count()
        count += spaceBeforePunctRegex.findAll(nfc).count()

        var text = specialWhitespaceRegex.replace(nfc, " ")
        text = multiSpaceRegex.replace(text, " ").trim()
        text = spaceBeforePunctRegex.replace(text, "$1")
        text = spaceAfterOpenBracketRegex.replace(text, "$1")
        text = missingSpaceAfterPunctRegex.replace(text, "$1 $2")
        text = missingSpaceAfterPeriodRegex.replace(text, ". $1")
        text = multiSpaceRegex.replace(text, " ").trim()

        val fixes = if (text != raw) count.coerceAtLeast(1) else 0
        return text to fixes
    }

    /**
     * Full offline paragraph cleaner:
     * Step A (whitespace collapse) -> Overlapping 4-Pass Layer 1 (`1 -> 2 -> 3 -> 4` words) ->
     * Viterbi DP [VietnameseSyllableFixer] -> Final 4-Pass safety sweep.
     */
    fun cleanParagraph(
        rawText: String,
        protectedProperNouns: Collection<String> = emptyList()
    ): TextCleanResult {
        val (collapsed, spaceCount) = collapseSpaces(rawText)
        if (collapsed.isEmpty() || !dict.isLoaded) {
            return TextCleanResult(
                cleanedText = collapsed,
                spaceCollapseCount = spaceCount,
                slidingSpaceFixes = 0,
                fakeSplitFixes = 0,
                reasons = emptyList()
            )
        }

        // First: run VietnameseSyllableFixer (contextual tone restoration like "đin h" -> "định"/"đinh"/"đình",
        // sliding-space repair "cóm ột" -> "có một")
        val dpResult = syllableFixer.fixText(collapsed, protectedProperNouns)
        // Second: run overlapping 4-pass Layer 1 scanner (1 -> 2 -> 3 -> 4 words) per sentence
        // to catch split fragments, 3-word boundary shifts, and 4-word multi-syllable split compounds
        val fourPass = fourPassScanner.scanParagraph(dpResult.cleanedText, protectedProperNouns)

        val mergedReasons = linkedSetOf<String>()
        mergedReasons.addAll(dpResult.reasons)
        mergedReasons.addAll(fourPass.reasons)

        return TextCleanResult(
            cleanedText = fourPass.cleanedText,
            spaceCollapseCount = spaceCount,
            slidingSpaceFixes = dpResult.slidingSpaceFixes + fourPass.pass3BoundaryFixCount,
            fakeSplitFixes = dpResult.mergeFixes + fourPass.pass2MergeCount + fourPass.pass4CompoundFixCount,
            reasons = mergedReasons.toList()
        )
    }
}
