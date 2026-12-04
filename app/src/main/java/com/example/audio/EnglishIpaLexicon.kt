package com.example.audio

import android.content.Context
import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader
import java.util.Locale

/**
 * Standard General American English IPA Lexicon backed by `eng_us.txt`.
 *
 * Loading priority:
 * 1. User/runtime override file in `filesDir/vieneu_turbo_models/eng_us.txt`
 * 2. Bundled/GitHub-synced asset `assets/vieneu_turbo/eng_us.txt`
 * 3. Alternate asset `assets/eng_us.txt`
 * 4. Local JVM filesystem paths (for unit tests)
 *
 * Supports all standard dictionary line formats:
 * - `ipa-dict` / `eng_us.txt`: `word\t/ipa/` or `word\t/ipa1/, /ipa2/`
 * - `sea-g2p` TSV: `word\tipa`
 * - Space-delimited IPA: `word ipa`
 * - CMUdict ARPAbet: `WORD  HH AH0 L OW1` (auto-converted to General American IPA)
 *
 * All IPA outputs are normalized to the exact 81-symbol `config.json` vocabulary
 * of VieNeu-TTS v3 Nano and also power natural Vietnamese phonetic approximation
 * for System TTS when an offline English voice is unavailable on the device.
 */
object EnglishIpaLexicon {

    private const val ASSET_PRIMARY = "vieneu_turbo/eng_us.txt"
    private const val ASSET_SECONDARY = "eng_us.txt"
    private const val LOCAL_MODEL_DIR = "vieneu_turbo_models"
    private const val FILE_NAME = "eng_us.txt"

    @Volatile
    private var lexiconMap: Map<String, String>? = null

    @Volatile
    private var loadedSource: String = "unloaded"

    val entryCount: Int
        get() = lexiconMap?.size ?: 0

    val activeSource: String
        get() = loadedSource

    fun ensureLoaded(context: Context? = null) {
        if (lexiconMap != null) return
        synchronized(this) {
            if (lexiconMap != null) return
            val map = HashMap<String, String>(4096)
            var source = "builtin-fallback"

            // 1. Runtime file override (if user copied/downloaded a full eng_us.txt on device)
            if (context != null) {
                val localFile = File(File(context.filesDir, LOCAL_MODEL_DIR), FILE_NAME)
                if (localFile.isFile && localFile.length() > 100L) {
                    runCatching {
                        localFile.bufferedReader(Charsets.UTF_8).use { parseLexiconStream(it, map) }
                        if (map.isNotEmpty()) source = "filesDir/$LOCAL_MODEL_DIR/$FILE_NAME"
                    }
                }
            }

            // 2. Android Assets (`vieneu_turbo/eng_us.txt` or `eng_us.txt`)
            if (map.isEmpty() && context != null) {
                for (assetPath in listOf(ASSET_PRIMARY, ASSET_SECONDARY)) {
                    runCatching {
                        context.assets.open(assetPath).use { stream ->
                            BufferedReader(InputStreamReader(stream, Charsets.UTF_8)).use { reader ->
                                parseLexiconStream(reader, map)
                            }
                        }
                        if (map.isNotEmpty()) source = "assets/$assetPath"
                    }
                    if (map.isNotEmpty()) break
                }
            }

            // 3. Local JVM filesystem fallback (unit tests)
            if (map.isEmpty()) {
                val candidates = listOf(
                    File("app/src/main/assets/vieneu_turbo/eng_us.txt"),
                    File("src/main/assets/vieneu_turbo/eng_us.txt"),
                    File("app/src/main/assets/eng_us.txt"),
                    File("src/main/assets/eng_us.txt"),
                    File("eng_us.txt")
                )
                for (file in candidates) {
                    if (file.isFile && file.length() > 100L) {
                        runCatching {
                            file.bufferedReader(Charsets.UTF_8).use { parseLexiconStream(it, map) }
                            if (map.isNotEmpty()) source = "file:${file.path}"
                        }
                        if (map.isNotEmpty()) break
                    }
                }
            }

            lexiconMap = map
            loadedSource = source
        }
    }

    /**
     * Allows unit tests or runtime callers to inspect or test parsing arbitrary `eng_us.txt` lines.
     */
    internal fun parseLine(rawLine: String): Pair<String, String>? {
        val line = rawLine.trim()
        if (line.isEmpty() || line.startsWith("#") || line.startsWith(";;;")) return null

        val tabIdx = line.indexOf('\t')
        val rawKey: String
        val rawVal: String
        if (tabIdx > 0) {
            rawKey = line.substring(0, tabIdx).trim()
            rawVal = line.substring(tabIdx + 1).trim()
        } else {
            val spaceIdx = line.indexOfFirst { it == ' ' }
            if (spaceIdx <= 0) return null
            rawKey = line.substring(0, spaceIdx).trim()
            rawVal = line.substring(spaceIdx + 1).trim()
        }
        if (rawKey.isEmpty() || rawVal.isEmpty()) return null

        // Skip CMUdict numbered alternates like "READ(2)" if primary already exists
        if (rawKey.endsWith(")") && rawKey.contains('(')) return null

        val word = rawKey.lowercase(Locale.ROOT)
        if (!word.any { it in 'a'..'z' }) return null

        val normalizedIpa = if (looksLikeArpabet(rawVal)) {
            normalizeIpaForVieNeu(arpabetToIpa(rawVal))
        } else {
            normalizeIpaForVieNeu(rawVal)
        }
        if (normalizedIpa.isEmpty()) return null
        return word to normalizedIpa
    }

