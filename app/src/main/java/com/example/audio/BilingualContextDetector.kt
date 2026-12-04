package com.example.audio

import android.content.Context
import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader
import java.text.Normalizer
import java.util.Locale

enum class DetectedLanguage {
    VI,
    EN
}

data class BilingualToken(
    val text: String,
    val isWord: Boolean,
    val language: DetectedLanguage,
    val isEmotionTag: Boolean = false
)

data class TtsLanguageSpan(
    val text: String,
    val language: DetectedLanguage
)

/**
 * Context-aware English–Vietnamese Bilingual Detector shared by BOTH:
 * - VieNeu-TTS v3 Nano AI voice (`VieNeuPhonemizer`)
 * - Android Offline System TTS (`BookAudioPlaybackService`)
 *
 * Uses bundled lexical resources (`vi_syllables.txt`, `vi_words.txt`, `en_words.txt`,
 * and `eng_us.txt`) together with local bigram compounds, syntactic collocations,
 * strong anchor windows, and clause/sentence language dominance to accurately
 * disambiguate ASCII tokens valid in both Vietnamese and English (e.g. `ai` vs `AI`,
 * `can`, `to`, `do`, `in`, `on`, `no`, `so`, `he`, `me`, `be`, `go`, `man`, `son`,
 * `cam`, `nam`, `ban`, `may`, `day`, `say`, `net`, `set`, `pin`, `win`, `top`, `not`).
 */
object BilingualContextDetector {

    private enum class InitialClass {
        HARD_VI,
        HARD_EN,
        AMBIGUOUS
    }

    private data class RawSegment(
        val text: String,
        val forcedEn: Boolean
    )

    private data class WorkToken(
        val text: String,
        val lower: String,
        val isWord: Boolean,
        val isPunctBreak: Boolean,
        val isEmotionTag: Boolean,
        val forcedEn: Boolean,
        val initialClass: InitialClass,
        var resolved: DetectedLanguage
    )

    @Volatile
    private var viSyllables: Set<String>? = null

    @Volatile
    private var viBigramCompounds: Set<String>? = null

    @Volatile
    private var enWordSet: Set<String>? = null

    private val EXPLICIT_EN_TAG_REGEX = Regex(
        "(?is)(?:<en>(.*?)</en>|__start_en__(.*?)__end_en__)"
    )

    private val TOKEN_REGEX = Regex(
        "<\\|emotion_\\d+\\|>|[\\p{L}]+(?:['’\\-][\\p{L}]+)*|[①②③④⑤⑥⑦⑧⑨]|[!,.?;:\\-–—()\\[\\]\"“”]+|\\d+"
    )

    fun ensureLoaded(context: Context? = null) {
        EnglishIpaLexicon.ensureLoaded(context)
        if (viSyllables != null && viBigramCompounds != null && enWordSet != null) return
        synchronized(this) {
            if (viSyllables == null) {
                viSyllables = loadWordSetAsset(
                    context = context,
                    assetName = "vi_syllables.txt",
                    initialCapacity = 8192
                )
            }
            if (viBigramCompounds == null) {
                viBigramCompounds = loadViBigramCompounds(context)
            }
            if (enWordSet == null) {
                enWordSet = loadWordSetAsset(
                    context = context,
                    assetName = "en_words.txt",
                    initialCapacity = 110_000
                )
            }
        }
    }

    // -------------------------------------------------------------------------
    // Public API 1: Per-token language analysis (for VieNeuPhonemizer)
    // -------------------------------------------------------------------------

    fun analyzeTokens(text: String, context: Context? = null): List<BilingualToken> {
        if (text.isBlank()) return emptyList()
        ensureLoaded(context)

        val nfcText = Normalizer.normalize(text, Normalizer.Form.NFC)
        val workTokens = tokenizeAndClassify(nfcText, context)
        if (workTokens.isEmpty()) return emptyList()

        resolveAmbiguousTokens(workTokens)

        return workTokens.map { wt ->
            BilingualToken(
                text = wt.text,
                isWord = wt.isWord,
                language = wt.resolved,
                isEmotionTag = wt.isEmotionTag
            )
        }
    }

    // -------------------------------------------------------------------------
    // Public API 2: Contiguous language spans (for Android System TTS)
    // -------------------------------------------------------------------------

