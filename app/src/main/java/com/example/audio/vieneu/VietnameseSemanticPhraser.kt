package com.example.audio.vieneu

import com.example.audio.TtsWordHighlightTracker
import com.example.pipeline.VietnameseCompoundDictionary
import java.text.Normalizer
import java.util.Locale
import kotlin.math.abs

// ==================== PHẦN 5: GIỌNG ĐỌC OFFLINE VIENEU-TTS (Engine ONNX, bảng âm vị G2P, trình phát & highlight) ====================

/**
 * 3 cấp độ ngắt nghỉ theo nhịp kể chuyện tiếng Việt tự nhiên khi ghép luồng PCM:
 * - [PHRASE_BREATH] (Cấp 3): Ngắt lấy hơi nhẹ giữa cụm dài > 12 từ không có dấu phẩy (`140 ms`).
 * - [CLAUSE_PAUSE] (Cấp 2): Ngắt vế tại dấu phẩy `,`, gạch ngang `—`/`–`, ngoặc đơn/ngoặc kép (`280 ms`).
 * - [SENTENCE_END] (Cấp 1): Kết thúc câu `. ! ? … : ;` hoặc chuyển lượt thoại (`550 ms`).
 * - [PARAGRAPH_END] (Cấp 1 - Chuyển đoạn): Kết thúc đoạn văn trước khi sang đoạn mới (`680 ms`).
 */
enum class PhrasePauseTier(val pauseMs: Int) {
    PHRASE_BREATH(65),
    CLAUSE_PAUSE(260),
    SENTENCE_END(550),
    PARAGRAPH_END(680);

    val needsInternalPitchDropComma: Boolean
        get() = this == CLAUSE_PAUSE

    val isContinuationClause: Boolean
        get() = this == PHRASE_BREATH || this == CLAUSE_PAUSE
}

/**
 * Một cụm ngữ nghĩa tiếng Việt đã được ánh xạ sẵn chỉ số từ gốc (`startWordIndex..endWordIndex`)
 * trên đoạn văn hiển thị TRƯỚC KHI tách chuỗi hay chèn khoảng lặng PCM.
 */
data class SemanticPhraseChunk(
    val sentenceIndex: Int,
    val sentenceDisplayText: String,
    val displayText: String,
    val startWordIndex: Int,
    val endWordIndex: Int,
    val startCharInParagraph: Int,
    val endCharInParagraph: Int,
    val wordSpans: List<TtsWordHighlightTracker.WordSpan>,
    val pauseTier: PhrasePauseTier
) {
    val wordCount: Int
        get() = wordSpans.size

    val pauseAfterMs: Int
        get() = pauseTier.pauseMs
}

/**
 * Kết quả phân tách hoàn chỉnh một đoạn văn gốc thành danh sách câu Cấp 1 (dùng cho từ điển
 * "Sửa cách đọc" với cửa sổ đệm RAM 1–2 câu) và danh sách cụm ngữ nghĩa 3 cấp ánh xạ chính xác
 * tới từng từ gốc (`WordSpan`) để đồng bộ vệt sáng ở PHẦN 2.
 */
data class ParagraphSemanticPlan(
    val fullParagraphText: String,
    val paragraphWordSpans: List<TtsWordHighlightTracker.WordSpan>,
    val sentenceTexts: List<String>,
    val phrases: List<SemanticPhraseChunk>
)

/**
 * Bộ tách "Cụm ngữ nghĩa tiếng Việt" (Vietnamese Semantic Phrasing & Breath Pauses):
 * - Tuyệt đối KHÔNG cắt chuỗi theo số ký tự cố định.
 * - Tuyệt đối KHÔNG cắt ngang từ ghép tiếng Việt (bảo vệ qua [VietnameseCompoundDictionary] 2–3 âm tiết
 *   và bộ lọc ngữ pháp hư từ / định ngữ / phó từ).
 * - Tách theo 3 cấp độ tự nhiên:
 *   1. Cấp 1 (Ranh giới câu): `.`, `!`, `?`, `…`, `:`, `;`, `\n` (bảo vệ số thập phân `3.14` và viết tắt `Mr.`, `TP.HCM`).
 *   2. Cấp 2 (Ranh giới vế câu): `,`, gạch ngang `—`/`–`, ngoặc đơn `(...)`, ngoặc kép `"..."`/`“...”`.
 *   3. Cấp 3 (Vế dài > 12 từ không dấu phẩy): tự động tìm điểm ngắt hơi NGAY TRƯỚC từ nối / giới từ
 *      chuyển ý tiếng Việt (`nhưng`, `tuy nhiên`, `bởi vì`, `vì vậy`, `cho nên`, `nếu`, `khi`,
 *      `sau khi`, `trước khi`, `trong lúc`, `để`, `mà`, `rằng`, `thì`, `còn`, `đồng thời`,
 *      `ngay lập tức`), giữ trọn cụm danh từ / động từ có nghĩa (5–12 từ/cụm).
 * - Hỗ trợ mồi dấu phẩy `,` nội bộ CHỈ trên chuỗi TTS gửi vào VieNeu-TTS để hạ giọng mềm mại cuối vế
 *   mà KHÔNG làm thay đổi văn bản hiển thị trên trang sách.
 */
object VietnameseSemanticPhraser {