    private fun parseLexiconStream(reader: BufferedReader, target: MutableMap<String, String>) {
        reader.forEachLine { line ->
            val parsed = parseLine(line) ?: return@forEachLine
            target.putIfAbsent(parsed.first, parsed.second)
        }
    }

    fun containsExact(wordLower: String, context: Context? = null): Boolean {
        ensureLoaded(context)
        return lexiconMap?.containsKey(wordLower) == true
    }

    /**
     * Looks up or synthesizes General American US English IPA strictly normalized
     * to VieNeu-TTS v3 Nano's 81-symbol `config.json` vocabulary.
     */
    fun phonemizeEnglishWord(rawWord: String, context: Context? = null): String {
        ensureLoaded(context)
        val trimmed = rawWord.trim().trim('\'')
        if (trimmed.isEmpty()) return ""

        // 1. All-caps English initialisms spelled letter-by-letter (AI, API, SDK, CEO, PDF, VPN...)
        val upper = trimmed.uppercase(Locale.ROOT)
        val isAllCaps = trimmed.length >= 2 && trimmed.all { !it.isLetter() || it.isUpperCase() }
        if (isAllCaps && upper in SPELL_EN_ACRONYMS) {
            return spellEnglishLettersIpa(upper)
        }

        val lower = trimmed.lowercase(Locale.ROOT)

        // 2. Hyphenated compound (e.g. "real-time", "e-book", "open-source")
        if ('-' in lower) {
            val parts = lower.split('-').filter { it.isNotBlank() }
            if (parts.size >= 2) {
                return parts.joinToString(" ") { phonemizeEnglishSingle(it) }.trim()
            }
        }

        // 3. Direct or inflected single word lookup + fallback G2P
        return phonemizeEnglishSingle(lower)
    }

    private fun phonemizeEnglishSingle(word: String): String {
        val dict = lexiconMap.orEmpty()

        // 3a. Direct exact match in eng_us.txt
        dict[word]?.let { return ensureStressMark(it) }

        // 3b. Contractions / possessives ('s, n't, 'll, 've, 're, 'm, 'd)
        if ('\'' in word) {
            resolveContractionOrPossessive(word, dict)?.let { return ensureStressMark(it) }
        }

        // Strip stray apostrophes for lookup
        val clean = word.replace("'", "")
        if (clean.isEmpty()) return ""
        dict[clean]?.let { return ensureStressMark(it) }

        // 3c. Morphological inflection resolution using eng_us.txt stems
        resolveInflectedFromLexicon(clean, dict)?.let { return ensureStressMark(it) }

        // 3d. Camel/concatenated compound split if both halves are in eng_us.txt (length >= 6)
        if (clean.length >= 6) {
            resolveCompoundSplit(clean, dict)?.let { return ensureStressMark(it) }
        }

        // 3e. Comprehensive General American English rule-based G2P fallback
        return ensureStressMark(normalizeIpaForVieNeu(ruleBasedUsEnglishG2p(clean)))
    }

    private fun resolveContractionOrPossessive(word: String, dict: Map<String, String>): String? {
        return when {
            word.endsWith("'s") && word.length > 2 -> {
                val base = word.dropLast(2)
                val baseIpa = dict[base] ?: resolveInflectedFromLexicon(base, dict) ?: return null
                appendPluralS(baseIpa)
            }
            word.endsWith("'ll") && word.length > 3 -> {
                val base = word.dropLast(3)
                val baseIpa = dict[base] ?: return null
                baseIpa + "əl"
            }
            word.endsWith("'ve") && word.length > 3 -> {
                val base = word.dropLast(3)
                val baseIpa = dict[base] ?: return null
                baseIpa + "v"
            }
            word.endsWith("'re") && word.length > 3 -> {
                val base = word.dropLast(3)
                val baseIpa = dict[base] ?: return null
                baseIpa + "ɹ"
            }
            word.endsWith("'d") && word.length > 2 -> {
                val base = word.dropLast(2)
                val baseIpa = dict[base] ?: return null
                baseIpa + "d"
            }
            word.endsWith("n't") && word.length > 3 -> {
                val base = word.dropLast(3)
                val baseIpa = dict[base] ?: return null
                baseIpa + "ənt"
            }
            else -> null
        }
    }

