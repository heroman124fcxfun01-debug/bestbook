package com.example.audio

import java.util.Locale

enum class CharacterGender(val storageKey: String, val label: String) {
    MALE("male", "Nam"),
    FEMALE("female", "Nữ"),
    UNKNOWN("unknown", "Chưa rõ");

    companion object {
        fun fromKey(key: String?): CharacterGender {
            return entries.firstOrNull { it.storageKey.equals(key, ignoreCase = true) } ?: UNKNOWN
        }
    }
}

data class DetectedCharacter(
    val name: String,
    val mentionCount: Int,
    val dialogueCount: Int = 0,
    val gender: CharacterGender = CharacterGender.UNKNOWN
) {
    /** Số lượt hiển thị ưu tiên số lượt thoại thực tế, dự phòng bằng số lần xuất hiện. */
    val displayTurnCount: Int
        get() = if (dialogueCount > 0) dialogueCount else mentionCount
}

data class CharacterScanSummary(
    val characters: List<DetectedCharacter>,
    val totalDialogues: Int = 0,
    val maleDialogues: Int = 0,
    val femaleDialogues: Int = 0
)

data class DialogueAttribution(
    val characterName: String?,
    val gender: CharacterGender,
    val isDialogue: Boolean
)

/**
 * 100% Offline character extraction, dialogue turn counter & male/female dialogue attribution engine.
 * - Hỗ trợ quét cuốn sách theo luồng từng chương (streaming) trên nền Dispatchers.Default, không ngốn RAM.
 * - Phân tích dấu thoại (-, –, —, "...", “...”, «...») và động từ dẫn thoại tiếng Việt.
 * - Trả về tối đa 7 nhân vật có tần suất thoại cao nhất kèm giới tính Nam/Nữ suy luận.
 */
object StoryCharacterScanner {

    private val speechVerbs = listOf(
        "nói", "hỏi", "đáp", "trả lời", "cười", "khẽ nói", "thì thầm", "quát",
        "hét", "lẩm bẩm", "bảo", "gọi", "thở dài", "nhíu mày", "gật đầu",
        "lắc đầu", "mỉm cười", "lạnh giọng", "trầm giọng", "thầm nghĩ", "kêu",
        "thốt lên", "ngập ngừng", "trấn an", "nhắc", "phản bác", "giải thích",
        "tuyên bố", "ra lệnh", "cười nhạt", "cười lạnh", "nói nhỏ", "nói tiếp",
        "cất tiếng", "lên tiếng", "mở miệng", "gằn giọng", "rít lên", "hừ lạnh",
        "phán", "dặn", "khuyên", "than", "khen", "mắng", "chửi", "hỏi nhỏ",
        "said", "asked", "replied", "whispered", "shouted", "muttered"
    )

    // Matches 2 to 4 capitalized words (supports full Vietnamese diacritics)
    private val multiWordNameRegex = Regex(
        """(?<![\p{L}\p{N}])(\p{Lu}\p{Ll}+(?:[\s\-]+\p{Lu}\p{Ll}+){1,3})(?![\p{L}\p{N}])"""
    )

    // Case-sensitive capitalized single name followed by optional adverb + case-insensitive speech verb
    private val singleNameBeforeVerbRegex = Regex(
        """(?<![\p{L}\p{N}])(\p{Lu}\p{Ll}{1,14})\s+(?i:(?:khẽ\s+|chậm rãi\s+|lạnh lùng\s+|nhẹ nhàng\s+|vội\s+|liền\s+|bèn\s+|cũng\s+|lập tức\s+)?(?:${speechVerbs.joinToString("|") { Regex.escape(it) }}))(?![\p{L}\p{N}])"""
    )

    private val dialogueOpeningMarkers = listOf("\"", "“", "«", "- ", "– ", "— ", "—", "–", "-")

    private val maleTitleAndPronounCues = listOf(
        "hắn", "chàng", "anh ấy", "anh ta", "ông ấy", "ông ta", "lão", "lão gia",
        "lão già", "lão nhân", "thầy", "huynh", "sư huynh", "đại ca", "ca ca",
        "thiếu gia", "công tử", "tiền bối", "đạo trưởng", "hoàng thượng", "bệ hạ",
        "vương gia", "thái tử", "tướng quân", "đàn ông", "nam tử", "nam nhân",
        "thiếu niên", "thanh niên", "cậu ấy", "cậu ta", "chàng trai", "gã",
        "chú", "bác", "ông", "bố", "ba", "cha", "anh"
    )

    private val femaleTitleAndPronounCues = listOf(
        "nàng", "cô ấy", "cô ta", "cô gái", "chị ấy", "bà ấy", "bà ta", "bà lão",
        "mẹ", "má", "em gái", "muội", "sư muội", "sư tỷ", "tỷ tỷ", "tỉ tỉ",
        "tiểu thư", "công chúa", "hoàng hậu", "phi tần", "quý phi", "nữ tử",
        "nữ nhân", "thiếu nữ", "tiên tử", "nữ hiệp", "thị nữ", "a hoàn",
        "người phụ nữ", "cô nương", "nữ sinh", "cô bé", "chị", "cô", "bà"
    )

