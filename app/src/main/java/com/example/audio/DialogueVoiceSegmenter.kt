package com.example.audio

import java.util.Locale

/**
 * Danh tính người nói đang tham gia đoạn hội thoại (tên nhân vật nếu nhận diện được + giới tính Nam/Nữ).
 */
data class SpeakerIdentity(
    val characterName: String?,
    val gender: CharacterGender
) {
    val isKnown: Boolean
        get() = characterName != null || gender != CharacterGender.UNKNOWN

    fun matches(other: SpeakerIdentity): Boolean {
        if (characterName != null && other.characterName != null) {
            return characterName.equals(other.characterName, ignoreCase = true)
        }
        return characterName == null &&
            other.characterName == null &&
            gender != CharacterGender.UNKNOWN &&
            gender == other.gender
    }
}

/**
 * Một phân khúc liên tiếp trong đoạn văn đã tách bạch rạch ròi Dẫn truyện ↔ Lời thoại,
 * gắn sẵn người nói và giới tính cho đúng phần lời thoại (phần dẫn truyện luôn mang `isDialogue = false`).
 */
data class AttributedVoiceSegment(
    val startCharOffset: Int,
    val endCharOffset: Int,
    val isDialogue: Boolean,
    val characterName: String? = null,
    val gender: CharacterGender = CharacterGender.UNKNOWN
)

/**
 * Bộ nhớ lượt đối thoại theo cảnh (Dialogue Turn-Taking Tracker):
 * - Ghi nhớ cặp nhân vật đang nói chuyện qua lại (`lastSpeaker` và `previousSpeaker`).
 * - Hỗ trợ luân phiên giọng chính xác cho chuỗi thoại ngắn không ghi tên liên tiếp
 *   (VD: "— Thật không?" / "— Thật mà!" / "— Vậy đi thôi.").
 * - Tự động xóa bộ nhớ khi gặp 2 đoạn kể chuyện thuần túy liên tiếp để không bao giờ gán nhầm sang cảnh sau.
 */
class DialogueConversationTracker {
    private var lastSpeaker: SpeakerIdentity? = null
    private var previousSpeaker: SpeakerIdentity? = null
    private var pendingLeadInSpeaker: SpeakerIdentity? = null
    private var consecutivePureNarrationCount = 0

    fun reset() {
        lastSpeaker = null
        previousSpeaker = null
        pendingLeadInSpeaker = null
        consecutivePureNarrationCount = 0
    }

    fun recordDialogueSpeaker(speaker: SpeakerIdentity) {
        if (!speaker.isKnown) return
        consecutivePureNarrationCount = 0
        pendingLeadInSpeaker = null
        val prev = lastSpeaker
        if (prev == null) {
            lastSpeaker = speaker
        } else if (!prev.matches(speaker)) {
            previousSpeaker = prev
            lastSpeaker = speaker
        } else if (prev.characterName == null && speaker.characterName != null) {
            lastSpeaker = speaker
        }
    }

    fun recordPureNarration(leadInSpeaker: SpeakerIdentity?) {
        if (leadInSpeaker != null && leadInSpeaker.isKnown) {
            pendingLeadInSpeaker = leadInSpeaker
            consecutivePureNarrationCount = 0
        } else {
            pendingLeadInSpeaker = null
            consecutivePureNarrationCount++
            if (consecutivePureNarrationCount >= 2) {
                lastSpeaker = null
                previousSpeaker = null
            }
        }
    }

    fun consumePendingLeadIn(): SpeakerIdentity? {
        val lead = pendingLeadInSpeaker
        pendingLeadInSpeaker = null
        return lead
    }

    fun suggestAlternatingSpeaker(): SpeakerIdentity? {
        val last = lastSpeaker ?: return null
        val prev = previousSpeaker ?: return null
        return if (!last.matches(prev)) prev else null
    }
}

/**
 * Bộ phân tách Lời thoại ↔ Dẫn truyện và suy luận giọng nhân vật Nam/Nữ chuyên sâu cho truyện tiếng Việt:
 * 1. Tách rạch ròi 100% lời dẫn truyện khỏi lời thoại ở mọi định dạng:
 *    - Thoại ngoặc kép `"..."`, `“...”`, `«...»`, `「...」`.
 *    - Thoại gạch đầu dòng `— ...`, `– ...`, `- ...` có lời dẫn chen giữa hoặc nối đuôi.
 *    - Thoại trực tiếp không ngoặc kép sau động từ nói + dấu `:` (chỉ lấy tối đa 1–2 câu thoại trực tiếp,
 *      gặp câu kể ngôi thứ 3 lập tức trả về giọng dẫn truyện).
 * 2. Bắt đúng CHỦ NGỮ của động từ nói (loại trừ tân ngữ sau `nhìn`, `với`, `cho`, `bảo`, `hỏi`, `cùng`...).
 * 3. Suy luận Nam/Nữ trực tiếp từ đại từ tự xưng & xưng hô đối đáp bên trong lời thoại.
 * 4. Luân phiên lượt thoại thông minh qua [DialogueConversationTracker] khi 2 nhân vật đối đáp liên tiếp.
 */
object DialogueVoiceSegmenter {

    private val viLocale = Locale("vi", "VN")

    private val quotedSpanRegex = Regex("""“([^”]{1,1200})”|"([^"]{1,1200})"|«([^»]{1,1200})»|「([^」]{1,1200})」""")

    private val strictSpeechVerbs = listOf(
        "nói tiếp", "nói nhỏ", "nói lớn", "khẽ nói", "cười nói", "thì thầm", "trả lời",
        "lẩm bẩm", "lạnh giọng", "trầm giọng", "kêu lên", "thốt lên", "trấn an", "phản bác",
        "giải thích", "tuyên bố", "ra lệnh", "cất tiếng", "lên tiếng", "mở miệng", "gằn giọng",
        "rít lên", "hừ lạnh", "hỏi nhỏ", "gọi lớn", "quát lớn", "hét lên", "đáp lời",
        "lên giọng", "nhỏ giọng", "cười bảo", "khẽ bảo", "khẽ đáp", "khẽ hỏi", "nhẹ giọng",
        "nói", "hỏi", "đáp", "bảo", "quát", "hét", "kêu", "phán", "dặn", "khuyên",
        "mắng", "chửi", "than", "nhắc", "gọi", "said", "asked", "replied", "whispered", "shouted"
    )

    private val narrationActionVerbs = listOf(
        "cười", "mỉm cười", "cười nhạt", "cười lạnh", "thở dài", "nhíu mày", "gật đầu",
        "lắc đầu", "quay lưng", "quay đầu", "bước đi", "đứng dậy", "ngồi xuống", "nhìn",
        "liếc", "nắm tay", "vuốt", "ôm", "đẩy", "chạy", "bước", "ngập ngừng", "ngạc nhiên",
        "thở phào", "im lặng", "cúi đầu", "ngẩng đầu", "mở cửa", "đóng cửa"
    )

