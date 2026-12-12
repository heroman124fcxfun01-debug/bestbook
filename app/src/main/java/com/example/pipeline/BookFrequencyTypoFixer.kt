package com.example.pipeline

import java.text.Normalizer

/**
 * Sửa lỗi chính tả / lỗi quét OCR theo tần suất trong chính cuốn sách, tự động (không cần tích).
 *
 * Ví dụ: "thủ đoan" (1 lần) → "thủ đoạn" (3001 lần); "đôi với" (7 lần) → "đối với".
 *
 * Chỉ sửa khi đủ tất cả điều kiện:
 *  - hai cụm 2 âm tiết chỉ khác dấu ở đúng 1 âm tiết (cùng chữ cái gốc);
 *  - cụm đúng nằm trong thư viện / từ điển và xuất hiện áp đảo trong sách;
 *  - cụm đang viết không phải từ có thật, và không ghép thành từ với chữ bên cạnh.
 *
 * Cách dùng: gọi [learn] cho mọi đoạn của cả cuốn trước, rồi mới gọi [fix] từng đoạn.
 */
class BookFrequencyTypoFixer(
    private val isKnownPhrase: (String) -> Boolean = { false }
) {
    data class Result(val text: String, val changes: List<Pair<String, String>>)

    private class Token(val start: Int, val end: Int, val lower: String)

    private val counts = HashMap<String, Int>(1 shl 16)
    private var variants: HashMap<String, MutableList<String>>? = null

    fun learn(text: String) {
        val nfc = Normalizer.normalize(text, Normalizer.Form.NFC)
        val tokens = tokenize(nfc)
        for (i in 0 until tokens.size - 1) {
            if (!adjacent(nfc, tokens[i], tokens[i + 1])) continue
            val key = "${tokens[i].lower} ${tokens[i + 1].lower}"
            counts[key] = (counts[key] ?: 0) + 1
        }
        variants = null
    }

    fun fix(text: String): Result {
        if (counts.isEmpty()) return Result(text, emptyList())
        val index = variants ?: buildIndex().also { variants = it }
        val nfc = Normalizer.normalize(text, Normalizer.Form.NFC)
        val tokens = tokenize(nfc)
        val replacements = ArrayList<Pair<Token, String>>()
        val changes = ArrayList<Pair<String, String>>()

        var i = 0
        while (i < tokens.size - 1) {
            val a = tokens[i]
            val b = tokens[i + 1]
            if (!adjacent(nfc, a, b)) {
                i++
                continue
            }
            val wrong = "${a.lower} ${b.lower}"
            val target = pickTarget(wrong, index)
            if (target == null) {
                i++
                continue
            }
            val (x, y) = target.split(' ')
            val changeFirst = x != a.lower
            val changed = if (changeFirst) a else b
            val replacement = if (changeFirst) x else y

            val prev = tokens.getOrNull(i - 1)?.takeIf { adjacent(nfc, it, a) }
            val next = tokens.getOrNull(i + 2)?.takeIf { adjacent(nfc, b, it) }
            val linkedToNeighbour = if (changeFirst) {
                prev != null && isRealPair(prev.lower, a.lower, other = prev.lower)
            } else {
                next != null && isRealPair(b.lower, next.lower, other = next.lower)
            }

            if (changed.lower in NEVER_CHANGE ||
                linkedToNeighbour ||
                !caseAllowsChange(nfc, a, b, changeFirst)
            ) {
                i++
                continue
            }

            val original = nfc.substring(changed.start, changed.end)
            val cased = if (original.first().isUpperCase()) {
                replacement.replaceFirstChar { it.uppercaseChar() }
            } else {
                replacement
            }
            replacements.add(changed to cased)
            changes.add(wrong to target)
            i += 2
        }

        if (replacements.isEmpty()) return Result(text, emptyList())
        val out = StringBuilder(nfc)
        for ((token, value) in replacements.asReversed()) out.replace(token.start, token.end, value)
        return Result(out.toString(), changes)
    }

    private fun pickTarget(wrong: String, index: Map<String, List<String>>): String? {
        val wrongCount = counts[wrong] ?: return null
        if (wrongCount > MAX_WRONG_COUNT || isTrusted(wrong) || wrong in REAL_PHRASES) return null
        val candidates = index[stripMarks(wrong)] ?: return null
        val (a, b) = wrong.split(' ')
        return candidates
            .filter { it != wrong }
            .filter { candidate ->
                val (x, y) = candidate.split(' ')
                val differsInOne = (x != a) != (y != b)
                // Khác chỗ đặt dấu (hòa / hoà) không phải lỗi.
                val realDifference = if (x != a) !sameMarks(x, a) else !sameMarks(y, b)
                differsInOne && realDifference &&
                    (counts[candidate] ?: 0) >= maxOf(MIN_RIGHT_COUNT, wrongCount * MIN_RATIO)
            }
            .maxByOrNull { counts[it] ?: 0 }
    }

    /** Chỉ cụm có trong thư viện hoặc từ điển mới được dùng làm đáp án sửa. */
    private fun buildIndex(): HashMap<String, MutableList<String>> {
        val index = HashMap<String, MutableList<String>>()
        for ((phrase, count) in counts) {
            if (count >= MIN_RIGHT_COUNT && isTrusted(phrase)) {
                index.getOrPut(stripMarks(phrase)) { mutableListOf() }.add(phrase)
            }
        }
        return index
    }

    private fun isTrusted(phrase: String) = phrase in LIBRARY || isKnownPhrase(phrase)

    private fun isRealPair(first: String, second: String, other: String): Boolean =
        other !in PARTICLES && ("$first $second" in REAL_PHRASES || isTrusted("$first $second"))

    /** Không đụng tên riêng viết hoa; chỉ cho phép chữ hoa đầu câu. */
    private fun caseAllowsChange(text: String, a: Token, b: Token, changeFirst: Boolean): Boolean {
        if (text[b.start].isUpperCase()) return false
        if (!text[a.start].isUpperCase()) return true
        var i = a.start - 1
        while (i >= 0 && (text[i].isWhitespace() || text[i] in "\"'“‘(—–-")) i--
        return i < 0 || text[i] in ".!?…:”"
    }

    private fun tokenize(text: String): List<Token> =
        WORD.findAll(text).map {
            Token(it.range.first, it.range.last + 1, it.value.lowercase())
        }.toList()

    private fun adjacent(text: String, a: Token, b: Token): Boolean {
        for (i in a.end until b.start) if (text[i] != ' ' && text[i] != ' ') return false
        return b.start > a.end
    }

    private fun stripMarks(value: String): String =
        MARKS.replace(Normalizer.normalize(value, Normalizer.Form.NFD), "").replace('đ', 'd')

    private fun sameMarks(a: String, b: String): Boolean =
        Normalizer.normalize(a, Normalizer.Form.NFD).toCharArray().sorted() ==
            Normalizer.normalize(b, Normalizer.Form.NFD).toCharArray().sorted()

    companion object {
        /** Bộ sửa dùng từ điển đã nạp sẵn của app. */
        fun withAppDictionaries() = BookFrequencyTypoFixer {
            OfflineVietnameseDict.isKnownWord(it) || VietnameseCompoundDictionary.getCompoundWeight(it) > 0
        }

        private const val MIN_RIGHT_COUNT = 5
        private const val MIN_RATIO = 20
        private const val MAX_WRONG_COUNT = 60

        private val WORD = Regex("""[\p{L}\p{M}\p{N}]+""")
        private val MARKS = Regex("""\p{Mn}+""")

        /** Trợ từ: ghép với chữ bên cạnh cũng không chứng tỏ chữ đó viết đúng. */
        private val PARTICLES = setOf(
            "đã", "đang", "sẽ", "không", "chẳng", "chả", "cũng", "vẫn", "còn",
            "là", "thì", "mà", "được", "bị", "đều", "lại"
        )

        private val NEVER_CHANGE = setOf("ngươi")

        /** Cụm có thật nhưng dễ bị nhầm là lỗi. */
        private val REAL_PHRASES = setOf(
            "cựa mình", "cổ thể", "có thế", "thể nào", "cảm thán", "bàn tày", "đôi vợ",
            "thủ đoản", "đối ẩm", "đối đáp", "đời đời", "đời người",
            "sánh đôi", "cặp đôi", "kết đôi", "thành đôi", "chia đôi", "gấp đôi", "thành đời"
        )

        /** Thư viện cụm từ thông dụng dùng làm đáp án sửa. */
        private val LIBRARY: Set<String> = """
            đối với|bởi vì|cuối cùng|cảm thấy|thủ đoạn|của mình|đương nhiên|tự nhiên|đột nhiên|bỗng nhiên
            quả nhiên|hiển nhiên|dĩ nhiên|thế nhưng|tuy nhiên|cho nên|vì vậy|như vậy|đúng vậy|bất quá
            chúng ta|chúng tôi|chúng nó|bọn họ|bản thân|mọi người|người khác|người nào|tất cả|toàn bộ
            thời gian|thời điểm|lúc này|lúc đó|hiện tại|bây giờ|sau đó|trước đó|đồng thời|lập tức
            nhanh chóng|từ từ|chậm rãi|bắt đầu|kết thúc|tiếp tục|xuất hiện|biến mất|phát hiện|phát ra
            nhìn thấy|nghe thấy|trông thấy|cảm giác|cảm nhận|cảm ơn|suy nghĩ|ý nghĩ|ý nghĩa|ý thức
            biết được|hiểu được|nhận ra|nhận được|đạt được|lấy được|làm được|nói chuyện|câu chuyện|sự tình
            sự việc|vấn đề|tình huống|tình hình|trạng thái|kết quả|hiệu quả|nguyên nhân|mục đích|ý định
            quyết định|lựa chọn|chuẩn bị|giải quyết|giải thích|đồng ý|phản đối|từ chối|yêu cầu|đề nghị
            hi vọng|hy vọng|thất vọng|tuyệt vọng|kinh ngạc|ngạc nhiên|kinh hãi|sợ hãi|hoảng sợ|lo lắng
            tức giận|phẫn nộ|vui mừng|hưng phấn|kích động|bình tĩnh|yên tĩnh|lạnh lùng|lạnh nhạt|thản nhiên
            nhàn nhạt|mỉm cười|nụ cười|ánh mắt|đôi mắt|khuôn mặt|sắc mặt|gương mặt|thân thể|cơ thể
            bàn tay|cánh tay|ngón tay|trái tim|đầu óc|trong lòng|trên người|bên cạnh|xung quanh|phía trước
            phía sau|bên trong|bên ngoài|ở giữa|đằng sau|trước mặt|sau lưng|trên không|mặt đất|bầu trời
            thế giới|thiên địa|đại lục|thành phố|gia tộc|gia đình|tông môn|môn phái|đệ tử|sư phụ
            sư huynh|sư đệ|sư tỷ|sư muội|trưởng lão|tiền bối|vãn bối|đạo hữu|công tử|tiểu thư
            thiếu gia|cô nương|phụ thân|mẫu thân|huynh đệ|bằng hữu|đối thủ|kẻ địch|địch nhân|thuộc hạ
            tu luyện|tu vi|cảnh giới|linh khí|linh lực|chân khí|nguyên lực|công pháp|pháp bảo|đan dược
            thực lực|sức mạnh|lực lượng|khí thế|uy lực|tốc độ|công kích|phòng ngự|chiến đấu|giao thủ
            đột phá|thi triển|ngưng tụ|hấp thu|luyện hóa|khống chế|thiên phú|cơ duyên|truyền thừa|bí mật
            rõ ràng|chắc chắn|khẳng định|có lẽ|hình như|dường như|giống như|chẳng hạn|thậm chí|huống chi
            mặc dù|cho dù|nếu như|chỉ cần|chỉ có|không chỉ|hơn nữa|ngoài ra|trái lại|ngược lại
            rốt cuộc|vô cùng|cực kỳ|vô số|rất nhiều|một chút|một lát|một phen|hoàn toàn
            hoàn thành|thành công|thất bại|nguy hiểm|an toàn|cẩn thận|chú ý|quan tâm|quan trọng|cần thiết
            đơn giản|phức tạp|khó khăn|dễ dàng|đặc biệt|bình thường|kỳ lạ|quái dị|thần bí|cổ xưa
            mạnh mẽ|yếu ớt|to lớn|nhỏ bé|trẻ tuổi|xinh đẹp|tuấn tú|thông minh|ngu ngốc|kiêu ngạo
            con đường|phương hướng|địa phương|nơi này|chỗ này|đồ vật|bảo vật|tài nguyên|linh thạch|số lượng
        """.split('|', '\n').map { it.trim() }.filter { it.isNotEmpty() }.toSet()
    }
}