    const val MAX_COMMA_LESS_CLAUSE_WORDS = 18
    const val HARD_MAX_COMMA_LESS_CLAUSE_WORDS = 26
    const val MIN_SEMANTIC_PHRASE_WORDS = 6
    const val TARGET_PHRASE_WORDS = 12

    // Cửa sổ cụm ngắn gọn dành RIÊNG cho câu dài chứa 2 từ "sách" / "cách" để giữ ngữ cảnh đọc sắc nét
    // (không ảnh hưởng tới các câu khác).
    private const val PRECISION_SACH_CACH_MAX_WORDS = 12
    private const val PRECISION_SACH_CACH_HARD_MAX_WORDS = 16
    private const val PRECISION_SACH_CACH_TARGET_WORDS = 9
    private val PRECISION_SACH_CACH_WORDS = setOf("sách", "cách")
    private val SACH_CACH_LOCKED_BIGRAMS = setOf(
        "cuốn sách", "quyển sách", "trang sách", "tủ sách", "kệ sách", "giá sách",
        "đọc sách", "mở sách", "gấp sách", "nhà sách", "hiệu sách", "sách vở",
        "sách báo", "sách cũ", "sách mới", "sách hay", "sách giáo", "bìa sách",
        "một cách", "bằng cách", "tìm cách", "tìm mọi", "theo cách", "đủ cách",
        "cách đây", "cách thức", "cách làm", "cách đọc", "cách nói", "cách nhìn",
        "cách sống", "cách nghĩ", "cách dùng", "cách giải", "khoảng cách", "phong cách",
        "tính cách", "tư cách", "nhân cách", "phẩm cách", "quy cách", "ngăn cách", "xa cách"
    )

    private val TERMINAL_OR_PAUSE_PUNCT = setOf('.', '!', '?', '…', ';', ':', ',')
    private val CLOSING_WRAP_CHARS = setOf('"', '”', '’', '\'', '»', ')', ']', '}')
    private val OPENING_WRAP_CHARS = setOf('"', '“', '‘', '\'', '«', '(', '[', '{')
    private val TIER1_PUNCT = setOf('.', '!', '?', '…', ':', ';')
    private val TIER2_DASHES = setOf('—', '–', '―')

    private val PROTECTED_ABBREVIATIONS = setOf(
        "mr", "mrs", "ms", "dr", "prof", "st", "no", "vs", "etc",
        "tp", "ts", "ths", "pgs", "gs", "bs", "ks", "cn", "tr"
    )

    // Cụm từ nối / trạng ngữ chuyển ý nhiều âm tiết: khớp trọn cụm, ưu tiên ngắt NGAY TRƯỚC cụm
    private val MULTI_WORD_CONNECTORS: List<List<String>> = listOf(
        listOf("ngay", "lập", "tức"),
        listOf("bên", "cạnh", "đó"),
        listOf("rồi", "sau", "đó"),
        listOf("có", "vẻ", "như"),
        listOf("tuy", "nhiên"),
        listOf("bởi", "vì"),
        listOf("vì", "vậy"),
        listOf("vì", "thế"),
        listOf("cho", "nên"),
        listOf("thế", "nhưng"),
        listOf("nhưng", "mà"),
        listOf("mặc", "dù"),
        listOf("cho", "dù"),
        listOf("dẫu", "cho"),
        listOf("sau", "khi"),
        listOf("sau", "đó"),
        listOf("trước", "khi"),
        listOf("trong", "lúc"),
        listOf("trong", "khi"),
        listOf("khi", "đó"),
        listOf("lúc", "này"),
        listOf("đồng", "thời"),
        listOf("ngoài", "ra"),
        listOf("hơn", "nữa"),
        listOf("trái", "lại"),
        listOf("ngược", "lại"),
        listOf("thế", "là"),
        listOf("vậy", "là"),
        listOf("dường", "như")
    )

    // Từ nối / liên từ 1 âm tiết ưu tiên ngắt hơi ngay phía trước
    private val SINGLE_WORD_CONNECTORS = setOf(
        "nhưng", "nếu", "khi", "để", "mà", "rằng", "thì", "còn", "rồi", "nên", "tuy", "dù"
    )

    // Giới từ mở đầu cụm trạng ngữ dài (chỉ thưởng nhẹ nếu vế trước đã đủ dài và sạch)
    private val CLAUSE_OPENER_PREPOSITIONS = setOf(
        "trong", "trên", "dưới", "tại", "giữa", "bên", "ngoài", "theo", "bằng"
    )

    // Cụm đại từ / danh từ chỉ người / loại từ: TUYỆT ĐỐI không tách rời với định ngữ đứng ngay sau
    // (VD: "cô bé", "cậu bé", "chị ấy", "anh ta", "cô gái", "đứa trẻ", "ông lão", "người đó")
    private val PERSON_CLASSIFIER_HEADS = setOf(
        "cô", "anh", "chị", "em", "ông", "bà", "cậu", "chú", "bác", "dì", "mợ", "thím",
        "cháu", "con", "đứa", "thằng", "gã", "hắn", "nàng", "chàng", "lão", "tiểu", "đại",
        "sư", "vị", "kẻ", "người", "tên", "bọn", "đám", "lũ", "chàng", "thiếu", "thanh",
        "nữ", "nam", "công", "hoàng", "vương", "thái", "tiên", "đạo", "thị", "a"
    )