    private fun resolveInflectedFromLexicon(word: String, dict: Map<String, String>): String? {
        // Plural / 3rd-person -ies -> -y
        if (word.endsWith("ies") && word.length > 4) {
            dict[word.dropLast(3) + "y"]?.let { return it + "z" }
        }
        // -es -> stem or stem + e
        if (word.endsWith("es") && word.length > 3) {
            val stem = word.dropLast(2)
            dict[stem]?.let { return appendPluralS(it) }
            dict[stem + "e"]?.let { return appendPluralS(it) }
        }
        // -s -> stem
        if (word.endsWith("s") && !word.endsWith("ss") && word.length > 2) {
            dict[word.dropLast(1)]?.let { return appendPluralS(it) }
        }
        // -ied -> -y
        if (word.endsWith("ied") && word.length > 4) {
            dict[word.dropLast(3) + "y"]?.let { return it + "d" }
        }
        // -ed -> stem / stem+e / dedoubled consonant (stopped -> stop)
        if (word.endsWith("ed") && word.length > 3) {
            val stem = word.dropLast(2)
            dict[stem]?.let { return appendPastEd(it) }
            dict[stem + "e"]?.let { return appendPastEd(it) }
            if (stem.length >= 3 && stem[stem.lastIndex] == stem[stem.lastIndex - 1]) {
                dict[stem.dropLast(1)]?.let { return appendPastEd(it) }
            }
        }
        // -ing -> stem / stem+e / dedoubled consonant (running -> run)
        if (word.endsWith("ing") && word.length > 4) {
            val stem = word.dropLast(3)
            dict[stem]?.let { return it + "ɪŋ" }
            dict[stem + "e"]?.let { return it + "ɪŋ" }
            if (stem.length >= 3 && stem[stem.lastIndex] == stem[stem.lastIndex - 1]) {
                dict[stem.dropLast(1)]?.let { return it + "ɪŋ" }
            }
        }
        // -er / -est
        if (word.endsWith("er") && word.length > 4) {
            val stem = word.dropLast(2)
            dict[stem]?.let { return it + "əɹ" }
            dict[stem + "e"]?.let { return it + "əɹ" }
            if (stem.endsWith("i") && stem.length > 2) {
                dict[stem.dropLast(1) + "y"]?.let { return it + "əɹ" }
            }
            if (stem.length >= 3 && stem[stem.lastIndex] == stem[stem.lastIndex - 1]) {
                dict[stem.dropLast(1)]?.let { return it + "əɹ" }
            }
        }
        if (word.endsWith("est") && word.length > 4) {
            val stem = word.dropLast(3)
            dict[stem]?.let { return it + "əst" }
            dict[stem + "e"]?.let { return it + "əst" }
            if (stem.endsWith("i") && stem.length > 2) {
                dict[stem.dropLast(1) + "y"]?.let { return it + "əst" }
            }
        }
        // -ly / -ness / -ment / -ful / -less
        if (word.endsWith("ly") && word.length > 4) {
            val stem = word.dropLast(2)
            dict[stem]?.let { return it + "li" }
            if (stem.endsWith("i")) {
                dict[stem.dropLast(1) + "y"]?.let { return it + "li" }
            }
        }
        if (word.endsWith("ness") && word.length > 5) {
            val stem = word.dropLast(4)
            dict[stem]?.let { return it + "nəs" }
            if (stem.endsWith("i")) {
                dict[stem.dropLast(1) + "y"]?.let { return it + "nəs" }
            }
        }
        if (word.endsWith("ment") && word.length > 5) {
            dict[word.dropLast(4)]?.let { return it + "mənt" }
        }
        if (word.endsWith("ful") && word.length > 4) {
            dict[word.dropLast(3)]?.let { return it + "fəl" }
        }
        if (word.endsWith("less") && word.length > 5) {
            dict[word.dropLast(4)]?.let { return it + "ləs" }
        }
        return null
    }

    private fun resolveCompoundSplit(word: String, dict: Map<String, String>): String? {
        for (split in 3..(word.length - 3)) {
            val left = word.substring(0, split)
            val right = word.substring(split)
            val leftIpa = dict[left] ?: continue
            val rightIpa = dict[right] ?: continue
            val demotedRight = rightIpa.replace("ˈ", "ˌ")
            return leftIpa + demotedRight
        }
        return null
    }

    private fun appendPluralS(baseIpa: String): String {
        if (baseIpa.isEmpty()) return "s"
        val last = baseIpa.last()
        return when {
            last in setOf('s', 'z', 'ʃ', 'ʒ') || baseIpa.endsWith("tʃ") || baseIpa.endsWith("dʒ") -> baseIpa + "ɪz"
            last in setOf('p', 't', 'k', 'f', 'θ') -> baseIpa + "s"
            else -> baseIpa + "z"
        }
    }

    private fun appendPastEd(baseIpa: String): String {
        if (baseIpa.isEmpty()) return "d"
        val last = baseIpa.last()
        return when {
            last == 't' || last == 'd' -> baseIpa + "ɪd"
            last in setOf('p', 'k', 'f', 's', 'ʃ', 'θ') || baseIpa.endsWith("tʃ") -> baseIpa + "t"
            else -> baseIpa + "d"
        }
    }