    private val maleMiddleOrGivenTokens = setOf(
        "văn", "đức", "quang", "hữu", "mạnh", "hoàng", "hùng", "dũng", "cường",
        "tuấn", "tùng", "nam", "bắc", "phong", "long", "hải", "sơn", "thành",
        "đạt", "khải", "khoa", "kiệt", "lâm", "minh", "nhật", "phúc", "quân",
        "thái", "thắng", "thịnh", "toàn", "trí", "trọng", "trung", "vũ", "viêm",
        "thiên", "hạo", "hàn", "lăng", "tiêu", "diệp", "trần", "vương"
    )

    private val femaleMiddleOrGivenTokens = setOf(
        "thị", "ngọc", "thu", "mai", "lan", "hương", "thảo", "linh", "nhi",
        "nguyệt", "tuyết", "yến", "dao", "vy", "my", "trinh", "trang", "nhung",
        "oanh", "phượng", "quyên", "quỳnh", "tâm", "thúy", "tiên", "trâm",
        "trúc", "uyên", "vân", "xuân", "diễm", "dung", "duyên", "hà", "hạnh",
        "hiền", "hoa", "hồng", "huệ", "huyền", "khánh", "kiều", "lệ", "liên",
        "ly", "nga", "ngân", "nhã", "như", "nhiên", "nương", "muội", "tỷ"
    )

    private val stopWords = setOf(
        // Structural & headings
        "chương", "phần", "quyển", "hồi", "tiết", "mục", "tập", "tác giả", "lời mở đầu",
        "lời nói đầu", "mục lục", "kết thúc", "ngoại truyện", "phụ lục", "chú thích",
        // Common Vietnamese sentence starters & function words
        "một", "hai", "ba", "bốn", "năm", "sáu", "bảy", "tám", "chín", "mười",
        "nhưng", "tuy", "tuy nhiên", "trong", "ngoài", "khi", "nếu", "bởi", "bởi vì",
        "sau", "sau đó", "trước", "trước đó", "vừa", "đột nhiên", "bỗng", "bỗng nhiên",
        "thấy", "nghe", "nhìn", "không", "chẳng", "chưa", "cũng", "vẫn", "đang", "đã", "sẽ",
        "hắn", "nàng", "chàng", "y", "ta", "ngươi", "mình", "tôi", "cậu", "họ", "chúng",
        "chúng ta", "chúng tôi", "mọi người", "tất cả", "đây", "đó", "kia", "này",
        "thế", "vậy", "thế nhưng", "vì vậy", "cho nên", "sao", "thật", "quá", "rất",
        "hôm nay", "hôm qua", "ngày mai", "lúc này", "lúc đó", "khi đó", "sau này",
        "bây giờ", "hiện tại", "đêm nay", "sáng nay", "chiều nay", "tối nay",
        "bên trong", "bên ngoài", "phía trước", "phía sau", "trên trời", "dưới đất",
        "thế giới", "cuộc đời", "cuộc sống", "thời gian", "không gian", "sự thật",
        "điều này", "chuyện này", "việc này", "lần này", "lần đầu", "cuối cùng",
        "từ từ", "dần dần", "lập tức", "ngay lập tức", "bất ngờ", "dường như",
        "chính là", "quả nhiên", "thậm chí", "mặc dù", "dẫu sao", "nói chung",
        "có lẽ", "có thể", "chắc chắn", "đương nhiên", "tất nhiên", "hiển nhiên",
        "ánh mắt", "đôi mắt", "gương mặt", "khuôn mặt", "bàn tay", "cánh tay",
        "giọng nói", "tiếng cười", "lời nói", "bước chân", "trái tim", "tâm trạng",
        "cảm giác", "suy nghĩ", "ý nghĩ", "ký ức", "giấc mơ", "bóng dáng", "thân hình",
        "mặt trời", "ánh trăng", "bầu trời", "cơn gió", "cơn mưa", "mùa xuân",
        "mùa hạ", "mùa thu", "mùa đông", "buổi sáng", "buổi chiều", "buổi tối",
        // English common non-character capitalized phrases
        "the", "and", "but", "then", "when", "what", "where", "this", "that", "there", "chapter", "part"
    )

