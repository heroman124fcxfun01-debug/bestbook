package com.example.audio.vieneu

import android.content.Context
import android.util.Log
import com.example.audio.BilingualContextDetector
import com.example.audio.DetectedLanguage
import com.example.audio.EnglishIpaLexicon
import java.text.Normalizer
import java.util.Locale

// ==================== PHẦN 5: GIỌNG ĐỌC OFFLINE VIENEU-TTS (Engine ONNX, bảng âm vị G2P, trình phát & highlight) ====================

/**
 * Pure-Kotlin Vietnamese + Standard US English IPA Grapheme-to-Phoneme (G2P) converter
 * matching the exact 81-symbol `config.json` vocabulary of VieNeu-TTS v3 Nano
 * (`sea-g2p` / eSpeak-ng Northern Vietnamese IPA + `eng_us.txt` General American IPA).
 *
 * Verified tone markers in `config.json` vocab:
 * - Ngang (level): unmarked `""`
 * - Huyền (grave): `"2"` (e.g. `là` -> `lˌaː2`, `nghìn` -> `ŋˈi2n`)
 * - Sắc (acute): `"ɜ"` (U+025C, e.g. `giá` -> `zˈaːɜ`, `bốn` -> `bˈoɜn`, `hết` -> `hˈeɜt`)
 * - Hỏi (hook): `"4"` (e.g. `điểm` -> `ɗˈiɛ4m`, `phẩy` -> `fˈəɪ4`)
 * - Ngã (tilde): `"5"` (e.g. `hãy` -> `hˈa5j`, `mũ` -> `mˈu5`)
 * - Nặng (dot below): `"6"` (e.g. `một` -> `mˌo6t̪`, `dịch` -> `zˈi6c`, `thật` -> `tˈə6t̪`)
 *
 * Final stop codas strictly separated in `config.json` (matching official `pnnbao97/sea-g2p`):
 * - `-ch` (after a, ê, i: `cách`, `sạch`, `thích`) -> palatal `"c"` (id 17), never `"k"`
 * - `-t` (`hắt`, `thật`, `mất`, `hết`, `một`) -> dental `"t̪"` (ids 31 + 63, matching `sea-g2p` `mˈo6t̪` / `ˈɛɜt̪`), never `"k"` or bare `"t"`
 * - `-c` (`lúc`, `học`, `bác`, `hắc`) -> velar `"k"` (id 24)
 */
object VieNeuPhonemizer {

    const val LOG_TAG = "VieNeuG2P"
    const val DIAGNOSTIC_SAMPLE_TEXT = "Cách sạch thật ra lúc âm thanh"

    data class PhonemeVocabAudit(
        val inputText: String,
        val phonemes: String,
        val tokenBreakdown: String,
        val tokenIds: LongArray,
        val unknownSymbols: List<String>
    ) {
        val isAllValid: Boolean get() = unknownSymbols.isEmpty()
    }

    private val EMOTION_TAG_REGEX = Regex("<\\|emotion_([1-9])\\|>")

    private val DEFAULT_EMOTION_TAGS = mapOf(
        "<|emotion_1|>" to "①",
        "<|emotion_2|>" to "②",
        "<|emotion_3|>" to "③",
        "<|emotion_4|>" to "④",
        "<|emotion_5|>" to "⑤",
        "<|emotion_6|>" to "⑥",
        "<|emotion_7|>" to "⑦",
        "<|emotion_8|>" to "⑧",
        "<|emotion_9|>" to "⑨"
    )

    private val ALLOWED_PUNCT = setOf('!', ',', '.', '?', '-')

    // Khóa âm vị chuẩn Bắc Bộ (khớp tuyệt đối dữ liệu huấn luyện VieNeu-TTS v3 Turbo)
    // CHỈ riêng cho 2 từ "sách" và "cách" để không bao giờ bị mất trọng âm chính hoặc nhận nhầm ngôn ngữ.
    private val PRECISION_SACH_CACH_IPA: Map<String, String> = mapOf(
        "sách" to "sˈɛɜc",
        "cách" to "kˈɛɜc"
    )

    private val PRECISION_SACH_CACH_TOKEN_SPLIT = Regex("[^\\p{L}\\p{N}]+")

    /**
     * Quét chính xác ở mức nguyên từ (sau chuẩn hóa NFC, không phân biệt hoa/thường)
     * xem đoạn văn có chứa riêng 1 trong 2 từ mục tiêu `"sách"` hoặc `"cách"` hay không.
     * Tuyệt đối KHÔNG khớp nhầm sang các từ khác như `"sạch"`, `"khách"`, `"tách"`, `"anh"`, `"động"`.
     */
    fun containsPrecisionSachOrCach(text: String): Boolean {
        if (text.isBlank()) return false
        val nfcLower = Normalizer.normalize(text, Normalizer.Form.NFC).lowercase(Locale.ROOT)
        if (!nfcLower.contains("sách") && !nfcLower.contains("cách")) return false
        val tokens = PRECISION_SACH_CACH_TOKEN_SPLIT.split(nfcLower)
        for (tok in tokens) {
            if (tok in PRECISION_SACH_CACH_IPA) return true
        }
        return false
    }