    /**
     * Segments a sentence into contiguous Vietnamese and English spans suitable for
     * Android `TextToSpeech` (either voice-switching between offline VI/EN voices,
     * or converting EN spans via `eng_us.txt` IPA when no offline EN voice exists).
     */
    fun segmentForSystemTts(sentence: String, context: Context? = null): List<TtsLanguageSpan> {
        val trimmed = Normalizer.normalize(sentence, Normalizer.Form.NFC).trim()
        if (trimmed.isEmpty()) return emptyList()
        ensureLoaded(context)

        val workTokens = tokenizeAndClassify(trimmed, context)
        if (workTokens.isEmpty()) return listOf(TtsLanguageSpan(trimmed, DetectedLanguage.VI))

        resolveAmbiguousTokens(workTokens)

        val wordTokens = workTokens.filter { it.isWord }
        if (wordTokens.isEmpty()) return listOf(TtsLanguageSpan(trimmed, DetectedLanguage.VI))

        // Fast path: 100% pure Vietnamese or 100% pure English sentence (strip explicit tags only)
        val cleanPlain = stripExplicitEnTags(trimmed)
        if (wordTokens.all { it.resolved == DetectedLanguage.VI }) {
            return listOf(TtsLanguageSpan(cleanPlain, DetectedLanguage.VI))
        }
        if (wordTokens.all { it.resolved == DetectedLanguage.EN }) {
            return listOf(TtsLanguageSpan(cleanPlain, DetectedLanguage.EN))
        }

        // Mixed bilingual sentence: rebuild contiguous spans preserving punctuation cleanly
        val spans = mutableListOf<TtsLanguageSpan>()
        var currentLang: DetectedLanguage? = null
        val buf = StringBuilder()

        for (wt in workTokens) {
            if (wt.isEmotionTag) continue
            if (wt.isWord) {
                if (currentLang != null && wt.resolved != currentLang && buf.isNotEmpty()) {
                    val s = buf.toString().trim()
                    if (s.isNotEmpty()) spans.add(TtsLanguageSpan(s, currentLang))
                    buf.setLength(0)
                }
                currentLang = wt.resolved
                if (buf.isNotEmpty() && buf.last() != ' ' && buf.last() != '(' && buf.last() != '"') {
                    buf.append(' ')
                }
                buf.append(wt.text)
            } else {
                // Attach punctuation to current span
                val isNoLeadingSpacePunct = wt.text.all { it in setOf(',', '.', '!', '?', ';', ':', ')', ']') }
                if (!isNoLeadingSpacePunct && buf.isNotEmpty() && buf.last() != ' ') {
                    buf.append(' ')
                }
                buf.append(wt.text)
            }
        }
        val tail = buf.toString().trim()
        if (tail.isNotEmpty()) {
            spans.add(TtsLanguageSpan(tail, currentLang ?: DetectedLanguage.VI))
        }
        return spans.ifEmpty { listOf(TtsLanguageSpan(cleanPlain, DetectedLanguage.VI)) }
    }

    /**
     * Converts an English span into Vietnamese phonetic approximations using `eng_us.txt` IPA
     * so a Vietnamese-only System TTS voice can pronounce English words naturally.
     */
    fun transliterateEnglishSpanToVietnamese(englishSpan: String, context: Context? = null): String {
        if (englishSpan.isBlank()) return ""
        ensureLoaded(context)
        val wordRegex = Regex("[A-Za-z]+(?:['’\\-][A-Za-z]+)*")
        return wordRegex.replace(englishSpan) { match ->
            val word = match.value
            val phonetic = EnglishIpaLexicon.englishWordToVietnamesePhonetic(word, context)
            phonetic.ifBlank { word }
        }
    }

    fun stripExplicitEnTags(text: String): String {
        if (!text.contains("<en", ignoreCase = true) && !text.contains("__start_en__")) return text
        return EXPLICIT_EN_TAG_REGEX.replace(text) { m ->
            val inner = m.groupValues[1].ifEmpty { m.groupValues[2] }
            " $inner "
        }.replace(Regex("\\s+"), " ").trim()
    }

    // -------------------------------------------------------------------------
    // Core Classification & Context Disambiguation
    // -------------------------------------------------------------------------