    private fun spellEnglishLettersIpa(acronymUpper: String): String {
        val letters = acronymUpper.filter { it in 'A'..'Z' }
        if (letters.isEmpty()) return ""
        val sb = StringBuilder(letters.length * 3)
        letters.forEachIndexed { idx, ch ->
            val raw = EN_LETTER_IPA[ch] ?: return@forEachIndexed
            if (idx == letters.lastIndex) {
                sb.append('ˈ').append(raw)
            } else if (idx == 0) {
                sb.append('ˌ').append(raw)
            } else {
                sb.append(raw)
            }
        }
        return normalizeIpaForVieNeu(sb.toString())
    }

    // -------------------------------------------------------------------------
    // IPA Normalization -> Exact VieNeu-TTS v3 Nano 81-symbol config.json Vocab
    // -------------------------------------------------------------------------

    fun normalizeIpaForVieNeu(rawIpa: String): String {
        if (rawIpa.isBlank()) return ""
        // Take first pronunciation variant if comma-separated (e.g. "/ˈdeɪtə/, /ˈdætə/")
        val primary = rawIpa.substringBefore(',').trim()
        val sb = StringBuilder(primary.length + 2)
        var i = 0
        while (i < primary.length) {
            val ch = primary[i]
            when (ch) {
                '/', '[', ']', '(', ')', '͡', '͜', '.', 'ʰ', 'ʷ', '̚', 'ʼ', 'ˈ', 'ˌ' -> {
                    if (ch == 'ˈ' || ch == 'ˌ') sb.append(ch)
                }
                'g' -> sb.append('ɡ')        // ASCII g -> IPA ɡ (U+0261)
                'ɝ' -> sb.append("ɜɹ")       // r-colored stressed central vowel
                'ɒ' -> sb.append('ɑ')        // British open back rounded -> US ɑ
                'ɫ' -> sb.append('l')        // velarized dark L -> l
                'ʧ' -> sb.append("tʃ")
                'ʤ' -> sb.append("dʒ")
                'ʦ' -> sb.append("ts")
                'ʣ' -> sb.append("dz")
                'ˑ' -> sb.append('ː')
                'ɨ' -> sb.append('ᵻ')
                'ɹ', 'r' -> sb.append('ɹ')
                else -> {
                    if (ch in VALID_VIENEU_IPA_CHARS) {
                        sb.append(ch)
                    }
                }
            }
            i++
        }
        return sb.toString()
    }

    private fun ensureStressMark(ipa: String): String {
        if (ipa.isEmpty()) return ""
        if ('ˈ' in ipa || 'ˌ' in ipa) return ipa
        return "ˈ$ipa"
    }

    // -------------------------------------------------------------------------
    // CMUdict ARPAbet Auto-Detection & Conversion (for CMUdict-style eng_us.txt)
    // -------------------------------------------------------------------------

    private fun looksLikeArpabet(value: String): Boolean {
        if ('/' in value) return false
        val tokens = value.split(Regex("\\s+")).filter { it.isNotEmpty() }
        if (tokens.isEmpty()) return false
        return tokens.all { tok ->
            val base = tok.trimEnd('0', '1', '2')
            base.isNotEmpty() && base.all { it in 'A'..'Z' } && base in ARPABET_TO_IPA
        }
    }

    private fun arpabetToIpa(arpa: String): String {
        val tokens = arpa.split(Regex("\\s+")).filter { it.isNotEmpty() }
        if (tokens.isEmpty()) return ""

        val ipaParts = ArrayList<String>(tokens.size)
        val isVowel = BooleanArray(tokens.size)
        val stresses = CharArray(tokens.size)

        for (i in tokens.indices) {
            val tok = tokens[i]
            val stress = tok.lastOrNull()?.takeIf { it in '0'..'2' }
            val base = if (stress != null) tok.dropLast(1) else tok
            isVowel[i] = stress != null
            stresses[i] = stress ?: '\u0000'
            val mapped = when {
                base == "AH" && stress == '0' -> "ə"
                base == "ER" && stress == '0' -> "ɚ"
                else -> ARPABET_TO_IPA[base] ?: ""
            }
            ipaParts.add(mapped)
        }

        val stressBeforeIndex = HashMap<Int, Char>()
        for (i in tokens.indices) {
            val stressMark = when (stresses[i]) {
                '1' -> 'ˈ'
                '2' -> 'ˌ'
                else -> continue
            }
            // Find the start of the syllable onset immediately preceding vowel i
            var prevVowelIdx = -1
            for (j in i - 1 downTo 0) {
                if (isVowel[j]) {
                    prevVowelIdx = j
                    break
                }
            }
            val onsetStart = if (prevVowelIdx == -1) {
                0
            } else {
                val consCount = i - prevVowelIdx - 1
                when {
                    consCount <= 0 -> i
                    consCount == 1 -> i - 1
                    else -> {
                        // Keep consonant + liquid/glide onset together (e.g. "pj", "tɹ", "kl")
                        val lastCons = ipaParts[i - 1]
                        if (lastCons in setOf("ɹ", "l", "w", "j")) i - 2 else i - 1
                    }
                }
            }
            stressBeforeIndex.putIfAbsent(onsetStart, stressMark)
        }

        val sb = StringBuilder(tokens.size * 2 + 2)
        for (i in ipaParts.indices) {
            stressBeforeIndex[i]?.let { sb.append(it) }
            sb.append(ipaParts[i])
        }
        return sb.toString()
    }