    private val leadingNoiseWords = setOf(
        "khi", "nếu", "vì", "do", "nhưng", "mà", "còn", "và", "hay", "hoặc",
        "trong", "ngoài", "trên", "dưới", "giữa", "sau", "trước", "cạnh", "bên",
        "thấy", "nghe", "nhìn", "gặp", "hỏi", "gọi", "bảo", "nói", "cười",
        "theo", "cùng", "với", "cho", "của", "bị", "được", "tại", "về", "đến",
        "từ", "qua", "bỗng", "chợt", "vừa", "đã", "đang", "sẽ", "vẫn", "cũng",
        "không", "chẳng", "chỉ", "rồi", "lại", "như", "tuy", "dù", "mặc",
        "lúc", "ngày", "đêm", "sáng", "chiều", "tối", "hôm", "một", "hai", "ba",
        "những", "các", "mọi", "toàn", "cả", "đây", "đó", "kia", "này"
    )

    private val trailingNoiseWords = setOf(
        "nói", "hỏi", "đáp", "cười", "khóc", "nhìn", "thấy", "nghe", "đi", "đến",
        "về", "lại", "ra", "vào", "lên", "xuống", "rồi", "cũng", "vẫn", "đã", "đang",
        "sẽ", "không", "chẳng", "liền", "bèn", "khẽ", "vội", "chợt", "bỗng", "là", "có"
    )

    /**
     * Bộ tích lũy quét từng chương theo luồng (streaming) — tránh nạp toàn bộ sách vào RAM cùng lúc.
     */
    class StreamingCharacterAccumulator {
        private val scoreMap = HashMap<String, Int>()
        private val mentionMap = HashMap<String, Int>()
        private val dialogueTurnMap = HashMap<String, Int>()
        private val maleCueMap = HashMap<String, Int>()
        private val femaleCueMap = HashMap<String, Int>()
        private val displayMap = HashMap<String, String>()
        private var totalParagraphs = 0
        private var totalDialogues = 0
        private var maleDialogues = 0
        private var femaleDialogues = 0

        fun ingestChapter(paragraphs: List<String>) {
            var prevTrimmed = ""
            var prevCandidates = emptyList<String>()
            var prevHasLeadIn = false

            for (paragraph in paragraphs) {
                if (com.example.data.ReaderMediaToken.isImageParagraph(paragraph)) continue
                val trimmed = paragraph.trim()
                if (trimmed.length < 3) continue
                totalParagraphs++

                val lower = trimmed.lowercase(Locale("vi", "VN"))
                val isDialogue = isDialogueParagraph(trimmed)
                val hasSpeechVerb = containsSpeechVerb(lower)
                val hasSpeechCue = isDialogue || hasSpeechVerb || trimmed.contains(':')

                val paraCandidates = ArrayList<Pair<String, Int>>() // key -> startIndex
                val outsideQuotes = if (isDialogue) stripQuotedSegments(trimmed) else trimmed

                // 1. Multi-word proper names (2..4 capitalized words)
                for (match in multiWordNameRegex.findAll(trimmed)) {
                    val candidate = match.groupValues[1]
                    val startIdx = match.range.first
                    val cleaned = cleanCandidateName(candidate) ?: continue
                    val key = cleaned.lowercase(Locale("vi", "VN"))
                    if (isStopWord(key)) continue
                    val isSentenceStart = startIdx == 0 ||
                        (startIdx >= 2 && trimmed[startIdx - 2] in charArrayOf('.', '!', '?', '…', ':', '"', '“'))
                    val weight = when {
                        hasSpeechCue && !isSentenceStart -> 4
                        hasSpeechCue -> 3
                        !isSentenceStart -> 2
                        else -> 1
                    }
                    registerCandidate(key, cleaned, weight)
                    paraCandidates.add(key to startIdx)
                    accumulateContextGender(key, lower, startIdx, cleaned.length)
                }

                // 2. Single-word proper names directly paired with a speech verb (e.g., "An cười đáp:")
                if (hasSpeechCue) {
                    for (match in singleNameBeforeVerbRegex.findAll(trimmed)) {
                        val single = match.groupValues[1]
                        if (single.length >= 2) {
                            val cleaned = cleanCandidateName(single) ?: continue
                            val key = cleaned.lowercase(Locale("vi", "VN"))
                            if (isStopWord(key)) continue
                            registerCandidate(key, cleaned, 4)
                            paraCandidates.add(key to match.range.first)
                            accumulateContextGender(key, lower, match.range.first, cleaned.length)
                        }
                    }
                }

                // 3. Dialogue turn attribution & gender dialogue counting
                if (isDialogue) {
                    totalDialogues++
                    var attributedKey: String? = null

                    // 3a. Candidate directly before speech verb or colon inside this paragraph
                    for ((key, startIdx) in paraCandidates) {
                        val after = lower.substring((startIdx + key.length).coerceAtMost(lower.length)).take(36)
                        if (after.startsWith(":") || containsSpeechVerb(after)) {
                            attributedKey = key
                            break
                        }
                    }

                    // 3b. Candidate outside quotes in this dialogue paragraph
                    if (attributedKey == null && outsideQuotes.isNotBlank()) {
                        val outLower = outsideQuotes.lowercase(Locale("vi", "VN"))
                        for ((key, _) in paraCandidates) {
                            val idx = outLower.indexOf(key)
                            if (idx >= 0 && isWholeWordMatch(outLower, idx, key.length)) {
                                attributedKey = key
                                break
                            }
                        }
                    }

                    // 3c. Pure dialogue following a lead-in paragraph ("Vương Lâm lạnh giọng nói:")
                    if (attributedKey == null && prevHasLeadIn && prevCandidates.isNotEmpty()) {
                        attributedKey = prevCandidates.last()
                    }

                    if (attributedKey != null) {
                        dialogueTurnMap[attributedKey] = (dialogueTurnMap[attributedKey] ?: 0) + 1
                        scoreMap[attributedKey] = (scoreMap[attributedKey] ?: 0) + 5
                    }

                    // Count overall Male/Female dialogue turns (from outside quotes or lead-in context)
                    val cueText = if (outsideQuotes.length >= 4) {
                        outsideQuotes.lowercase(Locale("vi", "VN"))
                    } else if (prevHasLeadIn) {
                        prevTrimmed.lowercase(Locale("vi", "VN"))
                    } else {
                        lower
                    }
                    when (inferGenderFromText(cueText)) {
                        CharacterGender.MALE -> {
                            maleDialogues++
                            if (attributedKey != null) {
                                maleCueMap[attributedKey] = (maleCueMap[attributedKey] ?: 0) + 2
                            }
                        }
                        CharacterGender.FEMALE -> {
                            femaleDialogues++
                            if (attributedKey != null) {
                                femaleCueMap[attributedKey] = (femaleCueMap[attributedKey] ?: 0) + 2
                            }
                        }
                        CharacterGender.UNKNOWN -> Unit
                    }
                } else if (hasSpeechVerb && trimmed.endsWith(":") && paraCandidates.isNotEmpty()) {
                    // Explicit speech introducer ending in ":" counts as a strong speaking cue
                    val leadSpeaker = paraCandidates.last().first
                    dialogueTurnMap[leadSpeaker] = (dialogueTurnMap[leadSpeaker] ?: 0) + 1
                    scoreMap[leadSpeaker] = (scoreMap[leadSpeaker] ?: 0) + 3
                }

                prevTrimmed = trimmed
                prevCandidates = paraCandidates.map { it.first }
                prevHasLeadIn = trimmed.endsWith(":") || (hasSpeechVerb && !isDialogue)
            }
        }