    // -------------------------------------------------------------------------
    // Public API
    // -------------------------------------------------------------------------

    /**
     * Preloads `eng_us.txt` and Vietnamese/English bilingual lexicons from assets
     * (or `filesDir/vieneu_nano_models/eng_us.txt` if present).
     */
    fun ensureLoaded(context: Context? = null) {
        BilingualContextDetector.ensureLoaded(context)
    }

    /**
     * Converts normalized Vietnamese/bilingual text into an IPA phoneme string
     * ready for VieNeu-TTS v3 Nano encoding.
     *
     * Automatically disambiguates Vietnamese vs. English tokens in context using
     * [BilingualContextDetector], and synthesizes standard General American English IPA
     * from `eng_us.txt` via [EnglishIpaLexicon].
     */
    fun phonemize(
        normalizedText: String,
        emotionTags: Map<String, String> = DEFAULT_EMOTION_TAGS,
        context: Context? = null,
        vocab: Map<String, Int>? = null
    ): String {
        if (normalizedText.isBlank()) return ""

        // Luôn chuẩn hóa toàn bộ văn bản đầu vào sang Unicode dựng sẵn NFC trước khi chuyển âm vị G2P
        val nfcInput = Normalizer.normalize(normalizedText, Normalizer.Form.NFC)

        // Đồng bộ danh sách dấu câu hợp lệ trực tiếp từ bảng vocab của config.json (nếu có)
        val allowedPunctFromVocab: Set<Char> = if (vocab != null) {
            buildSet {
                for (k in vocab.keys) {
                    if (k.length == 1) {
                        val c = k[0]
                        if (c in ALLOWED_PUNCT) add(c)
                    }
                }
            }.ifEmpty { ALLOWED_PUNCT }
        } else {
            ALLOWED_PUNCT
        }

        // Preserve native Turbo `<|emotion_k|>` tokens when `emotionTags` is empty;
        // only rewrite when an explicit tag map is supplied.
        val withEmotions = if (emotionTags.isEmpty()) {
            nfcInput
        } else {
            EMOTION_TAG_REGEX.replace(nfcInput) { m ->
                val tag = m.value
                val mapped = emotionTags[tag] ?: DEFAULT_EMOTION_TAGS[tag] ?: ""
                if (mapped.isNotEmpty() && (vocab == null || mapped in vocab)) " $mapped " else " "
            }
        }

        val bilingualTokens = BilingualContextDetector.analyzeTokens(withEmotions, context)
        if (bilingualTokens.isEmpty()) return ""

        // Xác định vị trí ngắt nhịp tự nhiên giữa cụm trạng ngữ bối cảnh đầu câu
        // (ví dụ: "Ngoài đồi | gió đang trở lạnh", "Trong nhà | đèn đã tắt") và cụm Chủ ngữ + Vị ngữ
        // khi câu gốc không có dấu phẩy. Tuyệt đối KHÔNG chèn phẩy tại các từ nối (và, thì, mà, nên...).
        val implicitCommaAfterIndices = if (',' in allowedPunctFromVocab) {
            computeFrontedAdjunctPauseIndices(bilingualTokens)
        } else {
            emptySet()
        }

        val out = StringBuilder(bilingualTokens.size * 6)
        bilingualTokens.forEachIndexed { idx, tok ->
            when {
                tok.isEmotionTag -> {
                    if (vocab == null || tok.text in vocab) {
                        if (out.isNotEmpty() && out.last() != ' ') out.append(' ')
                        out.append(tok.text)
                    }
                }
                !tok.isWord -> {
                    for (ch in tok.text) {
                        val mapped = when (ch) {
                            ';', ':' -> ','
                            '–', '—' -> '-'
                            else -> ch
                        }
                        if (mapped in allowedPunctFromVocab) {
                            out.append(mapped)
                        }
                    }
                }
                tok.language == DetectedLanguage.EN -> {
                    val precisionIpa = PRECISION_SACH_CACH_IPA[
                        Normalizer.normalize(tok.text, Normalizer.Form.NFC).lowercase(Locale.ROOT).trim('\'')
                    ]
                    val ipa = precisionIpa ?: EnglishIpaLexicon.phonemizeEnglishWord(tok.text, context)
                    if (ipa.isNotEmpty()) {
                        if (out.isNotEmpty() && out.last() != ' ') out.append(' ')
                        out.append(ipa)
                    }
                }
                else -> {
                    val precisionIpa = PRECISION_SACH_CACH_IPA[
                        Normalizer.normalize(tok.text, Normalizer.Form.NFC).lowercase(Locale.ROOT).trim('\'')
                    ]
                    val ipa = precisionIpa ?: phonemizeVietnameseWordOrFallback(tok.text, context)
                    if (ipa.isNotEmpty()) {
                        if (out.isNotEmpty() && out.last() != ' ') out.append(' ')
                        out.append(ipa)
                        if (idx in implicitCommaAfterIndices) {
                            out.append(',')
                        }
                    }
                }
            }
        }
        val rawPhonemes = out.toString().trim()
        if (vocab == null) return rawPhonemes

        // Lọc chặt chỉ giữ các ký tự âm vị có mặt trong vocab của config.json để không bao giờ phát sinh token lạ
        val filtered = StringBuilder(rawPhonemes.length)
        for (ch in rawPhonemes) {
            if (ch.toString() in vocab) {
                filtered.append(ch)
            }
        }
        return filtered.toString().replace(Regex("\\s+"), " ").trim()
    }