    // -------------------------------------------------------------------------
    // General American English Rule-Based G2P Fallback (for OOV words)
    // -------------------------------------------------------------------------

    private fun ruleBasedUsEnglishG2p(word: String): String {
        if (word.isEmpty()) return ""
        val sb = StringBuilder(word.length + 6)
        var i = 0
        val n = word.length

        while (i < n) {
            val rem = word.substring(i)
            val prev = word.getOrNull(i - 1)
            val next = word.getOrNull(i + 1)
            val next2 = word.getOrNull(i + 2)

            when {
                // Silent initial clusters
                i == 0 && rem.startsWith("kn") -> { sb.append("n"); i += 2 }
                i == 0 && rem.startsWith("wr") -> { sb.append("ɹ"); i += 2 }
                i == 0 && rem.startsWith("gn") -> { sb.append("n"); i += 2 }
                i == 0 && rem.startsWith("ps") -> { sb.append("s"); i += 2 }
                i == 0 && rem.startsWith("wh") -> { sb.append("w"); i += 2 }

                // Common multi-letter suffixes
                rem == "tion" || rem.startsWith("tional") -> { sb.append("ʃən"); i += 4 }
                rem == "sion" -> {
                    sb.append(if (prev in VOWELS) "ʒən" else "ʃən")
                    i += 4
                }
                rem == "ture" -> { sb.append("tʃəɹ"); i += 4 }
                rem == "sure" -> { sb.append("ʒəɹ"); i += 4 }
                rem == "cious" || rem == "tious" -> { sb.append("ʃəs"); i += 5 }
                rem == "cial" || rem == "tial" -> { sb.append("ʃəl"); i += 4 }
                rem == "ious" -> { sb.append("iəs"); i += 4 }
                rem == "eous" -> { sb.append("iəs"); i += 4 }
                rem == "ous" -> { sb.append("əs"); i += 3 }
                rem == "ment" && i >= 2 -> { sb.append("mənt"); i += 4 }
                rem == "ness" && i >= 2 -> { sb.append("nəs"); i += 4 }
                rem == "able" && i >= 2 -> { sb.append("əbəl"); i += 4 }
                rem == "ible" && i >= 2 -> { sb.append("əbəl"); i += 4 }
                rem == "igh" || rem.startsWith("igh") -> { sb.append("aɪ"); i += 3 }
                rem.startsWith("eigh") -> { sb.append("eɪ"); i += 4 }
                rem.startsWith("augh") -> { sb.append("ɔ"); i += 4 }
                rem.startsWith("ough") -> { sb.append("oʊ"); i += 4 }
                rem.startsWith("dge") -> { sb.append("dʒ"); i += 3 }
                rem.startsWith("tch") -> { sb.append("tʃ"); i += 3 }

                // Digraph consonants
                rem.startsWith("ch") -> { sb.append("tʃ"); i += 2 }
                rem.startsWith("sh") -> { sb.append("ʃ"); i += 2 }
                rem.startsWith("th") -> { sb.append(if (i == 0 && n <= 4) "ð" else "θ"); i += 2 }
                rem.startsWith("ph") -> { sb.append("f"); i += 2 }
                rem.startsWith("ng") -> { sb.append("ŋ"); i += 2 }
                rem.startsWith("nk") -> { sb.append("ŋk"); i += 2 }
                rem.startsWith("qu") -> { sb.append("kw"); i += 2 }
                rem.startsWith("ck") -> { sb.append("k"); i += 2 }
                rem.startsWith("gh") -> { i += 2 } // mostly silent mid/end

                // Vowel teams
                rem.startsWith("ee") -> { sb.append("i"); i += 2 }
                rem.startsWith("ea") -> { sb.append("i"); i += 2 }
                rem.startsWith("oo") -> { sb.append("u"); i += 2 }
                rem.startsWith("ou") -> { sb.append("aʊ"); i += 2 }
                rem.startsWith("ow") -> { sb.append(if (i + 2 == n) "oʊ" else "aʊ"); i += 2 }
                rem.startsWith("ai") || rem.startsWith("ay") -> { sb.append("eɪ"); i += 2 }
                rem.startsWith("oi") || rem.startsWith("oy") -> { sb.append("ɔɪ"); i += 2 }
                rem.startsWith("au") || rem.startsWith("aw") -> { sb.append("ɔ"); i += 2 }
                rem.startsWith("eu") || rem.startsWith("ew") -> { sb.append("u"); i += 2 }
                rem.startsWith("oa") -> { sb.append("oʊ"); i += 2 }
                rem.startsWith("ie") -> { sb.append(if (i + 2 == n) "aɪ" else "i"); i += 2 }
                rem.startsWith("ei") -> { sb.append("eɪ"); i += 2 }

                // R-controlled vowels
                rem.startsWith("ar") -> { sb.append("ɑɹ"); i += 2 }
                rem.startsWith("er") -> { sb.append(if (i + 2 == n && i > 0) "əɹ" else "ɜɹ"); i += 2 }
                rem.startsWith("ir") || rem.startsWith("ur") -> { sb.append("ɜɹ"); i += 2 }
                rem.startsWith("or") -> { sb.append("ɔɹ"); i += 2 }

                // Final syllabic -le (e.g. table, little, candle)
                rem == "le" && prev != null && prev !in VOWELS && i >= 2 -> {
                    sb.append("əl"); i += 2
                }

                // Double consonant collapse
                next == word[i] && word[i] !in VOWELS -> {
                    appendSingleEnglishChar(sb, word, i, next2)
                    i += 2
                }

                else -> {
                    val ch = word[i]
                    // Magic silent-e check: vowel + single consonant + final 'e'
                    val hasMagicE = ch in VOWELS &&
                        i + 2 == n - 1 &&
                        next != null && next !in VOWELS &&
                        next2 == 'e'
                    if (hasMagicE) {
                        when (ch) {
                            'a' -> sb.append("eɪ")
                            'e' -> sb.append("i")
                            'i' -> sb.append("aɪ")
                            'o' -> sb.append("oʊ")
                            'u' -> sb.append("ju")
                        }
                        i++
                    } else if (ch == 'e' && i == n - 1 && n > 2) {
                        // Silent trailing e
                        i++
                    } else {
                        appendSingleEnglishChar(sb, word, i, next)
                        i++
                    }
                }
            }
        }
        return sb.toString()
    }