    private val PERSON_MODIFIER_TAILS = setOf(
        "bé", "gái", "trai", "nhỏ", "lớn", "trẻ", "già", "lão", "cụ", "nương", "tử", "nhân",
        "sinh", "hiệp", "đồng", "nhi", "ấy", "này", "đó", "kia", "ta", "nọ", "đây", "đấy",
        "mình", "huynh", "đệ", "tỷ", "tỉ", "muội", "ca", "thư", "gia", "niên", "nữ", "tỳ",
        "hoàn", "trưởng", "bối", "phụ", "mẫu", "quân", "chúa", "hậu", "phi", "đàn", "bạn"
    )

    // Chuỗi phó từ / thì / thể / phủ định / tình thái gắn chặt với động từ đứng ngay sau
    // (VD: "cũng đã làm", "vẫn đang đi", "không thể tin", "vừa mới đến", "chưa từng thấy")
    private val AUXILIARY_AND_ADVERB_CHAIN = setOf(
        "cũng", "vẫn", "đều", "chỉ", "cứ", "lại", "còn", "mới", "vừa", "vốn", "luôn",
        "liền", "bỗng", "chợt", "không", "chẳng", "chả", "chưa", "đừng", "chớ", "hãy",
        "phải", "cần", "nên", "muốn", "định", "toan", "dám", "thể", "có", "đã", "đang",
        "sẽ", "từng", "được", "bị", "sắp", "rất", "quá", "hơi", "khá", "càng", "thật",
        "cực", "vô", "siêu", "hoàn", "toàn", "hết", "thường", "đột", "nhanh", "khẽ", "vội"
    )

    // Giới từ / lượng từ / từ sở hữu / loại từ bắt buộc gắn với danh từ liền sau
    // (VD: "trong những việc", "của cô bé", "một chiếc áo", "với ánh mắt")
    private val PREPOSITION_AND_DETERMINER_HEADS = setOf(
        "một", "hai", "ba", "bốn", "năm", "sáu", "bảy", "tám", "chín", "mười", "trăm", "nghìn", "ngàn", "vạn", "triệu",
        "những", "các", "mỗi", "mọi", "cả", "toàn", "vài", "nhiều", "ít", "mấy", "chút", "bất", "hàng",
        "cái", "con", "chiếc", "bức", "tấm", "quyển", "cuốn", "ngôi", "tòa", "ngọn", "cánh", "đôi", "mảnh", "giọt",
        "sự", "việc", "cuộc", "nỗi", "niềm", "trận", "cơn", "luồng", "tiếng", "ánh", "bóng", "vẻ", "nét",
        "của", "cho", "với", "về", "từ", "trong", "ngoài", "trên", "dưới", "giữa", "bên", "tại", "ở",
        "bằng", "theo", "như", "bởi", "do", "vì", "tuy", "dù", "lúc", "và", "hoặc", "hay", "là",
        "nhưng", "nếu", "khi", "để", "mà", "rằng", "thì", "ngay", "sau", "trước", "đồng", "tới", "đến", "sang"
    )

    // Từ định vị / bổ ngữ bám chặt từ đứng trước: tuyệt đối không để rơi mở đầu cụm phải
    private val NON_LEADING_WORDS = setOf(
        "này", "đó", "ấy", "kia", "đây", "đấy", "nọ", "nào", "đâu", "sao", "gì",
        "bé", "gái", "trai", "lắm", "quá", "nữa", "thêm", "luôn", "nhé", "nhỉ", "chứ", "ạ", "à", "ơi", "vậy", "thế",
        "ra", "vào", "lên", "xuống", "đi", "lại", "qua", "xong", "mất", "được", "hơn", "nhất", "lên", "nhau"
    )