        private fun registerCandidate(key: String, displayName: String, weight: Int) {
            scoreMap[key] = (scoreMap[key] ?: 0) + weight
            mentionMap[key] = (mentionMap[key] ?: 0) + 1
            if (key !in displayMap) {
                displayMap[key] = displayName
            }
        }

        private fun accumulateContextGender(key: String, lowerParagraph: String, startIdx: Int, length: Int) {
            val winStart = (startIdx - 28).coerceAtLeast(0)
            val winEnd = (startIdx + length + 32).coerceAtMost(lowerParagraph.length)
            if (winStart >= winEnd) return
            val window = lowerParagraph.substring(winStart, winEnd)
            when (inferGenderFromText(window)) {
                CharacterGender.MALE -> maleCueMap[key] = (maleCueMap[key] ?: 0) + 1
                CharacterGender.FEMALE -> femaleCueMap[key] = (femaleCueMap[key] ?: 0) + 1
                CharacterGender.UNKNOWN -> Unit
            }
        }

        fun buildSummary(maxCharacters: Int = 7): CharacterScanSummary {
            if (scoreMap.isEmpty() || maxCharacters <= 0) {
                return CharacterScanSummary(
                    characters = emptyList(),
                    totalDialogues = totalDialogues,
                    maleDialogues = maleDialogues,
                    femaleDialogues = femaleDialogues
                )
            }

            val sortedKeys = scoreMap.entries
                .filter { (key, score) ->
                    val mentions = mentionMap[key] ?: 0
                    val dialogues = dialogueTurnMap[key] ?: 0
                    val wordCount = key.split(' ').size
                    if (totalParagraphs <= 25) {
                        mentions >= 1 && (dialogues >= 1 || score >= 2)
                    } else {
                        (dialogues >= 1 && mentions >= 2) || (mentions >= 2 && (wordCount >= 2 || score >= 6))
                    }
                }
                .sortedWith(
                    compareByDescending<Map.Entry<String, Int>> { dialogueTurnMap[it.key] ?: 0 }
                        .thenByDescending { it.value }
                        .thenByDescending { mentionMap[it.key] ?: 0 }
                        .thenBy { it.key }
                )

            val selected = mutableListOf<DetectedCharacter>()
            val selectedLower = mutableListOf<String>()

            for (entry in sortedKeys) {
                if (selected.size >= maxCharacters) break
                val key = entry.key
                val isDuplicateSubToken = selectedLower.any { existing ->
                    val existingParts = existing.split(' ')
                    val keyParts = key.split(' ')
                    (keyParts.size == 1 && existingParts.size >= 2 && key in existingParts) ||
                        (existingParts.size == 1 && keyParts.size >= 2 && existing in keyParts)
                }
                if (isDuplicateSubToken) continue

                val display = displayMap[key] ?: key
                val dialogues = dialogueTurnMap[key] ?: 0
                val mentions = mentionMap[key] ?: 1
                val inferredGender = resolveCharacterGender(
                    key = key,
                    maleScore = maleCueMap[key] ?: 0,
                    femaleScore = femaleCueMap[key] ?: 0
                )

                selected.add(
                    DetectedCharacter(
                        name = display,
                        mentionCount = mentions,
                        dialogueCount = dialogues,
                        gender = inferredGender
                    )
                )
                selectedLower.add(key)
            }

            return CharacterScanSummary(
                characters = selected,
                totalDialogues = totalDialogues,
                maleDialogues = maleDialogues,
                femaleDialogues = femaleDialogues
            )
        }