    private fun appendSingleEnglishChar(sb: StringBuilder, word: String, i: Int, next: Char?) {
        when (word[i]) {
            'a' -> sb.append("æ")
            'b' -> sb.append("b")
            'c' -> sb.append(if (next in setOf('e', 'i', 'y')) "s" else "k")
            'd' -> sb.append("d")
            'e' -> sb.append("ɛ")
            'f' -> sb.append("f")
            'g' -> sb.append(if (next in setOf('e', 'i', 'y')) "dʒ" else "ɡ")
            'h' -> sb.append("h")
            'i' -> sb.append("ɪ")
            'j' -> sb.append("dʒ")
            'k' -> sb.append("k")
            'l' -> sb.append("l")
            'm' -> sb.append("m")
            'n' -> sb.append("n")
            'o' -> sb.append("ɑ")
            'p' -> sb.append("p")
            'q' -> sb.append("k")
            'r' -> sb.append("ɹ")
            's' -> sb.append("s")
            't' -> sb.append("t")
            'u' -> sb.append("ʌ")
            'v' -> sb.append("v")
            'w' -> sb.append("w")
            'x' -> sb.append(if (i == 0) "z" else "ks")
            'y' -> sb.append(if (i == 0) "j" else if (i == word.lastIndex) "i" else "ɪ")
            'z' -> sb.append("z")
        }
    }

    // -------------------------------------------------------------------------
    // US English IPA -> Natural Vietnamese Phonetic Syllables
    // (Fallback for System TTS when the device has NO offline English voice)
    // -------------------------------------------------------------------------

    fun englishWordToVietnamesePhonetic(rawWord: String, context: Context? = null): String {
        val trimmed = rawWord.trim()
        if (trimmed.isEmpty()) return ""
        val ipa = phonemizeEnglishWord(trimmed, context)
        if (ipa.isEmpty()) return trimmed
        return ipaToVietnamesePronunciation(ipa)
    }

    /**
     * Converts a normalized General American IPA string into pronounceable Vietnamese
     * syllable(s) so a Vietnamese-only System TTS voice reads English words smoothly.
     */
    fun ipaToVietnamesePronunciation(ipa: String): String {
        val clean = ipa.replace("ˈ", " ").replace("ˌ", " ").replace("ː", "").trim()
        if (clean.isEmpty()) return ""

        val chunks = clean.split(Regex("\\s+")).filter { it.isNotEmpty() }
        val syllables = mutableListOf<String>()

        for (chunk in chunks) {
            syllables.addAll(convertIpaChunkToViSyllables(chunk))
        }
        return syllables.filter { it.isNotBlank() }.joinToString(" ")
    }