    // Từ dẫn tân ngữ / bổ ngữ: danh từ hoặc đại từ đứng NGAY SAU các từ này là ĐỐI TƯỢNG nghe/nhìn, KHÔNG phải người nói
    private val objectMarkerRegex = Regex(
        """(?i)(?:nhìn\s+sang|nhìn\s+về\s+phía|nhìn\s+về|nhìn\s+xuống|nhìn\s+lên|nhìn\s+thẳng|nhìn|về\s+phía|trước\s+mặt|bên\s+cạnh|cùng\s+với|nói\s+với|bảo\s+với|hỏi\s+lại|với|cùng|cho|của|sang|qua|tới|đến|gặp|kéo|nắm|ôm|đẩy|vuốt(?:\s+nhẹ)?(?:\s+tóc)?|nghe|gọi|bảo|hỏi)\s+$"""
    )

    // Cụm mở đầu câu kể chuyện ngôi thứ 3 (dấu hiệu chấm dứt lời thoại trực tiếp để trả về giọng dẫn truyện)
    private val thirdPersonNarrationOpeners = listOf(
        "nói xong", "dứt lời", "vừa nói", "vừa dứt lời", "nghe vậy", "nghe thế", "thấy vậy",
        "sau đó", "rồi", "liền", "lập tức", "bỗng", "chợt", "lúc này", "lúc đó",
        "hắn", "nàng", "chàng", "gã", "y ", "cô ấy", "cô ta", "cô bé", "cô gái",
        "anh ấy", "anh ta", "chị ấy", "chị ta", "ông ấy", "ông ta", "ông lão", "bà ấy",
        "bà ta", "bà lão", "cậu ấy", "cậu ta", "lão ", "đứa bé", "đứa trẻ", "người đàn ông",
        "người phụ nữ"
    )

    // Đại từ ngôi 1 & ngôi 2 xác nhận mạnh đây là lời thoại trực tiếp
    private val directSpeechPronounCues = listOf(
        "chúng ta", "chúng tôi", "lão phu", "bổn tọa", "bổn công tử", "bổn thiếu gia",
        "tại hạ", "tiểu đệ", "tiểu nữ", "nô tỳ", "bổn cô nương", "bổn tiểu thư",
        "thiếp", "trẫm", "ngươi", "mình", "tôi", "tớ", "tao", "mày", "ta",
        "em", "anh", "chị", "con", "cháu", "huynh", "muội", "tỷ", "đệ", "cậu", "bạn", "mọi người"
    )

    private val directSpeechInterjections = listOf(
        "vâng", "dạ", "ừ", "ờ", "khoan", "dừng lại", "đừng", "hãy", "xin lỗi", "cảm ơn",
        "đa tạ", "không sao", "được rồi", "đúng vậy", "đúng rồi", "thật sao", "thật không",
        "chao ôi", "trời ơi", "này", "nè", "ê", "ơi", "đi thôi", "về thôi"
    )

    private val maleSubjectCues = listOf(
        "anh ấy", "anh ta", "ông ấy", "ông ta", "ông lão", "lão gia", "lão già", "lão nhân",
        "cậu ấy", "cậu ta", "chàng trai", "thiếu niên", "thanh niên", "nam tử", "nam nhân",
        "đàn ông", "người đàn ông", "thiếu gia", "công tử", "sư huynh", "đại ca", "ca ca",
        "đạo trưởng", "hoàng thượng", "bệ hạ", "vương gia", "thái tử", "tướng quân", "tiền bối",
        "hắn", "chàng", "gã", "lão", "thầy", "huynh", "chú", "bác", "ông", "bố", "ba", "cha", "anh"
    )

    private val femaleSubjectCues = listOf(
        "cô ấy", "cô ta", "cô bé", "cô gái", "cô nương", "chị ấy", "chị ta", "bà ấy", "bà ta",
        "bà lão", "người phụ nữ", "em gái", "sư muội", "sư tỷ", "tỷ tỷ", "tỉ tỉ", "tiểu thư",
        "công chúa", "hoàng hậu", "phi tần", "quý phi", "nữ tử", "nữ nhân", "thiếu nữ",
        "tiên tử", "nữ hiệp", "thị nữ", "a hoàn", "nữ sinh", "nàng", "mẹ", "má", "muội", "chị", "cô", "bà"
    )

    // Tự xưng chắc chắn là Nam bên trong lời thoại
    private val spokenMaleSelfStrong = listOf(
        "lão phu", "bổn tọa", "bổn công tử", "bổn thiếu gia", "tại hạ", "tiểu đệ", "trẫm",
        "bản vương", "bản tọa", "lão tử", "ông đây", "bố mày", "chú mày", "anh đây"
    )

    // Tự xưng chắc chắn là Nữ bên trong lời thoại
    private val spokenFemaleSelfStrong = listOf(
        "thiếp", "tiểu nữ", "nô tỳ", "bổn cô nương", "bổn tiểu thư", "bổn cung",
        "tiểu muội", "tỷ đây", "muội đây", "chị đây"
    )

    // Động từ / phó từ đi ngay sau đại từ tự xưng ("anh sẽ...", "chị bảo...", "mẹ không...")
    private val selfVerbFollowRegexSuffix =
        """\s+(?:không|chẳng|chưa|đã|đang|sẽ|cũng|vẫn|chỉ|vừa|mới|muốn|biết|hứa|bảo|nói|yêu|thương|nhớ|tin|thấy|nghĩ|định|phải|cần|xin|đi|về|có|là|từng|đều|luôn|cứ|đến|qua|cho|giúp|lo|sợ|nghe|hỏi|trả lời)\b"""

    private val maleSelfSubjectRegex = Regex(
        """(?i)(?<![\p{L}\p{N}])(?:anh|chú|bác|ông|bố|cha|huynh|đại ca)$selfVerbFollowRegexSuffix"""
    )

    private val femaleSelfSubjectRegex = Regex(
        """(?i)(?<![\p{L}\p{N}])(?:chị|cô|bà|mẹ|má|muội|tỷ|tỉ)$selfVerbFollowRegexSuffix"""
    )

    // Gọi đối phương là Nam -> người nói thường là Nữ (đặc biệt khi đi kèm em/muội/thiếp)
    private val addressingMaleVocatives = listOf(
        "anh ơi", "anh à", "anh ạ", "anh nhé", "anh nha", "đại ca", "sư huynh", "huynh ơi",
        "huynh à", "chàng ơi", "chàng à", "phu quân", "tướng công", "lão công", "ông xã",
        "công tử", "thiếu gia"
    )

    // Gọi đối phương là Nữ -> người nói thường là Nam (đặc biệt khi đi kèm anh/ta/huynh)
    private val addressingFemaleVocatives = listOf(
        "em ơi", "em à", "em yêu", "em gái", "em nhé", "em nha", "nàng ơi", "nàng à",
        "sư muội", "muội ơi", "muội à", "cô nương", "tiểu thư", "cô bé", "vợ ơi", "nương tử", "bà xã"
    )

    private val chapterHeadingPrefixRegex = Regex(
        """(?i)^(?:chương|hồi|phần|quyển|tập|mục|tiết|chapter|part)\s+[\dIVXLCDM]+"""
    )

    private val internalDashRegex = Regex("""(?:\s+[—–―]\s*|\s+-\s+|(?<=[,!?.…])\s*[—–―]\s*)""")

    private val sentenceBoundaryRegex = Regex("""(?<=[.!?…])\s+""")

    // -------------------------------------------------------------------------
    // 1. Tách rạch ròi Dẫn truyện ↔ Lời thoại (không bao giờ tràn giọng)
    // -------------------------------------------------------------------------

