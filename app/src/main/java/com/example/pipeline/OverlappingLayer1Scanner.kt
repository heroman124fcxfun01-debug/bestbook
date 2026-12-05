package com.example.pipeline

import java.text.Normalizer
import java.util.Locale

// ==================== PHẦN 3: LỚP 1 — BỘ QUÉT CHỒNG CHÉO 4 LƯỢT (1 -> 2 -> 3 -> 4 TỪ) TRÊN TỪNG CÂU ====================

data class OverlappingLayer1Result(
    val cleanedText: String,
    val pass1FlaggedCount: Int = 0,
    val pass2MergeCount: Int = 0,
    val pass3BoundaryFixCount: Int = 0,
    val pass4CompoundFixCount: Int = 0,
    val reasons: List<String> = emptyList()
) {
    val totalFixes: Int
        get() = pass2MergeCount + pass3BoundaryFixCount + pass4CompoundFixCount
}

/**
 * Overlapping 4-Pass Layer 1 Scanner (`1 -> 2 -> 3 -> 4` words) per sentence,
 * shared by both CleanBook (`PHẦN 3`) and Book Library Import (`PHẦN 4`):
 *
 * - **Pass 1 (1-word window):** Identifies lone vowel-less fragments (`n`, `x`, `h`, `nh`, `th`...),
 *   invalid Vietnamese syllable structures, and lone broken vowels while protecting proper nouns,
 *   acronyms, numbers, and foreign/loan phrases (e.g. `"Arigatou gozaimasu onee-chan"`).
 * - **Pass 2 (Overlapping 2-word window `[w1, w2]`):** Attempts joining `w1 + w2` (e.g. `"hã y"` -> `"hãy"`,
 *   `"n ày"` -> `"này"`, `"xu yên"` -> `"xuyên"`). Auto-merges only when at least one token is an abnormal
 *   fragment / loose vowel and the joined syllable is a valid high-frequency Vietnamese syllable in context.
 * - **Pass 3 (Overlapping 3-word window `[w1, w2, w3]`):** Re-segments 3-word boundary slides
 *   (e.g. `"khó co à"` -> `"khóc òa"`) and 3-token split syllables into valid high-weight compounds.
 * - **Pass 4 (Overlapping 4-word window `[w1, w2, w3, w4]`):** Scans overlapping 4-token spans across
 *   long sentences to restore multi-syllable split compounds not fully joined in Passes 1–3
 *   (e.g. `"th ường xu yên"` -> `"thường xuyên"`, `"bất kh ả thi"` -> `"bất khả thi"`).
 */