    /**
     * Encodes an IPA phoneme string into token IDs `[bos, ..., eos]`
     * strictly using `config.json`'s vocab map and special token IDs (`bos_id`, `eos_id`).
     */
    fun encodeToIds(
        phonemes: String,
        vocab: Map<String, Int>,
        bosId: Int = vocab["<bos>"] ?: 1,
        eosId: Int = vocab["<eos>"] ?: 2
    ): LongArray {
        val ids = ArrayList<Long>(phonemes.length + 2)
        ids.add(bosId.toLong())
        for (ch in phonemes) {
            val key = ch.toString()
            val id = vocab[key]
            if (id != null) {
                ids.add(id.toLong())
            }
        }
        ids.add(eosId.toLong())
        return ids.toLongArray()
    }

    /**
     * Audits a Vietnamese/bilingual text against `config.json`'s phoneme vocab and logs
     * the exact phoneme string, per-symbol vocab IDs, and unknown-symbol count to Logcat.
     */
    fun auditAndLogSample(
        sampleText: String = DIAGNOSTIC_SAMPLE_TEXT,
        vocab: Map<String, Int>,
        emotionTags: Map<String, String> = DEFAULT_EMOTION_TAGS,
        context: Context? = null,
        bosId: Int = vocab["<bos>"] ?: 1,
        eosId: Int = vocab["<eos>"] ?: 2
    ): PhonemeVocabAudit {
        val phonemes = phonemize(sampleText, emotionTags, context, vocab = vocab)
        val ids = ArrayList<Long>(phonemes.length + 2)
        val unknown = mutableListOf<String>()
        val breakdown = StringBuilder(phonemes.length * 6)
        ids.add(bosId.toLong())
        for (ch in phonemes) {
            val key = ch.toString()
            val id = vocab[key]
            if (breakdown.isNotEmpty()) breakdown.append(' ')
            if (id != null) {
                ids.add(id.toLong())
                val display = if (ch == ' ') "<sp>" else key
                breakdown.append(display).append(':').append(id)
            } else {
                unknown.add(key)
                breakdown.append(key).append(":UNK(U+")
                    .append(ch.code.toString(16).uppercase(Locale.ROOT).padStart(4, '0'))
                    .append(')')
            }
        }
        ids.add(eosId.toLong())

        val audit = PhonemeVocabAudit(
            inputText = sampleText,
            phonemes = phonemes,
            tokenBreakdown = breakdown.toString(),
            tokenIds = ids.toLongArray(),
            unknownSymbols = unknown
        )

        runCatching {
            Log.i(LOG_TAG, "G2P Sample Input   : \"$sampleText\"")
            Log.i(LOG_TAG, "G2P Phoneme String : \"$phonemes\"")
            Log.i(LOG_TAG, "G2P Vocab Mapping  : [${audit.tokenBreakdown}]")
            if (unknown.isEmpty()) {
                Log.i(LOG_TAG, "G2P Vocab Check    : OK (all ${phonemes.length} symbols exist in config.json, unk=0)")
            } else {
                Log.w(LOG_TAG, "G2P Vocab Check    : FOUND ${unknown.size} UNKNOWN symbols: $unknown")
            }
        }
        return audit
    }

    // -------------------------------------------------------------------------
    // Word Dispatch: Vietnamese vs Standard US English (`eng_us.txt`)
    // -------------------------------------------------------------------------