    /**
     * Phân tách đoạn văn gốc thành kế hoạch ngữ nghĩa 3 cấp, gắn sẵn chỉ số từ gốc
     * (`startWordIndex..endWordIndex`) từ [TtsWordHighlightTracker.extractWordSpans].
     */
    fun planParagraph(
        fullParagraphText: String,
        startCharOffset: Int = 0
    ): ParagraphSemanticPlan {
        if (fullParagraphText.isBlank()) {
            return ParagraphSemanticPlan(fullParagraphText, emptyList(), emptyList(), emptyList())
        }

        val allWords = TtsWordHighlightTracker.extractWordSpans(fullParagraphText)
        if (allWords.isEmpty()) {
            return ParagraphSemanticPlan(fullParagraphText, emptyList(), emptyList(), emptyList())
        }

        val safeCharOffset = startCharOffset.coerceIn(0, fullParagraphText.length)
        val firstWordIdx = if (safeCharOffset <= 0) {
            0
        } else {
            allWords.indexOfFirst { it.endInParagraph > safeCharOffset }
                .takeIf { it >= 0 } ?: 0
        }

        val lowerWords = Array(allWords.size) { idx ->
            normalizeLookupWord(allWords[idx].text)
        }

        // Bước 1: Tách Cấp 1 (ranh giới câu: . ! ? … : ; \n) trên chỉ số từ gốc
        val sentenceRanges = splitTier1Sentences(
            text = fullParagraphText,
            words = allWords,
            lowerWords = lowerWords,
            fromWordIdx = firstWordIdx,
            toWordIdx = allWords.lastIndex
        )

        val sentenceTexts = ArrayList<String>(sentenceRanges.size)
        val allPhrases = ArrayList<SemanticPhraseChunk>(sentenceRanges.size * 2)

        sentenceRanges.forEachIndexed { sentIdx, sentRange ->
            val sentCharRange = expandCharBoundsForSlice(
                text = fullParagraphText,
                words = allWords,
                startWordIdx = sentRange.first,
                endWordIdx = sentRange.last,
                includeTrailingPunct = true
            )
            val sentDisplay = fullParagraphText.substring(sentCharRange.first, sentCharRange.last).trim()
            sentenceTexts.add(sentDisplay)

            val isLastSentenceOfPara = sentIdx == sentenceRanges.lastIndex

            // Bước 2: Tách Cấp 2 (ranh giới vế câu: , — – ngoặc đơn, ngoặc kép)
            val tier2Clauses = splitTier2Clauses(
                text = fullParagraphText,
                words = allWords,
                startWordIdx = sentRange.first,
                endWordIdx = sentRange.last
            )

            // Bước 3: Với mỗi vế dài > 12 từ không có dấu phẩy, tách Cấp 3 trước từ nối/giới từ chuyển ý
            tier2Clauses.forEachIndexed { clauseIdx, clauseRange ->
                val isLastClauseOfSentence = clauseIdx == tier2Clauses.lastIndex
                val tier3Phrases = splitTier3LongClause(
                    words = allWords,
                    lowerWords = lowerWords,
                    startWordIdx = clauseRange.first,
                    endWordIdx = clauseRange.last
                )

                tier3Phrases.forEachIndexed { subIdx, phraseRange ->
                    val isLastSubOfClause = subIdx == tier3Phrases.lastIndex
                    val pauseTier = when {
                        isLastSubOfClause && isLastClauseOfSentence && isLastSentenceOfPara ->
                            PhrasePauseTier.PARAGRAPH_END
                        isLastSubOfClause && isLastClauseOfSentence ->
                            PhrasePauseTier.SENTENCE_END
                        isLastSubOfClause ->
                            PhrasePauseTier.CLAUSE_PAUSE
                        else ->
                            PhrasePauseTier.PHRASE_BREATH
                    }

                    val charBounds = expandCharBoundsForSlice(
                        text = fullParagraphText,
                        words = allWords,
                        startWordIdx = phraseRange.first,
                        endWordIdx = phraseRange.last,
                        includeTrailingPunct = isLastSubOfClause
                    )
                    val phraseDisplay = fullParagraphText
                        .substring(charBounds.first, charBounds.last)
                        .trim()
                    if (phraseDisplay.isNotEmpty()) {
                        allPhrases.add(
                            SemanticPhraseChunk(
                                sentenceIndex = sentIdx,
                                sentenceDisplayText = sentDisplay,
                                displayText = phraseDisplay,
                                startWordIndex = phraseRange.first,
                                endWordIndex = phraseRange.last,
                                startCharInParagraph = charBounds.first,
                                endCharInParagraph = charBounds.last,
                                wordSpans = allWords.subList(phraseRange.first, phraseRange.last + 1),
                                pauseTier = pauseTier
                            )
                        )
                    }
                }
            }
        }

        return ParagraphSemanticPlan(
            fullParagraphText = fullParagraphText,
            paragraphWordSpans = allWords,
            sentenceTexts = sentenceTexts,
            phrases = allPhrases
        )
    }

    /**
     * Mồi dấu phẩy `,` nội bộ CHỈ cho chuỗi đầu vào TTS (tuyệt đối không sửa chữ hiển thị)
     * đối với cụm Cấp 2 và Cấp 3 khi cụm chưa kết thúc bằng dấu kết câu/ngắt nghỉ `.!?…;:,`,
     * giúp VieNeu-TTS tự nhiên hạ giọng nhẹ cuối cụm thay vì cụt ngang.
     */
    fun applyInternalPitchDropHintForTts(
        normalizedTtsText: String,
        pauseTier: PhrasePauseTier
    ): String {
        val trimmed = normalizedTtsText.trim()
        if (trimmed.isEmpty()) return ""
        if (!pauseTier.isContinuationClause) return trimmed

        // Bỏ dấu chấm cưỡng bức nếu normalizer từng gắn vào vế giữa câu không có dấu kết câu gốc
        val withoutForcedPeriod = if (trimmed.endsWith('.') && !trimmed.endsWith("...")) {
            trimmed.dropLast(1).trimEnd()
        } else {
            trimmed
        }
        if (withoutForcedPeriod.isEmpty()) return trimmed

        // Chỉ mồi dấu phẩy `,` cho ranh giới vế câu Cấp 2 thật (dấu phẩy/gạch ngang gốc).
        // Tuyệt đối KHÔNG nhét dấu phẩy giả vào điểm lấy hơi mềm Cấp 3 (PHRASE_BREATH) để tránh tụt ngữ điệu vô lý.
        if (!pauseTier.needsInternalPitchDropComma) return withoutForcedPeriod

        val lastSignificant = withoutForcedPeriod.trimEnd { it in CLOSING_WRAP_CHARS }.lastOrNull()
        return if (lastSignificant != null && lastSignificant in TERMINAL_OR_PAUSE_PUNCT) {
            withoutForcedPeriod
        } else {
            "$withoutForcedPeriod,"
        }
    }