        private fun resolveCharacterGender(
            key: String,
            maleScore: Int,
            femaleScore: Int
        ): CharacterGender {
            if (maleScore > femaleScore && maleScore >= 1) return CharacterGender.MALE
            if (femaleScore > maleScore && femaleScore >= 1) return CharacterGender.FEMALE
            // Tie-breaker using common Vietnamese given/middle name cues
            val tokens = key.split(' ')
            var m = 0
            var f = 0
            for (t in tokens) {
                if (t in femaleMiddleOrGivenTokens) f += 1
                if (t in maleMiddleOrGivenTokens) m += 1
            }
            return when {
                f > m -> CharacterGender.FEMALE
                m > f -> CharacterGender.MALE
                else -> CharacterGender.UNKNOWN
            }
        }
    }

    /**
     * Scans chapter paragraphs offline and returns up to [maxCharacters] (default 7)
     * most frequently speaking story characters.
     */
    fun scanTopCharacters(
        chaptersParagraphs: List<List<String>>,
        maxCharacters: Int = 7
    ): List<DetectedCharacter> {
        if (chaptersParagraphs.isEmpty() || maxCharacters <= 0) return emptyList()
        val acc = StreamingCharacterAccumulator()
        for (chapter in chaptersParagraphs) {
            acc.ingestChapter(chapter)
        }
        return acc.buildSummary(maxCharacters).characters
    }

    data class ParagraphVoiceSegment(
        val startCharOffset: Int,
        val endCharOffset: Int,
        val isDialogue: Boolean
    )

    private val strictDialogueSpeechVerbs = listOf(
        "nói", "hỏi", "đáp", "trả lời", "khẽ nói", "thì thầm", "quát",
        "hét", "lẩm bẩm", "bảo", "lạnh giọng", "trầm giọng", "kêu lên",
        "thốt lên", "trấn an", "phản bác", "giải thích", "tuyên bố",
        "ra lệnh", "cười nói", "nói nhỏ", "nói tiếp", "cất tiếng",
        "lên tiếng", "mở miệng", "gằn giọng", "rít lên", "hừ lạnh",
        "phán", "dặn", "khuyên", "mắng", "chửi", "hỏi nhỏ", "gọi lớn",
        "quát lớn", "hét lên", "đáp lời", "lên giọng", "nhỏ giọng",
        "said", "asked", "replied", "whispered", "shouted", "muttered"
    )

    private val quotedSpanRegex = Regex("""“([^”]{1,1200})”|"([^"]{1,1200})"|«([^»]{1,1200})»""")

    /**
     * Trả về danh sách các vùng trích dẫn thoại thực sự trong [text], tự động loại trừ các từ/cụm
     * đặt trong ngoặc kép để nhấn mạnh thuật ngữ trong lời kể (ví dụ: cảnh giới "Kim Đan", quy tắc "1%").
     */
    private fun findGenuineQuotedDialogueRanges(text: String): List<IntRange> {
        val result = ArrayList<IntRange>()
        for (match in quotedSpanRegex.findAll(text)) {
            val inner = (match.groups[1]?.value ?: match.groups[2]?.value ?: match.groups[3]?.value).orEmpty().trim()
            if (inner.isEmpty()) continue
            val wordCount = inner.split(Regex("""\s+""")).count { it.isNotBlank() }
            val hasSpeechPunct = inner.endsWith(".") || inner.endsWith("!") || inner.endsWith("?") ||
                inner.endsWith("…") || inner.endsWith(",") || inner.endsWith(";") || inner.endsWith("...")
            val beforeStart = (match.range.first - 48).coerceAtLeast(0)
            val beforeChunk = text.substring(beforeStart, match.range.first).trimEnd()
            val afterEnd = (match.range.last + 1 + 48).coerceAtMost(text.length)
            val afterChunk = text.substring((match.range.last + 1).coerceAtMost(text.length), afterEnd).trimStart()
            val precededByColonOrSpeech = beforeChunk.endsWith(":") ||
                beforeChunk.endsWith(",") ||
                containsStrictSpeechVerb(beforeChunk.lowercase(Locale("vi", "VN")))
            val followedBySpeech = containsStrictSpeechVerb(afterChunk.take(36).lowercase(Locale("vi", "VN")))

            val isRealSpokenQuote = when {
                match.range.first <= 2 && (wordCount >= 2 || hasSpeechPunct) -> true
                hasSpeechPunct && (wordCount >= 2 || precededByColonOrSpeech || followedBySpeech) -> true
                (precededByColonOrSpeech || followedBySpeech) && inner.length >= 2 -> true
                wordCount >= 5 && inner.length >= 20 -> true
                else -> false
            }
            if (isRealSpokenQuote) {
                result.add(match.range)
            }
        }
        return result
    }