    internal fun phonemizeWord(rawWord: String, context: Context? = null): String {
        val trimmed = rawWord.trim().trim('\'')
        if (trimmed.isEmpty()) return ""

        // 1. All-caps English initialisms (AI, API, CEO, PDF, SDK...)
        val isAllCaps = trimmed.length >= 2 && trimmed.all { !it.isLetter() || it.isUpperCase() }
        if (isAllCaps && trimmed.uppercase(Locale.ROOT) in EnglishIpaLexicon.SPELL_EN_ACRONYMS) {
            return EnglishIpaLexicon.phonemizeEnglishWord(trimmed, context)
        }

        val nfc = Normalizer.normalize(trimmed, Normalizer.Form.NFC)
            .lowercase(Locale.ROOT)
        if (nfc.isEmpty()) return ""

        // 2. Words containing Vietnamese diacritics always route to Vietnamese G2P
        if (hasVietnameseDiacritic(nfc)) {
            return phonemizeVietnameseWordOrFallback(trimmed, context)
        }

        // 3. Valid Vietnamese syllable when called standalone (preserves e.g. "ma" -> "mˈaː")
        phonemizeVietnameseSyllable(nfc)?.let { return it }

        // 4. Fallback to standard US English IPA (`eng_us.txt` + morphological + G2P)
        return EnglishIpaLexicon.phonemizeEnglishWord(trimmed, context)
    }

    private fun phonemizeVietnameseWordOrFallback(rawWord: String, context: Context? = null): String {
        val nfc = Normalizer.normalize(rawWord, Normalizer.Form.NFC)
            .lowercase(Locale.ROOT)
            .trim('\'')
        if (nfc.isEmpty()) return ""

        phonemizeVietnameseSyllable(nfc)?.let { return it }

        // Hyphenated compound that may consist of Vietnamese syllables (e.g. "tây-nguyên")
        if ('-' in nfc) {
            val parts = nfc.split('-').filter { it.isNotBlank() }
            if (parts.size >= 2) {
                val viParts = parts.map { phonemizeVietnameseSyllable(it) }
                if (viParts.all { it != null }) {
                    return viParts.filterNotNull().joinToString(" ")
                }
            }
        }

        // Fallback to standard US English IPA if the token is not a valid Vietnamese syllable
        return EnglishIpaLexicon.phonemizeEnglishWord(rawWord, context)
    }

    private fun hasVietnameseDiacritic(word: String): Boolean {
        for (ch in word) {
            if (ch == 'đ' || ch in BASE_TONE_MAP) return true
        }
        return false
    }

    // -------------------------------------------------------------------------
    // Northern Vietnamese Syllable G2P (sea-g2p / eSpeak-ng vi compatible)
    // -------------------------------------------------------------------------

    private data class StrippedTone(
        val baseVowel: String, // e.g. "a", "ă", "â", "e", "ê", "i", "o", "ô", "ơ", "u", "ư", "y"
        val toneCode: String   // "", "2", "ɜ", "4", "5", "6"
    )