    /**
     * Chuẩn bị chuỗi đầu vào TTS cho VieNeu-TTS từ một [SemanticPhraseChunk]:
     * 1. Giữ nguyên kết quả "Sửa cách đọc" (truyền qua [spokenBeforeNormalize]).
     * 2. Chuẩn hóa văn bản bằng [VieNeuTextNormalizer.normalize] với cờ `continuationClause` theo cấp ngắt.
     * 3. Chỉ gắn mồi dấu phẩy `,` nội bộ cho Cấp 2 (vế có dấu ngắt thật), giữ liền ngữ điệu cho Cấp 3.
     */
    fun buildVieNeuTtsInput(
        spokenBeforeNormalize: String,
        pauseTier: PhrasePauseTier,
        context: android.content.Context? = null
    ): String {
        val raw = spokenBeforeNormalize.trim()
        if (raw.isEmpty()) return ""

        val isContinuation = pauseTier.isContinuationClause
        val preHinted = if (pauseTier.needsInternalPitchDropComma) {
            val lastSig = raw.trimEnd { it in CLOSING_WRAP_CHARS }.lastOrNull()
            if (lastSig != null && lastSig in TERMINAL_OR_PAUSE_PUNCT) raw else "$raw,"
        } else {
            raw
        }

        val normalized = VieNeuTextNormalizer.normalize(
            rawText = preHinted,
            context = context,
            continuationClause = isContinuation
        )
        return applyInternalPitchDropHintForTts(normalized, pauseTier)
    }

    // -------------------------------------------------------------------------
    // Cấp 1: Tách ranh giới câu (. ! ? … : ; \n) bảo vệ số thập phân & viết tắt
    // -------------------------------------------------------------------------

    private fun splitTier1Sentences(
        text: String,
        words: List<TtsWordHighlightTracker.WordSpan>,
        lowerWords: Array<String>,
        fromWordIdx: Int,
        toWordIdx: Int
    ): List<IntRange> {
        if (fromWordIdx > toWordIdx) return emptyList()
        val result = ArrayList<IntRange>()
        var segStart = fromWordIdx

        for (i in fromWordIdx until toWordIdx) {
            val leftWord = words[i]
            val rightWord = words[i + 1]
            val gap = text.substring(leftWord.endInParagraph, rightWord.startInParagraph)

            if (isTier1Boundary(gap, leftWord, rightWord, lowerWords[i])) {
                result.add(segStart..i)
                segStart = i + 1
            }
        }
        result.add(segStart..toWordIdx)
        return result
    }

    private fun isTier1Boundary(
        gap: String,
        leftWord: TtsWordHighlightTracker.WordSpan,
        rightWord: TtsWordHighlightTracker.WordSpan,
        leftLower: String
    ): Boolean {
        if (gap.contains('\n') || gap.contains('\r')) return true

        // Kiểm tra xem có dấu ngắt Cấp 1 (. ! ? … : ;) trong khoảng giữa 2 từ không
        val puncIdx = gap.indexOfFirst { it in TIER1_PUNCT }
        if (puncIdx < 0) return false

        val puncChar = gap[puncIdx]
        if (puncChar == '.') {
            // Bảo vệ số thập phân hoặc hàng nghìn (ví dụ 3.14, 10.000) khi không có khoảng trắng
            if (puncIdx == 0 && gap.length == 1 &&
                leftWord.text.lastOrNull()?.isDigit() == true &&
                rightWord.text.firstOrNull()?.isDigit() == true
            ) {
                return false
            }
            // Bảo vệ viết tắt có dấu chấm: Mr., Dr., TP.HCM, TS., No., J.K.
            val isSinglePeriod = !gap.contains("..")
            if (isSinglePeriod) {
                if (leftLower in PROTECTED_ABBREVIATIONS) return false
                // Tên viết tắt 1 chữ in hoa như J.K. / A.B.
                if (leftWord.text.length == 1 && leftWord.text[0].isUpperCase() &&
                    rightWord.text.firstOrNull()?.isUpperCase() == true
                ) {
                    return false
                }
            }
        }

        // Bảo vệ giờ kiểu 14:30 (dấu ':' kẹp giữa 2 số không khoảng trắng)
        if (puncChar == ':' && puncIdx == 0 && gap.length == 1 &&
            leftWord.text.lastOrNull()?.isDigit() == true &&
            rightWord.text.firstOrNull()?.isDigit() == true
        ) {
            return false
        }

        return true
    }

    // -------------------------------------------------------------------------
    // Cấp 2: Tách ranh giới vế câu (, — – ngoặc đơn, ngoặc kép)
    // -------------------------------------------------------------------------

