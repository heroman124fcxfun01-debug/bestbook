package com.example.pipeline

import java.text.Normalizer
import java.util.Locale
import kotlin.math.roundToInt

// ==================== PHẦN 3: BỘ LỌC LÀM SẠCH 2 LỚP — VITERBI NGỮ CẢNH CÂU & CHẤM ĐIỂM NGỮ NGHĨA ====================

data class DetectedSuspiciousSentence(
    val sentenceText: String,
    val semanticScore: Float,
    val suspectTokens: List<String>,
    val reason: String
)

data class SentenceSemanticResult(
    val cleanedText: String,
    val semanticFixCount: Int,
    val averageSemanticScore: Float,
    val suspiciousSentences: List<DetectedSuspiciousSentence>
)

/**
 * Layer 2 Semantic Cleaning Engine for BookFlux (`PHẦN 3`):
 *
 * Runs AFTER Layer 1 (syllable structure cleaning) over every complete sentence in a paragraph:
 * 1. **Whole-Sentence Viterbi Lattice DP** backed by [VietnameseCompoundDictionary] (~45.5k
 *    weighted 2-to-4 syllable Vietnamese compounds):
 *    - Tests rejoining 2 or 3 adjacent raw tokens (e.g. `"thờ i"` -> `"thời"`, `"ta y"` -> `"tay"`,
 *      `"nhi ên"` -> `"nhiên"`, `"đ ịnh"` -> `"định"`) and scores the ENTIRE sentence using
 *      1..4-syllable lexical transitions.
 *    - Automatically applies a merge only when the joined form produces a higher-scoring whole-sentence
 *      semantic path than keeping the tokens separate.
 * 2. **Strict Context Protection Rules (Anti-False-Merge)**:
 *    - Protects grammatical pronouns & function words in valid context (e.g., `"cô ta y hệt"` keeps
 *      `"cô ta"` + `"y hệt"` intact and NEVER merges `"ta y"` -> `"tay"`).
 *    - Preserves mid-sentence capitalized proper nouns (character names, places), acronyms, numbers,
 *      and foreign/English words.
 * 3. **Sentence Semantic Probability Scoring**:
 *    - Computes a normalized `[0.0f..1.0f]` semantic quality score for each post-cleaning sentence.
 *    - Flags remaining low-probability / glued-word / garbled sentences so the user can inspect and
 *      fix them directly in CleanBook's "Câu cần kiểm tra" section.
 */