    internal fun phonemizeVietnameseSyllable(rawWord: String): String? {
        if (rawWord.isEmpty()) return null
        val word = Normalizer.normalize(rawWord, Normalizer.Form.NFC).lowercase(Locale.ROOT)
        if (word.isEmpty()) return null

        // Step 1: Extract tone mark and strip tone from every vowel while preserving vowel quality (ă, â, ê, ô, ơ, ư)
        var tone = ""
        val stripped = StringBuilder(word.length)
        for (ch in word) {
            val info = BASE_TONE_MAP[ch]
            if (info != null) {
                if (info.toneCode.isNotEmpty()) tone = info.toneCode
                stripped.append(info.baseVowel)
            } else {
                stripped.append(ch)
            }
        }
        val plain = stripped.toString()

        // Must only contain valid Vietnamese alphabet letters
        for (ch in plain) {
            if (ch !in VALID_VI_LETTERS) return null
        }

        // Step 2: Parse Onset (Initial Consonant)
        var onsetIpa = ""
        var rest = plain
        var medialGlide = ""

        when {
            plain.startsWith("ngh") -> { onsetIpa = "ŋ"; rest = plain.substring(3) }
            plain.startsWith("ng") -> { onsetIpa = "ŋ"; rest = plain.substring(2) }
            plain.startsWith("nh") -> { onsetIpa = "ɲ"; rest = plain.substring(2) }
            plain.startsWith("ch") -> { onsetIpa = "tʃ"; rest = plain.substring(2) }
            plain.startsWith("tr") -> { onsetIpa = "tʃ"; rest = plain.substring(2) }
            plain.startsWith("kh") -> { onsetIpa = "x"; rest = plain.substring(2) }
            plain.startsWith("ph") -> { onsetIpa = "f"; rest = plain.substring(2) }
            plain.startsWith("th") -> { onsetIpa = "t"; rest = plain.substring(2) }
            plain.startsWith("gh") -> { onsetIpa = "ɣ"; rest = plain.substring(2) }
            plain.startsWith("qu") && plain.length > 2 -> {
                onsetIpa = "k"
                medialGlide = "w"
                rest = plain.substring(2)
            }
            plain.startsWith("gi") -> {
                onsetIpa = "z"
                val afterGi = plain.substring(2)
                rest = if (afterGi.isEmpty()) {
                    // "gi" / "gì" / "gỉ"
                    "i"
                } else if (afterGi[0] == 'ê') {
                    // "giếng", "giết" -> vowel nucleus is "iê"
                    "i$afterGi"
                } else if (isVowelChar(afterGi[0])) {
                    // "giá", "giao", "giường", "giữa" -> "gi" is pure onset /z/
                    afterGi
                } else {
                    // "gìn", "gỉn" -> "i" is the vowel nucleus
                    "i$afterGi"
                }
            }
            else -> {
                val c0 = plain[0]
                val singleOnset = SINGLE_ONSET_MAP[c0]
                if (singleOnset != null) {
                    onsetIpa = singleOnset
                    rest = plain.substring(1)
                }
            }
        }

        if (rest.isEmpty()) return null

        // Step 3: Parse Coda (Final Consonant)
        var codaIpa = ""
        var rhyme = rest
        when {
            rhyme.length >= 3 && rhyme.endsWith("ng") -> {
                codaIpa = "ŋ"
                rhyme = rhyme.dropLast(2)
            }
            rhyme.length >= 3 && rhyme.endsWith("nh") -> {
                codaIpa = "ɲ"
                rhyme = rhyme.dropLast(2)
            }
            rhyme.length >= 3 && rhyme.endsWith("ch") -> {
                codaIpa = "c"
                rhyme = rhyme.dropLast(2)
            }
            rhyme.length >= 2 && rhyme.last() in SINGLE_CODA_MAP -> {
                codaIpa = SINGLE_CODA_MAP.getValue(rhyme.last())
                rhyme = rhyme.dropLast(1)
            }
        }

        if (rhyme.isEmpty()) return null

        // Step 4: Medial labial glide (-o- before a/ă/e, -u- before â/ê/ơ/y/a/ă/e/i)
        if (medialGlide.isEmpty() && rhyme.length >= 2) {
            val first = rhyme[0]
            val second = rhyme[1]
            if (first == 'o' && second in setOf('a', 'ă', 'e')) {
                medialGlide = "w"
                rhyme = rhyme.substring(1)
            } else if (first == 'u' && second in setOf('â', 'ê', 'ơ', 'y', 'ă', 'e')) {
                medialGlide = "w"
                rhyme = rhyme.substring(1)
            } else if (first == 'u' && second == 'a' && codaIpa.isNotEmpty()) {
                medialGlide = "w"
                rhyme = rhyme.substring(1)
            } else if (first == 'u' && second == 'i' && rhyme.length > 2) {
                medialGlide = "w"
                rhyme = rhyme.substring(1)
            }
        }

        // Step 5: Map Vowel Nucleus + Final Off-glide (j / w)
        val (nucleusIpa, offGlide) = mapVietnameseRhyme(rhyme, codaIpa) ?: return null

        // Check if syllable has a valid vowel nucleus
        if (nucleusIpa.isEmpty()) return null

        // Assemble exact `sea-g2p` format:
        // onset + medialGlide + stress('ˈ' content / 'ˌ' function word) + nucleus + tone + offGlide + coda
        val stressMark = if (word in SECONDARY_STRESS_FUNCTION_WORDS) 'ˌ' else 'ˈ'
        return buildString {
            append(onsetIpa)
            append(medialGlide)
            append(stressMark)
            append(nucleusIpa)
            append(tone)
            append(offGlide)
            append(codaIpa)
        }
    }