    private fun convertIpaChunkToViSyllables(chunk: String): List<String> {
        val result = mutableListOf<String>()
        val cur = StringBuilder()
        var hasVowel = false
        var i = 0
        val n = chunk.length

        fun flushCurrent() {
            val s = cur.toString().trim()
            if (s.isNotEmpty()) result.add(s)
            cur.setLength(0)
            hasVowel = false
        }

        while (i < n) {
            val rem = chunk.substring(i)
            // Diphthongs & multi-char IPA units first
            val vowelMatch: Pair<String, Int>? = when {
                rem.startsWith("eɪ") -> "ây" to 2
                rem.startsWith("aɪ") -> "ai" to 2
                rem.startsWith("ɔɪ") -> "oi" to 2
                rem.startsWith("oʊ") -> "âu" to 2
                rem.startsWith("aʊ") -> "ao" to 2
                rem.startsWith("ɪɹ") -> "ia" to 2
                rem.startsWith("ɛɹ") -> "e" to 2
                rem.startsWith("ʊɹ") -> "ua" to 2
                rem.startsWith("ɔɹ") -> "o" to 2
                rem.startsWith("ɑɹ") -> "a" to 2
                rem.startsWith("ɜɹ") -> "ơ" to 2
                rem.startsWith("əɹ") -> "ơ" to 2
                rem.startsWith("ɚ") -> "ơ" to 1
                rem.startsWith("i") -> "i" to 1
                rem.startsWith("ɪ") || rem.startsWith("ᵻ") -> "i" to 1
                rem.startsWith("ɛ") || rem.startsWith("e") -> "e" to 1
                rem.startsWith("æ") -> "e" to 1
                rem.startsWith("ɑ") || rem.startsWith("a") -> "a" to 1
                rem.startsWith("ɔ") || rem.startsWith("o") -> "o" to 1
                rem.startsWith("ʌ") || rem.startsWith("ə") || rem.startsWith("ɜ") || rem.startsWith("ɐ") -> "ơ" to 1
                rem.startsWith("u") || rem.startsWith("ʊ") -> "u" to 1
                else -> null
            }

            if (vowelMatch != null) {
                if (hasVowel) flushCurrent()
                cur.append(vowelMatch.first)
                hasVowel = true
                i += vowelMatch.second
                continue
            }

            // Consonants (onset vs coda)
            val consMatch: Pair<String, Int> = when {
                rem.startsWith("tʃ") -> (if (hasVowel) "ch" else "ch") to 2
                rem.startsWith("dʒ") -> (if (hasVowel) "t" else "gi") to 2
                rem.startsWith("ʃ") -> (if (hasVowel) "t" else "s") to 1
                rem.startsWith("ʒ") -> (if (hasVowel) "t" else "gi") to 1
                rem.startsWith("θ") -> (if (hasVowel) "t" else "th") to 1
                rem.startsWith("ð") -> (if (hasVowel) "t" else "đ") to 1
                rem.startsWith("ŋ") -> "ng" to 1
                rem.startsWith("ɡ") || rem.startsWith("g") -> (if (hasVowel) "c" else "g") to 1
                rem.startsWith("k") -> (if (hasVowel) "c" else "c") to 1
                rem.startsWith("p") -> "p" to 1
                rem.startsWith("b") -> (if (hasVowel) "p" else "b") to 1
                rem.startsWith("t") -> "t" to 1
                rem.startsWith("d") -> (if (hasVowel) "t" else "đ") to 1
                rem.startsWith("f") -> (if (hasVowel) "p" else "ph") to 1
                rem.startsWith("v") -> (if (hasVowel) "p" else "v") to 1
                rem.startsWith("s") -> (if (hasVowel) "t" else "x") to 1
                rem.startsWith("z") -> (if (hasVowel) "t" else "d") to 1
                rem.startsWith("h") -> (if (hasVowel) "" else "h") to 1
                rem.startsWith("m") -> "m" to 1
                rem.startsWith("n") -> "n" to 1
                rem.startsWith("l") -> (if (hasVowel) "n" else "l") to 1
                rem.startsWith("ɹ") || rem.startsWith("r") -> (if (hasVowel) "" else "r") to 1
                rem.startsWith("w") -> (if (hasVowel) "" else "qu") to 1
                rem.startsWith("j") -> (if (hasVowel) "" else "d") to 1
                else -> "" to 1
            }

            if (hasVowel) {
                // Check if another vowel follows right after this consonant -> start new syllable
                val nextStart = i + consMatch.second
                val nextIsVowel = nextStart < n && isIpaVowelStart(chunk, nextStart)
                if (nextIsVowel) {
                    flushCurrent()
                    // Re-evaluate as onset
                    continue
                } else {
                    // Coda consonant: append valid Vietnamese coda & close syllable
                    val coda = consMatch.first
                    if (coda in setOf("m", "n", "ng", "p", "t", "c", "ch")) {
                        // Avoid invalid coda after diphthongs ending in i/y/o/u/a
                        val curStr = cur.toString()
                        val endsWithGlide = curStr.endsWith("ây") || curStr.endsWith("ai") ||
                            curStr.endsWith("oi") || curStr.endsWith("âu") || curStr.endsWith("ao") ||
                            curStr.endsWith("ia") || curStr.endsWith("ua")
                        if (!endsWithGlide) {
                            cur.append(coda)
                        }
                    }
                    flushCurrent()
                }
            } else {
                // Onset consonant: avoid invalid Vietnamese consonant clusters (only keep the lead consonant)
                if (cur.isEmpty()) {
                    cur.append(consMatch.first)
                }
            }
            i += consMatch.second
        }

        if (cur.isNotEmpty() && hasVowel) {
            flushCurrent()
        }
        return result
    }

    private fun isIpaVowelStart(s: String, idx: Int): Boolean {
        val ch = s[idx]
        return ch in setOf('a', 'e', 'i', 'o', 'u', 'æ', 'ɑ', 'ɔ', 'ə', 'ɚ', 'ɛ', 'ɜ', 'ɪ', 'ʊ', 'ʌ', 'ɐ', 'ᵻ')
    }

    // -------------------------------------------------------------------------
    // Constants & Lookup Tables
    // -------------------------------------------------------------------------