    private fun tokenizeAndClassify(text: String, context: Context?): List<WorkToken> {
        val segments = splitExplicitEnSegments(text)
        val result = ArrayList<WorkToken>(32)

        for (seg in segments) {
            for (match in TOKEN_REGEX.findAll(seg.text)) {
                val raw = match.value
                val isEmotion = (raw.length == 1 && raw[0] in '①'..'⑨') ||
                    (raw.startsWith("<|emotion_") && raw.endsWith("|>"))
                val isWord = !isEmotion && raw.any { it.isLetter() }
                val isPunctBreak = !isWord && !isEmotion && raw.any { it in setOf('.', '!', '?', ';', ':', ',') }
                val lower = Normalizer.normalize(raw, Normalizer.Form.NFC)
                    .lowercase(Locale.ROOT)
                    .replace('’', '\'')

                val initialClass = if (!isWord) {
                    InitialClass.HARD_VI
                } else {
                    classifySingleWord(raw = raw, lower = lower, forcedEn = seg.forcedEn, context = context)
                }

                val defaultLang = when (initialClass) {
                    InitialClass.HARD_EN -> DetectedLanguage.EN
                    InitialClass.HARD_VI -> DetectedLanguage.VI
                    InitialClass.AMBIGUOUS -> DetectedLanguage.VI
                }

                result.add(
                    WorkToken(
                        text = raw,
                        lower = lower,
                        isWord = isWord,
                        isPunctBreak = isPunctBreak,
                        isEmotionTag = isEmotion,
                        forcedEn = seg.forcedEn,
                        initialClass = initialClass,
                        resolved = defaultLang
                    )
                )
            }
        }
        return result
    }

    private fun splitExplicitEnSegments(text: String): List<RawSegment> {
        if (!text.contains("<en", ignoreCase = true) && !text.contains("__start_en__")) {
            return listOf(RawSegment(text, forcedEn = false))
        }
        val segments = mutableListOf<RawSegment>()
        var last = 0
        for (m in EXPLICIT_EN_TAG_REGEX.findAll(text)) {
            if (m.range.first > last) {
                segments.add(RawSegment(text.substring(last, m.range.first), forcedEn = false))
            }
            val inner = m.groupValues[1].ifEmpty { m.groupValues[2] }
            if (inner.isNotBlank()) {
                segments.add(RawSegment(inner, forcedEn = true))
            }
            last = m.range.last + 1
        }
        if (last < text.length) {
            segments.add(RawSegment(text.substring(last), forcedEn = false))
        }
        return segments
    }

    private fun classifySingleWord(
        raw: String,
        lower: String,
        forcedEn: Boolean,
        context: Context?
    ): InitialClass {
        if (forcedEn) return InitialClass.HARD_EN

        // 1. Any Vietnamese diacritic (đ, ă, â, ê, ô, ơ, ư, tones) -> guaranteed Vietnamese
        if (hasVietnameseDiacritic(lower)) return InitialClass.HARD_VI

        // 2. All-caps English acronym (e.g. AI, IT, US, UK, API, SDK, CEO, PDF, VPN, NASA, ONNX, RAM, OK)
        val upper = raw.uppercase(Locale.ROOT)
        val isAllCaps = raw.length >= 2 && raw.all { !it.isLetter() || it.isUpperCase() }
        if (isAllCaps && (upper in EnglishIpaLexicon.SPELL_EN_ACRONYMS || upper in WORD_LIKE_EN_ACRONYMS)) {
            return InitialClass.HARD_EN
        }

        // 3. Apostrophe contraction/possessive (don't, it's, I'm, book's) -> English
        if ('\'' in lower) return InitialClass.HARD_EN

        // 4. Hyphenated English compound (e.g. real-time, open-source, e-book)
        if ('-' in lower) {
            val parts = lower.split('-').filter { it.isNotEmpty() }
            if (parts.any { !isValidVietnameseSyllable(it) }) return InitialClass.HARD_EN
        }

        // 5. Letters absent from Vietnamese alphabet (f, j, w, z) -> English
        if (lower.any { it == 'f' || it == 'j' || it == 'w' || it == 'z' }) {
            return InitialClass.HARD_EN
        }

        val isViSyllable = isValidVietnameseSyllable(lower)
        val isKnownEnglish = isKnownEnglishWord(lower, context)

        // 6. Not a valid Vietnamese syllable -> English (if known EN or English-like phonotactics)
        if (!isViSyllable) {
            return if (isKnownEnglish || lower.length >= 3) InitialClass.HARD_EN else InitialClass.HARD_VI
        }

        // 7. Valid Vietnamese syllable AND NOT in English -> Hard Vietnamese
        if (!isKnownEnglish) {
            return InitialClass.HARD_VI
        }

        // 8. Valid in BOTH Vietnamese AND English -> Ambiguous (resolved by context!)
        return InitialClass.AMBIGUOUS
    }