    private fun mapVietnameseRhyme(rhyme: String, codaIpa: String): Pair<String, String>? {
        // Triphthongs (always open syllable, no consonant coda)
        if (codaIpa.isEmpty()) {
            when (rhyme) {
                "iêu", "yêu" -> return "iɛ" to "w"
                "ươi" -> return "yə" to "j"
                "ươu" -> return "yə" to "w"
                "uôi" -> return "uə" to "j"
                "oai" -> return "waː" to "j"
                "oay" -> return "wa" to "j"
                "oao" -> return "waː" to "w"
                "oeo" -> return "wɛ" to "w"
                "uyê" -> return "wiɛ" to ""
                "uya" -> return "wiɛ" to ""
                "uyu" -> return "wi" to "w"
            }
        }

        // Diphthongs with final consonant coda
        when (rhyme) {
            "iê", "yê" -> return "iɛ" to ""
            "ươ" -> return "yə" to ""
            "uô" -> return "uə" to ""
            "ia", "ya" -> if (codaIpa.isEmpty()) return "iɛ" to ""
            "ưa" -> if (codaIpa.isEmpty()) return "yə" to ""
            "ua" -> if (codaIpa.isEmpty()) return "uə" to ""
            "uy" -> return if (codaIpa.isEmpty()) "wi" to "" else "wi" to ""
        }

        // Diphthongs with vowel + glide (open syllable)
        if (codaIpa.isEmpty()) {
            when (rhyme) {
                "ai" -> return "aː" to "j"
                "ay" -> return "a" to "j"
                "ây" -> return "əɪ" to ""
                "ao" -> return "aː" to "w"
                "au" -> return "a" to "w"
                "âu" -> return "ə" to "w"
                "eo" -> return "ɛ" to "w"
                "êu" -> return "e" to "w"
                "iu" -> return "i" to "w"
                "oi" -> return "ɔ" to "j"
                "ôi" -> return "o" to "j"
                "ơi" -> return "əː" to "j"
                "ui" -> return "u" to "j"
                "ưi" -> return "y" to "j"
                "ưu" -> return "y" to "w"
                "yu" -> return "i" to "w"
                "oe" -> return "wɛ" to ""
                "oa" -> return "waː" to ""
            }
        }

        // Monophthongs
        if (rhyme.length == 1) {
            val ipa = when (rhyme[0]) {
                'a' -> when (codaIpa) {
                    // Exact `sea-g2p` / `espeak-ng -v vi` fronted /ɛ/ before palatal codas -nh (/ɲ/)
                    // and -ch (/c/) (e.g. "anh" -> ˈɛɲ, "thanh" -> tˈɛɲ, "sạch" -> sˈɛ6c,
                    // "sách" -> sˈɛɜc, "cách" -> kˈɛɜc), matching VieNeu-TTS v3 Turbo's trained distribution.
                    "ɲ", "c" -> "ɛ"
                    else -> "aː"
                }
                'ă' -> "a"
                'â' -> "ə"
                'e' -> "ɛ"
                'ê' -> "e"
                'i', 'y' -> "i"
                'o' -> "ɔ"
                'ô' -> "o"
                'ơ' -> "əː"
                // Rounded close-back /u/ preserved strictly before -c (/k/) and -ng (/ŋ/)
                // (e.g. "lúc" -> lˈuɜk, "chúc" -> tʃˈuɜk, "đúng" -> ɗˈuɜŋ).
                'u' -> "u"
                'ư' -> "y"
                else -> return null
            }
            return ipa to ""
        }

        // Handle "oo" (xoong, boong)
        if (rhyme == "oo") return "ɔː" to ""

        return null
    }

    private fun isVowelChar(ch: Char): Boolean {
        return ch in setOf('a', 'ă', 'â', 'e', 'ê', 'i', 'o', 'ô', 'ơ', 'u', 'ư', 'y')
    }

    // -------------------------------------------------------------------------
    // Tables
    // -------------------------------------------------------------------------

    private val VALID_VI_LETTERS = setOf(
        'a', 'ă', 'â', 'b', 'c', 'd', 'đ', 'e', 'ê', 'g', 'h', 'i', 'k', 'l',
        'm', 'n', 'o', 'ô', 'ơ', 'p', 'q', 'r', 's', 't', 'u', 'ư', 'v', 'x', 'y'
    )

