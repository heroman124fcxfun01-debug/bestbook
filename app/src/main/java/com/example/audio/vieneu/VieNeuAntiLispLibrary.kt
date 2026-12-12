package com.example.audio.vieneu

import java.text.Normalizer
import java.util.Locale

// ==================== PHẦN 5: GIỌNG ĐỌC OFFLINE VIENEU-TTS (Thư viện chỉnh lỗi ngọng chuyên biệt) ====================

/**
 * Hỗ trợ tách cụm cho câu dài có chứa `"sách"` / `"cách"`.
 * Âm vị của 2 từ này đi chung đường với mọi từ khác trong [VieNeuPhonemizer].
 */
object VieNeuAntiLispLibrary {

    val TARGET_WORDS: Set<String> = setOf("sách", "cách")

    /** Cửa sổ cụm ngữ nghĩa gọn hơn dành RIÊNG cho câu dài có chứa `"sách"` hoặc `"cách"`. */
    const val FOCUSED_MAX_CLAUSE_WORDS: Int = 10
    const val FOCUSED_HARD_MAX_CLAUSE_WORDS: Int = 14
    const val FOCUSED_TARGET_CLAUSE_WORDS: Int = 8

    /**
     * Các cụm 2 tiếng phổ biến gắn liền với `"sách"` và `"cách"` không bao giờ được cắt đôi
     * khi tách cụm ngữ nghĩa trên câu dài.
     */
    val LOCKED_COLLOCATIONS: Set<String> = setOf(
        "cuốn sách", "quyển sách", "trang sách", "tủ sách", "kệ sách", "giá sách",
        "đọc sách", "mở sách", "gấp sách", "nhà sách", "hiệu sách", "sách vở",
        "sách báo", "sách cũ", "sách mới", "sách hay", "sách giáo", "bìa sách",
        "sách nói", "sách ảnh", "viết sách", "in sách", "mua sách", "bộ sách",
        "một cách", "bằng cách", "tìm cách", "tìm mọi", "theo cách", "đủ cách",
        "cách đây", "cách thức", "cách làm", "cách đọc", "cách nói", "cách nhìn",
        "cách sống", "cách nghĩ", "cách dùng", "cách giải", "khoảng cách", "phong cách",
        "tính cách", "tư cách", "nhân cách", "phẩm cách", "quy cách", "ngăn cách", "xa cách"
    )

    private val WORD_SPLIT_REGEX = Regex("[^\\p{L}\\p{N}]+")

    /**
     * Kiểm tra một từ đơn (đã tách token) có khớp chính xác `"sách"` hoặc `"cách"` hay không
     * (hỗ trợ NFC/NFD, không phân biệt hoa/thường).
     */
    fun isTargetWord(token: String): Boolean {
        if (token.isBlank()) return false
        val nfcLower = Normalizer.normalize(token, Normalizer.Form.NFC).lowercase(Locale.ROOT)
        return nfcLower in TARGET_WORDS
    }

    /**
     * Quét chính xác ở mức nguyên từ (hỗ trợ cả NFC lẫn NFD, không phân biệt hoa/thường)
     * xem đoạn văn có chứa `"sách"` hoặc `"cách"` hay không.
     * Tuyệt đối KHÔNG khớp nhầm sang `"sạch"`, `"khách"`, `"tách"`, `"mách"`, `"anh"`, `"động"`.
     */
    fun containsTargetWord(text: String): Boolean {
        if (text.isBlank()) return false
        val nfcLower = Normalizer.normalize(text, Normalizer.Form.NFC).lowercase(Locale.ROOT)
        if (!nfcLower.contains("sách") && !nfcLower.contains("cách")) return false
        val tokens = WORD_SPLIT_REGEX.split(nfcLower)
        for (tok in tokens) {
            if (tok in TARGET_WORDS) return true
        }
        return false
    }
}