    private fun splitTier2Clauses(
        text: String,
        words: List<TtsWordHighlightTracker.WordSpan>,
        startWordIdx: Int,
        endWordIdx: Int
    ): List<IntRange> {
        val totalWords = endWordIdx - startWordIdx + 1
        if (totalWords <= MIN_SEMANTIC_PHRASE_WORDS) {
            return listOf(startWordIdx..endWordIdx)
        }

        val rawClauses = ArrayList<IntRange>()
        var segStart = startWordIdx

        for (i in startWordIdx until endWordIdx) {
            val leftWord = words[i]
            val rightWord = words[i + 1]
            val gap = text.substring(leftWord.endInParagraph, rightWord.startInParagraph)

            if (isTier2Boundary(gap, leftWord, rightWord)) {
                rawClauses.add(segStart..i)
                segStart = i + 1
            }
        }
        rawClauses.add(segStart..endWordIdx)

        if (rawClauses.size <= 1) return rawClauses

        // Gộp các mảnh Cấp 2 quá vụn (1–3 từ như "Vâng," hay "Tuy nhiên,") vào vế kế bên
        // nếu tổng độ dài vẫn <= MAX_COMMA_LESS_CLAUSE_WORDS để dấu phẩy gốc phát huy ngữ điệu tự nhiên.
        val merged = ArrayList<IntRange>(rawClauses.size)
        var idx = 0
        while (idx < rawClauses.size) {
            var current = rawClauses[idx]
            while (current.count() < 3 && idx + 1 < rawClauses.size) {
                val next = rawClauses[idx + 1]
                if (current.count() + next.count() <= MAX_COMMA_LESS_CLAUSE_WORDS) {
                    current = current.first..next.last
                    idx++
                } else {
                    break
                }
            }
            if (current.count() < 3 && merged.isNotEmpty() &&
                merged.last().count() + current.count() <= MAX_COMMA_LESS_CLAUSE_WORDS
            ) {
                merged[merged.lastIndex] = merged.last().first..current.last
            } else {
                merged.add(current)
            }
            idx++
        }
        return merged
    }

    private fun isTier2Boundary(
        gap: String,
        leftWord: TtsWordHighlightTracker.WordSpan,
        rightWord: TtsWordHighlightTracker.WordSpan
    ): Boolean {
        if (gap.isEmpty()) return false

        // Dấu phẩy ',' (nhưng bỏ qua số thập phân kiểu 3,14 hoặc 1,000 dính liền chữ số)
        val commaIdx = gap.indexOf(',')
        if (commaIdx >= 0) {
            val isNumericComma = commaIdx == 0 && gap.length == 1 &&
                leftWord.text.lastOrNull()?.isDigit() == true &&
                rightWord.text.firstOrNull()?.isDigit() == true
            if (!isNumericComma) return true
        }

        // Gạch ngang em-dash / en-dash (—, –, ―) hoặc dấu gạch nối có khoảng trắng 2 bên (" - ")
        if (gap.any { it in TIER2_DASHES }) return true
        if (gap.contains(" - ") || gap.startsWith("- ") || gap.endsWith(" -")) return true

        // Ngoặc đơn (...)
        if (gap.contains('(') || gap.contains(')')) return true

        // Không tách cứng dấu ngoặc kép cho cụm từ nhấn mạnh ngắn nằm giữa câu (ví dụ: cảnh giới "Kim Đan").
        // Các câu thoại trong ngoặc kép đã có dấu hai chấm / phẩy hoặc được tách riêng ở tầng phân vai thoại.
        return false
    }

    // -------------------------------------------------------------------------
    // Cấp 3: Tách vế dài > 18 từ không dấu phẩy trước từ nối / giới từ chuyển ý
    //        (Khóa cứng cụm danh từ chỉ người, chuỗi phó từ–động từ, cụm giới từ)
    // -------------------------------------------------------------------------

    private data class Tier3SplitCandidate(
        val splitIndex: Int,
        val score: Int
    )

    private fun splitTier3LongClause(
        words: List<TtsWordHighlightTracker.WordSpan>,
        lowerWords: Array<String>,
        startWordIdx: Int,
        endWordIdx: Int
    ): List<IntRange> {
        val total = endWordIdx - startWordIdx + 1
        val hasPrecisionSachOrCach = rangeContainsPrecisionSachOrCach(lowerWords, startWordIdx, endWordIdx)
        val effectiveMaxWords = if (hasPrecisionSachOrCach) {
            PRECISION_SACH_CACH_MAX_WORDS
        } else {
            MAX_COMMA_LESS_CLAUSE_WORDS
        }
        val effectiveHardMaxWords = if (hasPrecisionSachOrCach) {
            PRECISION_SACH_CACH_HARD_MAX_WORDS
        } else {
            HARD_MAX_COMMA_LESS_CLAUSE_WORDS
        }
        val effectiveTargetWords = if (hasPrecisionSachOrCach) {
            PRECISION_SACH_CACH_TARGET_WORDS
        } else {
            TARGET_PHRASE_WORDS
        }

        if (total <= effectiveMaxWords) {
            return listOf(startWordIdx..endWordIdx)
        }

        val result = ArrayList<IntRange>()
        var cursor = startWordIdx

        while (cursor <= endWordIdx) {
            val remaining = endWordIdx - cursor + 1
            if (remaining <= effectiveMaxWords) {
                result.add(cursor..endWordIdx)
                break
            }

            val candidate = findBestTier3SplitCandidate(
                lowerWords = lowerWords,
                startWordIdx = cursor,
                endWordIdx = endWordIdx,
                maxClauseWords = effectiveMaxWords,
                targetClauseWords = effectiveTargetWords
            )

            // Nếu vế dài vừa phải nhưng KHÔNG có điểm ngắt ngữ pháp thực sự sạch (điểm thấp),
            // giữ liền mạch thay vì bẻ gãy giữa cụm danh từ / phó từ–động từ.
            if (remaining <= effectiveHardMaxWords && candidate.score < 120) {
                result.add(cursor..endWordIdx)
                break
            }

            // An toàn tuyệt đối: đảm bảo tiến tịnh tiến ít nhất 1 từ
            val safeSplit = candidate.splitIndex.coerceIn(cursor + 1, endWordIdx)
            result.add(cursor until safeSplit)
            cursor = safeSplit
        }

        return result
    }