    /**
     * Phát hiện cụm trạng ngữ địa điểm/thời gian đứng đầu vế không có dấu phẩy
     * trước cụm `<Chủ ngữ> + <phó từ vị ngữ: đang, đã, sẽ, vẫn, bỗng, chợt, liền, cứ>`
     * (ví dụ: `"Ngoài đồi gió đang trở lạnh"` -> ngắt nhẹ sau `"đồi"` thành `"Ngoài đồi, gió đang trở lạnh"`
     * thay vì đọc gộp `"Ngoài đồi gió | đang trở lạnh"`).
     *
     * Bảo vệ chặt các danh từ ghép 2 tiếng (`phòng khách`, `bờ sông`, `sân vườn`, `nhà bếp`...)
     * và không bao giờ chèn phẩy trước từ nối (`và`, `thì`, `mà`, `nên`, `nhưng`).
     */
    private fun computeFrontedAdjunctPauseIndices(
        tokens: List<com.example.audio.BilingualToken>
    ): Set<Int> {
        if (tokens.size < 4) return emptySet()
        val pauseAfter = mutableSetOf<Int>()

        // Duyệt từng vế độc lập ngăn cách bởi dấu câu sẵn có
        var i = 0
        while (i < tokens.size) {
            // Bỏ qua dấu câu / emotion tag ở đầu vế
            while (i < tokens.size && (!tokens[i].isWord || tokens[i].isEmotionTag)) {
                i++
            }
            if (i >= tokens.size) break

            val clauseWordIndices = ArrayList<Int>(16)
            val clauseLowerWords = ArrayList<String>(16)
            var j = i
            while (j < tokens.size) {
                val t = tokens[j]
                if (!t.isWord) {
                    if (t.text.any { it in setOf(',', '.', '!', '?', ';', ':', '-', '–', '—') }) {
                        break
                    }
                } else if (!t.isEmotionTag) {
                    clauseWordIndices.add(j)
                    clauseLowerWords.add(
                        Normalizer.normalize(t.text, Normalizer.Form.NFC).lowercase(Locale.ROOT)
                    )
                }
                j++
            }

            if (clauseLowerWords.size >= 4) {
                val w0 = clauseLowerWords[0]
                val w1 = clauseLowerWords[1]
                val firstPair = "$w0 $w1"

                // Trường hợp 1: Trạng ngữ thời gian 2 tiếng cố định ở đầu vế (Hôm nay, Đêm qua, Sáng sớm, Lúc đó...)
                if (firstPair in FRONTED_TEMPORAL_PHRASES) {
                    val aspectPos = findPredicateAspectMarker(clauseLowerWords, start = 3, maxEnd = 5)
                    if (aspectPos != -1 && clauseLowerWords[2] !in CONJUNCTION_BLOCKLIST) {
                        pauseAfter.add(clauseWordIndices[1])
                    }
                } else if (w0 in FRONTED_LOCATIVE_PREPOSITIONS && w1 !in PREDICATE_ASPECT_MARKERS) {
                    // Trường hợp 2: Giới từ không gian đầu vế (`ngoài`, `trong`, `trên`, `dưới`, `giữa`, `bên`, `quanh`, `dọc`, `phía`)
                    val nounPair = if (clauseLowerWords.size >= 3) "$w1 ${clauseLowerWords[2]}" else ""
                    val isTwoWordLocation = nounPair in TWO_WORD_LOCATIVE_COMPOUNDS ||
                        w1 in LOCATIVE_CLASSIFIER_WORDS

                    if (isTwoWordLocation) {
                        if (clauseLowerWords.size >= 5) {
                            // Ví dụ: "Trên bờ sông gió đang thổi" -> ngắt sau "sông" (index 2)
                            val aspectPos = findPredicateAspectMarker(clauseLowerWords, start = 4, maxEnd = 6)
                            if (aspectPos != -1 &&
                                clauseLowerWords[3] !in CONJUNCTION_BLOCKLIST &&
                                clauseLowerWords[3] !in PREDICATE_ASPECT_MARKERS
                            ) {
                                pauseAfter.add(clauseWordIndices[2])
                            }
                        }
                    } else {
                        // Ví dụ: "Ngoài đồi gió đang trở lạnh" -> ngắt sau "đồi" (index 1)
                        val aspectPos = findPredicateAspectMarker(clauseLowerWords, start = 3, maxEnd = 5)
                        if (aspectPos != -1 &&
                            clauseLowerWords[2] !in CONJUNCTION_BLOCKLIST &&
                            clauseLowerWords[2] !in PREDICATE_ASPECT_MARKERS
                        ) {
                            pauseAfter.add(clauseWordIndices[1])
                        }
                    }
                }
            }

            i = j + 1
        }
        return pauseAfter
    }

    private fun findPredicateAspectMarker(words: List<String>, start: Int, maxEnd: Int): Int {
        val endExclusive = minOf(words.size, maxEnd)
        for (idx in start until endExclusive) {
            if (words[idx] in PREDICATE_ASPECT_MARKERS) {
                return idx
            }
        }
        return -1
    }

    private val FRONTED_LOCATIVE_PREPOSITIONS = setOf(
        "ngoài", "trong", "trên", "dưới", "giữa", "bên", "quanh", "dọc", "phía", "cạnh"
    )

    private val FRONTED_TEMPORAL_PHRASES = setOf(
        "hôm nay", "hôm qua", "đêm qua", "đêm nay", "sáng nay", "sáng sớm",
        "chiều nay", "tối nay", "lúc này", "lúc đó", "bây giờ", "sau đó", "trước đây"
    )

    private val LOCATIVE_CLASSIFIER_WORDS = setOf(
        "khu", "con", "ngọn", "dãy", "cánh", "triền", "sườn", "mảnh", "khoảng", "góc", "bờ", "ven", "mép"
    )

    private val TWO_WORD_LOCATIVE_COMPOUNDS = setOf(
        "phòng khách", "phòng ngủ", "nhà bếp", "nhà cửa", "sân thượng", "sân vườn", "sân bay",
        "đường phố", "rừng núi", "đồi núi", "biển cả", "cửa sổ", "cửa chính", "cổng làng",
        "bờ sông", "bờ biển", "bờ hồ", "bãi biển", "bãi cỏ", "làng xóm", "hiên nhà", "mái nhà",
        "thung lũng", "cánh đồng", "triền đồi", "sườn đồi", "đỉnh núi", "chân núi", "mặt nước",
        "mặt đất", "bầu trời", "khung cửa", "hành lang", "lối đi", "con đường", "góc phố", "góc phòng"
    )

    private val PREDICATE_ASPECT_MARKERS = setOf(
        "đang", "đã", "sẽ", "vẫn", "bỗng", "chợt", "liền", "cứ", "bắt"
    )

    private val CONJUNCTION_BLOCKLIST = setOf(
        "và", "thì", "mà", "nên", "nhưng", "hay", "hoặc", "rồi", "vì", "nếu", "tuy"
    )

