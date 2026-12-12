package com.example.pipeline

import com.example.data.CustomReplaceManager
import com.example.data.CustomReplaceRule
import com.example.data.ErrorMemoryManager
import com.example.data.ErrorMemoryRule

// ==================== PHẦN 3: BỘ LỌC LÀM SẠCH 2 LỚP (Lớp 1: Cấu trúc âm tiết + Thư viện người dùng; Lớp 2: Viterbi ngữ cảnh câu & Từ ghép) ====================

/**
 * Configuration for [UnifiedDeepCleanEngine] — the single shared 2-layer deep-clean engine
 * used identically by both CleanBook (`EpubCleanPipeline`), manual spacing repair, and Library Import.
 */
data class UnifiedDeepCleanConfig(
    val protectedProperNouns: Collection<String> = emptyList(),
    val bookContext: BookContext = BookContext(),
    val customReplaceRules: List<CustomReplaceRule> = emptyList(),
    val errorMemoryRules: List<ErrorMemoryRule> = emptyList(),
    val enableVietnameseSyllableRepair: Boolean = true,
    val enableEnglishRepair: Boolean = true,
    val enableVietnameseProofread: Boolean = true,
    val enablePunctuationNormalize: Boolean = true,
    val enableSemanticLayer2: Boolean = true,
    val detectSuspiciousSentences: Boolean = false,
    /** Đã [BookFrequencyTypoFixer.learn] cả cuốn; null = không sửa theo tần suất. */
    val bookTypoFixer: BookFrequencyTypoFixer? = null
)

data class UnifiedDeepCleanResult(
    val cleanedText: String,
    val spaceCollapseFixes: Int = 0,
    val syllableMergeFixes: Int = 0,
    val slidingSpaceFixes: Int = 0,
    val customReplaceFixes: Int = 0,
    val errorMemoryVocabFixes: Int = 0,
    val errorMemoryJunkDeletions: Int = 0,
    val englishFixes: Int = 0,
    val proofreadFixes: Int = 0,
    val punctuationFixes: Int = 0,
    val semanticLayer2Fixes: Int = 0,
    val averageSemanticScore: Float = 1.0f,
    val suspiciousSentences: List<DetectedSuspiciousSentence> = emptyList(),
    val appliedSpellingChanges: List<AppliedSpellingChange> = emptyList(),
    val reasons: List<String> = emptyList()
) {
    val totalFixes: Int
        get() = spaceCollapseFixes +
            syllableMergeFixes +
            slidingSpaceFixes +
            customReplaceFixes +
            errorMemoryVocabFixes +
            errorMemoryJunkDeletions +
            englishFixes +
            proofreadFixes +
            punctuationFixes +
            semanticLayer2Fixes

    val totalWhitespaceAndSyllableFixes: Int
        get() = spaceCollapseFixes + syllableMergeFixes + slidingSpaceFixes + punctuationFixes

    val totalSpellingAndLibraryFixes: Int
        get() = customReplaceFixes + errorMemoryVocabFixes + englishFixes + proofreadFixes + semanticLayer2Fixes
}