    private fun resolveAmbiguousTokens(tokens: List<WorkToken>) {
        // Indices of word tokens only for clean ±1, ±2, ±3 linguistic windows
        val wordIndices = tokens.indices.filter { tokens[it].isWord }
        if (wordIndices.isEmpty()) return

        // Precompute sentence-level hard anchor counts
        val totalHardEn = wordIndices.count { tokens[it].initialClass == InitialClass.HARD_EN }
        val totalHardVi = wordIndices.count { tokens[it].initialClass == InitialClass.HARD_VI }

        // Two-pass disambiguation so adjacent ambiguous words in an English phrase
        // (e.g., "He can do it in the morning") converge cleanly together.
        repeat(2) { pass ->
            for (pos in wordIndices.indices) {
                val tokIdx = wordIndices[pos]
                val cur = tokens[tokIdx]
                if (cur.initialClass != InitialClass.AMBIGUOUS) continue

                var enScore = 0.0
                var viScore = 0.0

                val prevTokIdx = wordIndices.getOrNull(pos - 1)
                val nextTokIdx = wordIndices.getOrNull(pos + 1)
                val prev = prevTokIdx?.let { tokens[it] }
                val next = nextTokIdx?.let { tokens[it] }

                val hasBreakBefore = prevTokIdx != null && hasPunctBreakBetween(tokens, prevTokIdx, tokIdx)
                val hasBreakAfter = nextTokIdx != null && hasPunctBreakBetween(tokens, tokIdx, nextTokIdx)

                // --- Signal 1: Single uppercase "I" pronoun in English context ---
                if (cur.text == "I" && (totalHardEn > 0 || (next != null && next.lower in EN_I_FOLLOWERS))) {
                    enScore += 3.5
                }

                // --- Signal 2: Vietnamese compound bigram membership in vi_words.txt ---
                val compounds = viBigramCompounds.orEmpty()
                if (prev != null && !hasBreakBefore && prev.initialClass != InitialClass.HARD_EN) {
                    if ("${prev.lower} ${cur.lower}" in compounds) {
                        viScore += if (prev.initialClass == InitialClass.HARD_VI) 4.8 else 3.2
                    }
                }
                if (next != null && !hasBreakAfter && next.initialClass != InitialClass.HARD_EN) {
                    if ("${cur.lower} ${next.lower}" in compounds) {
                        viScore += if (next.initialClass == InitialClass.HARD_VI) 4.8 else 3.2
                    }
                }

                // --- Signal 3: English syntactic collocation pairs ---
                if (prev != null && !hasBreakBefore) {
                    if (isStrongEnglishPair(prev.lower, cur.lower, prev.initialClass, cur.initialClass)) {
                        enScore += 3.6
                    }
                }
                if (next != null && !hasBreakAfter) {
                    if (isStrongEnglishPair(cur.lower, next.lower, cur.initialClass, next.initialClass)) {
                        enScore += 3.6
                    }
                }

                // --- Signal 4: Capitalized English Proper-Noun / Title run ---
                // e.g. "Iron Man", "New York", "San Jose", "Clean Code", "He Man"
                val curCapitalized = cur.text.firstOrNull()?.isUpperCase() == true
                if (curCapitalized) {
                    if (prev != null && !hasBreakBefore && prev.initialClass == InitialClass.HARD_EN &&
                        prev.text.firstOrNull()?.isUpperCase() == true
                    ) {
                        enScore += 3.0
                    }
                    if (next != null && !hasBreakAfter && next.initialClass == InitialClass.HARD_EN &&
                        next.text.firstOrNull()?.isUpperCase() == true
                    ) {
                        enScore += 3.0
                    }
                }

                // --- Signal 5: Nearest anchor window (±1, ±2, ±3) ---
                val windowWeights = doubleArrayOf(3.0, 1.6, 0.8)
                for (dist in 1..3) {
                    val w = windowWeights[dist - 1]
                    for (dir in intArrayOf(-1, 1)) {
                        val neighborPos = pos + dir * dist
                        val neighborIdx = wordIndices.getOrNull(neighborPos) ?: continue
                        val neighbor = tokens[neighborIdx]
                        val separated = hasPunctBreakBetween(
                            tokens,
                            minOf(tokIdx, neighborIdx),
                            maxOf(tokIdx, neighborIdx)
                        )
                        val effW = if (separated) w * 0.4 else w

                        when {
                            neighbor.initialClass == InitialClass.HARD_EN -> enScore += effW
                            neighbor.initialClass == InitialClass.HARD_VI -> viScore += effW
                            pass > 0 -> {
                                // On second pass, resolved ambiguous neighbors softly reinforce each other
                                if (neighbor.resolved == DetectedLanguage.EN) enScore += effW * 0.45
                                else viScore += effW * 0.35
                            }
                        }
                    }
                }

                // --- Signal 6: Clause & sentence dominance ---
                val (clauseEn, clauseVi) = countClauseHardAnchors(tokens, wordIndices, pos)
                when {
                    clauseVi == 0 && clauseEn >= 1 -> enScore += 2.4
                    clauseEn == 0 && clauseVi >= 1 -> viScore += 2.4
                    clauseEn > clauseVi -> enScore += 1.0
                    clauseVi > clauseEn -> viScore += 1.0
                    totalHardVi == 0 && totalHardEn >= 1 -> enScore += 1.8
                    totalHardEn == 0 && totalHardVi >= 1 -> viScore += 1.8
                }

                // Tie-breaker: in a predominantly Vietnamese app/book, neutral ties safely stay Vietnamese
                cur.resolved = if (enScore > viScore + 0.15) {
                    DetectedLanguage.EN
                } else {
                    DetectedLanguage.VI
                }
            }
        }
    }