    fun findGenuineQuotedDialogueRanges(text: String): List<IntRange> {
        val result = ArrayList<IntRange>()
        for (match in quotedSpanRegex.findAll(text)) {
            val inner = (match.groups[1]?.value
                ?: match.groups[2]?.value
                ?: match.groups[3]?.value
                ?: match.groups[4]?.value).orEmpty().trim()
            if (inner.isEmpty()) continue
            val wordCount = inner.split(Regex("""\s+""")).count { it.isNotBlank() }
            val hasSpeechPunct = inner.endsWith(".") || inner.endsWith("!") || inner.endsWith("?") ||
                inner.endsWith("…") || inner.endsWith(",") || inner.endsWith(";") || inner.endsWith("...")
            val beforeStart = (match.range.first - 56).coerceAtLeast(0)
            val beforeChunk = text.substring(beforeStart, match.range.first).trimEnd()
            val afterEnd = (match.range.last + 1 + 56).coerceAtMost(text.length)
            val afterChunk = text.substring((match.range.last + 1).coerceAtMost(text.length), afterEnd).trimStart()
            val precededByColonOrSpeech = beforeChunk.endsWith(":") ||
                beforeChunk.endsWith(",") ||
                containsStrictSpeechVerb(beforeChunk.lowercase(viLocale))
            val followedBySpeech = containsStrictSpeechVerb(afterChunk.take(44).lowercase(viLocale))
            val hasSpeechPronoun = containsAnyCue(inner.lowercase(viLocale), directSpeechPronounCues)

            val isRealSpokenQuote = when {
                match.range.first <= 2 && (wordCount >= 2 || hasSpeechPunct) -> true
                hasSpeechPunct && (wordCount >= 2 || precededByColonOrSpeech || followedBySpeech) -> true
                (precededByColonOrSpeech || followedBySpeech) && inner.length >= 2 -> true
                wordCount >= 4 && hasSpeechPronoun -> true
                wordCount >= 5 && inner.length >= 20 -> true
                else -> false
            }
            if (isRealSpokenQuote) {
                result.add(match.range)
            }
        }
        return result
    }

    fun splitParagraphNarrationAndDialogue(paragraph: String): List<StoryCharacterScanner.ParagraphVoiceSegment> {
        if (paragraph.isBlank()) return emptyList()
        val firstNonWs = paragraph.indexOfFirst { !it.isWhitespace() }.coerceAtLeast(0)
        val trimmed = paragraph.trim()
        if (trimmed.isEmpty()) return emptyList()

        // Đường kẻ phân cách (--- / === / ***) không phải lời thoại
        if (trimmed.all { it == '-' || it == '–' || it == '—' || it == '=' || it == '*' || it.isWhitespace() }) {
            return listOf(StoryCharacterScanner.ParagraphVoiceSegment(0, paragraph.length, isDialogue = false))
        }

        // Trường hợp 1: Đoạn bắt đầu bằng gạch ngang đối thoại ("— ...", "- ...", "– ...")
        val startsWithDash = (trimmed.startsWith("- ") || trimmed.startsWith("– ") || trimmed.startsWith("— ") ||
            (trimmed.length >= 3 && (trimmed[0] == '—' || trimmed[0] == '–' || trimmed[0] == '―') && trimmed[1].isLetter()))
        if (startsWithDash) {
            return splitDashDialogueParagraph(paragraph)
        }

        // Trường hợp 2: Đoạn chứa lời thoại đặt trong ngoặc kép ("...", “...”, «...», 「...」)
        val quoteRanges = findGenuineQuotedDialogueRanges(paragraph)
        if (quoteRanges.isNotEmpty()) {
            return buildSegmentsFromDialogueRanges(paragraph, firstNonWs, quoteRanges)
        }

        // Trường hợp 3: Mở ngoặc kép ở đầu đoạn nhưng chưa đóng ngoặc ở cuối đoạn (thoại nhiều đoạn)
        val startsWithOpenQuote = (trimmed.startsWith("\"") || trimmed.startsWith("“") ||
            trimmed.startsWith("«") || trimmed.startsWith("「")) && trimmed.length >= 6
        if (startsWithOpenQuote) {
            val closeChar = when (trimmed[0]) {
                '“' -> '”'
                '«' -> '»'
                '「' -> '」'
                else -> '"'
            }
            if (trimmed.indexOf(closeChar, startIndex = 1) < 0) {
                return splitTrailingNarrationFromOpenSpeech(paragraph, startOffset = 0)
            }
        }

        // Trường hợp 4: Thoại trực tiếp KHÔNG ngoặc kép sau động từ nói + dấu hai chấm
        // (VD: "Cô ấy nhìn anh bảo: Mình làm xong rồi. Nói xong cô quay lưng bỏ đi.")
        val unquotedSegments = trySplitUnquotedColonDialogue(paragraph)
        if (unquotedSegments != null) {
            return unquotedSegments
        }

        return listOf(StoryCharacterScanner.ParagraphVoiceSegment(0, paragraph.length, isDialogue = false))
    }

    /**
     * Tách đoạn thoại gạch ngang `— ...`:
     * - Nhận diện lời dẫn chen giữa bằng gạch ngang thứ 2 (`— Em về đi — anh khẽ bảo — trời tối rồi.`).
     * - Nhận diện lời dẫn nối đuôi sau dấu phẩy hoặc kết câu (`— Không đâu, cô bé khẽ đáp rồi bước đi.`,
     *   `— Thật sao? Hắn ngạc nhiên hỏi.`).
     */
    private fun splitDashDialogueParagraph(paragraph: String): List<StoryCharacterScanner.ParagraphVoiceSegment> {
        val leadingNonWs = paragraph.indexOfFirst { !it.isWhitespace() }.coerceAtLeast(0)
        // Bỏ qua dấu gạch đầu dòng ở đầu đoạn để chỉ tìm các dấu gạch chen giữa trong đoạn
        val bodyStart = (leadingNonWs + 1).coerceAtMost(paragraph.length)
        val internalMatches = internalDashRegex.findAll(paragraph, startIndex = bodyStart).toList()

        if (internalMatches.isNotEmpty()) {
            val rawParts = ArrayList<IntRange>()
            var cursor = 0
            for (m in internalMatches) {
                if (m.range.first > cursor) {
                    rawParts.add(cursor until m.range.first)
                }
                cursor = m.range.first
            }
            if (cursor < paragraph.length) {
                rawParts.add(cursor until paragraph.length)
            }

            val segments = ArrayList<StoryCharacterScanner.ParagraphVoiceSegment>()
            var lastWasNarrationTag = false
            rawParts.forEachIndexed { idx, range ->
                val slice = paragraph.substring(range.first, range.last + 1)
                if (!slice.any { it.isLetterOrDigit() }) return@forEachIndexed
                if (idx == 0) {
                    segments.addAll(splitInlineNarrationFromDashPart(paragraph, range.first, range.last + 1))
                    lastWasNarrationTag = segments.lastOrNull()?.isDialogue == false
                } else {
                    val cleanPart = slice.trimStart(' ', '—', '–', '―', '-', '\t')
                    val looksLikeNarration = isLikelyNarrationInterrupt(cleanPart)
                    if (looksLikeNarration) {
                        segments.add(
                            StoryCharacterScanner.ParagraphVoiceSegment(
                                startCharOffset = range.first,
                                endCharOffset = range.last + 1,
                                isDialogue = false
                            )
                        )
                        lastWasNarrationTag = true
                    } else if (lastWasNarrationTag) {
                        // Sau lời dẫn chen giữa (`— cô bé khẽ nói — ...`), mảnh tiếp theo quay lại lời thoại
                        segments.addAll(splitInlineNarrationFromDashPart(paragraph, range.first, range.last + 1))
                        lastWasNarrationTag = segments.lastOrNull()?.isDialogue == false
                    } else {
                        segments.addAll(splitInlineNarrationFromDashPart(paragraph, range.first, range.last + 1))
                        lastWasNarrationTag = segments.lastOrNull()?.isDialogue == false
                    }
                }
            }
            if (segments.isNotEmpty()) return mergeAdjacentSegments(segments)
        }

        // Không có gạch ngang thứ 2 -> kiểm tra lời dẫn nối đuôi sau dấu `,`, `.`, `!`, `?`, `…`
        return mergeAdjacentSegments(splitInlineNarrationFromDashPart(paragraph, 0, paragraph.length))
    }