class SentenceSemanticViterbiEngine(
    private val viDict: OfflineVietnameseDict = OfflineVietnameseDict,
    private val compoundDict: VietnameseCompoundDictionary = VietnameseCompoundDictionary,
    private val enDict: EnglishDictionary = EnglishDictionary
) {

    fun refineAndScoreParagraph(
        paragraph: String,
        protectedProperNouns: Collection<String> = emptyList(),
        detectSuspicious: Boolean = true
    ): SentenceSemanticResult {
        if (paragraph.isBlank()) {
            return SentenceSemanticResult(
                cleanedText = paragraph,
                semanticFixCount = 0,
                averageSemanticScore = 1.0f,
                suspiciousSentences = emptyList()
            )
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

        val sentenceSpans = splitIntoSentencesPreservingDelimiters(paragraph)
        if (sentenceSpans.isEmpty()) {
            return SentenceSemanticResult(
                cleanedText = paragraph,
                semanticFixCount = 0,
                averageSemanticScore = 1.0f,
                suspiciousSentences = emptyList()
            )
        }

        val rebuilt = StringBuilder(paragraph.length)
        var totalFixes = 0
        var scoreSum = 0f
        var scoredCount = 0
        val suspiciousList = mutableListOf<DetectedSuspiciousSentence>()

        for (span in sentenceSpans) {
            val rawSentence = span.sentence
            val (refinedSentence, fixes) = refineSentenceWithViterbi(rawSentence, protectedLowerSet)
            rebuilt.append(refinedSentence)
            rebuilt.append(span.trailingDelimiter)
            totalFixes += fixes

            if (detectSuspicious) {
                val eval = evaluateSentenceSemantics(refinedSentence, protectedLowerSet)
                if (eval != null) {
                    scoreSum += eval.semanticScore
                    scoredCount++
                    if (eval.isSuspicious) {
                        suspiciousList.add(
                            DetectedSuspiciousSentence(
                                sentenceText = refinedSentence.trim(),
                                semanticScore = eval.semanticScore,
                                suspectTokens = eval.suspectTokens,
                                reason = eval.reason
                            )
                        )
                    }
                }
            }
        }

        val avgScore = if (scoredCount > 0) (scoreSum / scoredCount).coerceIn(0f, 1f) else 1.0f
        return SentenceSemanticResult(
            cleanedText = rebuilt.toString(),
            semanticFixCount = totalFixes,
            averageSemanticScore = avgScore,
            suspiciousSentences = suspiciousList
        )
    }

    /**
     * Runs whole-sentence Viterbi DP on every punctuation-bounded clause of [sentence],
     * preserving all whitespace, punctuation, proper nouns, and foreign words verbatim.
     */
    private fun refineSentenceWithViterbi(
        sentence: String,
        protectedLowerSet: Set<String>
    ): Pair<String, Int> {
        if (sentence.isBlank()) return sentence to 0
        val parts = tokenizeSentence(sentence)
        if (parts.isEmpty()) return sentence to 0

        // Group contiguous word tokens separated strictly by single/simple horizontal spaces
        // (no punctuation between them) so Viterbi evaluates full clauses holistically.
        val out = StringBuilder(sentence.length)
        var idx = 0
        var fixes = 0
        var wordSeenInSentence = false

        while (idx < parts.size) {
            val part = parts[idx]
            if (!part.isWord) {
                out.append(part.text)
                idx++
                continue
            }

            // Collect contiguous clause of words separated solely by whitespace
            val clauseWords = ArrayList<String>()
            val clauseSpaces = ArrayList<String>()
            val clauseIsSentenceStart = !wordSeenInSentence

            clauseWords.add(part.text)
            wordSeenInSentence = true
            idx++

            while (idx + 1 < parts.size &&
                !parts[idx].isWord &&
                isPureHorizontalSpace(parts[idx].text) &&
                parts[idx + 1].isWord
            ) {
                clauseSpaces.add(parts[idx].text)
                clauseWords.add(parts[idx + 1].text)
                idx += 2
            }

            if (clauseWords.size >= 2) {
                val (rebuiltClause, clauseFixes) = runClauseViterbi(
                    words = clauseWords,
                    spaces = clauseSpaces,
                    clauseStartsSentence = clauseIsSentenceStart,
                    protectedLowerSet = protectedLowerSet
                )
                out.append(rebuiltClause)
                fixes += clauseFixes
            } else {
                out.append(clauseWords[0])
            }
        }

        return out.toString() to fixes
    }

    private data class SyllableEdge(
        val startIdx: Int,
        val endIdx: Int,
        val surface: String,
        val lower: String,
        val isMerged: Boolean,
        val isProtected: Boolean,
        val isValidVi: Boolean,
        val isValidEn: Boolean,
        val mergeCost: Double,
        val involvesPronounOrFunction: Boolean,
        val allConstituentsValidVi: Boolean
    )

    private data class DpBackPointer(
        val prevPos: Int,
        val edges: List<SyllableEdge>,
        val compoundWeight: Int
    )

    private fun runClauseViterbi(
        words: List<String>,
        spaces: List<String>,
        clauseStartsSentence: Boolean,
        protectedLowerSet: Set<String>
    ): Pair<String, Int> {
        val n = words.size
        val lowers = Array(n) { normalizeLower(words[it]) }
        val protectedFlags = BooleanArray(n) { i ->
            isProtectedToken(
                surface = words[i],
                lower = lowers[i],
                isSentenceInitial = clauseStartsSentence && i == 0,
                protectedLowerSet = protectedLowerSet
            )
        }

        // 1. Build candidate syllable edges at each position i (rawSpan = 1, 2, or 3)
        val edgesFrom = Array<ArrayList<SyllableEdge>>(n) { ArrayList(3) }
        var hasAnyMergeCandidate = false

        for (i in 0 until n) {
            val w1 = words[i]
            val l1 = lowers[i]
            val prot1 = protectedFlags[i]
            val validVi1 = isValidVietnameseSyllable(l1)
            val validEn1 = isValidEnglishToken(l1)

            // Unmerged 1-token edge (always available)
            edgesFrom[i].add(
                SyllableEdge(
                    startIdx = i,
                    endIdx = i + 1,
                    surface = w1,
                    lower = l1,
                    isMerged = false,
                    isProtected = prot1,
                    isValidVi = validVi1,
                    isValidEn = validEn1,
                    mergeCost = 0.0,
                    involvesPronounOrFunction = false,
                    allConstituentsValidVi = validVi1
                )
            )

            // 2-token merge candidate: words[i] + words[i+1]
            if (i + 2 <= n && !prot1 && !protectedFlags[i + 1]) {
                val l2 = lowers[i + 1]
                val candidate = buildMergedSyllableCandidate(
                    partsSurface = listOf(w1, words[i + 1]),
                    partsLower = listOf(l1, l2),
                    startIdx = i,
                    endIdx = i + 2
                )
                if (candidate != null) {
                    edgesFrom[i].add(candidate)
                    hasAnyMergeCandidate = true
                }
            }

            // 3-token merge candidate: words[i] + words[i+1] + words[i+2]
            if (i + 3 <= n && !prot1 && !protectedFlags[i + 1] && !protectedFlags[i + 2]) {
                val l2 = lowers[i + 1]
                val l3 = lowers[i + 2]
                val shortCount = (if (l1.length <= 2) 1 else 0) +
                    (if (l2.length <= 2) 1 else 0) +
                    (if (l3.length <= 2) 1 else 0)
                if (shortCount >= 2 && (l1.length + l2.length + l3.length) <= 7) {
                    val candidate = buildMergedSyllableCandidate(
                        partsSurface = listOf(w1, words[i + 1], words[i + 2]),
                        partsLower = listOf(l1, l2, l3),
                        startIdx = i,
                        endIdx = i + 3
                    )
                    if (candidate != null) {
                        edgesFrom[i].add(candidate)
                        hasAnyMergeCandidate = true
                    }
                }
            }
        }

        // Fast path: if no merge candidates exist anywhere in this clause, return verbatim!
        if (!hasAnyMergeCandidate) {
            return joinClause(words, spaces) to 0
        }

        // 2. Run baseline Viterbi DP WITHOUT merges (unmerged reference score)
        val unmergedScore = solveViterbi(n, edgesFrom, allowMerges = false).first

        // 3. Run full Viterbi DP WITH merges
        val (bestScore, bestBack) = solveViterbi(n, edgesFrom, allowMerges = true)

        if (bestScore <= unmergedScore + MIN_TOTAL_SENTENCE_GAIN) {
            return joinClause(words, spaces) to 0
        }

        // 4. Reconstruct winning lexical groups and apply conservative safety verification
        val chosenGroups = reconstructGroups(n, bestBack)
        val finalEdges = ArrayList<SyllableEdge>(n)
        var mergeFixes = 0

        for (group in chosenGroups) {
            val hasMergeInGroup = group.edges.any { it.isMerged }
            if (!hasMergeInGroup) {
                finalEdges.addAll(group.edges)
                continue
            }

            // Safety check on merged edges where ALL constituents were individually valid Vietnamese
            // syllables (e.g., "ta" + "y", "thờ" + "i"):
            // Require the merged syllable to be anchored in a real >= 2-syllable compound (weight >= 68)!
            var groupApproved = true
            for (edge in group.edges) {
                if (edge.isMerged && edge.allConstituentsValidVi) {
                    val isAnchoredCompound = group.edges.size >= 2 && group.compoundWeight >= MIN_ANCHOR_COMPOUND_WEIGHT
                    if (!isAnchoredCompound) {
                        groupApproved = false
                        break
                    }
                    // Extra pronoun/function-word guard: require high-confidence compound (>= 80)
                    if (edge.involvesPronounOrFunction && group.compoundWeight < MIN_PRONOUN_OVERRIDE_COMPOUND_WEIGHT) {
                        groupApproved = false
                        break
                    }
                }
            }

            if (groupApproved) {
                for (edge in group.edges) {
                    finalEdges.add(edge)
                    if (edge.isMerged) mergeFixes++
                }
            } else {
                // Fall back to original unmerged tokens for this group
                for (edge in group.edges) {
                    for (pos in edge.startIdx until edge.endIdx) {
                        finalEdges.add(edgesFrom[pos][0])
                    }
                }
            }
        }

        if (mergeFixes == 0) {
            return joinClause(words, spaces) to 0
        }

        // Rebuild clause string preserving original inter-token spaces
        val sb = StringBuilder()
        for ((idx, edge) in finalEdges.withIndex()) {
            if (idx > 0) {
                val spaceIdx = (edge.startIdx - 1).coerceIn(0, spaces.lastIndex)
                sb.append(spaces[spaceIdx])
            }
            sb.append(edge.surface)
        }
        return sb.toString() to mergeFixes
    }

    private fun buildMergedSyllableCandidate(
        partsSurface: List<String>,
        partsLower: List<String>,
        startIdx: Int,
        endIdx: Int
    ): SyllableEdge? {
        val rawJoinedLower = partsLower.joinToString("")
        if (rawJoinedLower.length !in 2..7) return null
        if (!rawJoinedLower.all { it.isLetter() }) return null

        // Normalize tone placement if needed (e.g., "hòa" + "n" -> "hoàn", "thờ" + "i" -> "thời")
        val normalizedLower = normalizeVietnameseTonePosition(rawJoinedLower)
        val validJoinedLower = when {
            isValidVietnameseSyllable(rawJoinedLower) -> rawJoinedLower
            normalizedLower != rawJoinedLower && isValidVietnameseSyllable(normalizedLower) -> normalizedLower
            else -> return null
        }

        // Preserve leading capitalization if the first constituent was capitalized (sentence start)
        val mergedSurface = if (partsSurface[0].isNotEmpty() && partsSurface[0][0].isUpperCase()) {
            if (partsSurface.all { token -> token.all { !it.isLetter() || it.isUpperCase() } }) {
                validJoinedLower.uppercase(VI_LOCALE)
            } else {
                validJoinedLower.replaceFirstChar { it.titlecase(VI_LOCALE) }
            }
        } else {
            validJoinedLower
        }

        val allValidVi = partsLower.all { isValidVietnameseSyllable(it) }
        val hasInvalidFragment = partsLower.any { !isValidVietnameseSyllable(it) || it.length == 1 && it !in VALID_SINGLE_LETTER_WORDS }
        val involvesPronounOrFunc = partsLower.any { it in PROTECTED_PRONOUNS_AND_FUNCTION_WORDS }

        val mergeCost = when {
            partsLower.size == 3 -> -18.0
            !allValidVi -> -14.0
            involvesPronounOrFunc -> -30.0
            hasInvalidFragment -> -22.0
            else -> -26.0
        }

        return SyllableEdge(
            startIdx = startIdx,
            endIdx = endIdx,
            surface = mergedSurface,
            lower = validJoinedLower,
            isMerged = true,
            isProtected = false,
            isValidVi = true,
            isValidEn = false,
            mergeCost = mergeCost,
            involvesPronounOrFunction = involvesPronounOrFunc,
            allConstituentsValidVi = allValidVi
        )
    }

    private fun solveViterbi(
        n: Int,
        edgesFrom: Array<ArrayList<SyllableEdge>>,
        allowMerges: Boolean
    ): Pair<Double, Array<DpBackPointer?>> {
        val dp = DoubleArray(n + 1) { NEG_INF }
        val back = arrayOfNulls<DpBackPointer>(n + 1)
        dp[0] = 0.0

        for (i in 0 until n) {
            val baseScore = dp[i]
            if (baseScore <= NEG_INF / 2.0) continue

            val firstEdges = edgesFrom[i]
            for (e1 in firstEdges) {
                if (!allowMerges && e1.isMerged) continue

                // 1-syllable lexical unit
                val s1Score = baseScore + scoreSingleSyllable(e1) + e1.mergeCost
                if (s1Score > dp[e1.endIdx]) {
                    dp[e1.endIdx] = s1Score
                    back[e1.endIdx] = DpBackPointer(i, listOf(e1), 0)
                }

                // 2-syllable compound
                if (e1.endIdx < n) {
                    val secondEdges = edgesFrom[e1.endIdx]
                    for (e2 in secondEdges) {
                        if (!allowMerges && e2.isMerged) continue
                        val w2 = compoundDict.get2GramWeight(e1.lower, e2.lower)
                        if (w2 > 0) {
                            val s2Score = baseScore + 20.0 + (w2 * 0.72) + e1.mergeCost + e2.mergeCost
                            if (s2Score > dp[e2.endIdx]) {
                                dp[e2.endIdx] = s2Score
                                back[e2.endIdx] = DpBackPointer(i, listOf(e1, e2), w2)
                            }
                        }

                        // 3-syllable compound
                        if (e2.endIdx < n) {
                            val thirdEdges = edgesFrom[e2.endIdx]
                            for (e3 in thirdEdges) {
                                if (!allowMerges && e3.isMerged) continue
                                val w3 = compoundDict.get3GramWeight(e1.lower, e2.lower, e3.lower)
                                if (w3 > 0) {
                                    val s3Score = baseScore + 30.0 + (w3 * 1.15) +
                                        e1.mergeCost + e2.mergeCost + e3.mergeCost
                                    if (s3Score > dp[e3.endIdx]) {
                                        dp[e3.endIdx] = s3Score
                                        back[e3.endIdx] = DpBackPointer(i, listOf(e1, e2, e3), w3)
                                    }
                                }

                                // 4-syllable compound
                                if (e3.endIdx < n) {
                                    val fourthEdges = edgesFrom[e3.endIdx]
                                    for (e4 in fourthEdges) {
                                        if (!allowMerges && e4.isMerged) continue
                                        val w4 = compoundDict.get4GramWeight(e1.lower, e2.lower, e3.lower, e4.lower)
                                        if (w4 > 0) {
                                            val s4Score = baseScore + 40.0 + (w4 * 1.55) +
                                                e1.mergeCost + e2.mergeCost + e3.mergeCost + e4.mergeCost
                                            if (s4Score > dp[e4.endIdx]) {
                                                dp[e4.endIdx] = s4Score
                                                back[e4.endIdx] = DpBackPointer(i, listOf(e1, e2, e3, e4), w4)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        return dp[n] to back
    }

    private fun reconstructGroups(n: Int, back: Array<DpBackPointer?>): List<DpBackPointer> {
        val groups = ArrayList<DpBackPointer>()
        var cursor = n
        while (cursor > 0) {
            val bp = back[cursor] ?: break
            groups.add(bp)
            cursor = bp.prevPos
        }
        groups.reverse()
        return groups
    }

    private fun scoreSingleSyllable(edge: SyllableEdge): Double {
        if (edge.isProtected) return 10.0
        if (edge.isValidEn && !edge.isValidVi) return 9.0
        if (!edge.isValidVi) return -45.0

        val lower = edge.lower
        if (lower.length == 1) {
            // Standalone 1-letter Vietnamese words ("à", "ơ", "ư", "ý", "ô", "á", "ạ", "ẻ", "ỉ")
            return when (lower) {
                "à", "ạ", "ơ", "ư", "ý", "ô", "á", "ả", "ổ", "ở", "ữ" -> 2.0
                else -> -8.0 // e.g., standalone "i", "y", "a", "e", "o", "u" outside a compound
            }
        }

        if (viDict.isLoaded) {
            val score = viDict.getSyllableScoreNormalized(lower)
            return when {
                score >= 900 -> 10.0
                score >= 400 -> 6.0
                score > 0 -> 1.5
                else -> -45.0
            }
        }
        return 8.0
    }

    // -------------------------------------------------------------------------
    // Sentence Semantic Probability Scoring & Suspicious Sentence Detection
    // -------------------------------------------------------------------------

    private data class SentenceEvaluation(
        val semanticScore: Float,
        val isSuspicious: Boolean,
        val suspectTokens: List<String>,
        val reason: String
    )

    private fun evaluateSentenceSemantics(
        sentence: String,
        protectedLowerSet: Set<String>
    ): SentenceEvaluation? {
        val rawWords = tokenizeSentence(sentence).filter { it.isWord }.map { it.text }
        if (rawWords.size < 2) return null

        val wordEntries = ArrayList<Pair<String, String>>(rawWords.size)
        for (w in rawWords) {
            if (w.any { it.isLetter() }) {
                wordEntries.add(w to normalizeLower(w))
            }
        }
        if (wordEntries.size < 2) return null

        val gluedTokens = linkedSetOf<String>()
        val unknownTokens = linkedSetOf<String>()
        val brokenFragments = linkedSetOf<String>()

        var validCount = 0
        var rareCount = 0

        for ((idx, pair) in wordEntries.withIndex()) {
            val (surface, lower) = pair
            val isSentenceInit = idx == 0

            // Skip numbers, URLs, acronyms, mid-sentence proper nouns, and valid English words
            if (isProtectedTokenForScoring(surface, lower, isSentenceInit, protectedLowerSet)) {
                validCount++
                continue
            }
            if (isValidEnglishToken(lower)) {
                validCount++
                continue
            }

            val validVi = isValidVietnameseSyllable(lower)
            if (validVi) {
                if (lower.length == 1 && lower in SUSPICIOUS_LONE_VOWELS) {
                    // Check if anchored in a valid 2-gram with left or right neighbor
                    val leftAnchored = idx > 0 && compoundDict.get2GramWeight(wordEntries[idx - 1].second, lower) >= 65
                    val rightAnchored = idx + 1 < wordEntries.size && compoundDict.get2GramWeight(lower, wordEntries[idx + 1].second) >= 65
                    if (leftAnchored || rightAnchored) {
                        validCount++
                    } else {
                        brokenFragments.add(surface)
                    }
                } else {
                    validCount++
                    if (viDict.isLoaded && viDict.getSyllableScoreNormalized(lower) in 1..100) {
                        rareCount++
                    }
                }
            } else {
                when {
                    lower.length <= 2 && lower.none { it in VIETNAMESE_VOWELS } -> {
                        brokenFragments.add(surface)
                    }
                    isLikelyGluedVietnameseWord(lower) -> {
                        gluedTokens.add(surface)
                    }
                    else -> {
                        unknownTokens.add(surface)
                    }
                }
            }
        }

        // Compute compound coverage across the sentence
        val coveredByCompound = BooleanArray(wordEntries.size)
        for (i in 0 until wordEntries.size - 1) {
            if (compoundDict.get2GramWeight(wordEntries[i].second, wordEntries[i + 1].second) >= 60) {
                coveredByCompound[i] = true
                coveredByCompound[i + 1] = true
            }
            if (i + 2 < wordEntries.size &&
                compoundDict.get3GramWeight(
                    wordEntries[i].second,
                    wordEntries[i + 1].second,
                    wordEntries[i + 2].second
                ) >= 65
            ) {
                coveredByCompound[i] = true
                coveredByCompound[i + 1] = true
                coveredByCompound[i + 2] = true
            }
        }

        val total = wordEntries.size.toFloat()
        val validRatio = validCount / total
        val compoundRatio = coveredByCompound.count { it } / total
        val rareRatio = rareCount / total

        var score = (0.72f * validRatio) + (0.28f * (0.45f + 0.55f * compoundRatio))
        score -= gluedTokens.size * 0.30f
        score -= unknownTokens.size * 0.26f
        score -= brokenFragments.size * 0.24f
        if (wordEntries.size >= 5 && compoundRatio == 0f && rareRatio >= 0.45f) {
            score -= 0.22f
        }
        val clampedScore = score.coerceIn(0.05f, 1.0f)

        val allSuspects = (gluedTokens + unknownTokens + brokenFragments).toList()
        val isSuspicious = allSuspects.isNotEmpty() ||
            (wordEntries.size >= 4 && clampedScore < SUSPICIOUS_SCORE_THRESHOLD)

        val reason = when {
            gluedTokens.isNotEmpty() ->
                "Nghi lỗi dính chữ: ${gluedTokens.take(3).joinToString(", ")}"
            unknownTokens.isNotEmpty() ->
                "Từ sai chính tả / lạ: ${unknownTokens.take(3).joinToString(", ")}"
            brokenFragments.isNotEmpty() ->
                "Mảnh âm tiết rời chưa ghép: ${brokenFragments.take(3).joinToString(", ")}"
            else ->
                "Điểm ngữ nghĩa câu thấp (${(clampedScore * 100f).roundToInt()}%)"
        }

        return SentenceEvaluation(
            semanticScore = clampedScore,
            isSuspicious = isSuspicious,
            suspectTokens = allSuspects,
            reason = reason
        )
    }

    /**
     * Checks if an unknown alphabetic string looks like 2+ Vietnamese syllables stuck together
     * without spaces (e.g. `"bỗngnhiên"`, `"khôngbiết"`, `"xôngra"`, `"thờigian"`).
     */
    private fun isLikelyGluedVietnameseWord(lower: String): Boolean {
        if (lower.length < 5) return false
        for (splitAt in 2..(lower.length - 2)) {
            val left = lower.substring(0, splitAt)
            val right = lower.substring(splitAt)
            if (isValidVietnameseSyllable(left) && isValidVietnameseSyllable(right)) {
                return true
            }
        }
        // Check 3-way split for longer glued sequences
        if (lower.length >= 8) {
            for (a in 2..(lower.length - 4)) {
                val p1 = lower.substring(0, a)
                if (!isValidVietnameseSyllable(p1)) continue
                for (b in (a + 2)..(lower.length - 2)) {
                    val p2 = lower.substring(a, b)
                    val p3 = lower.substring(b)
                    if (isValidVietnameseSyllable(p2) && isValidVietnameseSyllable(p3)) {
                        return true
                    }
                }
            }
        }
        return false
    }

    // -------------------------------------------------------------------------
    // Protection, Dictionary & Tokenization Helpers
    // -------------------------------------------------------------------------

    private fun isProtectedToken(
        surface: String,
        lower: String,
        isSentenceInitial: Boolean,
        protectedLowerSet: Set<String>
    ): Boolean {
        if (surface.isEmpty()) return true
        // Digits, mixed alphanumeric codes, URLs, emails
        if (surface.any { it.isDigit() } || surface.contains('@') || surface.contains("://")) return true
        // All-uppercase acronyms or Roman numerals (AI, API, NASA, PDF, TP, HCM, IV, VII)
        if (surface.length >= 2 && surface.all { !it.isLetter() || it.isUpperCase() }) return true
        // Single uppercase letter (e.g. "khu A", "hạng B", initials)
        if (surface.length == 1 && surface[0].isUpperCase()) return true
        // Explicit book proper nouns
        if (lower in protectedLowerSet) return true
        // Mid-sentence capitalized proper nouns (character names, places, brands)
        if (!isSentenceInitial && surface[0].isUpperCase()) return true
        // Non-Vietnamese letters (f, j, w, z) -> foreign word / name
        if (lower.any { it == 'f' || it == 'j' || it == 'w' || it == 'z' }) return true
        // Valid English word (when not a very short Vietnamese syllable)
        if (lower.length >= 3 && isValidEnglishToken(lower) && !isCommonVietnameseSyllable(lower)) return true
        return false
    }

    /**
     * Stricter protection check for suspicious-sentence detection: protects proper nouns,
     * numbers, acronyms, and genuine foreign/English words, while still allowing unpronounceable
     * OCR gibberish (e.g., `"xzqkplm"`) to be flagged as an unknown token.
     */
    private fun isProtectedTokenForScoring(
        surface: String,
        lower: String,
        isSentenceInitial: Boolean,
        protectedLowerSet: Set<String>
    ): Boolean {
        if (surface.isEmpty()) return true
        if (surface.any { it.isDigit() } || surface.contains('@') || surface.contains("://")) return true
        if (surface.length >= 2 && surface.all { !it.isLetter() || it.isUpperCase() }) return true
        if (surface.length == 1 && surface[0].isUpperCase()) return true
        if (lower in protectedLowerSet) return true
        if (!isSentenceInitial && surface[0].isUpperCase()) return true
        if (isValidEnglishToken(lower)) return true
        return false
    }

    private fun isValidVietnameseSyllable(lower: String): Boolean {
        if (lower.isEmpty() || lower.length > 7) return false
        if (viDict.isLoaded) {
            return viDict.isValidSyllable(lower)
        }
        // Lightweight fallback if vi_syllables.txt wasn't loaded
        return lower.any { it in VIETNAMESE_VOWELS }
    }

    private fun isCommonVietnameseSyllable(lower: String): Boolean {
        if (!viDict.isLoaded) return false
        return viDict.getSyllableScoreNormalized(lower) >= 500
    }

    private fun isValidEnglishToken(lower: String): Boolean {
        if (lower.length < 2) return false
        if (!lower.all { it in 'a'..'z' }) return false
        if (enDict.isLoaded && enDict.isKnownWord(lower)) return true
        return lower in FALLBACK_ENGLISH_WORDS
    }

    private data class SentenceSpan(val sentence: String, val trailingDelimiter: String)

    private fun splitIntoSentencesPreservingDelimiters(paragraph: String): List<SentenceSpan> {
        val result = ArrayList<SentenceSpan>()
        val len = paragraph.length
        var start = 0
        var i = 0
        while (i < len) {
            val ch = paragraph[i]
            if (ch == '.' || ch == '!' || ch == '?' || ch == '…' || ch == '\n') {
                // Consume consecutive sentence-end punctuation + closing quotes + trailing spaces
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
                    result.add(
                        SentenceSpan(
                            sentence = paragraph.substring(start, i),
                            trailingDelimiter = paragraph.substring(i, delimEnd)
                        )
                    )
                    start = delimEnd
                    i = delimEnd
                    continue
                }
            }
            i++
        }
        if (start < len) {
            result.add(SentenceSpan(paragraph.substring(start), ""))
        }
        return result
    }

    private fun isKnownAbbreviationBefore(text: String, dotIdx: Int): Boolean {
        var s = dotIdx - 1
        while (s >= 0 && text[s].isLetter()) s--
        val token = text.substring(s + 1, dotIdx).lowercase(VI_LOCALE)
        return token in COMMON_ABBREVIATIONS
    }

    private data class RawPart(val text: String, val isWord: Boolean)

    private fun tokenizeSentence(sentence: String): List<RawPart> {
        val parts = ArrayList<RawPart>()
        var i = 0
        val len = sentence.length
        while (i < len) {
            val isWordChar = sentence[i].isLetterOrDigit()
            val start = i
            i++
            while (i < len && sentence[i].isLetterOrDigit() == isWordChar) {
                i++
            }
            parts.add(RawPart(sentence.substring(start, i), isWordChar))
        }
        return parts
    }

    private fun isPureHorizontalSpace(s: String): Boolean {
        return s.isNotEmpty() && s.all { it == ' ' || it == '\t' }
    }

    private fun joinClause(words: List<String>, spaces: List<String>): String {
        val sb = StringBuilder()
        for (i in words.indices) {
            if (i > 0) sb.append(spaces[i - 1])
            sb.append(words[i])
        }
        return sb.toString()
    }

    private fun normalizeLower(raw: String): String {
        val nfc = if (Normalizer.isNormalized(raw, Normalizer.Form.NFC)) {
            raw
        } else {
            Normalizer.normalize(raw, Normalizer.Form.NFC)
        }
        return nfc.lowercase(VI_LOCALE)
    }

    /**
     * Normalizes tone placement when concatenating broken fragments (e.g. `"hòa" + "n"` -> `"hoàn"`,
     * `"toà" + "n"` -> `"toàn"`).
     */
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

    companion object {
        private const val NEG_INF = -1e12
        private const val MIN_TOTAL_SENTENCE_GAIN = 14.0
        private const val MIN_ANCHOR_COMPOUND_WEIGHT = 68
        private const val MIN_PRONOUN_OVERRIDE_COMPOUND_WEIGHT = 80
        const val SUSPICIOUS_SCORE_THRESHOLD = 0.58f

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

        private val VALID_SINGLE_LETTER_WORDS = setOf("à", "ạ", "ơ", "ư", "ý", "ô", "á", "ả", "ổ", "ở", "ữ", "y")
        private val SUSPICIOUS_LONE_VOWELS = setOf("i", "e", "o", "u", "a", "ă", "â", "ê", "y")

        /**
         * Vietnamese pronouns & core function words protected by Context Guardrails against
         * accidental merges when they already play a valid grammatical role in the sentence.
         */
        private val PROTECTED_PRONOUNS_AND_FUNCTION_WORDS = setOf(
            "ta", "tôi", "mình", "cô", "anh", "chị", "ông", "bà", "hắn", "nó", "họ", "em", "bạn", "y",
            "là", "và", "của", "có", "không", "đã", "đang", "sẽ", "với", "cho", "từ", "ở", "tại",
            "trong", "trên", "dưới", "ra", "vào", "lên", "xuống", "đi", "đến", "về", "để", "nhưng",
            "mà", "thì", "nếu", "vì", "nên", "khi", "lúc", "như", "rất", "quá", "lắm", "cũng",
            "vẫn", "chưa", "rồi", "bị", "được", "này", "đó", "kia", "ấy", "một", "các", "những"
        )

        private val FALLBACK_ENGLISH_WORDS = setOf(
            "android", "python", "kotlin", "java", "cleanbook", "bookflux", "ebook", "epub",
            "pdf", "html", "css", "json", "xml", "game", "home", "time", "note", "code",
            "book", "open", "clean", "file", "app", "web", "wifi", "online", "offline",
            "email", "internet", "google", "apple", "samsung", "iphone", "windows", "linux"
        )
    }
}