    private fun rangeContainsPrecisionSachOrCach(
        lowerWords: Array<String>,
        startWordIdx: Int,
        endWordIdx: Int
    ): Boolean {
        for (i in startWordIdx..endWordIdx) {
            if (lowerWords[i] in PRECISION_SACH_CACH_WORDS) return true
        }
        return false
    }

    /**
     * Tìm vị trí tách [splitIdx] tối ưu trong vế dài không dấu phẩy:
     * 1. Ưu tiên tuyệt đối tách NGAY TRƯỚC từ nối / mệnh đề phụ (`tuy nhiên`, `bởi vì`, `sau khi`,
     *    `trong lúc`, `nhưng`, `nếu`, `khi`, `để`, `mà`, `rằng`, `thì`, `còn`, `rồi`...).
     * 2. KHÓA CỨNG (phạt -3200 đến -4700):
     *    - Không cắt giữa cụm chỉ người + định ngữ (`cô | bé`, `chị | ấy`, `anh | ta`, `đứa | trẻ`).
     *    - Không cắt giữa chuỗi phó từ / thì / thể + động từ (`cũng | đã`, `đã | làm`, `vẫn | đang`, `không | thể`).
     *    - Không cắt sau giới từ / sở hữu / lượng từ (`của | cô bé`, `trong | những việc`, `một | người`).
     *    - Không cắt ngang từ ghép tiếng Việt 2–3 âm tiết trong [VietnameseCompoundDictionary].
     */
    private fun findBestTier3SplitCandidate(
        lowerWords: Array<String>,
        startWordIdx: Int,
        endWordIdx: Int,
        maxClauseWords: Int = MAX_COMMA_LESS_CLAUSE_WORDS,
        targetClauseWords: Int = TARGET_PHRASE_WORDS
    ): Tier3SplitCandidate {
        val remaining = endWordIdx - startWordIdx + 1
        val desiredLeftLen = if (remaining <= maxClauseWords * 2) {
            ((remaining + 1) / 2).coerceIn(MIN_SEMANTIC_PHRASE_WORDS, maxClauseWords)
        } else {
            targetClauseWords
        }

        val minLeftLen = MIN_SEMANTIC_PHRASE_WORDS
        val maxLeftLen = minOf(maxClauseWords, remaining - 4).coerceAtLeast(minLeftLen)

        val minSplit = (startWordIdx + minLeftLen).coerceAtMost(endWordIdx)
        val maxSplit = (startWordIdx + maxLeftLen).coerceAtMost(endWordIdx)
        if (minSplit >= maxSplit) return Tier3SplitCandidate(minSplit, Int.MIN_VALUE)

        var bestSplit = (startWordIdx + desiredLeftLen).coerceIn(minSplit, maxSplit)
        var bestScore = Int.MIN_VALUE

        for (split in minSplit..maxSplit) {
            val leftLen = split - startWordIdx
            val rightRemaining = endWordIdx - split + 1
            val leftWord = lowerWords[split - 1]
            val rightWord = lowerWords[split]

            // Điểm cơ sở: ưu tiên độ dài cân bằng tự nhiên trong khung từ cho phép
            var score = -abs(leftLen - desiredLeftLen) * 10

            // Tránh để lại đuôi quá cụt (< 6 từ) ở cuối vế
            if (rightRemaining in 1 until MIN_SEMANTIC_PHRASE_WORDS) {
                score -= (MIN_SEMANTIC_PHRASE_WORDS - rightRemaining) * 95
            }

            val leftIsHardLocked = leftWord in AUXILIARY_AND_ADVERB_CHAIN ||
                leftWord in PREPOSITION_AND_DETERMINER_HEADS ||
                leftWord.all { it.isDigit() }

            // 1. Kiểm tra cắt NGAY TRƯỚC từ nối / giới từ chuyển ý
            val multiConnectorLen = matchMultiWordConnectorAt(lowerWords, split, endWordIdx)
            val cutsInsideConnector = isCuttingInsideMultiWordConnector(lowerWords, split, startWordIdx, endWordIdx)
            if (multiConnectorLen > 0 && !leftIsHardLocked) {
                score += 720
            } else if (rightWord in SINGLE_WORD_CONNECTORS && !cutsInsideConnector && !leftIsHardLocked) {
                score += 480
            } else if (rightWord in CLAUSE_OPENER_PREPOSITIONS && !leftIsHardLocked && leftLen >= 7 && rightRemaining >= 6) {
                score += 190
            }

            // 2. Tuyệt đối không cắt giữa cụm từ nối nhiều âm tiết
            if (cutsInsideConnector) {
                score -= 3600
            }

            // 3. KHÓA CỨNG cụm chỉ người / loại từ + định ngữ ("cô | bé", "chị | ấy", "anh | ta", "đứa | trẻ")
            if (leftWord in PERSON_CLASSIFIER_HEADS && rightWord in PERSON_MODIFIER_TAILS) {
                score -= 4200
            } else if (leftWord in PERSON_CLASSIFIER_HEADS && split == startWordIdx + 1) {
                score -= 2400
            }

            // 4. KHÓA CỨNG chuỗi phó từ / thì / thể + động từ ("cũng | đã làm", "vẫn | đang đi", "không | thể")
            if (leftWord in AUXILIARY_AND_ADVERB_CHAIN) {
                score -= 3200
                if (rightWord in AUXILIARY_AND_ADVERB_CHAIN) {
                    score -= 1500
                }
            }

            // 5. KHÓA CỨNG giới từ / sở hữu / lượng từ + danh từ liền sau ("của | cô bé", "trong | những việc")
            if (leftWord in PREPOSITION_AND_DETERMINER_HEADS || leftWord.all { it.isDigit() }) {
                score -= 3200
            }

            // 6. KHÓA CỨNG từ định vị / bổ ngữ bám chặt từ đứng trước ("... | ấy", "... | bé", "... | xong")
            if (rightWord in NON_LEADING_WORDS) {
                score -= 2200
            }

            // 7. Tuyệt đối không cắt ngang cụm cố định chứa "sách" / "cách" hoặc từ ghép tiếng Việt 2–3 âm tiết
            if (leftWord.isNotEmpty() && rightWord.isNotEmpty()) {
                val bigram = "$leftWord $rightWord"
                if (bigram in SACH_CACH_LOCKED_BIGRAMS) {
                    score -= 3600
                }
                val bigramWeight = VietnameseCompoundDictionary.getCompoundWeight(bigram)
                if (bigramWeight > 0) {
                    score -= 2600 + bigramWeight * 8
                }
                if (split - 2 >= startWordIdx && lowerWords[split - 2].isNotEmpty()) {
                    val triLeft = VietnameseCompoundDictionary.getCompoundWeight(
                        "${lowerWords[split - 2]} $leftWord $rightWord"
                    )
                    if (triLeft > 0) score -= 2400 + triLeft * 6
                }
                if (split + 1 <= endWordIdx && lowerWords[split + 1].isNotEmpty()) {
                    val triRight = VietnameseCompoundDictionary.getCompoundWeight(
                        "$leftWord $rightWord ${lowerWords[split + 1]}"
                    )
                    if (triRight > 0) score -= 2400 + triRight * 6
                }
            }

            if (score > bestScore) {
                bestScore = score
                bestSplit = split
            }
        }

        return Tier3SplitCandidate(bestSplit, bestScore)
    }