    /**
     * Tách lời dẫn truyện nối đuôi trong 1 mảnh thoại gạch ngang (không có gạch ngang thứ 2):
     * - Ví dụ 1: `— Không được đâu, hắn trầm giọng đáp rồi bước đi.` -> `[Thoại, Dẫn truyện]`
     * - Ví dụ 2: `— Thật vậy sao? Cô bé ngạc nhiên hỏi.` -> `[Thoại, Dẫn truyện]`
     */
    private fun splitInlineNarrationFromDashPart(
        paragraph: String,
        startOffset: Int,
        endOffset: Int
    ): List<StoryCharacterScanner.ParagraphVoiceSegment> {
        val slice = paragraph.substring(startOffset, endOffset)
        if (!slice.any { it.isLetterOrDigit() }) return emptyList()

        // 1. Kiểm tra ranh giới câu (. ! ? …) xem câu sau có chuyển sang lời dẫn truyện không
        val sentences = splitRelativeSentences(slice)
        if (sentences.size >= 2) {
            for (sIdx in 1 until sentences.size) {
                val sentRange = sentences[sIdx]
                val sentText = slice.substring(sentRange.first, sentRange.last + 1).trim()
                if (isClearNarrationSentence(sentText)) {
                    val splitPos = startOffset + sentRange.first
                    val result = ArrayList<StoryCharacterScanner.ParagraphVoiceSegment>()
                    if (splitPos > startOffset) {
                        // Kiểm tra thêm trong phần trước splitPos có đuôi `, hắn nói` không
                        result.addAll(splitCommaNarrationTag(paragraph, startOffset, splitPos))
                    }
                    result.add(
                        StoryCharacterScanner.ParagraphVoiceSegment(
                            startCharOffset = splitPos,
                            endCharOffset = endOffset,
                            isDialogue = false
                        )
                    )
                    return result
                }
            }
        }

        // 2. Kiểm tra lời dẫn ngay sau dấu phẩy `,` (VD: `— Không đâu, hắn lạnh lùng đáp.`)
        return splitCommaNarrationTag(paragraph, startOffset, endOffset)
    }

    private fun splitCommaNarrationTag(
        paragraph: String,
        startOffset: Int,
        endOffset: Int
    ): List<StoryCharacterScanner.ParagraphVoiceSegment> {
        val slice = paragraph.substring(startOffset, endOffset)
        var searchFrom = 0
        while (true) {
            val commaIdx = slice.indexOf(',', startIndex = searchFrom)
            if (commaIdx < 0 || commaIdx + 2 >= slice.length) break
            val afterComma = slice.substring(commaIdx + 1).trimStart()
            if (isStrongTrailingSpeechTag(afterComma)) {
                val splitPos = startOffset + commaIdx + 1
                val leftText = paragraph.substring(startOffset, splitPos)
                val rightText = paragraph.substring(splitPos, endOffset)
                if (leftText.any { it.isLetterOrDigit() } && rightText.any { it.isLetterOrDigit() }) {
                    return listOf(
                        StoryCharacterScanner.ParagraphVoiceSegment(startOffset, splitPos, isDialogue = true),
                        StoryCharacterScanner.ParagraphVoiceSegment(splitPos, endOffset, isDialogue = false)
                    )
                }
            }
            searchFrom = commaIdx + 1
        }
        return listOf(StoryCharacterScanner.ParagraphVoiceSegment(startOffset, endOffset, isDialogue = true))
    }

    private fun splitTrailingNarrationFromOpenSpeech(
        paragraph: String,
        startOffset: Int
    ): List<StoryCharacterScanner.ParagraphVoiceSegment> {
        val slice = paragraph.substring(startOffset)
        val sentences = splitRelativeSentences(slice)
        if (sentences.size >= 2) {
            for (sIdx in 1 until sentences.size) {
                val sentRange = sentences[sIdx]
                val sentText = slice.substring(sentRange.first, sentRange.last + 1).trim()
                if (isClearNarrationSentence(sentText)) {
                    val splitPos = startOffset + sentRange.first
                    return listOf(
                        StoryCharacterScanner.ParagraphVoiceSegment(startOffset, splitPos, isDialogue = true),
                        StoryCharacterScanner.ParagraphVoiceSegment(splitPos, paragraph.length, isDialogue = false)
                    )
                }
            }
        }
        return listOf(StoryCharacterScanner.ParagraphVoiceSegment(startOffset, paragraph.length, isDialogue = true))
    }

    /**
     * Tách lời thoại trực tiếp KHÔNG có ngoặc kép sau động từ dẫn thoại + dấu `:`
     * (VD: `Hắn nói: Ta sẽ không quay lại. Nói xong hắn bỏ đi.`).
     * Chỉ gán giọng nhân vật cho 1–2 câu thoại trực tiếp ngay sau dấu `:`; gặp câu kể ngôi 3 lập tức cắt về dẫn truyện.
     */
    private fun trySplitUnquotedColonDialogue(
        paragraph: String
    ): List<StoryCharacterScanner.ParagraphVoiceSegment>? {
        val trimmed = paragraph.trim()
        if (chapterHeadingPrefixRegex.containsMatchIn(trimmed)) return null

        val colonIdx = paragraph.indexOf(':')
        if (colonIdx <= 1 || colonIdx >= paragraph.length - 3) return null

        // Bỏ qua dấu `:` trong giờ (14:30) hoặc URL (https://)
        if (paragraph[colonIdx - 1].isDigit() && paragraph[colonIdx + 1].isDigit()) return null
        if (paragraph.substring(colonIdx).startsWith("://")) return null

        val leadIn = paragraph.substring(0, colonIdx)
        val leadTail = leadIn.takeLast(72).lowercase(viLocale)
        if (!containsStrictSpeechVerb(leadTail)) return null

        val afterColonStart = colonIdx + 1
        val afterColon = paragraph.substring(afterColonStart)
        if (afterColon.trim().length < 2) return null

        val sentences = splitRelativeSentences(afterColon)
        if (sentences.isEmpty()) return null

        val firstSent = afterColon.substring(sentences[0].first, sentences[0].last + 1).trim()
        if (!looksLikeDirectSpokenSentence(firstSent, isFirstAfterColon = true)) {
            return null
        }

        // Giới hạn nghiêm ngặt: chỉ lấy 1–2 câu thoại trực tiếp sau dấu `:`, không bao giờ tràn sang câu dẫn truyện
        var dialogueEndRel = sentences[0].last + 1
        var spokenSentenceCount = 1
        for (i in 1 until sentences.size) {
            val sentText = afterColon.substring(sentences[i].first, sentences[i].last + 1).trim()
            if (isClearNarrationSentence(sentText)) break
            val hasStrongFirstPerson = containsAnyCue(
                sentText.lowercase(viLocale),
                listOf("ta", "mình", "tôi", "tớ", "tao", "em", "thiếp", "lão phu", "tiểu nữ", "chúng ta", "chúng tôi")
            )
            if (spokenSentenceCount >= 2 && !hasStrongFirstPerson) break
            if (!looksLikeDirectSpokenSentence(sentText, isFirstAfterColon = false)) break
            dialogueEndRel = sentences[i].last + 1
            spokenSentenceCount++
        }

        val dialogueEndAbs = (afterColonStart + dialogueEndRel).coerceAtMost(paragraph.length)
        val segments = ArrayList<StoryCharacterScanner.ParagraphVoiceSegment>()
        if (leadIn.any { it.isLetterOrDigit() }) {
            segments.add(StoryCharacterScanner.ParagraphVoiceSegment(0, afterColonStart, isDialogue = false))
        }
        segments.add(StoryCharacterScanner.ParagraphVoiceSegment(afterColonStart, dialogueEndAbs, isDialogue = true))
        if (dialogueEndAbs < paragraph.length && paragraph.substring(dialogueEndAbs).any { it.isLetterOrDigit() }) {
            segments.add(StoryCharacterScanner.ParagraphVoiceSegment(dialogueEndAbs, paragraph.length, isDialogue = false))
        }
        return mergeAdjacentSegments(segments)
    }