/**
 * Unified 2-Layer Deep-Clean Engine shared across CleanBook and Book Library Import.
 *
 * Layer 1 (Syllable Structure & User Libraries — preserved intact):
 * 1. Unicode NFC normalization, hidden/invisible character stripping (`\u00A0`, `\u200B`..`\u200D`,
 *    `\u2060`, `\u00AD`, `\uFEFF`), and excess whitespace collapse.
 * 2. Automatic execution of user libraries:
 *    - "Thư viện thay thế nhanh" ([CustomReplaceManager])
 *    - "Thư viện ghi nhớ lỗi" ([ErrorMemoryManager])
 * 3. Standard Vietnamese syllable 1-space fragment merge, missing-vowel rejoin (`n ày` -> `này`,
 *    `xu yên` -> `xuyên`), and 3-syllable sliding-space repair (`khó co à` -> `khóc òa`) with
 *    strict guardrails for mid-sentence proper nouns and English words.
 * 4. Optional English broken-word repair, Vietnamese on-device proofreading, and punctuation normalization.
 *
 * Layer 2 (Whole-Sentence Semantic Evaluation via Weighted Compounds & Viterbi DP):
 * 5. Runs [SentenceSemanticViterbiEngine] over every complete sentence after Layer 1 using
 *    [VietnameseCompoundDictionary] (~45.5k weighted 2-4 syllable compounds) to repair split
 *    syllables that only resolve in full-sentence context (`không có thờ i gian`, `đưa bàn ta y`,
 *    `tự nhi ên`, `nhất đ ịnh`) while protecting pronouns/function words (`cô ta y hệt`), proper
 *    nouns, and foreign words, and scoring residual suspicious sentences.
 * 6. Post-repair user library pass so phrases revealed after Layer 1 / Layer 2 merges are also matched.
 */