    /**
     * Tách một đoạn văn có xen kẽ lời dẫn truyện và lời thoại nhân vật thành các phân đoạn liên tiếp
     * (ví dụ: `Lý Minh khẽ nói: "Đi thôi!"` -> `[Lời dẫn truyện, Lời thoại]`) để giữ trọn giọng dẫn truyện
     * cho mọi câu kể và chỉ đổi sang giọng nhân vật / Nam / Nữ đúng lúc nhân vật mở miệng nói.
     */
    fun splitParagraphNarrationAndDialogue(paragraph: String): List<ParagraphVoiceSegment> {
        if (paragraph.isBlank()) return emptyList()
        val firstNonWs = paragraph.indexOfFirst { !it.isWhitespace() }.coerceAtLeast(0)
        val trimmed = paragraph.trim()
        if (trimmed.isEmpty()) return emptyList()

        // Đường kẻ phân cách (--- / ===) không phải lời thoại
        if (trimmed.all { it == '-' || it == '–' || it == '—' || it == '=' || it == '*' || it.isWhitespace() }) {
            return listOf(ParagraphVoiceSegment(0, paragraph.length, isDialogue = false))
        }

        // Đoạn bắt đầu bằng gạch ngang đối thoại ("— ...", "- ...", "– ...")
        val startsWithDash = (trimmed.startsWith("- ") || trimmed.startsWith("– ") || trimmed.startsWith("— ") ||
            (trimmed.length >= 3 && (trimmed[0] == '—' || trimmed[0] == '–') && trimmed[1].isLetter()))
        if (startsWithDash) {
            return listOf(ParagraphVoiceSegment(0, paragraph.length, isDialogue = true))
        }

        val quoteRanges = findGenuineQuotedDialogueRanges(paragraph)
        if (quoteRanges.isEmpty()) {
            // Ngoại lệ: câu thoại mở ngoặc kép không đóng ngoặc ở cuối đoạn
            val startsWithOpenQuote = (trimmed.startsWith("\"") || trimmed.startsWith("“") || trimmed.startsWith("«")) &&
                trimmed.length >= 6
            return listOf(ParagraphVoiceSegment(0, paragraph.length, isDialogue = startsWithOpenQuote))
        }

        val segments = ArrayList<ParagraphVoiceSegment>()
        var cursor = 0
        for (qr in quoteRanges) {
            if (qr.first > cursor) {
                val lead = paragraph.substring(cursor, qr.first)
                if (lead.any { it.isLetterOrDigit() }) {
                    segments.add(ParagraphVoiceSegment(cursor, qr.first, isDialogue = false))
                }
            }
            val segEnd = (qr.last + 1).coerceAtMost(paragraph.length)
            val dialSlice = paragraph.substring(qr.first, segEnd)
            if (dialSlice.any { it.isLetterOrDigit() }) {
                segments.add(ParagraphVoiceSegment(qr.first, segEnd, isDialogue = true))
            }
            cursor = segEnd
        }
        if (cursor < paragraph.length) {
            val tail = paragraph.substring(cursor)
            if (tail.any { it.isLetterOrDigit() }) {
                segments.add(ParagraphVoiceSegment(cursor, paragraph.length, isDialogue = false))
            }
        }
        return if (segments.isEmpty()) {
            listOf(ParagraphVoiceSegment(firstNonWs, paragraph.length, isDialogue = false))
        } else {
            segments
        }
    }