    private fun buildSegmentsFromDialogueRanges(
        paragraph: String,
        firstNonWs: Int,
        dialogueRanges: List<IntRange>
    ): List<StoryCharacterScanner.ParagraphVoiceSegment> {
        val segments = ArrayList<StoryCharacterScanner.ParagraphVoiceSegment>()
        var cursor = 0
        for (qr in dialogueRanges) {
            if (qr.first > cursor) {
                val lead = paragraph.substring(cursor, qr.first)
                if (lead.any { it.isLetterOrDigit() }) {
                    segments.add(StoryCharacterScanner.ParagraphVoiceSegment(cursor, qr.first, isDialogue = false))
                }
            }
            val segEnd = (qr.last + 1).coerceAtMost(paragraph.length)
            val dialSlice = paragraph.substring(qr.first, segEnd)
            if (dialSlice.any { it.isLetterOrDigit() }) {
                segments.add(StoryCharacterScanner.ParagraphVoiceSegment(qr.first, segEnd, isDialogue = true))
            }
            cursor = segEnd
        }
        if (cursor < paragraph.length) {
            val tail = paragraph.substring(cursor)
            if (tail.any { it.isLetterOrDigit() }) {
                segments.add(StoryCharacterScanner.ParagraphVoiceSegment(cursor, paragraph.length, isDialogue = false))
            }
        }
        return if (segments.isEmpty()) {
            listOf(StoryCharacterScanner.ParagraphVoiceSegment(firstNonWs, paragraph.length, isDialogue = false))
        } else {
            mergeAdjacentSegments(segments)
        }
    }

    private fun mergeAdjacentSegments(
        segments: List<StoryCharacterScanner.ParagraphVoiceSegment>
    ): List<StoryCharacterScanner.ParagraphVoiceSegment> {
        if (segments.size <= 1) return segments
        val merged = ArrayList<StoryCharacterScanner.ParagraphVoiceSegment>(segments.size)
        for (seg in segments) {
            val last = merged.lastOrNull()
            if (last != null && last.isDialogue == seg.isDialogue && last.endCharOffset == seg.startCharOffset) {
                merged[merged.lastIndex] = last.copy(endCharOffset = seg.endCharOffset)
            } else {
                merged.add(seg)
            }
        }
        return merged
    }

    // -------------------------------------------------------------------------
    // 2. Gán giọng nhân vật (Tên + Nam/Nữ) theo từng phân khúc & bộ nhớ hội thoại
    // -------------------------------------------------------------------------

    fun buildConversationTrackerUpTo(
        paragraphs: List<String>,
        targetParaIndex: Int,
        characters: List<DetectedCharacter>,
        lookbackCount: Int = 8
    ): DialogueConversationTracker {
        val tracker = DialogueConversationTracker()
        if (paragraphs.isEmpty() || targetParaIndex <= 0) return tracker
        val start = (targetParaIndex - lookbackCount).coerceAtLeast(0)
        val end = targetParaIndex.coerceAtMost(paragraphs.size)
        for (i in start until end) {
            attributeParagraphSegments(
                paragraph = paragraphs[i],
                previousParagraph = paragraphs.getOrNull(i - 1),
                characters = characters,
                tracker = tracker
            )
        }
        return tracker
    }

    /**
     * Phân tách đoạn văn thành các khúc `[Dẫn truyện | Thoại | Dẫn truyện...]` và định danh chính xác
     * người nói + giới tính cho từng khúc thoại, cập nhật đồng bộ [DialogueConversationTracker].
     */
    fun attributeParagraphSegments(
        paragraph: String,
        previousParagraph: String?,
        characters: List<DetectedCharacter>,
        tracker: DialogueConversationTracker? = null
    ): List<AttributedVoiceSegment> {
        if (com.example.data.ReaderMediaToken.isImageParagraph(paragraph) || paragraph.isBlank()) {
            return emptyList()
        }

        val rawSegments = splitParagraphNarrationAndDialogue(paragraph)
        if (rawSegments.isEmpty()) return emptyList()

        val hasAnyDialogue = rawSegments.any { it.isDialogue }
        if (!hasAnyDialogue) {
            val leadSpeaker = extractLeadInSpeakerFromNarration(paragraph, characters)
            tracker?.recordPureNarration(leadSpeaker)
            return listOf(
                AttributedVoiceSegment(
                    startCharOffset = 0,
                    endCharOffset = paragraph.length,
                    isDialogue = false
                )
            )
        }

        val orderedChars = characters.sortedByDescending { it.name.length }
        val genderByName = characters.associate { it.name.lowercase(viLocale) to it.gender }
        val pendingLead = tracker?.consumePendingLeadIn()

        val attributed = ArrayList<AttributedVoiceSegment>(rawSegments.size)
        var lastDialogueInPara: SpeakerIdentity? = null

        rawSegments.forEachIndexed { idx, seg ->
            if (!seg.isDialogue) {
                attributed.add(
                    AttributedVoiceSegment(
                        startCharOffset = seg.startCharOffset,
                        endCharOffset = seg.endCharOffset,
                        isDialogue = false
                    )
                )
                return@forEachIndexed
            }

            val prevSeg = rawSegments.getOrNull(idx - 1)
            val nextSeg = rawSegments.getOrNull(idx + 1)
            val prevNarration = if (prevSeg != null && !prevSeg.isDialogue) {
                paragraph.substring(prevSeg.startCharOffset, prevSeg.endCharOffset).trim()
            } else {
                ""
            }
            val nextNarration = if (nextSeg != null && !nextSeg.isDialogue) {
                paragraph.substring(nextSeg.startCharOffset, nextSeg.endCharOffset).trim()
            } else {
                ""
            }
            val dialogueSlice = paragraph.substring(seg.startCharOffset, seg.endCharOffset).trim()

            val speaker = resolveSpeakerForDialogueSegment(
                dialogueSlice = dialogueSlice,
                leadNarration = prevNarration,
                tailNarration = nextNarration,
                previousParagraph = if (idx == 0 || prevNarration.isEmpty()) previousParagraph else null,
                pendingLeadFromPrevPara = if (lastDialogueInPara == null) pendingLead else null,
                sameParagraphPrevSpeaker = lastDialogueInPara,
                orderedCharacters = orderedChars,
                genderByName = genderByName,
                tracker = tracker
            )

            if (speaker.isKnown) {
                tracker?.recordDialogueSpeaker(speaker)
                lastDialogueInPara = speaker
            }

            attributed.add(
                AttributedVoiceSegment(
                    startCharOffset = seg.startCharOffset,
                    endCharOffset = seg.endCharOffset,
                    isDialogue = true,
                    characterName = speaker.characterName,
                    gender = speaker.gender
                )
            )
        }

        return attributed
    }