    private fun countClauseHardAnchors(
        tokens: List<WorkToken>,
        wordIndices: List<Int>,
        pos: Int
    ): Pair<Int, Int> {
        var left = pos
        while (left > 0 && !hasPunctBreakBetween(tokens, wordIndices[left - 1], wordIndices[left])) {
            left--
        }
        var right = pos
        while (right < wordIndices.lastIndex && !hasPunctBreakBetween(tokens, wordIndices[right], wordIndices[right + 1])) {
            right++
        }
        var en = 0
        var vi = 0
        for (p in left..right) {
            when (tokens[wordIndices[p]].initialClass) {
                InitialClass.HARD_EN -> en++
                InitialClass.HARD_VI -> vi++
                InitialClass.AMBIGUOUS -> Unit
            }
        }
        return en to vi
    }

    private fun hasPunctBreakBetween(tokens: List<WorkToken>, fromIdx: Int, toIdx: Int): Boolean {
        for (i in (fromIdx + 1) until toIdx) {
            if (tokens[i].isPunctBreak) return true
        }
        return false
    }

    private fun isStrongEnglishPair(
        left: String,
        right: String,
        leftClass: InitialClass,
        rightClass: InitialClass
    ): Boolean {
        if (leftClass == InitialClass.HARD_VI || rightClass == InitialClass.HARD_VI) return false
        if ("$left $right" in EN_COMMON_BIGRAMS) return true
        // Determiner/Preposition + HARD_EN word (e.g. "in English", "to download", "an example", "on Android")
        if (left in EN_PRE_DETERMINERS && rightClass == InitialClass.HARD_EN) return true
        // HARD_EN word + English particle/pronoun (e.g. "sign in", "log on", "check in", "help me", "told me")
        if (leftClass == InitialClass.HARD_EN && right in EN_POST_PARTICLES) return true
        return false
    }

    // -------------------------------------------------------------------------
    // Lexical Validation Helpers
    // -------------------------------------------------------------------------

    internal fun hasVietnameseDiacritic(lower: String): Boolean {
        for (ch in lower) {
            if (ch == 'đ' || ch in VI_DIACRITIC_CHARS) return true
        }
        return false
    }