class OverlappingLayer1Scanner(
    private val viDict: OfflineVietnameseDict = OfflineVietnameseDict,
    private val enDict: EnglishDictionary = EnglishDictionary,
    private val compoundDict: VietnameseCompoundDictionary = VietnameseCompoundDictionary
) {

    private data class RawPart(val text: String, val isWord: Boolean)

    private data class WordFlag(
        val surface: String,
        val lower: String,
        val isProtected: Boolean,
        val isMissingVowelFragment: Boolean,
        val isInvalidVietnameseSyllable: Boolean,
        val isAbnormalLooseVowel: Boolean
    ) {
        val isBrokenOrAbnormal: Boolean
            get() = !isProtected && (isMissingVowelFragment || isInvalidVietnameseSyllable || isAbnormalLooseVowel)
    }

    fun scanParagraph(
        paragraph: String,
        protectedProperNouns: Collection<String> = emptyList()
    ): OverlappingLayer1Result {
        if (paragraph.isBlank() || !viDict.isLoaded) {
            return OverlappingLayer1Result(cleanedText = paragraph)
        }

        val protectedLowerSet = HashSet<String>(protectedProperNouns.size * 2)
        for (noun in protectedProperNouns) {
            val trimmed = noun.trim()
            if (trimmed.isNotEmpty()) {
                protectedLowerSet.add(trimmed.lowercase(VI_LOCALE))
                trimmed.split(WHITESPACE_REGEX).forEach { part ->
                    if (part.length >= 2) protectedLowerSet.add(part.lowercase(VI_LOCALE))
                }
            }
        }

        val sentences = splitIntoSentencesPreservingDelimiters(paragraph)
        if (sentences.isEmpty()) return OverlappingLayer1Result(cleanedText = paragraph)

        val rebuilt = StringBuilder(paragraph.length)
        var totalPass1Flagged = 0
        var totalPass2 = 0
        var totalPass3 = 0
        var totalPass4 = 0
        val reasons = linkedSetOf<String>()

        for ((sentence, delim) in sentences) {
            val res = scanSentence(sentence, protectedLowerSet)
            rebuilt.append(res.cleanedText)
            rebuilt.append(delim)
            totalPass1Flagged += res.pass1FlaggedCount
            totalPass2 += res.pass2MergeCount
            totalPass3 += res.pass3BoundaryFixCount
            totalPass4 += res.pass4CompoundFixCount
            reasons.addAll(res.reasons)
        }

        return OverlappingLayer1Result(
            cleanedText = rebuilt.toString(),
            pass1FlaggedCount = totalPass1Flagged,
            pass2MergeCount = totalPass2,
            pass3BoundaryFixCount = totalPass3,
            pass4CompoundFixCount = totalPass4,
            reasons = reasons.toList()
        )
    }

    private fun scanSentence(
        sentence: String,
        protectedLowerSet: Set<String>
    ): OverlappingLayer1Result {
        if (sentence.isBlank()) return OverlappingLayer1Result(sentence)
        val parts = tokenizePreservingHyphenatedWords(sentence)
        if (parts.isEmpty()) return OverlappingLayer1Result(sentence)

        val out = StringBuilder(sentence.length)
        var idx = 0
        var wordSeenInSentence = false
        var pass1Flagged = 0
        var pass2Fixes = 0
        var pass3Fixes = 0
        var pass4Fixes = 0
        val reasons = linkedSetOf<String>()

        while (idx < parts.size) {
            val part = parts[idx]
            if (!part.isWord) {
                out.append(part.text)
                idx++
                continue
            }

            // Collect contiguous words separated strictly by horizontal spaces
            val words = ArrayList<String>()
            val spaces = ArrayList<String>()
            val clauseStartsSentence = !wordSeenInSentence
            words.add(part.text)
            wordSeenInSentence = true
            idx++

            while (idx + 1 < parts.size &&
                !parts[idx].isWord &&
                isPureHorizontalSpace(parts[idx].text) &&
                parts[idx + 1].isWord
            ) {
                spaces.add(parts[idx].text)
                words.add(parts[idx + 1].text)
                idx += 2
            }

            // Detect contiguous foreign/loan runs (e.g. "Arigatou gozaimasu onee-chan")
            val foreignRunFlags = detectForeignPhraseRunFlags(words, enDict, viDict)

            // PASS 1 (1-word window): classify every token for missing vowels / invalid syllable structures
            val pass1Flags = buildWordFlags(words, clauseStartsSentence, protectedLowerSet, foreignRunFlags)
            pass1Flagged += pass1Flags.count { it.isBrokenOrAbnormal }

            // Early exit if whole clause is already a foreign/loan run or single word
            if (words.size < 2 || pass1Flags.all { it.isProtected }) {
                out.append(joinClause(words, spaces))
                continue
            }

            val workingWords = words.toMutableList()
            val workingSpaces = spaces.toMutableList()

            // PASS 2 (Overlapping 2-word sliding window [w1, w2])
            val p2 = runPass2OverlappingTwoWords(workingWords, workingSpaces, clauseStartsSentence, protectedLowerSet)
            if (p2 > 0) {
                pass2Fixes += p2
                reasons.add("Quét Lớp 1 (Lượt 2: ghép 2 từ)")
            }

            // PASS 3 (Overlapping 3-word sliding window [w1, w2, w3])
            val p3 = runPass3OverlappingThreeWords(workingWords, workingSpaces, clauseStartsSentence, protectedLowerSet)
            if (p3 > 0) {
                pass3Fixes += p3
                reasons.add("Quét Lớp 1 (Lượt 3: ranh giới 3 từ)")
            }

            // PASS 4 (Overlapping 4-word sliding window [w1, w2, w3, w4])
            val p4 = runPass4OverlappingFourWords(workingWords, workingSpaces, clauseStartsSentence, protectedLowerSet)
            if (p4 > 0) {
                pass4Fixes += p4
                reasons.add("Quét Lớp 1 (Lượt 4: cụm 4 từ)")
            }

            out.append(joinClause(workingWords, workingSpaces))
        }

        return OverlappingLayer1Result(
            cleanedText = out.toString(),
            pass1FlaggedCount = pass1Flagged,
            pass2MergeCount = pass2Fixes,
            pass3BoundaryFixCount = pass3Fixes,
            pass4CompoundFixCount = pass4Fixes,
            reasons = reasons.toList()
        )
    }

    private fun buildWordFlags(
        words: List<String>,
        clauseStartsSentence: Boolean,
        protectedLowerSet: Set<String>,
        foreignRunFlags: BooleanArray
    ): List<WordFlag> {
        return words.mapIndexed { idx, surface ->
            val lower = normalizeLower(surface)
            val isSentenceInit = clauseStartsSentence && idx == 0
            val protected = foreignRunFlags[idx] || isProtectedToken(surface, lower, isSentenceInit, protectedLowerSet)
            val missingVowel = !protected && lower.length in 1..3 && lower.all { it.isLetter() } &&
                lower.none { it in VIETNAMESE_VOWELS }
            val validVi = viDict.isValidSyllable(lower)
            val invalidVi = !protected && !missingVowel && lower.all { it.isLetter() } && !validVi
            val looseVowel = !protected && lower.length == 1 && lower in ABNORMAL_LOOSE_VOWELS
            WordFlag(
                surface = surface,
                lower = lower,
                isProtected = protected,
                isMissingVowelFragment = missingVowel,
                isInvalidVietnameseSyllable = invalidVi,
                isAbnormalLooseVowel = looseVowel
            )
        }
    }

    /**
     * PASS 2 (Overlapping 2-word window `[w1, w2]`):
     * Slides `i = 0 .. n-2` with overlap. Joins `w1 + w2` when one token is a Pass-1 abnormal/missing-vowel
     * fragment (or rare broken half like `"hã"` + `"y"`) and the joined token is a high-frequency valid
     * Vietnamese syllable that beats keeping them separate in local sentence context.
     */
    private fun runPass2OverlappingTwoWords(
        words: MutableList<String>,
        spaces: MutableList<String>,
        clauseStartsSentence: Boolean,
        protectedLowerSet: Set<String>
    ): Int {
        var fixes = 0
        var i = 0
        while (i + 1 < words.size) {
            val foreignFlags = detectForeignPhraseRunFlags(words, enDict, viDict)
            val flags = buildWordFlags(words, clauseStartsSentence, protectedLowerSet, foreignFlags)
            val f1 = flags[i]
            val f2 = flags[i + 1]

            if (f1.isProtected || f2.isProtected) {
                i++
                continue
            }

            val mergedLower = resolveValidMergedSyllable(f1.lower, f2.lower)
            if (mergedLower == null) {
                i++
                continue
            }

            // Guardrail: never merge two natural valid Vietnamese words unless there is clear structural/context evidence
            val leftLower = if (i > 0) flags[i - 1].lower else null
            val rightLower = if (i + 2 < flags.size) flags[i + 2].lower else null
            val mergedScore = viDict.getSyllableScoreNormalized(mergedLower)

            val shouldMerge = when {
                // Case A: At least one side is missing-vowel or invalid Vietnamese syllable (e.g. "n ày", "x ác", "địn h", "hòa n")
                f1.isMissingVowelFragment || f2.isMissingVowelFragment ||
                    f1.isInvalidVietnameseSyllable || f2.isInvalidVietnameseSyllable -> {
                    val leftIsAnchoredValid = leftLower != null && !f1.isMissingVowelFragment && !f1.isInvalidVietnameseSyllable &&
                        compoundDict.get2GramWeight(leftLower, f1.lower) >= 85 &&
                        f2.isMissingVowelFragment && (rightLower != null && resolveValidMergedSyllable(f2.lower, rightLower) != null)
                    !leftIsAnchoredValid && mergedScore >= 120
                }
                // Case B: One side is an abnormal loose vowel ("y", "i", "u", "o", "e", "a") like "hã y" -> "hãy"
                f1.isAbnormalLooseVowel || f2.isAbnormalLooseVowel -> {
                    // Protect natural grammatical pairs like "cô ta y hệt", "lương y", "y học"
                    val unmergedContextWeight =
                        (if (leftLower != null) compoundDict.get2GramWeight(leftLower, f1.lower) else 0) +
                            compoundDict.get2GramWeight(f1.lower, f2.lower) +
                            (if (rightLower != null) compoundDict.get2GramWeight(f2.lower, rightLower) else 0)
                    val mergedContextWeight =
                        (if (leftLower != null) compoundDict.get2GramWeight(leftLower, mergedLower) else 0) +
                            (if (rightLower != null) compoundDict.get2GramWeight(mergedLower, rightLower) else 0)
                    val otherScore = if (f1.isAbnormalLooseVowel) {
                        viDict.getSyllableScoreNormalized(f2.lower)
                    } else {
                        viDict.getSyllableScoreNormalized(f1.lower)
                    }
                    val involvesPronoun = f1.lower in PROTECTED_PRONOUNS_AND_FUNCS || f2.lower in PROTECTED_PRONOUNS_AND_FUNCS
                    when {
                        // e.g. "hã y" -> "hãy": "hã" is very rare (< 180) while "hãy" is very common (>= 800)
                        !involvesPronoun && otherScore < 180 && mergedScore >= 700 && unmergedContextWeight < 70 -> true
                        // Strong compound anchor for merged token (e.g. "đưa bàn ta y" -> "bàn tay", "không có thờ i gian" -> "thời gian")
                        mergedContextWeight >= 80 && mergedContextWeight > unmergedContextWeight + 25 &&
                            (!involvesPronoun || mergedContextWeight >= 90) -> true
                        else -> false
                    }
                }
                else -> false
            }

            if (shouldMerge) {
                val mergedSurface = applyLeadingCasing(f1.surface, f2.surface, mergedLower)
                words[i] = mergedSurface
                words.removeAt(i + 1)
                if (i < spaces.size) spaces.removeAt(i)
                fixes++
                // Re-check overlapping position (step back 1 if possible so adjacent pair sees merged token)
                if (i > 0) i--
            } else {
                i++
            }
        }
        return fixes
    }

    /**
     * PASS 3 (Overlapping 3-word window `[w1, w2, w3]`):
     * Handles:
     * 1. 3-to-1 broken syllable merge (`"n g ười"` -> `"người"`).
     * 2. 3-to-2 boundary shift re-segmentation (`"khó co à"` -> `"khóc òa"`, `"thường xu yên"` -> `"thường xuyên"`).
     * Slides with overlap (`i++` on no-op, backtrack 1 on fix).
     */
    private fun runPass3OverlappingThreeWords(
        words: MutableList<String>,
        spaces: MutableList<String>,
        clauseStartsSentence: Boolean,
        protectedLowerSet: Set<String>
    ): Int {
        var fixes = 0
        var i = 0
        while (i + 2 < words.size) {
            val foreignFlags = detectForeignPhraseRunFlags(words, enDict, viDict)
            val flags = buildWordFlags(words, clauseStartsSentence, protectedLowerSet, foreignFlags)
            val f1 = flags[i]
            val f2 = flags[i + 1]
            val f3 = flags[i + 2]

            if (f1.isProtected || f2.isProtected || f3.isProtected) {
                i++
                continue
            }

            val leftLower = if (i > 0) flags[i - 1].lower else null
            val rightLower = if (i + 3 < flags.size) flags[i + 3].lower else null

            // 3A. Try 3-to-1 merge when >= 2 tokens are tiny broken fragments (e.g. "n g ười")
            val combined3 = f1.lower + f2.lower + f3.lower
            if (combined3.length in 2..7 &&
                (f1.isBrokenOrAbnormal || f2.isBrokenOrAbnormal || f3.isBrokenOrAbnormal)
            ) {
                val valid3 = resolveValidSingleSyllable(combined3)
                if (valid3 != null && viDict.getSyllableScoreNormalized(valid3) >= 400) {
                    words[i] = applyLeadingCasing(f1.surface, f3.surface, valid3)
                    words.removeAt(i + 2)
                    words.removeAt(i + 1)
                    if (i + 1 < spaces.size) spaces.removeAt(i + 1)
                    if (i < spaces.size) spaces.removeAt(i)
                    fixes++
                    if (i > 0) i--
                    continue
                }
            }

            // 3B. Try 3-to-2 boundary re-segmentation (e.g. "khó co à" -> "khóc òa", "thường xu yên" -> "thường xuyên")
            val bestPair = findBest3To2Resegmentation(
                f1 = f1,
                f2 = f2,
                f3 = f3,
                leftLower = leftLower,
                rightLower = rightLower
            )
            if (bestPair != null) {
                val (newLeftLower, newRightLower) = bestPair
                val newLeftSurface = applySingleLeadingCasing(f1.surface, newLeftLower)
                val newRightSurface = newRightLower
                words[i] = newLeftSurface
                words[i + 1] = newRightSurface
                words.removeAt(i + 2)
                if (i + 1 < spaces.size) spaces.removeAt(i + 1)
                fixes++
                if (i > 0) i--
                continue
            }

            i++
        }
        return fixes
    }

    private fun findBest3To2Resegmentation(
        f1: WordFlag,
        f2: WordFlag,
        f3: WordFlag,
        leftLower: String?,
        rightLower: String?
    ): Pair<String, String>? {
        val rawHasBroken = f1.isBrokenOrAbnormal || f2.isBrokenOrAbnormal || f3.isBrokenOrAbnormal
        // Compute current unmerged 3-word quality score
        val rawCompoundWeight =
            compoundDict.get3GramWeight(f1.lower, f2.lower, f3.lower) * 2 +
                compoundDict.get2GramWeight(f1.lower, f2.lower) +
                compoundDict.get2GramWeight(f2.lower, f3.lower) +
                (if (leftLower != null) compoundDict.get2GramWeight(leftLower, f1.lower) else 0) +
                (if (rightLower != null) compoundDict.get2GramWeight(f3.lower, rightLower) else 0)

        // If all 3 tokens are already high-frequency valid words with strong compound support, never disturb!
        if (!rawHasBroken && rawCompoundWeight >= 130) return null

        val glued = f1.lower + f2.lower + f3.lower
        if (glued.length !in 3..14 || !glued.all { it.isLetter() }) return null

        var bestCandidate: Pair<String, String>? = null
        var bestScore = Double.NEGATIVE_INFINITY

        val baselineScore = scoreRawTriple(f1, f2, f3, leftLower, rightLower)

        for (splitAt in 1 until glued.length) {
            val rawA = glued.substring(0, splitAt)
            val rawB = glued.substring(splitAt)
            if (rawA.length > 7 || rawB.length > 7) continue

            val a = resolveValidSingleSyllable(rawA) ?: continue
            val b = resolveValidSingleSyllable(rawB) ?: continue

            // Avoid trivial splits where a or b is a lone non-word vowel
            if (a.length == 1 && a in ABNORMAL_LOOSE_VOWELS) continue
            if (b.length == 1 && b in ABNORMAL_LOOSE_VOWELS) continue

            val w2 = compoundDict.get2GramWeight(a, b)
            val leftW = if (leftLower != null) compoundDict.get2GramWeight(leftLower, a) else 0
            val rightW = if (rightLower != null) compoundDict.get2GramWeight(b, rightLower) else 0
            val triLeftW = if (leftLower != null) compoundDict.get3GramWeight(leftLower, a, b) else 0
            val triRightW = if (rightLower != null) compoundDict.get3GramWeight(a, b, rightLower) else 0

            // Strict requirement when all 3 original tokens were individually valid Vietnamese syllables:
            // must produce a strong known 2-syllable compound (w2 >= 75) AND beat baseline by a wide margin!
            if (!rawHasBroken) {
                if (w2 < 75) continue
                // Never break a protected grammatical phrase like "cô ta y hệt" or "đồng xu yên tĩnh"
                val involvesPronoun = f1.lower in PROTECTED_PRONOUNS_AND_FUNCS ||
                    f2.lower in PROTECTED_PRONOUNS_AND_FUNCS ||
                    f3.lower in PROTECTED_PRONOUNS_AND_FUNCS
                if (involvesPronoun && w2 < 90) continue
                if (rightW == 0 && leftW == 0 && rawCompoundWeight >= 75) continue
            } else {
                // Even with a broken fragment, require decent syllable/compound validity
                val minFreq = minOf(viDict.getSyllableScoreNormalized(a), viDict.getSyllableScoreNormalized(b))
                if (w2 < 50 && minFreq < 250) continue
            }

            val candScore = (w2 * 1.45) + (leftW * 0.55) + (rightW * 0.55) +
                (triLeftW * 0.9) + (triRightW * 0.9) +
                (syllableQuality(a) + syllableQuality(b)) * 0.5

            if (candScore > bestScore) {
                bestScore = candScore
                bestCandidate = a to b
            }
        }

        val requiredMargin = if (rawHasBroken) 28.0 else 58.0
        return if (bestCandidate != null && bestScore > baselineScore + requiredMargin) {
            bestCandidate
        } else {
            null
        }
    }

    /**
     * PASS 4 (Overlapping 4-word window `[w1, w2, w3, w4]`):
     * Scans overlapping 4-token spans in longer sentences to repair:
     * - 4-to-2 double-split 2-syllable compounds (e.g. `"th ường xu yên"` -> `"thường xuyên"`,
     *   `"thờ i gi an"` -> `"thời gian"`).
     * - 4-to-3 compounds where merging an adjacent pair inside the 4-word span completes a
     *   high-confidence 3-syllable compound (e.g. `"bất kh ả thi"` -> `"bất khả thi"`,
     *   `"không thể nà o"` -> `"không thể nào"`).
     */
    private fun runPass4OverlappingFourWords(
        words: MutableList<String>,
        spaces: MutableList<String>,
        clauseStartsSentence: Boolean,
        protectedLowerSet: Set<String>
    ): Int {
        var fixes = 0
        var i = 0
        while (i + 3 < words.size) {
            val foreignFlags = detectForeignPhraseRunFlags(words, enDict, viDict)
            val flags = buildWordFlags(words, clauseStartsSentence, protectedLowerSet, foreignFlags)
            val f1 = flags[i]
            val f2 = flags[i + 1]
            val f3 = flags[i + 2]
            val f4 = flags[i + 3]

            if (f1.isProtected || f2.isProtected || f3.isProtected || f4.isProtected) {
                i++
                continue
            }

            val leftLower = if (i > 0) flags[i - 1].lower else null
            val rightLower = if (i + 4 < flags.size) flags[i + 4].lower else null

            // 4A. Double-split 2-syllable compound: (w1+w2) + (w3+w4)
            val m12 = resolveValidMergedSyllable(f1.lower, f2.lower)
            val m34 = resolveValidMergedSyllable(f3.lower, f4.lower)
            if (m12 != null && m34 != null) {
                val compoundW = compoundDict.get2GramWeight(m12, m34)
                val rawHasBroken = f1.isBrokenOrAbnormal || f2.isBrokenOrAbnormal ||
                    f3.isBrokenOrAbnormal || f4.isBrokenOrAbnormal
                val rawLinkScore = compoundDict.get2GramWeight(f1.lower, f2.lower) +
                    compoundDict.get2GramWeight(f2.lower, f3.lower) +
                    compoundDict.get2GramWeight(f3.lower, f4.lower)
                if (compoundW >= 80 && (rawHasBroken || rawLinkScore < 50)) {
                    words[i] = applyLeadingCasing(f1.surface, f2.surface, m12)
                    words[i + 1] = applyLeadingCasing(f3.surface, f4.surface, m34)
                    words.removeAt(i + 3)
                    words.removeAt(i + 2)
                    if (i + 2 < spaces.size) spaces.removeAt(i + 2)
                    if (i + 1 < spaces.size) spaces.removeAt(i + 1)
                    fixes++
                    if (i > 0) i--
                    continue
                }
            }

            // 4B. 4-to-3 merge inside a 4-word window forming a strong 3-syllable compound or strong 2-gram chain
            val baseline4 = scoreRawQuad(f1, f2, f3, f4, leftLower, rightLower)
            var best4To3: Triple<Int, String, Double>? = null // (mergeOffset 0..2, mergedLower, score)

            val pairCandidates = listOf(
                0 to resolveValidMergedSyllable(f1.lower, f2.lower),
                1 to resolveValidMergedSyllable(f2.lower, f3.lower),
                2 to resolveValidMergedSyllable(f3.lower, f4.lower)
            )
            for ((offset, merged) in pairCandidates) {
                if (merged == null) continue
                val pA = flags[i + offset]
                val pB = flags[i + offset + 1]
                val pairHasBroken = pA.isBrokenOrAbnormal || pB.isBrokenOrAbnormal
                val involvesPronoun = pA.lower in PROTECTED_PRONOUNS_AND_FUNCS || pB.lower in PROTECTED_PRONOUNS_AND_FUNCS

                val triple = when (offset) {
                    0 -> Triple(merged, f3.lower, f4.lower)
                    1 -> Triple(f1.lower, merged, f4.lower)
                    else -> Triple(f1.lower, f2.lower, merged)
                }

                val w3 = compoundDict.get3GramWeight(triple.first, triple.second, triple.third)
                val w12 = compoundDict.get2GramWeight(triple.first, triple.second)
                val w23 = compoundDict.get2GramWeight(triple.second, triple.third)
                val wLeft = if (leftLower != null) compoundDict.get2GramWeight(leftLower, triple.first) else 0
                val wRight = if (rightLower != null) compoundDict.get2GramWeight(triple.third, rightLower) else 0

                // Must anchor strongly in a 3-gram or 2-gram compound if constituents were valid syllables
                if (!pairHasBroken) {
                    val strongAnchor = w3 >= 80 || (w12 >= 88 && offset <= 1) || (w23 >= 88 && offset >= 1)
                    if (!strongAnchor) continue
                    if (involvesPronoun && w3 < 90 && maxOf(w12, w23) < 92) continue
                } else {
                    if (w3 < 50 && w12 < 65 && w23 < 65 && viDict.getSyllableScoreNormalized(merged) < 400) continue
                }

                val candScore = (w3 * 1.6) + (w12 * 1.1) + (w23 * 1.1) + (wLeft * 0.45) + (wRight * 0.45) +
                    (syllableQuality(triple.first) + syllableQuality(triple.second) + syllableQuality(triple.third)) * 0.45

                val requiredMargin = if (pairHasBroken) 32.0 else 65.0
                if (candScore > baseline4 + requiredMargin) {
                    if (best4To3 == null || candScore > best4To3.third) {
                        best4To3 = Triple(offset, merged, candScore)
                    }
                }
            }

            if (best4To3 != null) {
                val (offset, mergedLower, _) = best4To3
                val idxA = i + offset
                words[idxA] = applyLeadingCasing(words[idxA], words[idxA + 1], mergedLower)
                words.removeAt(idxA + 1)
                if (idxA < spaces.size) spaces.removeAt(idxA)
                fixes++
                if (i > 0) i--
                continue
            }

            i++
        }
        return fixes
    }

    private fun scoreRawTriple(
        f1: WordFlag,
        f2: WordFlag,
        f3: WordFlag,
        leftLower: String?,
        rightLower: String?
    ): Double {
        val w3 = compoundDict.get3GramWeight(f1.lower, f2.lower, f3.lower)
        val w12 = compoundDict.get2GramWeight(f1.lower, f2.lower)
        val w23 = compoundDict.get2GramWeight(f2.lower, f3.lower)
        val wL = if (leftLower != null) compoundDict.get2GramWeight(leftLower, f1.lower) else 0
        val wR = if (rightLower != null) compoundDict.get2GramWeight(f3.lower, rightLower) else 0
        return (w3 * 1.6) + (w12 * 1.2) + (w23 * 1.2) + (wL * 0.55) + (wR * 0.55) +
            (tokenQuality(f1) + tokenQuality(f2) + tokenQuality(f3)) * 0.5
    }

    private fun scoreRawQuad(
        f1: WordFlag,
        f2: WordFlag,
        f3: WordFlag,
        f4: WordFlag,
        leftLower: String?,
        rightLower: String?
    ): Double {
        val w4 = compoundDict.get4GramWeight(f1.lower, f2.lower, f3.lower, f4.lower)
        val w3a = compoundDict.get3GramWeight(f1.lower, f2.lower, f3.lower)
        val w3b = compoundDict.get3GramWeight(f2.lower, f3.lower, f4.lower)
        val w12 = compoundDict.get2GramWeight(f1.lower, f2.lower)
        val w23 = compoundDict.get2GramWeight(f2.lower, f3.lower)
        val w34 = compoundDict.get2GramWeight(f3.lower, f4.lower)
        val wL = if (leftLower != null) compoundDict.get2GramWeight(leftLower, f1.lower) else 0
        val wR = if (rightLower != null) compoundDict.get2GramWeight(f4.lower, rightLower) else 0
        return (w4 * 1.9) + (maxOf(w3a, w3b) * 1.45) + (w12 + w23 + w34) * 1.0 + (wL + wR) * 0.45 +
            (tokenQuality(f1) + tokenQuality(f2) + tokenQuality(f3) + tokenQuality(f4)) * 0.45
    }

    private fun tokenQuality(flag: WordFlag): Double {
        if (flag.isMissingVowelFragment) return -80.0
        if (flag.isInvalidVietnameseSyllable) return -70.0
        if (flag.isAbnormalLooseVowel) return -32.0
        return syllableQuality(flag.lower)
    }

    private fun syllableQuality(lower: String): Double {
        val score = viDict.getSyllableScoreNormalized(lower)
        return when {
            score >= 900 -> 22.0
            score >= 450 -> 14.0
            score >= 150 -> 5.0
            score > 0 -> -4.0
            else -> -75.0
        }
    }

    private fun resolveValidMergedSyllable(a: String, b: String): String? {
        val joined = a + b
        if (joined.length !in 2..7 || !joined.all { it.isLetter() }) return null
        return resolveValidSingleSyllable(joined)
    }

    private fun resolveValidSingleSyllable(rawLower: String): String? {
        if (rawLower.length !in 1..7 || !rawLower.all { it.isLetter() }) return null
        if (viDict.isValidSyllable(rawLower)) return rawLower
        val normalized = normalizeVietnameseTonePosition(rawLower)
        if (normalized != rawLower && viDict.isValidSyllable(normalized)) return normalized
        return null
    }

    private fun isProtectedToken(
        surface: String,
        lower: String,
        isSentenceInitial: Boolean,
        protectedLowerSet: Set<String>
    ): Boolean {
        if (surface.isEmpty()) return true
        // Digits, emails, URLs, hyphenated foreign/loan terms (e.g. "onee-chan", "e-book")
        if (surface.any { it.isDigit() } || surface.contains('@') || surface.contains("://") || surface.contains('-')) {
            return true
        }
        // All-uppercase acronyms or Roman numerals (AI, API, NASA, PDF, HTML, TP, HCM)
        if (surface.length >= 2 && surface.all { !it.isLetter() || it.isUpperCase() }) return true
        // Single uppercase letter (e.g. "khu A")
        if (surface.length == 1 && surface[0].isUpperCase()) return true
        // Explicit book proper nouns
        if (lower in protectedLowerSet) return true
        // Mid-sentence capitalized proper nouns
        if (!isSentenceInitial && surface[0].isUpperCase()) return true
        // Foreign / loan words (English, Japanese Romaji, non-Vietnamese letters)
        if (isForeignLoanToken(lower, enDict, viDict)) return true
        return false
    }

    private fun applyLeadingCasing(firstSurface: String, lastSurface: String, mergedLower: String): String {
        if (firstSurface.isEmpty()) return mergedLower
        val allCaps = firstSurface.all { !it.isLetter() || it.isUpperCase() } &&
            lastSurface.all { !it.isLetter() || it.isUpperCase() } &&
            firstSurface.any { it.isLetter() }
        return when {
            allCaps -> mergedLower.uppercase(VI_LOCALE)
            firstSurface[0].isUpperCase() -> mergedLower.replaceFirstChar { it.titlecase(VI_LOCALE) }
            else -> mergedLower
        }
    }

    private fun applySingleLeadingCasing(firstSurface: String, lower: String): String {
        if (firstSurface.isEmpty()) return lower
        return when {
            firstSurface.length >= 2 && firstSurface.all { !it.isLetter() || it.isUpperCase() } -> lower.uppercase(VI_LOCALE)
            firstSurface[0].isUpperCase() -> lower.replaceFirstChar { it.titlecase(VI_LOCALE) }
            else -> lower
        }
    }

    private fun normalizeVietnameseTonePosition(syl: String): String {
        return when {
            syl.contains("òa") && syl.length >= 4 && syl.last() != 'a' -> syl.replace("òa", "oà")
            syl.contains("óa") && syl.length >= 4 && syl.last() != 'a' -> syl.replace("óa", "oá")
            syl.contains("ỏa") && syl.length >= 4 && syl.last() != 'a' -> syl.replace("ỏa", "oả")
            syl.contains("õa") && syl.length >= 4 && syl.last() != 'a' -> syl.replace("õa", "oã")
            syl.contains("ọa") && syl.length >= 4 && syl.last() != 'a' -> syl.replace("ọa", "oạ")
            syl.contains("ùy") && syl.length >= 4 && syl.last() != 'y' -> syl.replace("ùy", "uỳ")
            syl.contains("úy") && syl.length >= 4 && syl.last() != 'y' -> syl.replace("úy", "uý")
            else -> syl
        }
    }

    private fun splitIntoSentencesPreservingDelimiters(paragraph: String): List<Pair<String, String>> {
        val result = ArrayList<Pair<String, String>>()
        val len = paragraph.length
        var start = 0
        var i = 0
        while (i < len) {
            val ch = paragraph[i]
            if (ch == '.' || ch == '!' || ch == '?' || ch == '…' || ch == '\n') {
                var delimEnd = i + 1
                while (delimEnd < len && paragraph[delimEnd] in SENTENCE_END_EXTRA_CHARS) {
                    delimEnd++
                }
                val isAbbrev = ch == '.' && isKnownAbbreviationBefore(paragraph, i)
                val isDecimal = ch == '.' && i > 0 && i + 1 < len &&
                    paragraph[i - 1].isDigit() && paragraph[i + 1].isDigit()
                if (!isAbbrev && !isDecimal) {
                    while (delimEnd < len && (paragraph[delimEnd] == ' ' || paragraph[delimEnd] == '\t')) {
                        delimEnd++
                    }
                    result.add(paragraph.substring(start, i) to paragraph.substring(i, delimEnd))
                    start = delimEnd
                    i = delimEnd
                    continue
                }
            }
            i++
        }
        if (start < len) {
            result.add(paragraph.substring(start) to "")
        }
        return result
    }

    private fun isKnownAbbreviationBefore(text: String, dotIdx: Int): Boolean {
        var s = dotIdx - 1
        while (s >= 0 && text[s].isLetter()) s--
        val token = text.substring(s + 1, dotIdx).lowercase(VI_LOCALE)
        return token in COMMON_ABBREVIATIONS
    }

    /**
     * Tokenizes a sentence while keeping intra-word hyphenated loan/honorific terms intact
     * (e.g. `"onee-chan"`, `"onii-chan"`, `"check-in"`, `"e-book"`).
     */
    private fun tokenizePreservingHyphenatedWords(sentence: String): List<RawPart> {
        val parts = ArrayList<RawPart>()
        var i = 0
        val len = sentence.length
        while (i < len) {
            val isWordChar = sentence[i].isLetterOrDigit()
            val start = i
            i++
            if (isWordChar) {
                while (i < len) {
                    val ch = sentence[i]
                    if (ch.isLetterOrDigit()) {
                        i++
                    } else if (ch == '-' && i + 1 < len && sentence[i + 1].isLetterOrDigit()) {
                        i++
                    } else {
                        break
                    }
                }
            } else {
                while (i < len && !sentence[i].isLetterOrDigit()) {
                    i++
                }
            }
            parts.add(RawPart(sentence.substring(start, i), isWordChar))
        }
        return parts
    }

    private fun isPureHorizontalSpace(s: String): Boolean = s.isNotEmpty() && s.all { it == ' ' || it == '\t' }

    private fun joinClause(words: List<String>, spaces: List<String>): String {
        val sb = StringBuilder()
        for (i in words.indices) {
            if (i > 0) sb.append(spaces.getOrElse(i - 1) { " " })
            sb.append(words[i])
        }
        return sb.toString()
    }

    companion object {
        private val VI_LOCALE = Locale.forLanguageTag("vi")
        private val WHITESPACE_REGEX = Regex("""\s+""")
        private val SENTENCE_END_EXTRA_CHARS = setOf('.', '!', '?', '…', '"', '”', '’', '\'', ')', ']')
        private val COMMON_ABBREVIATIONS = setOf("tp", "bs", "ts", "gs", "pgs", "ths", "mr", "mrs", "ms", "dr", "st", "no")

        private val VIETNAMESE_VOWELS = setOf(
            'a', 'à', 'á', 'ả', 'ã', 'ạ',
            'ă', 'ằ', 'ắ', 'ẳ', 'ẵ', 'ặ',
            'â', 'ầ', 'ấ', 'ẩ', 'ẫ', 'ậ',
            'e', 'è', 'é', 'ẻ', 'ẽ', 'ẹ',
            'ê', 'ề', 'ế', 'ể', 'ễ', 'ệ',
            'i', 'ì', 'í', 'ỉ', 'ĩ', 'ị',
            'o', 'ò', 'ó', 'ỏ', 'õ', 'ọ',
            'ô', 'ồ', 'ố', 'ổ', 'ỗ', 'ộ',
            'ơ', 'ờ', 'ớ', 'ở', 'ỡ', 'ợ',
            'u', 'ù', 'ú', 'ủ', 'ũ', 'ụ',
            'ư', 'ừ', 'ứ', 'ử', 'ữ', 'ự',
            'y', 'ỳ', 'ý', 'ỷ', 'ỹ', 'ỵ'
        )

        private val ABNORMAL_LOOSE_VOWELS = setOf("i", "e", "o", "u", "a", "ă", "â", "ê", "y")

        private val PROTECTED_PRONOUNS_AND_FUNCS = setOf(
            "ta", "tôi", "mình", "cô", "anh", "chị", "ông", "bà", "hắn", "nó", "họ", "em", "bạn", "y",
            "là", "và", "của", "có", "không", "đã", "đang", "sẽ", "với", "cho", "từ", "ở", "tại",
            "trong", "trên", "dưới", "ra", "vào", "lên", "xuống", "đi", "đến", "về", "để", "nhưng",
            "mà", "thì", "nếu", "vì", "nên", "khi", "lúc", "như", "rất", "quá", "lắm", "cũng",
            "vẫn", "chưa", "rồi", "bị", "được", "này", "đó", "kia", "ấy", "một", "các", "những"
        )

        /**
         * Common foreign / Japanese Romaji / anime / light-novel loanwords and honorifics
         * preserved intact by both Layer 1 and Layer 2.
         */
        private val KNOWN_FOREIGN_LOAN_TOKENS = setOf(
            // Japanese Romaji & Light Novel expressions
            "arigatou", "arigato", "gozaimasu", "gozaimashita", "onee", "onii", "oniisan", "oneesan",
            "chan", "kun", "san", "sama", "sensei", "senpai", "sempai", "kouhai", "dono",
            "kawaii", "sugoi", "gomen", "gomennasai", "sumimasen", "konnichiwa", "konbanwa",
            "ohayou", "ohayo", "sayonara", "oyasumi", "baka", "nani", "hai", "iie", "yosh",
            "daijoubu", "wakarimashita", "wakatta", "itadakimasu", "otsukaresama", "yoroshiku",
            "onegaishimasu", "onegai", "matte", "chotto", "suki", "daisuki", "aishiteru",
            "hontou", "honto", "uso", "maji", "yamete", "tasukete", "kuso", "shimatta",
            "desu", "masu", "deshou", "naruhodo", "souka", "soudesu", "mochiron", "ganbare",
            "ganbatte", "tadaima", "okaeri", "okaerinasai", "ittekimasu", "itterasshai",
            "mosimosi", "moshimoshi", "shitsurei", "shitsureishimasu", "kanpai", "banzai",
            "otaku", "manga", "anime", "isekai", "tsundere", "yandere", "kuudere", "chibi",
            "katana", "samurai", "ninja", "shinobi", "shogun", "ronin", "kimono", "yukata",
            "sakura", "ramen", "sushi", "bento", "matcha", "sake", "karaoke", "origami",
            "seiyuu", "cosplay", "gacha", "mecha", "shonen", "shounen", "shoujo", "seinen",
            // Korean / Chinese / Western loanwords frequently seen in translated novels
            "oppa", "unnie", "noona", "hyung", "sunbae", "aegyo", "saranghae", "daebak",
            "bonjour", "merci", "monsieur", "madame", "mademoiselle", "ciao", "grazie",
            "hola", "gracias", "amigo", "senor", "senorita", "danke", "hallo", "guten",
            "hello", "sorry", "thank", "thanks", "please", "okay", "ok", "bye", "good",
            "level", "skill", "status", "quest", "guild", "boss", "party", "dungeon", "mana",
            "system", "player", "magic", "knight", "princess", "prince", "master", "lord"
        )

        private fun normalizeLower(raw: String): String {
            val nfc = if (Normalizer.isNormalized(raw, Normalizer.Form.NFC)) raw
            else Normalizer.normalize(raw, Normalizer.Form.NFC)
            return nfc.lowercase(VI_LOCALE)
        }

        /**
         * Shared helper usable by both Layer 1 and Layer 2 (`SentenceSemanticViterbiEngine`):
         * detects whether a token is a foreign/loan word (English, Japanese Romaji, hyphenated honorific,
         * or ASCII non-Vietnamese multi-syllable word).
         */
        fun isForeignLoanToken(
            lower: String,
            enDict: EnglishDictionary = EnglishDictionary,
            viDict: OfflineVietnameseDict = OfflineVietnameseDict
        ): Boolean {
            if (lower.isEmpty()) return false
            // Hyphenated foreign/honorific compound like "onee-chan", "onii-san", "check-in"
            if (lower.contains('-')) {
                val parts = lower.split('-').filter { it.isNotEmpty() }
                if (parts.size >= 2 && parts.any { it in KNOWN_FOREIGN_LOAN_TOKENS || (enDict.isLoaded && enDict.isKnownWord(it)) }) {
                    return true
                }
                if (parts.size >= 2 && parts.all { p -> p.all { it in 'a'..'z' } }) {
                    return true
                }
            }
            if (lower in KNOWN_FOREIGN_LOAN_TOKENS) return true
            if (lower.any { it == 'f' || it == 'j' || it == 'w' || it == 'z' }) {
                // Only treat as foreign when it's not pure unpronounceable gibberish like "xzqkplm"
                if (lower.any { it in setOf('a', 'e', 'i', 'o', 'u', 'y') }) return true
            }
            if (lower.length >= 3 && lower.all { it in 'a'..'z' }) {
                if (enDict.isLoaded && enDict.isKnownWord(lower)) {
                    val viFreq = if (viDict.isLoaded) viDict.getSyllableScoreNormalized(lower) else 0
                    if (viFreq < 500) return true
                }
                // Multi-syllable pronounceable Romaji/foreign ASCII word (>= 6 chars, alternating vowels/consonants, not valid VI)
                if (lower.length >= 6 &&
                    (!viDict.isLoaded || !viDict.isValidSyllable(lower)) &&
                    looksLikePronounceableRomajiOrForeignWord(lower)
                ) {
                    return true
                }
            }
            return false
        }

        /**
         * Detects contiguous runs of foreign/loan tokens in a clause (e.g. `"Arigatou gozaimasu onee-chan"`).
         * Protects neighboring ASCII words inside/adjacent to a confirmed foreign run.
         */
        fun detectForeignPhraseRunFlags(
            words: List<String>,
            enDict: EnglishDictionary = EnglishDictionary,
            viDict: OfflineVietnameseDict = OfflineVietnameseDict
        ): BooleanArray {
            val n = words.size
            val flags = BooleanArray(n)
            val lowers = Array(n) { normalizeLower(words[it]) }
            for (i in 0 until n) {
                if (isForeignLoanToken(lowers[i], enDict, viDict)) {
                    flags[i] = true
                }
            }
            // Propagate across adjacent unaccented ASCII non-Vietnamese words bridging foreign tokens
            // (e.g., "Arigatou gozaimasu onee-chan")
            var changed = true
            while (changed) {
                changed = false
                for (i in 0 until n) {
                    if (flags[i]) continue
                    val l = lowers[i]
                    if (l.length >= 2 && l.all { it in 'a'..'z' || it == '-' } &&
                        looksLikePronounceableRomajiOrForeignWord(l) &&
                        ((i > 0 && flags[i - 1]) || (i + 1 < n && flags[i + 1]))
                    ) {
                        val isVeryCommonVi = viDict.isLoaded && viDict.getSyllableScoreNormalized(l) >= 850
                        if (!isVeryCommonVi) {
                            flags[i] = true
                            changed = true
                        }
                    }
                }
            }
            return flags
        }

        private fun looksLikePronounceableRomajiOrForeignWord(lower: String): Boolean {
            val clean = lower.replace("-", "")
            if (clean.length < 3 || !clean.all { it in 'a'..'z' }) return false
            val vowels = setOf('a', 'e', 'i', 'o', 'u', 'y')
            var vowelCount = 0
            var maxConsonantRun = 0
            var curConsonantRun = 0
            for (ch in clean) {
                if (ch in vowels) {
                    vowelCount++
                    curConsonantRun = 0
                } else {
                    curConsonantRun++
                    if (curConsonantRun > maxConsonantRun) maxConsonantRun = curConsonantRun
                }
            }
            // Reject unpronounceable OCR gibberish like "xzqkplm" (0 vowels or >= 4 consecutive consonants)
            if (vowelCount == 0 || maxConsonantRun >= 4) return false
            val vowelRatio = vowelCount.toFloat() / clean.length.toFloat()
            return vowelRatio in 0.25f..0.75f
        }
    }
}