class UnifiedDeepCleanEngine(
    private val viDict: OfflineVietnameseDict = OfflineVietnameseDict,
    private val enDict: EnglishDictionary = EnglishDictionary,
    private val compoundDict: VietnameseCompoundDictionary = VietnameseCompoundDictionary,
    private val proofreader: OnDeviceVietnameseProofreader = OnDeviceVietnameseProofreader()
) {
    private val textCleaner = TextCleaner(viDict, enDict, compoundDict)
    private val englishWordFixer = EnglishWordFixer(enDict, viDict)
    private val semanticViterbiEngine = SentenceSemanticViterbiEngine(viDict, compoundDict, enDict)

    fun cleanParagraph(
        rawText: String,
        config: UnifiedDeepCleanConfig = UnifiedDeepCleanConfig()
    ): UnifiedDeepCleanResult {
        if (rawText.isEmpty()) return UnifiedDeepCleanResult(cleanedText = "")

        val reasons = linkedSetOf<String>()
        val collectedSpellingChanges = mutableListOf<AppliedSpellingChange>()
        var working = rawText

        // Step 1 (Layer 1): Unicode NFC + invisible chars (\u00A0, \u200B...) + excess whitespace collapse
        // (Do NOT split domain dots like ".vn"/".com" yet so ErrorMemoryManager URL/junk rules match verbatim!)
        val (collapsed, spaceCount) = normalizeInvisibleAndSpacesPreservingUrls(working)
        working = collapsed
        if (working.isEmpty()) {
            return UnifiedDeepCleanResult(
                cleanedText = "",
                spaceCollapseFixes = spaceCount
            )
        }

        var customHits = 0
        var memVocabHits = 0
        var memJunkHits = 0

        // Step 2 (Layer 1): Run user libraries ("Thư viện thay thế nhanh" & "Thư viện ghi nhớ lỗi")
        if (config.customReplaceRules.isNotEmpty()) {
            val (afterCustom, hits) = CustomReplaceManager.applyRulesToText(working, config.customReplaceRules)
            if (hits > 0 && afterCustom != working) {
                working = afterCustom
                customHits += hits
                reasons.add("Thư viện thay thế")
                if (working.isBlank()) {
                    return UnifiedDeepCleanResult(
                        cleanedText = "",
                        spaceCollapseFixes = spaceCount,
                        customReplaceFixes = customHits,
                        reasons = reasons.toList()
                    )
                }
            }
        }

        if (config.errorMemoryRules.isNotEmpty()) {
            val memRes = ErrorMemoryManager.applyRulesToText(working, config.errorMemoryRules)
            if (memRes.totalFixes > 0) {
                working = memRes.cleanedText
                memVocabHits += memRes.vocabFixCount
                memJunkHits += memRes.junkDeletionCount
                reasons.add("Thư viện ghi nhớ lỗi")
                for (m in memRes.appliedMatches) {
                    collectedSpellingChanges.add(
                        AppliedSpellingChange(
                            wrongText = m.wrongText,
                            rightText = m.correctText,
                            source = SpellingFixSource.USER_MEMORY,
                            count = m.count
                        )
                    )
                }
                if (working.isBlank()) {
                    return UnifiedDeepCleanResult(
                        cleanedText = "",
                        spaceCollapseFixes = spaceCount,
                        customReplaceFixes = customHits,
                        errorMemoryVocabFixes = memVocabHits,
                        errorMemoryJunkDeletions = memJunkHits,
                        appliedSpellingChanges = collectedSpellingChanges,
                        reasons = reasons.toList()
                    )
                }
            }
        }

        // Step 3 (Layer 1): Unified Vietnamese syllable 1-space merge, lone consonant rejoin & sliding-space repair
        var totalSpaceFixes = spaceCount
        var mergeFixes = 0
        var slidingFixes = 0
        if (config.enableVietnameseSyllableRepair && viDict.isLoaded) {
            val viRes = textCleaner.cleanParagraph(working, config.protectedProperNouns)
            totalSpaceFixes += viRes.spaceCollapseCount
            if (viRes.cleanedText.isNotBlank() && viRes.cleanedText != working) {
                working = viRes.cleanedText
                mergeFixes = viRes.fakeSplitFixes
                slidingFixes = viRes.slidingSpaceFixes
                reasons.addAll(viRes.reasons)
            }
        }

        // Step 4 (Layer 1): English broken-word repair (protected against valid Vietnamese phrases)
        var englishFixes = 0
        if (config.enableEnglishRepair && enDict.isLoaded) {
            val enRes = englishWordFixer.fixText(working, config.protectedProperNouns)
            if (enRes.fixCount > 0 && enRes.cleanedText != working) {
                working = enRes.cleanedText
                englishFixes = enRes.fixCount
                reasons.add("Ghép từ tiếng Anh")
            }
        }

        // Step 5 (Layer 1): On-device Vietnamese spelling & diacritic proofreader
        var proofreadFixes = 0
        if (config.enableVietnameseProofread) {
            val fix = proofreader.proofreadParagraph(working, config.bookContext)
            if (fix != null && fix.correctedText != working) {
                working = fix.correctedText
                proofreadFixes = fix.appliedChanges.sumOf { it.count }.coerceAtLeast(1)
                collectedSpellingChanges.addAll(fix.appliedChanges)
                reasons.add(fix.reason)
            }
        }

        // Step 6 (Layer 1): Punctuation spacing normalization
        var punctFixes = 0
        if (config.enablePunctuationNormalize) {
            val punctRes = PunctuationFixer.fixParagraph(working)
            if (punctRes.fixCount > 0 && punctRes.cleanedText != working) {
                working = punctRes.cleanedText
                punctFixes = punctRes.fixCount
                reasons.add("Chuẩn hóa dấu câu")
            }
        }

        // Step 6.5 (Layer 2): Whole-sentence semantic Viterbi scoring using weighted compound dictionary
        var semanticFixes = 0
        var avgSemanticScore = 1.0f
        var suspiciousList: List<DetectedSuspiciousSentence> = emptyList()
        if (config.enableSemanticLayer2) {
            val layer2Res = semanticViterbiEngine.refineAndScoreParagraph(
                paragraph = working,
                protectedProperNouns = config.protectedProperNouns,
                detectSuspicious = config.detectSuspiciousSentences
            )
            avgSemanticScore = layer2Res.averageSemanticScore
            suspiciousList = layer2Res.suspiciousSentences
            if (layer2Res.semanticFixCount > 0 && layer2Res.cleanedText != working) {
                working = layer2Res.cleanedText
                semanticFixes = layer2Res.semanticFixCount
                collectedSpellingChanges.addAll(layer2Res.appliedChanges)
                reasons.add("Ngữ cảnh câu (Lớp 2)")
            }
        }

        // Step 7: Post-repair pass for user libraries (catches rules whose findText became contiguous after Layer 1/2 merges)
        if (mergeFixes + slidingFixes + semanticFixes > 0) {
            if (config.customReplaceRules.isNotEmpty()) {
                val (afterCustom2, hits2) = CustomReplaceManager.applyRulesToText(working, config.customReplaceRules)
                if (hits2 > 0 && afterCustom2 != working) {
                    working = afterCustom2
                    customHits += hits2
                    reasons.add("Thư viện thay thế")
                }
            }
            if (working.isNotBlank() && config.errorMemoryRules.isNotEmpty()) {
                val memRes2 = ErrorMemoryManager.applyRulesToText(working, config.errorMemoryRules)
                if (memRes2.totalFixes > 0 && memRes2.cleanedText != working) {
                    working = memRes2.cleanedText
                    memVocabHits += memRes2.vocabFixCount
                    memJunkHits += memRes2.junkDeletionCount
                    reasons.add("Thư viện ghi nhớ lỗi")
                    for (m in memRes2.appliedMatches) {
                        collectedSpellingChanges.add(
                            AppliedSpellingChange(
                                wrongText = m.wrongText,
                                rightText = m.correctText,
                                source = SpellingFixSource.USER_MEMORY,
                                count = m.count
                            )
                        )
                    }
                }
            }
        }

        // Step 8: Tự sửa lỗi theo tần suất trong cả cuốn sách (chạy sau cùng).
        if (config.enableVietnameseProofread) {
            config.bookTypoFixer?.fix(working)?.let { fixed ->
                if (fixed.changes.isNotEmpty()) {
                    working = fixed.text
                    proofreadFixes += fixed.changes.size
                    fixed.changes.forEach { (wrong, right) ->
                        collectedSpellingChanges.add(
                            AppliedSpellingChange(wrong, right, SpellingFixSource.AUTO_FIX)
                        )
                    }
                    reasons.add("Sửa chính tả theo tần suất trong sách")
                }
            }
        }

        return UnifiedDeepCleanResult(
            cleanedText = working,
            spaceCollapseFixes = totalSpaceFixes,
            syllableMergeFixes = mergeFixes,
            slidingSpaceFixes = slidingFixes,
            customReplaceFixes = customHits,
            errorMemoryVocabFixes = memVocabHits,
            errorMemoryJunkDeletions = memJunkHits,
            englishFixes = englishFixes,
            proofreadFixes = proofreadFixes,
            punctuationFixes = punctFixes,
            semanticLayer2Fixes = semanticFixes,
            averageSemanticScore = avgSemanticScore,
            suspiciousSentences = suspiciousList,
            appliedSpellingChanges = collectedSpellingChanges,
            reasons = reasons.toList()
        )
    }

    private fun normalizeInvisibleAndSpacesPreservingUrls(raw: String): Pair<String, Int> {
        val invisibleRegex = Regex("""[\u00AD\u200B\u200C\u200D\u2060\uFEFF]+""")
        val specialWsRegex = Regex("""[\u00A0\u2000-\u200A\u202F\u205F\u3000\t\r\n]+""")
        val multiSpaceRegex = Regex(""" {2,}""")

        val invisibleCount = invisibleRegex.findAll(raw).count()
        val stripped = if (invisibleCount > 0) invisibleRegex.replace(raw, "") else raw
        val nfc = if (java.text.Normalizer.isNormalized(stripped, java.text.Normalizer.Form.NFC)) {
            stripped
        } else {
            java.text.Normalizer.normalize(stripped, java.text.Normalizer.Form.NFC)
        }
        val specialCount = specialWsRegex.findAll(nfc).count()
        var text = specialWsRegex.replace(nfc, " ")
        val multiCount = multiSpaceRegex.findAll(text).count()
        text = multiSpaceRegex.replace(text, " ").trim()
        val count = if (text != raw) (invisibleCount + specialCount + multiCount).coerceAtLeast(1) else 0
        return text to count
    }
}