    private val VOWELS = setOf('a', 'e', 'i', 'o', 'u')

    // Exact IPA characters present in `app/src/main/assets/vieneu_turbo/tokenizer.json`
    private val VALID_VIENEU_IPA_CHARS = setOf(
        'a', 'b', 'c', 'd', 'e', 'f', 'h', 'i', 'j', 'k', 'l', 'm', 'n', 'o',
        'p', 's', 't', 'u', 'v', 'w', 'x', 'y', 'z',
        'æ', 'ð', 'ŋ', 'ɐ', 'ɑ', 'ɔ', 'ɗ', 'ə', 'ɚ', 'ɛ', 'ɜ', 'ɡ', 'ɣ',
        'ɪ', 'ɲ', 'ɹ', 'ɾ', 'ʃ', 'ʊ', 'ʌ', 'ʒ', 'ˈ', 'ˌ', 'ː', '̪',
        'θ', 'ᵻ', 'ʔ', '̩', '̃', 'ʲ', 'ɬ', 'r'
    )

    private val EN_LETTER_IPA = mapOf(
        'A' to "eɪ", 'B' to "bi", 'C' to "si", 'D' to "di", 'E' to "i",
        'F' to "ɛf", 'G' to "dʒi", 'H' to "eɪtʃ", 'I' to "aɪ", 'J' to "dʒeɪ",
        'K' to "keɪ", 'L' to "ɛl", 'M' to "ɛm", 'N' to "ɛn", 'O' to "oʊ",
        'P' to "pi", 'Q' to "kju", 'R' to "ɑɹ", 'S' to "ɛs", 'T' to "ti",
        'U' to "ju", 'V' to "vi", 'W' to "dʌbəlju", 'X' to "ɛks", 'Y' to "waɪ",
        'Z' to "zi"
    )

    // Curated English acronyms spelled letter-by-letter (aligned with sea-g2p ACRONYMS_SPELL_EN)
    internal val SPELL_EN_ACRONYMS = setOf(
        "AI", "IT", "US", "UK", "ID", "IP", "PC", "TV", "CD", "DVD", "CI",
        "USB", "GPS", "SUV", "CEO", "CFO", "CTO", "GDP", "FBI", "CIA", "NBA",
        "DJ", "IQ", "EQ", "MV", "EP", "SEO", "AM", "PM", "NY", "HP",
        "MIT", "UCLA", "NYU", "USC", "RMIT", "NUS", "NTU", "ANU", "LSE",
        "UN", "IMF", "WB", "ADB", "OECD", "UNDP", "UNHCR", "ILO", "IAEA",
        "IBM", "BMW", "LG", "MSI", "AMD", "TSMC", "VW", "GM",
        "BBC", "CNN", "HBO", "MTV", "ESPN", "NFL", "MLB", "UFC", "PSG",
        "HSBC", "ANZ", "UOB", "DBS", "KFC",
        "API", "SDK", "CPU", "GPU", "SSD", "HDD", "OS", "SSL", "HTTP", "HTTPS",
        "HTML", "CSS", "SQL", "XML", "DNS", "LAN", "HDMI", "UI", "UX", "QR", "NFC",
        "VR", "AR", "GPT", "LLM", "OCR", "SMS", "MMS", "CMS", "CRM", "ERP",
        "KPI", "OKR", "IPO", "NDA", "MOU", "SME", "CV", "MBA", "ROE",
        "USD", "EUR", "GBP", "JPY", "CNY", "PDF", "URL", "VPN", "TTS", "ASR",
        "ATM", "CNC", "PCR", "LCD", "RGB", "IPS", "VGA", "FPS", "FTP",
        "MRI", "ECG", "EEG", "ICU", "BMI", "IVF", "HPV", "CPI", "FDI", "ODA",
        "FTA", "ETF", "ROA", "EPS", "AQI", "CTR", "ROAS", "ML", "DB", "RTX",
        "LSTM", "RNN", "NLP", "TPU", "SLM", "WER", "CER", "VAE", "LGBT",
        "OEM", "ODM", "SOP", "VIP", "DNA", "OK"
    )

    private val ARPABET_TO_IPA = mapOf(
        "AA" to "ɑ", "AE" to "æ", "AH" to "ʌ", "AO" to "ɔ", "AW" to "aʊ", "AY" to "aɪ",
        "B" to "b", "CH" to "tʃ", "D" to "d", "DH" to "ð", "EH" to "ɛ", "ER" to "ɜɹ",
        "EY" to "eɪ", "F" to "f", "G" to "ɡ", "HH" to "h", "IH" to "ɪ", "IY" to "i",
        "JH" to "dʒ", "K" to "k", "L" to "l", "M" to "m", "N" to "n", "NG" to "ŋ",
        "OW" to "oʊ", "OY" to "ɔɪ", "P" to "p", "R" to "ɹ", "S" to "s", "SH" to "ʃ",
        "T" to "t", "TH" to "θ", "UH" to "ʊ", "UW" to "u", "V" to "v", "W" to "w",
        "Y" to "j", "Z" to "z", "ZH" to "ʒ"
    )
}