    internal fun isValidVietnameseSyllable(lower: String): Boolean {
        if (lower.isEmpty()) return false
        val loaded = viSyllables
        if (loaded != null && loaded.isNotEmpty()) {
            if (lower in loaded) return true
        }
        // Fallback phonological check for Vietnamese syllable structure when assets not loaded
        if (lower.length > 7) return false
        if (lower.any { it !in VALID_VI_ASCII_LETTERS && it !in VI_DIACRITIC_CHARS && it != 'đ' }) return false
        return VI_ASCII_SYLLABLE_FALLBACK_REGEX.matches(lower)
    }

    private fun isKnownEnglishWord(lower: String, context: Context?): Boolean {
        if (EnglishIpaLexicon.containsExact(lower, context)) return true
        val en = enWordSet
        if (en != null && lower in en) return true
        return false
    }

    // -------------------------------------------------------------------------
    // Asset Loaders (Android Assets + JVM Test Filesystem Fallback)
    // -------------------------------------------------------------------------

    private fun loadWordSetAsset(
        context: Context?,
        assetName: String,
        initialCapacity: Int
    ): Set<String> {
        val set = HashSet<String>(initialCapacity)
        if (context != null) {
            runCatching {
                context.assets.open(assetName).use { stream ->
                    BufferedReader(InputStreamReader(stream, Charsets.UTF_8)).use { reader ->
                        reader.forEachLine { raw ->
                            val w = raw.trim().lowercase(Locale.ROOT)
                            if (w.isNotEmpty()) set.add(w)
                        }
                    }
                }
            }
        }
        if (set.isEmpty()) {
            val candidates = listOf(
                File("app/src/main/assets/$assetName"),
                File("src/main/assets/$assetName")
            )
            for (file in candidates) {
                if (file.isFile) {
                    runCatching {
                        file.bufferedReader(Charsets.UTF_8).useLines { lines ->
                            lines.forEach { raw ->
                                val w = raw.trim().lowercase(Locale.ROOT)
                                if (w.isNotEmpty()) set.add(w)
                            }
                        }
                    }
                    if (set.isNotEmpty()) break
                }
            }
        }
        return set
    }

    private fun loadViBigramCompounds(context: Context?): Set<String> {
        val compounds = HashSet<String>(32_000)
        // Always seed high-frequency Vietnamese bigrams involving ambiguous ASCII words
        compounds.addAll(CORE_VI_AMBIGUOUS_BIGRAMS)

        fun ingestReader(reader: BufferedReader) {
            reader.forEachLine { raw ->
                val line = Normalizer.normalize(raw.trim(), Normalizer.Form.NFC).lowercase(Locale.ROOT)
                if (line.isEmpty()) return@forEachLine
                if (' ' in line) {
                    val parts = line.split(' ').filter { it.isNotEmpty() }
                    if (parts.size == 2) {
                        compounds.add("${parts[0]} ${parts[1]}")
                    } else if (parts.size == 3) {
                        compounds.add("${parts[0]} ${parts[1]}")
                        compounds.add("${parts[1]} ${parts[2]}")
                    }
                }
            }
        }

        var loaded = false
        if (context != null) {
            runCatching {
                context.assets.open("vi_words.txt").use { stream ->
                    BufferedReader(InputStreamReader(stream, Charsets.UTF_8)).use { ingestReader(it) }
                }
                loaded = true
            }
        }
        if (!loaded) {
            val candidates = listOf(
                File("app/src/main/assets/vi_words.txt"),
                File("src/main/assets/vi_words.txt")
            )
            for (file in candidates) {
                if (file.isFile) {
                    runCatching { file.bufferedReader(Charsets.UTF_8).use { ingestReader(it) } }
                    break
                }
            }
        }
        return compounds
    }

    // -------------------------------------------------------------------------
    // Curated Linguistic Tables
    // -------------------------------------------------------------------------

    private val VI_DIACRITIC_CHARS: Set<Char> =
        "àáảãạăắằẳẵặâấầẩẫậèéẻẽẹêếềểễệìíỉĩịòóỏõọôốồổỗộơớờởỡợùúủũụưứừửữựỳýỷỹỵ".toSet()