    /**
     * Determines whether [paragraph] is dialogue, which scanned character (if any) is speaking,
     * and the inferred gender (Nam/Nữ) for both named characters and unnamed/supporting dialogue.
     * QUAN TRỌNG: Đoạn kể chuyện thuần túy (không có lời thoại trực tiếp) LUÔN trả về `isDialogue = false`
     * để đọc bằng giọng dẫn truyện chính.
     */
    fun detectDialogueSpeakerAndGender(
        paragraph: String,
        previousParagraph: String?,
        characters: List<DetectedCharacter>
    ): DialogueAttribution {
        if (com.example.data.ReaderMediaToken.isImageParagraph(paragraph)) {
            return DialogueAttribution(null, CharacterGender.UNKNOWN, isDialogue = false)
        }
        val trimmed = paragraph.trim()
        if (trimmed.isEmpty()) {
            return DialogueAttribution(null, CharacterGender.UNKNOWN, isDialogue = false)
        }

        // Bắt buộc phải có lời thoại thực sự mới phân vai; lời kể thuần túy luôn dùng giọng dẫn truyện chính
        if (!isDialogueParagraph(trimmed)) {
            return DialogueAttribution(null, CharacterGender.UNKNOWN, isDialogue = false)
        }

        val characterNames = characters.map { it.name }
        val genderByName = characters.associate { it.name.lowercase(Locale("vi", "VN")) to it.gender }

        // 1. Try matching one of the scanned top-7 characters
        val matchedName = if (characterNames.isNotEmpty()) {
            detectSpeakerForParagraph(trimmed, previousParagraph, characterNames)
        } else {
            null
        }
        if (matchedName != null) {
            val knownGender = genderByName[matchedName.lowercase(Locale("vi", "VN"))]
                ?: CharacterGender.UNKNOWN
            val resolvedGender = if (knownGender != CharacterGender.UNKNOWN) {
                knownGender
            } else {
                inferGenderFromDialogueContext(trimmed, previousParagraph)
            }
            return DialogueAttribution(
                characterName = matchedName,
                gender = resolvedGender,
                isDialogue = true
            )
        }

        // 2. Unnamed / supporting dialogue -> classify Male vs Female gender
        val inferredGender = inferGenderFromDialogueContext(trimmed, previousParagraph)
        return DialogueAttribution(
            characterName = null,
            gender = inferredGender,
            isDialogue = true
        )
    }

    /**
     * Determines which scanned character (if any) is speaking in [paragraph].
     * Returns `null` when the paragraph is plain narration or cannot be attributed to a scanned character.
     */
    fun detectSpeakerForParagraph(
        paragraph: String,
        previousParagraph: String?,
        characterNames: List<String>
    ): String? {
        if (characterNames.isEmpty()) return null
        if (com.example.data.ReaderMediaToken.isImageParagraph(paragraph)) return null
        val trimmed = paragraph.trim()
        if (trimmed.isEmpty()) return null

        // Tuyệt đối không gán giọng nhân vật cho đoạn kể chuyện không chứa lời thoại
        if (!isDialogueParagraph(trimmed)) return null

        // Sort longer names first so "Lâm Thanh" matches before "Lâm"
        val orderedNames = characterNames.sortedByDescending { it.length }

        // 1. Direct attribution outside the spoken quotes in the current paragraph
        val outsideQuotes = stripQuotedSegments(trimmed)
        if (outsideQuotes.isNotBlank()) {
            for (name in orderedNames) {
                val idx = outsideQuotes.indexOf(name, ignoreCase = true)
                if (idx >= 0 && isWholeWordMatch(outsideQuotes, idx, name.length)) {
                    val after = outsideQuotes.substring((idx + name.length).coerceAtMost(outsideQuotes.length))
                    val nearWindow = after.take(40).lowercase(Locale("vi", "VN"))
                    if (nearWindow.startsWith(":") || containsStrictSpeechVerb(nearWindow)) {
                        return name
                    }
                }
            }
            for (name in orderedNames) {
                val idx = outsideQuotes.indexOf(name, ignoreCase = true)
                if (idx >= 0 && isWholeWordMatch(outsideQuotes, idx, name.length)) {
                    return name
                }
            }
        }

        // 2. Pure dialogue paragraph ("..." or "— ...") with speaker introduced at the end of previous paragraph
        val prev = previousParagraph?.trim().orEmpty()
        if (prev.isNotEmpty() && (prev.endsWith(":") || containsStrictSpeechVerb(prev.lowercase(Locale("vi", "VN"))))) {
            var bestName: String? = null
            var bestPos = -1
            for (name in orderedNames) {
                val idx = prev.lastIndexOf(name, ignoreCase = true)
                if (idx > bestPos && isWholeWordMatch(prev, idx, name.length)) {
                    bestPos = idx
                    bestName = name
                }
            }
            if (bestName != null) return bestName
        }

        return null
    }