    private fun matchMultiWordConnectorAt(
        lowerWords: Array<String>,
        index: Int,
        endWordIdx: Int
    ): Int {
        for (connector in MULTI_WORD_CONNECTORS) {
            val len = connector.size
            if (index + len - 1 > endWordIdx) continue
            var matched = true
            for (k in 0 until len) {
                if (lowerWords[index + k] != connector[k]) {
                    matched = false
                    break
                }
            }
            if (matched) return len
        }
        return 0
    }

    private fun isCuttingInsideMultiWordConnector(
        lowerWords: Array<String>,
        splitIdx: Int,
        startWordIdx: Int,
        endWordIdx: Int
    ): Boolean {
        for (connector in MULTI_WORD_CONNECTORS) {
            val len = connector.size
            for (offset in 1 until len) {
                val candidateStart = splitIdx - offset
                val candidateEnd = candidateStart + len - 1
                if (candidateStart < startWordIdx || candidateEnd > endWordIdx) continue
                var matched = true
                for (k in 0 until len) {
                    if (lowerWords[candidateStart + k] != connector[k]) {
                        matched = false
                        break
                    }
                }
                if (matched) return true
            }
        }
        return false
    }

    // -------------------------------------------------------------------------
    // Helpers: Mở rộng biên ký tự tự nhiên & chuẩn hóa từ tra cứu
    // -------------------------------------------------------------------------

    private fun expandCharBoundsForSlice(
        text: String,
        words: List<TtsWordHighlightTracker.WordSpan>,
        startWordIdx: Int,
        endWordIdx: Int,
        includeTrailingPunct: Boolean
    ): IntRange {
        var startChar = words[startWordIdx].startInParagraph
        var endChar = words[endWordIdx].endInParagraph

        // Giữ dấu mở ngoặc đứng ngay sát trước từ đầu tiên của cụm (nếu có)
        val prevWordEnd = if (startWordIdx > 0) words[startWordIdx - 1].endInParagraph else 0
        while (startChar > prevWordEnd && text[startChar - 1] in OPENING_WRAP_CHARS) {
            startChar--
        }

        // Giữ dấu câu & dấu đóng ngoặc đứng ngay sát sau từ cuối cùng của cụm
        if (includeTrailingPunct) {
            val nextWordStart = if (endWordIdx + 1 < words.size) {
                words[endWordIdx + 1].startInParagraph
            } else {
                text.length
            }
            while (endChar < nextWordStart) {
                val ch = text[endChar]
                if (ch in TERMINAL_OR_PAUSE_PUNCT || ch in CLOSING_WRAP_CHARS) {
                    endChar++
                } else {
                    break
                }
            }
        }
        return startChar..endChar
    }

    private fun normalizeLookupWord(rawWord: String): String {
        return Normalizer.normalize(rawWord, Normalizer.Form.NFC)
            .lowercase(Locale.ROOT)
            .trim { !it.isLetterOrDigit() }
    }
}