    private val VALID_VI_ASCII_LETTERS = setOf(
        'a', 'b', 'c', 'd', 'e', 'g', 'h', 'i', 'k', 'l',
        'm', 'n', 'o', 'p', 'q', 'r', 's', 't', 'u', 'v', 'x', 'y'
    )

    private val VI_ASCII_SYLLABLE_FALLBACK_REGEX = Regex(
        "^(?:ngh|ng|nh|ch|tr|kh|ph|th|gh|gi|qu|[bcdfghklmnpqrstvx])?" +
            "(?:[aeiouy]{1,3})(?:ng|nh|ch|[mnptc])?$"
    )

    private val WORD_LIKE_EN_ACRONYMS = setOf(
        "UNESCO", "NASA", "NATO", "ASEAN", "OPEC", "SARS", "FIFA", "RAM", "VRAM",
        "COVID", "IELTS", "STEM", "ROM", "ISO", "SEA", "UEFA", "EURO", "VAR",
        "INTERPOL", "UNICEF", "TOEFL", "TOEIC", "PISA", "STEAM", "SAT", "GMAT",
        "EBITDA", "AIDS", "MERS", "ECMO", "LASIK", "FED", "NASDAQ", "FOMO", "YOLO",
        "ASAP", "RADAR", "LASER", "LIDAR", "SONAR", "SCUBA", "GIF", "JPEG", "UNIX",
        "WIFI", "SIM", "LED", "SPA", "GYM", "SWAT", "SEAL", "OLED", "BRICS", "APEC",
        "EPIC", "OASIS", "BASE", "DART", "IDEA", "CHAOS", "SMART", "REST", "ERROR",
        "SOTA", "BERT", "RAG", "ONNX", "CAPTCHA", "EPUB"
    )

    private val EN_I_FOLLOWERS = setOf(
        "am", "was", "have", "had", "will", "would", "can", "could", "do", "did",
        "think", "know", "want", "need", "like", "love", "see", "feel", "hope",
        "believe", "guess", "mean", "got", "go", "went", "make", "made", "say", "said"
    )

    private val EN_PRE_DETERMINERS = setOf(
        "a", "an", "to", "in", "on", "at", "by", "or", "no", "so", "be", "do",
        "go", "he", "me", "my", "we", "us", "it", "is", "as", "of", "up", "if",
        "can", "may", "not", "but", "get", "let", "set", "all", "new", "big", "top", "hot"
    )

    private val EN_POST_PARTICLES = setOf(
        "in", "on", "to", "at", "up", "it", "me", "us", "be", "do", "go", "so", "no", "an", "or", "by", "as"
    )

    private val EN_COMMON_BIGRAMS = setOf(
        "to be", "to do", "to go", "to get", "to me", "to us", "to it", "to see", "to say", "to run", "to win", "to set", "to put", "to cut", "to hit", "to sit", "to let", "to pay",
        "in the", "in a", "in an", "in my", "in our", "in his", "in her", "in this", "in that", "in time", "in fact", "in case", "in order", "in front", "in love", "in line",
        "on the", "on a", "on an", "on my", "on our", "on this", "on that", "on time", "on top", "on air", "on sale", "on board",
        "he can", "he is", "he was", "he has", "he had", "he did", "he does", "he will", "he would", "he may", "he got", "he ran", "he sat", "he met", "he said",
        "can be", "can do", "can go", "can get", "can see", "can say", "can run", "can win", "can make", "can take", "can use", "can help",
        "do not", "do it", "do you", "do we", "do they", "do so", "did not", "does not", "may be", "may not", "will be", "would be", "should be", "must be", "could be",
        "not so", "not a", "not an", "not to", "not in", "not on", "not at", "not yet", "not only", "not really", "but not", "or not",
        "so good", "so much", "so many", "so far", "so long", "so well", "so fast", "so easy", "so hard", "so nice", "so true", "so cool", "so hot", "so big",
        "no one", "no way", "no more", "no longer", "no problem", "no doubt", "no matter", "no need", "no time", "no idea",
        "go to", "go on", "go in", "go up", "go out", "go back", "go home", "go down",
        "sign in", "log in", "check in", "built in", "plug in", "opt in", "drop in", "fill in", "come in", "get in",
        "log on", "sign on", "add on", "turn on", "hold on", "come on", "keep on", "move on", "carry on", "put on", "pass on", "focus on", "based on", "hands on",
        "let me", "tell me", "help me", "give me", "show me", "for me", "with me", "to me", "at me", "by me", "near me", "like me",
        "my son", "his son", "her son", "our son", "the son", "the man", "a man", "old man", "iron man", "spider man", "good man",
        "the sun", "the cat", "a cat", "the hat", "a hat", "the map", "a map", "the cup", "a cup", "the net", "the top", "at top", "on top",
        "hot dog", "big fan", "fun run", "win big", "set up", "pin code", "sim card", "ram memory", "web cam", "van life", "pet shop"
    )