    /**
     * Chọn người nói ưu tiên theo thứ tự độ tin cậy cao -> thấp:
     * 1. Tên nhân vật / Chủ ngữ đứng trước động từ dẫn thoại ở lời dẫn liền kề (trước hoặc sau câu thoại).
     * 2. Tự xưng & xưng hô đối đáp BÊN TRONG chính lời thoại (`anh sẽ`, `chị bảo`, `thiếp`, `lão phu`, `em... anh ơi`).
     * 3. Câu dẫn kết thúc bằng `:` hoặc động từ nói ở đoạn liền trước.
     * 4. Lời thoại nối tiếp cùng nhân vật sau lời dẫn chen giữa (`— Không đâu — cô bé nói — mình ổn.`).
     * 5. Bộ nhớ luân phiên 2 người đang đối đáp trong cảnh (`DialogueConversationTracker`).
     */
    private fun resolveSpeakerForDialogueSegment(
        dialogueSlice: String,
        leadNarration: String,
        tailNarration: String,
        previousParagraph: String?,
        pendingLeadFromPrevPara: SpeakerIdentity?,
        sameParagraphPrevSpeaker: SpeakerIdentity?,
        orderedCharacters: List<DetectedCharacter>,
        genderByName: Map<String, CharacterGender>,
        tracker: DialogueConversationTracker?
    ): SpeakerIdentity {
        // 1a. Lời dẫn ngay TRƯỚC câu thoại (VD: `Cô ấy nhìn anh bảo: "..."`)
        if (leadNarration.isNotBlank()) {
            val fromLead = extractSpeakerFromNarrationClause(leadNarration, orderedCharacters, genderByName)
            if (fromLead.isKnown) {
                return enrichGenderIfNeeded(fromLead, dialogueSlice)
            }
        }

        // 1b. Lời dẫn ngay SAU câu thoại (VD: `— Không đâu — cô bé khẽ lắc đầu đáp.`)
        if (tailNarration.isNotBlank()) {
            val fromTail = extractSpeakerFromNarrationClause(tailNarration, orderedCharacters, genderByName)
            if (fromTail.isKnown) {
                return enrichGenderIfNeeded(fromTail, dialogueSlice)
            }
        }

        // 2. Đoạn thoại bị ngắt đôi bởi lời dẫn chen giữa cùng 1 nhân vật (`— Không — cô nói — mình ổn`)
        if (sameParagraphPrevSpeaker != null && sameParagraphPrevSpeaker.isKnown && leadNarration.isNotBlank()) {
            return sameParagraphPrevSpeaker
        }

        // 3. Lead-in từ đoạn liền trước (VD: đoạn trước kết thúc bằng `Hắn lạnh giọng nói:`)
        if (pendingLeadFromPrevPara != null && pendingLeadFromPrevPara.isKnown) {
            return enrichGenderIfNeeded(pendingLeadFromPrevPara, dialogueSlice)
        }
        val prevTrimmed = previousParagraph?.trim().orEmpty()
        if (prevTrimmed.isNotEmpty() &&
            (prevTrimmed.endsWith(":") || containsStrictSpeechVerb(prevTrimmed.takeLast(80).lowercase(viLocale)))
        ) {
            val fromPrev = extractSpeakerFromNarrationClause(prevTrimmed, orderedCharacters, genderByName)
            if (fromPrev.isKnown) {
                return enrichGenderIfNeeded(fromPrev, dialogueSlice)
            }
        }

        // 4. Suy luận Nam/Nữ từ chính đại từ tự xưng & xưng hô đối đáp BÊN TRONG lời thoại
        val spokenGender = inferGenderFromSpokenDialogue(dialogueSlice)
        if (spokenGender != CharacterGender.UNKNOWN) {
            // Nếu khớp giới tính với người luân phiên trong hội thoại, gắn luôn tên nhân vật đó
            val alt = tracker?.suggestAlternatingSpeaker()
            if (alt != null && alt.gender == spokenGender && alt.characterName != null) {
                return alt
            }
            return SpeakerIdentity(characterName = null, gender = spokenGender)
        }

        // 5. Hội thoại luân phiên 2 lượt không ghi tên (`— Thật không?` / `— Thật mà!`)
        val alternating = tracker?.suggestAlternatingSpeaker()
        if (alternating != null && alternating.isKnown) {
            return alternating
        }

        return SpeakerIdentity(characterName = null, gender = CharacterGender.UNKNOWN)
    }

    private fun enrichGenderIfNeeded(base: SpeakerIdentity, dialogueSlice: String): SpeakerIdentity {
        if (base.gender != CharacterGender.UNKNOWN) return base
        val fromSpoken = inferGenderFromSpokenDialogue(dialogueSlice)
        return if (fromSpoken != CharacterGender.UNKNOWN) base.copy(gender = fromSpoken) else base
    }

    private fun extractLeadInSpeakerFromNarration(
        paragraph: String,
        characters: List<DetectedCharacter>
    ): SpeakerIdentity? {
        val trimmed = paragraph.trim()
        if (trimmed.isEmpty()) return null
        val lowerTail = trimmed.takeLast(90).lowercase(viLocale)
        if (!trimmed.endsWith(":") && !containsStrictSpeechVerb(lowerTail)) return null
        val ordered = characters.sortedByDescending { it.name.length }
        val genderByName = characters.associate { it.name.lowercase(viLocale) to it.gender }
        val speaker = extractSpeakerFromNarrationClause(trimmed, ordered, genderByName)
        return speaker.takeIf { it.isKnown }
    }