    fun isDialogueParagraph(trimmed: String): Boolean {
        if (trimmed.isEmpty()) return false
        if (trimmed.all { it == '-' || it == '–' || it == '—' || it == '=' || it == '*' || it.isWhitespace() }) {
            return false
        }
        if (trimmed.startsWith("- ") || trimmed.startsWith("– ") || trimmed.startsWith("— ")) {
            return trimmed.length >= 4
        }
        if ((trimmed[0] == '—' || trimmed[0] == '–') && trimmed.length >= 3 && trimmed[1].isLetter()) {
            return true
        }
        if (findGenuineQuotedDialogueRanges(trimmed).isNotEmpty()) {
            return true
        }
        // Đoạn mở ngoặc kép nhưng không đóng ở cuối đoạn (thoại dài nhiều đoạn)
        if ((trimmed.startsWith("\"") || trimmed.startsWith("“") || trimmed.startsWith("«")) && trimmed.length >= 6) {
            val closeChar = when (trimmed[0]) {
                '“' -> '”'
                '«' -> '»'
                else -> '"'
            }
            if (trimmed.indexOf(closeChar, startIndex = 1) < 0) {
                return true
            }
        }
        return false
    }

    private fun containsSpeechVerb(lowerText: String): Boolean {
        return speechVerbs.any { verb ->
            val idx = lowerText.indexOf(verb)
            idx >= 0 && isWholeWordMatch(lowerText, idx, verb.length)
        }
    }

    private fun containsStrictSpeechVerb(lowerText: String): Boolean {
        return strictDialogueSpeechVerbs.any { verb ->
            val idx = lowerText.indexOf(verb)
            idx >= 0 && isWholeWordMatch(lowerText, idx, verb.length)
        }
    }

    private fun inferGenderFromDialogueContext(
        trimmedParagraph: String,
        previousParagraph: String?
    ): CharacterGender {
        val outsideQuotes = stripQuotedSegments(trimmedParagraph)
        if (outsideQuotes.length >= 2) {
            val fromOutside = inferGenderFromText(outsideQuotes.lowercase(Locale("vi", "VN")))
            if (fromOutside != CharacterGender.UNKNOWN) return fromOutside
        }
        val prev = previousParagraph?.trim().orEmpty()
        if (prev.isNotEmpty() && (prev.endsWith(":") || containsStrictSpeechVerb(prev.lowercase(Locale("vi", "VN"))))) {
            val fromPrev = inferGenderFromText(prev.lowercase(Locale("vi", "VN")))
            if (fromPrev != CharacterGender.UNKNOWN) return fromPrev
        }
        return CharacterGender.UNKNOWN
    }

    private fun inferGenderFromText(lowerText: String): CharacterGender {
        if (lowerText.isBlank()) return CharacterGender.UNKNOWN
        var maleHits = 0
        var femaleHits = 0
        for (cue in maleTitleAndPronounCues) {
            val idx = lowerText.indexOf(cue)
            if (idx >= 0 && isWholeWordMatch(lowerText, idx, cue.length)) {
                maleHits++
            }
        }
        for (cue in femaleTitleAndPronounCues) {
            val idx = lowerText.indexOf(cue)
            if (idx >= 0 && isWholeWordMatch(lowerText, idx, cue.length)) {
                femaleHits++
            }
        }
        return when {
            maleHits > femaleHits -> CharacterGender.MALE
            femaleHits > maleHits -> CharacterGender.FEMALE
            else -> CharacterGender.UNKNOWN
        }
    }

    private fun cleanCandidateName(raw: String): String? {
        val words = raw.trim().split(Regex("""\s+""")).filter { it.isNotBlank() }.toMutableList()
        while (words.isNotEmpty() && words.first().lowercase(Locale("vi", "VN")) in leadingNoiseWords) {
            words.removeAt(0)
        }
        while (words.isNotEmpty() && words.last().lowercase(Locale("vi", "VN")) in trailingNoiseWords) {
            words.removeAt(words.lastIndex)
        }
        if (words.isEmpty() || words.size > 4) return null
        val joined = words.joinToString(" ")
        if (joined.length < 2 || joined.length > 32) return null
        if (joined.any { it.isDigit() }) return null
        if (!joined.first().isUpperCase()) return null
        return joined
    }

    private fun isStopWord(lowerKey: String): Boolean {
        if (lowerKey in stopWords) return true
        val parts = lowerKey.split(' ')
        if (parts.all { it in stopWords || it in leadingNoiseWords }) return true
        return false
    }

    private fun isWholeWordMatch(text: String, startIndex: Int, length: Int): Boolean {
        val beforeOk = startIndex == 0 || !text[startIndex - 1].isLetterOrDigit()
        val endIndex = startIndex + length
        val afterOk = endIndex >= text.length || !text[endIndex].isLetterOrDigit()
        return beforeOk && afterOk
    }

    private fun stripQuotedSegments(text: String): String {
        return text
            .replace(Regex("""“[^”]*”"""), " ")
            .replace(Regex(""""[^"]*""""), " ")
            .replace(Regex("""«[^»]*»"""), " ")
            .trim()
    }
}