    // Core Vietnamese bigrams involving ambiguous ASCII tokens (works even without asset file)
    private val CORE_VI_AMBIGUOUS_BIGRAMS = setOf(
        "ai đó", "ai cũng", "ai nấy", "ai ngờ", "ai biết", "ai bảo", "ai mà", "ai lại", "ai đâu", "ai ơi", "của ai", "cho ai", "với ai", "là ai", "có ai", "không ai", "chẳng ai", "bất cứ ai",
        "cái can", "can nước", "can dầu", "can rượu", "can ngăn", "can đảm", "can dự", "can thiệp", "liên can",
        "máy in", "in ấn", "in ra", "in sách", "in màu", "bản in", "nhà in", "tờ in", "chữ in",
        "to lớn", "to quá", "to đùng", "to nhỏ", "to tiếng", "to béo", "to cao", "to mồm", "nói to", "khóc to", "cười to", "lớn to", "rất to", "quá to",
        "do đó", "do vậy", "do đâu", "do bởi", "bởi do", "tự do", "lý do", "lí do", "do dự", "do thám",
        "cây cam", "quả cam", "trái cam", "nước cam", "màu cam", "cam kết", "cam chịu", "cam tâm", "cam đoan",
        "nhà nam", "miền nam", "phía nam", "hướng nam", "việt nam", "đông nam", "tây nam", "nam nữ", "nam giới", "nam sinh", "thanh nam",
        "no nê", "no bụng", "ăn no", "no đủ", "no ấm", "no tròn",
        "so sánh", "so với", "so đo", "so kè", "so bì", "so tài", "so le",
        "ba mẹ", "ba má", "ba mươi", "ba năm", "ba ngày", "ba giờ", "ba lần", "ba phần", "thứ ba", "ngày ba", "số ba",
        "ban đầu", "ban ngày", "ban đêm", "ban mai", "ban trưa", "ban chiều", "ban tổ", "ban hành", "ban bố", "ban tặng", "ủy ban", "cơ ban", "căn ban",
        "ca hát", "ca sĩ", "ca nhạc", "ca khúc", "ca ngợi", "ca tụng", "ca làm", "ca trực", "ca mổ", "tăng ca", "đổi ca",
        "la hét", "la mắng", "la ó", "la lối", "la bàn", "bao la", "la cà",
        "ma quỷ", "ma thuật", "ma lực", "ma sát", "con ma", "bóng ma", "nhà ma", "thây ma", "ma cà",
        "may mắn", "may mặc", "may vá", "may áo", "may ra", "may mà", "may sao", "không may", "rủi may", "thợ may", "máy may",
        "say sưa", "say mê", "say đắm", "say rượu", "say nắng", "say xe", "say sóng", "ngất ngây", "đắm say",
        "son phấn", "son môi", "son sắt", "thỏi son", "màu son", "nước son", "tuổi son",
        "tan vỡ", "tan nát", "tan chảy", "tan học", "tan làm", "tan biến", "tan tành", "tan rã", "hòa tan",
        "van xin", "van nài", "van lạy", "van nước", "khóa van",
        "pin sạc", "hết pin", "cục pin", "viên pin", "thay pin", "sạc pin", "mã pin",
        "bản tin", "tin tức", "tin tưởng", "tin cậy", "tin nhắn", "đưa tin", "báo tin", "nhắn tin", "nghe tin", "tự tin", "niềm tin",
        "con mèo", "cái bàn", "đi ra", "làm sao", "không sao", "có thể", "vì sao", "tại sao"
    )
}