    /**
     * Bắt đúng CHỦ NGỮ của động từ dẫn thoại trong một vế dẫn truyện, bỏ qua tân ngữ sau `nhìn/với/cho/bảo/hỏi...`.
     * Ví dụ: `"Cô ấy mỉm cười nhìn anh rồi bảo:"` -> bỏ qua `"anh"` (sau `"nhìn"`), chọn `"Cô ấy"` -> FEMALE.
     */
    fun extractSpeakerFromNarrationClause(
        narrationClause: String,
        orderedCharacters: List<DetectedCharacter>,
        genderByName: Map<String, CharacterGender>
    ): SpeakerIdentity {
        val clean = narrationClause.trim(' ', '—', '–', '―', '-', ':', ',', ';')
        if (clean.length < 2) return SpeakerIdentity(null, CharacterGender.UNKNOWN)

        // Lấy câu cuối cùng của lời dẫn nếu lời dẫn gồm nhiều câu
        val sentences = splitRelativeSentences(clean)
        val focusClause = if (sentences.isNotEmpty()) {
            clean.substring(sentences.last().first, sentences.last().last + 1).trim()
        } else {
            clean
        }
        val focusLower = focusClause.lowercase(viLocale)

        // Tìm vị trí động từ dẫn thoại chính (ưu tiên động từ nói cuối cùng gần dấu `:` / thoại nhất)
        val speechVerbPos = findLastSpeechVerbIndex(focusLower)
        val subjectRegion = if (speechVerbPos > 0) {
            focusClause.substring(0, speechVerbPos)
        } else {
            focusClause
        }

        // 1. Tìm tên nhân vật ở vị trí CHỦ NGỮ (không đứng ngay sau từ dẫn tân ngữ như "nhìn", "với", "bảo")
        var bestCharName: String? = null
        var bestCharScore = Int.MIN_VALUE
        for (ch in orderedCharacters) {
            val name = ch.name
            var search = 0
            while (true) {
                val idx = focusClause.indexOf(name, startIndex = search, ignoreCase = true)
                if (idx < 0) break
                if (isWholeWordMatch(focusClause, idx, name.length)) {
                    val beforeText = focusClause.substring(0, idx)
                    val isObject = objectMarkerRegex.containsMatchIn(beforeText)
                    val isBeforeVerb = speechVerbPos < 0 || idx < speechVerbPos
                    var score = 0
                    if (!isObject) score += 100 else score -= 120
                    if (isBeforeVerb) score += 60
                    if (idx < subjectRegion.length) score += 20
                    // Ưu tiên chủ ngữ đứng gần đầu câu hơn tân ngữ cuối câu
                    score -= idx / 10
                    if (score > bestCharScore) {
                        bestCharScore = score
                        bestCharName = name
                    }
                }
                search = idx + name.length
            }
        }

        if (bestCharName != null && bestCharScore >= 40) {
            val knownGender = genderByName[bestCharName.lowercase(viLocale)] ?: CharacterGender.UNKNOWN
            val resolvedGender = if (knownGender != CharacterGender.UNKNOWN) {
                knownGender
            } else {
                inferSubjectGenderFromNarration(focusClause, speechVerbPos)
            }
            return SpeakerIdentity(bestCharName, resolvedGender)
        }

        // 2. Không có tên nhân vật -> suy luận giới tính từ CHỦ NGỮ đại từ/danh xưng
        val subjectGender = inferSubjectGenderFromNarration(focusClause, speechVerbPos)
        if (subjectGender != CharacterGender.UNKNOWN) {
            return SpeakerIdentity(null, subjectGender)
        }

        return SpeakerIdentity(null, CharacterGender.UNKNOWN)
    }

    /**
     * Suy luận giới tính của CHỦ NGỮ hành động nói trong vế dẫn truyện (tránh hòa 1–1 với tân ngữ).
     */
    fun inferSubjectGenderFromNarration(
        clause: String,
        speechVerbPos: Int = findLastSpeechVerbIndex(clause.lowercase(viLocale))
    ): CharacterGender {
        val lower = clause.lowercase(viLocale)
        if (lower.isBlank()) return CharacterGender.UNKNOWN

        var maleScore = 0
        var femaleScore = 0

        fun scoreCueList(cues: List<String>, isMale: Boolean) {
            val matchedRanges = ArrayList<IntRange>()
            for (cue in cues) {
                var search = 0
                while (true) {
                    val idx = lower.indexOf(cue, startIndex = search)
                    if (idx < 0) break
                    val range = idx until (idx + cue.length)
                    val overlaps = matchedRanges.any { it.first <= range.last && range.first <= it.last }
                    if (!overlaps && isWholeWordMatch(lower, idx, cue.length)) {
                        matchedRanges.add(range)
                        val before = lower.substring(0, idx)
                        val isObject = objectMarkerRegex.containsMatchIn(before)
                        val isBeforeVerb = speechVerbPos < 0 || idx < speechVerbPos
                        // Chủ ngữ đứng trước động từ và KHÔNG bị đánh dấu tân ngữ có trọng số rất lớn
                        val weight = when {
                            !isObject && isBeforeVerb && idx <= 24 -> 6
                            !isObject && isBeforeVerb -> 4
                            !isObject -> 2
                            else -> 0 // Bỏ qua hoàn toàn tân ngữ đứng sau "nhìn", "với", "cho", "bảo"...
                        }
                        if (isMale) maleScore += weight else femaleScore += weight
                    }
                    search = idx + cue.length
                }
            }
        }

        scoreCueList(maleSubjectCues, isMale = true)
        scoreCueList(femaleSubjectCues, isMale = false)

        return when {
            maleScore > femaleScore -> CharacterGender.MALE
            femaleScore > maleScore -> CharacterGender.FEMALE
            else -> CharacterGender.UNKNOWN
        }
    }

    /**
     * Suy luận giới tính Nam/Nữ từ chính đại từ tự xưng & xưng hô đối đáp BÊN TRONG lời thoại.
     */
    fun inferGenderFromSpokenDialogue(dialogueText: String): CharacterGender {
        val lower = dialogueText.lowercase(viLocale).trim()
        if (lower.length < 2) return CharacterGender.UNKNOWN

        var maleScore = 0
        var femaleScore = 0

        // 1. Tự xưng tuyệt đối rõ giới tính (thiếp, tiểu nữ, lão phu, bổn tọa, tại hạ...)
        if (containsAnyCue(lower, spokenMaleSelfStrong)) maleScore += 6
        if (containsAnyCue(lower, spokenFemaleSelfStrong)) femaleScore += 6

        // 2. Tự xưng làm chủ ngữ hành động ("anh hứa", "anh sẽ", "chị bảo", "mẹ không"...)
        if (maleSelfSubjectRegex.containsMatchIn(lower)) maleScore += 4
        if (femaleSelfSubjectRegex.containsMatchIn(lower)) femaleScore += 4

        // 3. Xưng hô đối đáp (người nói xưng "em/muội" và gọi "anh/huynh" -> Nữ; ngược lại -> Nam)
        val addressesMale = containsAnyCue(lower, addressingMaleVocatives)
        val addressesFemale = containsAnyCue(lower, addressingFemaleVocatives)
        val hasEmOrMuoi = containsWholeWord(lower, "em") || containsWholeWord(lower, "muội")
        val hasAnhOrHuynh = containsWholeWord(lower, "anh") || containsWholeWord(lower, "huynh")

        if (addressesMale && hasEmOrMuoi) femaleScore += 5
        else if (addressesMale && maleScore == 0) femaleScore += 3

        if (addressesFemale && hasAnhOrHuynh) maleScore += 5
        else if (addressesFemale && femaleScore == 0) maleScore += 3

        return when {
            maleScore > femaleScore && maleScore >= 3 -> CharacterGender.MALE
            femaleScore > maleScore && femaleScore >= 3 -> CharacterGender.FEMALE
            else -> CharacterGender.UNKNOWN
        }
    }