    // Vietnamese grammatical / function words that receive secondary stress `ˌ` in `sea-g2p`
    // (e.g. `là` -> `lˌaː2`, `từ` -> `t̪ˌy2`) so connected speech flows smoothly instead of
    // putting heavy primary stress `ˈ` on every single syllable.
    // Note: Content/checked words with rounded `/u/` before `-c`/`-ng` (such as `lúc`, `cùng`,
    // `chúng`, `xuống`) are intentionally excluded so their `/u/` stays primary-stressed and
    // never weakens toward `/ə/` or `/ʌ/`.
    private val SECONDARY_STRESS_FUNCTION_WORDS = setOf(
        "là", "của", "và", "từ", "trong", "ngoài", "giữa", "bên", "quanh", "cạnh", "dọc", "phía",
        "với", "cho", "để", "mà", "thì", "ở",
        "đã", "đang", "sẽ", "cũng", "nhưng", "hay", "hoặc", "vì", "nên", "rằng",
        "như", "về", "đến", "tới", "bằng", "theo", "này", "đó", "ấy", "kia",
        "một", "các", "những", "có", "được", "bị", "phải", "lại", "còn", "đều",
        "vẫn", "bởi", "tại", "vào", "ra", "lên", "qua", "rồi",
        "nữa", "khi", "sau", "trước", "trên", "dưới", "cả", "mọi", "nào",
        "đây", "đấy", "vậy", "thế", "nếu", "tuy", "do", "tôi", "ta", "mình",
        "hắn", "nó", "họ"
    )

    private val SINGLE_ONSET_MAP = mapOf(
        'b' to "b",
        'c' to "k",
        'd' to "z",
        'đ' to "ɗ",
        'g' to "ɣ",
        'h' to "h",
        'k' to "k",
        'l' to "l",
        'm' to "m",
        'n' to "n",
        'p' to "p",
        // Northern Vietnamese standard `espeak-ng -v vi` / `sea-g2p` onset: 'r' -> /z/
        // (`ʐ` is NOT in VieNeu v3 Turbo's `tokenizer.json` and previously fell back to untrained raw bytes,
        // causing mispronunciations like "rì rào" / "rò rào" -> "rii rào").
        'r' to "z",
        's' to "s",
        't' to "t̪",
        'v' to "v",
        'x' to "s"
    )

    // Strictly separate final stop codas using exact verified tokens in `config.json` & `pnnbao97/sea-g2p`:
    // - `-ch` -> palatal `"c"` (id 17, handled before single codas)
    // - `-t`  -> dental `"t̪"` (ids 31 + 63, matching `sea-g2p` `mˈo6t̪` & `ˈɛɜt̪`, preventing merger with `-c` /k/ as in "hắt" vs "hắc")
    // - `-c`  -> velar `"k"` (id 24)
    private val SINGLE_CODA_MAP = mapOf(
        'm' to "m",
        'n' to "n",
        'p' to "p",
        't' to "t̪",
        'c' to "k"
    )

    private val BASE_TONE_MAP: Map<Char, StrippedTone> = buildMap {
        fun addGroup(base: String, ngang: Char, huyen: Char, sac: Char, hoi: Char, nga: Char, nang: Char) {
            put(ngang, StrippedTone(base, ""))
            put(huyen, StrippedTone(base, "2"))
            put(sac, StrippedTone(base, "ɜ"))
            put(hoi, StrippedTone(base, "4"))
            put(nga, StrippedTone(base, "5"))
            put(nang, StrippedTone(base, "6"))
        }
        addGroup("a", 'a', 'à', 'á', 'ả', 'ã', 'ạ')
        addGroup("ă", 'ă', 'ằ', 'ắ', 'ẳ', 'ẵ', 'ặ')
        addGroup("â", 'â', 'ầ', 'ấ', 'ẩ', 'ẫ', 'ậ')
        addGroup("e", 'e', 'è', 'é', 'ẻ', 'ẽ', 'ẹ')
        addGroup("ê", 'ê', 'ề', 'ế', 'ể', 'ễ', 'ệ')
        addGroup("i", 'i', 'ì', 'í', 'ỉ', 'ĩ', 'ị')
        addGroup("o", 'o', 'ò', 'ó', 'ỏ', 'õ', 'ọ')
        addGroup("ô", 'ô', 'ồ', 'ố', 'ổ', 'ỗ', 'ộ')
        addGroup("ơ", 'ơ', 'ờ', 'ớ', 'ở', 'ỡ', 'ợ')
        addGroup("u", 'u', 'ù', 'ú', 'ủ', 'ũ', 'ụ')
        addGroup("ư", 'ư', 'ừ', 'ứ', 'ử', 'ữ', 'ự')
        addGroup("y", 'y', 'ỳ', 'ý', 'ỷ', 'ỹ', 'ỵ')
    }
}
