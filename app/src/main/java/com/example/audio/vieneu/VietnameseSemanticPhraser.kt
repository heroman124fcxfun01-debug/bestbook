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
    PHRASE_BREATH(140),
    CLAUSE_PAUSE(280),
    SENTENCE_END(550),
    PARAGRAPH_END(680);

    val needsInternalPitchDropComma: Boolean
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

    const val MAX_COMMA_LESS_CLAUSE_WORDS = 12
    const val MIN_SEMANTIC_PHRASE_WORDS = 5
    const val TARGET_PHRASE_WORDS = 9

    private val TERMINAL_OR_PAUSE_PUNCT = setOf('.', '!', '?', '…', ';', ':', ',')
    private val CLOSING_WRAP_CHARS = setOf('"', '”', '’', '\'', '»', ')', ']', '}')
    private val OPENING_WRAP_CHARS = setOf('"', '“', '‘', '\'', '«', '(', '[', '{')
    private val TIER1_PUNCT = setOf('.', '!', '?', '…', ':', ';')
    private val TIER2_DASHES = setOf('—', '–', '―')

    private val PROTECTED_ABBREVIATIONS = setOf(
        "mr", "mrs", "ms", "dr", "prof", "st", "no", "vs", "etc",
        "tp", "ts", "ths", "pgs", "gs", "bs", "ks", "cn", "tr"
    )

    // Cụm từ nối nhiều âm tiết: khớp trọn cụm, tuyệt đối không tách giữa cụm
    private val MULTI_WORD_CONNECTORS: List<List<String>> = listOf(
        listOf("ngay", "lập", "tức"),
        listOf("tuy", "nhiên"),
        listOf("bởi", "vì"),
        listOf("vì", "vậy"),
        listOf("cho", "nên"),
        listOf("sau", "khi"),
        listOf("trước", "khi"),
        listOf("trong", "lúc"),
        listOf("đồng", "thời")
    )

    // Từ nối / giới từ chuyển ý 1 âm tiết ưu tiên ngắt hơi ngay phía trước
    private val SINGLE_WORD_CONNECTORS = setOf(
        "nhưng", "nếu", "khi", "để", "mà", "rằng", "thì", "còn"
    )

    // Hư từ / lượng từ / giới từ phụ thuộc đứng trước cụm danh từ - động từ: không nên để rơi ở cuối cụm trái
    private val NON_TRAILING_WORDS = setOf(
        "một", "hai", "ba", "bốn", "năm", "sáu", "bảy", "tám", "chín", "mười", "trăm", "nghìn", "vạn", "triệu",
        "những", "các", "mỗi", "mọi", "cả", "toàn", "vài", "nhiều", "ít", "mấy", "chút", "bất",
        "cái", "con", "chiếc", "bức", "tấm", "người", "kẻ", "đứa", "sự", "việc", "cuộc", "nỗi", "niềm",
        "có", "không", "chưa", "chẳng", "đã", "đang", "sẽ", "vẫn", "cũng", "chỉ", "mới", "lại",
        "rất", "quá", "hơi", "khá", "càng", "thật", "vô", "cực", "siêu", "đều",
        "của", "cho", "với", "về", "từ", "trong", "ngoài", "trên", "dưới", "giữa", "bên", "tại", "ở",
        "bằng", "theo", "như", "bởi", "do", "vì", "tuy", "dù", "lúc", "nên", "và", "hoặc", "hay", "là",
        "nhưng", "nếu", "khi", "để", "mà", "rằng", "thì", "còn", "ngay", "sau", "trước", "đồng"
    )

    // Từ định vị / bổ ngữ bám chặt từ đứng trước: không nên để mở đầu cụm phải
    private val NON_LEADING_WORDS = setOf(
        "này", "đó", "ấy", "kia", "đây", "đấy", "nào", "đâu", "sao", "gì",
        "lắm", "quá", "nữa", "thêm", "luôn", "nhé", "nhỉ", "chứ", "ạ", "à", "ơi", "vậy", "thế",
        "ra", "vào", "lên", "xuống", "đi", "lại", "qua", "xong", "mất", "được", "hơn", "nhất"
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
        if (!pauseTier.needsInternalPitchDropComma) return trimmed

        // Bỏ dấu chấm cưỡng bức nếu normalizer từng gắn vào vế giữa câu không có dấu kết câu gốc
        val withoutForcedPeriod = if (trimmed.endsWith('.') && !trimmed.endsWith("...")) {
            trimmed.dropLast(1).trimEnd()
        } else {
            trimmed
        }
        if (withoutForcedPeriod.isEmpty()) return trimmed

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
     * 3. Gắn mồi dấu phẩy `,` nội bộ cho Cấp 2 / Cấp 3 nếu chưa có dấu ngắt nghỉ.
     */
    fun buildVieNeuTtsInput(
        spokenBeforeNormalize: String,
        pauseTier: PhrasePauseTier,
        context: android.content.Context? = null
    ): String {
        val raw = spokenBeforeNormalize.trim()
        if (raw.isEmpty()) return ""

        val isContinuation = pauseTier.needsInternalPitchDropComma
        // Nếu là cụm Cấp 2/3 chưa có dấu ngắt nghỉ ở cuối, gắn mồi phẩy nội bộ trước khi chuẩn hóa
        val preHinted = if (isContinuation) {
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

        // Gộp các mảnh Cấp 2 quá vụn (1–2 từ như "Vâng," hay "Tuy nhiên,") vào vế kế bên
        // nếu tổng độ dài vẫn <= MAX_COMMA_LESS_CLAUSE_WORDS (12 từ) để dấu phẩy gốc phát huy ngữ điệu
        // tự nhiên mà không tạo chunk 1 từ gây lỗi AR cho VieNeu-TTS.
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

        // Ngoặc kép ("...", “...”) khi chuyển vào hoặc thoát khỏi lời thoại/trích dẫn
        if (gap.contains('"') || gap.contains('“') || gap.contains('”')) return true

        return false
    }

    // -------------------------------------------------------------------------
    // Cấp 3: Tách vế dài > 12 từ không dấu phẩy trước từ nối / giới từ chuyển ý
    // -------------------------------------------------------------------------

    private fun splitTier3LongClause(
        words: List<TtsWordHighlightTracker.WordSpan>,
        lowerWords: Array<String>,
        startWordIdx: Int,
        endWordIdx: Int
    ): List<IntRange> {
        val total = endWordIdx - startWordIdx + 1
        if (total <= MAX_COMMA_LESS_CLAUSE_WORDS) {
            return listOf(startWordIdx..endWordIdx)
        }

        val result = ArrayList<IntRange>()
        var cursor = startWordIdx

        while (cursor <= endWordIdx) {
            val remaining = endWordIdx - cursor + 1
            if (remaining <= MAX_COMMA_LESS_CLAUSE_WORDS) {
                result.add(cursor..endWordIdx)
                break
            }

            val splitAt = findBestTier3SplitIndex(
                lowerWords = lowerWords,
                startWordIdx = cursor,
                endWordIdx = endWordIdx
            )

            // An toàn tuyệt đối: đảm bảo tiến tịnh tiến ít nhất 1 từ
            val safeSplit = splitAt.coerceIn(cursor + 1, endWordIdx)
            result.add(cursor until safeSplit)
            cursor = safeSplit
        }

        return result
    }

    /**
     * Tìm vị trí tách [splitIdx] (cụm trái = `startWordIdx .. splitIdx-1`, cụm phải bắt đầu từ `splitIdx`)
     * tối ưu trong khung 5–12 từ:
     * 1. Ưu tiên tuyệt đối tách NGAY TRƯỚC cụm từ nối nhiều âm tiết (`tuy nhiên`, `bởi vì`, `vì vậy`,
     *    `cho nên`, `sau khi`, `trước khi`, `trong lúc`, `đồng thời`, `ngay lập tức`) và từ nối 1 âm tiết
     *    (`nhưng`, `nếu`, `khi`, `để`, `mà`, `rằng`, `thì`, `còn`).
     * 2. Cấm cắt ngang từ ghép tiếng Việt 2–3 âm tiết (tra cứu [VietnameseCompoundDictionary]).
     * 3. Không tách làm mồ côi cụm dư cuối < 4 từ nếu có điểm cân bằng đẹp hơn trong khung 5–12 từ.
     */
    private fun findBestTier3SplitIndex(
        lowerWords: Array<String>,
        startWordIdx: Int,
        endWordIdx: Int
    ): Int {
        val remaining = endWordIdx - startWordIdx + 1
        // Nếu tổng 13..22 từ, ưu tiên cân bằng 2 cụm sao cho cả 2 đều nằm trong khoảng 5..12 từ
        val desiredLeftLen = if (remaining <= MAX_COMMA_LESS_CLAUSE_WORDS * 2) {
            ((remaining + 1) / 2).coerceIn(MIN_SEMANTIC_PHRASE_WORDS, MAX_COMMA_LESS_CLAUSE_WORDS)
        } else {
            TARGET_PHRASE_WORDS
        }

        val minLeftLen = MIN_SEMANTIC_PHRASE_WORDS
        val maxLeftLen = minOf(MAX_COMMA_LESS_CLAUSE_WORDS, remaining - 3).coerceAtLeast(minLeftLen)

        val minSplit = (startWordIdx + minLeftLen).coerceAtMost(endWordIdx)
        val maxSplit = (startWordIdx + maxLeftLen).coerceAtMost(endWordIdx)
        if (minSplit >= maxSplit) return minSplit

        var bestSplit = (startWordIdx + desiredLeftLen).coerceIn(minSplit, maxSplit)
        var bestScore = Int.MIN_VALUE

        for (split in minSplit..maxSplit) {
            val leftLen = split - startWordIdx
            val rightRemaining = endWordIdx - split + 1
            val leftWord = lowerWords[split - 1]
            val rightWord = lowerWords[split]

            // Điểm cơ sở: ưu tiên độ dài cân bằng gần desiredLeftLen trong khung 5–12 từ
            var score = -abs(leftLen - desiredLeftLen) * 14

            // Tránh để lại đuôi quá cụt (< 5 từ) ở cuối vế
            if (rightRemaining in 1 until MIN_SEMANTIC_PHRASE_WORDS) {
                score -= (MIN_SEMANTIC_PHRASE_WORDS - rightRemaining) * 90
            }

            // 1. Kiểm tra cắt NGAY TRƯỚC từ nối / giới từ chuyển ý
            val multiConnectorLen = matchMultiWordConnectorAt(lowerWords, split, endWordIdx)
            if (multiConnectorLen > 0) {
                score += 560
            } else if (rightWord in SINGLE_WORD_CONNECTORS) {
                // Tránh tách giữa cụm 2 từ nối (ví dụ không tách giữa "sau | khi", "bởi | vì", "trước | khi")
                val cutsInsideConnector = isCuttingInsideMultiWordConnector(lowerWords, split, startWordIdx, endWordIdx)
                if (!cutsInsideConnector) {
                    score += 420
                }
            }

            // 2. Tuyệt đối không cắt giữa cụm từ nối nhiều âm tiết
            if (isCuttingInsideMultiWordConnector(lowerWords, split, startWordIdx, endWordIdx)) {
                score -= 2200
            }

            // 3. Tuyệt đối không cắt ngang từ ghép tiếng Việt 2 hoặc 3 âm tiết
            if (leftWord.isNotEmpty() && rightWord.isNotEmpty()) {
                val bigramWeight = VietnameseCompoundDictionary.getCompoundWeight("$leftWord $rightWord")
                if (bigramWeight > 0) {
                    score -= 2000 + bigramWeight * 6
                }
                if (split - 2 >= startWordIdx && lowerWords[split - 2].isNotEmpty()) {
                    val triLeft = VietnameseCompoundDictionary.getCompoundWeight(
                        "${lowerWords[split - 2]} $leftWord $rightWord"
                    )
                    if (triLeft > 0) score -= 1800 + triLeft * 5
                }
                if (split + 1 <= endWordIdx && lowerWords[split + 1].isNotEmpty()) {
                    val triRight = VietnameseCompoundDictionary.getCompoundWeight(
                        "$leftWord $rightWord ${lowerWords[split + 1]}"
                    )
                    if (triRight > 0) score -= 1800 + triRight * 5
                }
            }

            // 4. Giữ trọn cụm danh từ / động từ (không ngắt ngay sau lượng từ, phó từ, giới từ phụ thuộc)
            if (leftWord in NON_TRAILING_WORDS || leftWord.all { it.isDigit() }) {
                score -= 320
            }
            if (rightWord in NON_LEADING_WORDS) {
                score -= 260
            }

            if (score > bestScore) {
                bestScore = score
                bestSplit = split
            }
        }

        return bestSplit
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