    // -------------------------------------------------------------------------
    // 3. Các hàm phân loại câu thoại vs lời dẫn truyện
    // -------------------------------------------------------------------------

    private fun isLikelyNarrationInterrupt(cleanPart: String): Boolean {
        if (cleanPart.length < 3) return false
        val lower = cleanPart.lowercase(viLocale)
        if (containsStrictSpeechVerb(lower)) {
            // Đảm bảo không phải câu thoại chứa chữ "nói/bảo" ở ngôi thứ 1 ("Mình nói thật đấy!")
            val startsFirstPerson = lower.startsWith("ta ") || lower.startsWith("tôi ") ||
                lower.startsWith("mình ") || lower.startsWith("em ") || lower.startsWith("tớ ") ||
                lower.startsWith("thiếp ") || lower.startsWith("không") || lower.startsWith("nhưng")
            if (!startsFirstPerson && !cleanPart.trimEnd().endsWith("?")) {
                return true
            }
        }
        // Dẫn truyện hành động ngôi thứ 3 sau gạch ngang thứ 2 ("— Anh khẽ cười rồi vuốt tóc cô bé.")
        val startsThirdPerson = thirdPersonNarrationOpeners.any { opener ->
            lower.startsWith(opener) && (opener.endsWith(" ") || lower.length == opener.length || !lower[opener.length].isLetter())
        }
        val hasAction = containsAnyCue(lower, narrationActionVerbs)
        if (startsThirdPerson && hasAction && !cleanPart.trimEnd().endsWith("?")) {
            return true
        }
        return false
    }

    private fun isStrongTrailingSpeechTag(afterComma: String): Boolean {
        if (afterComma.length < 4) return false
        val lower = afterComma.lowercase(viLocale)
        // Kiểm tra phần đầu ngay sau dấu phẩy (tối đa 48 ký tự) có phải [Chủ ngữ ngôi 3 / Tên riêng] + [động từ nói] không
        val head = afterComma.take(54)
        val headLower = head.lowercase(viLocale)
        if (!containsStrictSpeechVerb(headLower)) return false

        val startsThirdPerson = thirdPersonNarrationOpeners.any { opener ->
            headLower.startsWith(opener) && (opener.endsWith(" ") || headLower.length == opener.length || !headLower[opener.length].isLetter())
        }
        val startsCapitalizedName = head.firstOrNull()?.isUpperCase() == true &&
            !headLower.startsWith("ta ") && !headLower.startsWith("tôi ") &&
            !headLower.startsWith("mình ") && !headLower.startsWith("em ") &&
            !headLower.startsWith("anh ơi") && !headLower.startsWith("chị ơi")

        return (startsThirdPerson || startsCapitalizedName) && !lower.trimEnd().endsWith("?")
    }

    private fun isClearNarrationSentence(sentence: String): Boolean {
        val trimmed = sentence.trim()
        if (trimmed.length < 4) return false
        if (trimmed.endsWith("?") || trimmed.endsWith("!")) {
            // Câu hỏi/cảm thán thường là lời thoại, trừ khi có rõ động từ dẫn thoại ngôi 3 ở cuối
            val lower = trimmed.lowercase(viLocale)
            if (!containsStrictSpeechVerb(lower)) return false
        }
        val lower = trimmed.lowercase(viLocale)
        val startsThirdPerson = thirdPersonNarrationOpeners.any { opener ->
            lower.startsWith(opener) && (opener.endsWith(" ") || lower.length == opener.length || !lower[opener.length].isLetter())
        }
        if (startsThirdPerson) {
            val hasSpeechOrAction = containsStrictSpeechVerb(lower) || containsAnyCue(lower, narrationActionVerbs)
            if (hasSpeechOrAction) return true
            // Các từ chuyển cảnh rõ rệt như "Nói xong...", "Dứt lời...", "Nghe vậy..." luôn là dẫn truyện
            if (lower.startsWith("nói xong") || lower.startsWith("dứt lời") ||
                lower.startsWith("vừa nói") || lower.startsWith("nghe vậy") ||
                lower.startsWith("nghe thế") || lower.startsWith("thấy vậy")
            ) {
                return true
            }
        }
        // Tên riêng viết hoa đứng đầu câu kèm động từ dẫn thoại ("Lý Minh khẽ hỏi.")
        if (trimmed.first().isUpperCase() && containsStrictSpeechVerb(lower)) {
            val hasFirstPerson = containsAnyCue(lower, listOf("ta", "mình", "tôi", "tớ", "tao", "thiếp", "lão phu"))
            if (!hasFirstPerson) return true
        }
        return false
    }

    private fun looksLikeDirectSpokenSentence(sentence: String, isFirstAfterColon: Boolean): Boolean {
        val trimmed = sentence.trim()
        if (trimmed.length < 2) return false
        if (isClearNarrationSentence(trimmed)) return false
        val lower = trimmed.lowercase(viLocale)
        if (trimmed.endsWith("?") || trimmed.endsWith("!")) return true
        if (containsAnyCue(lower, directSpeechPronounCues)) return true
        if (directSpeechInterjections.any { lower.startsWith(it) }) return true
        // Câu đầu ngay sau `nói:` / `bảo:` vẫn có thể là lời thoại ngắn ("Đi thôi.", "Không được đâu.")
        return isFirstAfterColon && trimmed.length <= 180
    }

    private fun splitRelativeSentences(text: String): List<IntRange> {
        if (text.isBlank()) return emptyList()
        val boundaries = sentenceBoundaryRegex.findAll(text).toList()
        val result = ArrayList<IntRange>(boundaries.size + 1)
        var start = 0
        for (b in boundaries) {
            if (b.range.first > start) {
                result.add(start until b.range.first)
            }
            start = b.range.last + 1
        }
        if (start < text.length) {
            result.add(start until text.length)
        }
        return result
    }

    private fun findLastSpeechVerbIndex(lowerText: String): Int {
        var bestIdx = -1
        for (verb in strictSpeechVerbs) {
            var search = 0
            while (true) {
                val idx = lowerText.indexOf(verb, startIndex = search)
                if (idx < 0) break
                if (isWholeWordMatch(lowerText, idx, verb.length) && idx > bestIdx) {
                    bestIdx = idx
                }
                search = idx + verb.length
            }
        }
        return bestIdx
    }

    fun containsStrictSpeechVerb(lowerText: String): Boolean {
        return strictSpeechVerbs.any { verb ->
            val idx = lowerText.indexOf(verb)
            idx >= 0 && isWholeWordMatch(lowerText, idx, verb.length)
        }
    }

    private fun containsAnyCue(lowerText: String, cues: List<String>): Boolean {
        return cues.any { cue -> containsWholeWord(lowerText, cue) }
    }

    private fun containsWholeWord(lowerText: String, word: String): Boolean {
        var search = 0
        while (true) {
            val idx = lowerText.indexOf(word, startIndex = search)
            if (idx < 0) return false
            if (isWholeWordMatch(lowerText, idx, word.length)) return true
            search = idx + word.length
        }
    }

    private fun isWholeWordMatch(text: String, startIndex: Int, length: Int): Boolean {
        val beforeOk = startIndex == 0 || !text[startIndex - 1].isLetterOrDigit()
        val endIndex = startIndex + length
        val afterOk = endIndex >= text.length || !text[endIndex].isLetterOrDigit()
        return beforeOk && afterOk
    }
}
