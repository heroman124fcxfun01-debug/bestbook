package com.example.audio.vieneu

import java.text.Normalizer
import java.util.Locale

// ==================== PHẦN 5: GIỌNG ĐỌC OFFLINE VIENEU-TTS (Thư viện chỉnh lỗi ngọng chuyên biệt) ====================

/**
 * Thư viện biên tập chỉnh lỗi ngọng chuyên biệt dành RIÊNG cho 2 từ `"sách"` và `"cách"`
 * trong VieNeu-TTS v3 Turbo.
 *
 * Nguyên nhân gốc của lỗi ngọng trong câu dài:
 * - G2P `sea-g2p` gốc phiên âm vần `-ách` bằng nguyên âm mở-vừa `/ɛ/` (`sˈɛɜc`, `kˈɛɜc`).
 * - Khi đứng trong câu dài, bộ giải mã tự hồi quy (AR) kéo `/ɛ/` thành `"e"` -> nghe thành
 *   `"séc"` và `"cec"`.
 * - Ngược lại, dùng nguyên âm ngắn `/a/` (`a` không có dấu kéo dài `ː`, vốn là âm `ă` trong
 *   bảng âm vị VieNeu-TTS) lại khiến giọng đọc thành `"sắc"` / `"cắc"`.
 *
 * Giải pháp cô lập tuyệt đối (CHỈ áp dụng đúng 2 nguyên từ `"sách"` và `"cách"`, tuyệt đối
 * không đụng tới `"anh"`, `"động"`, `"sạch"`, `"khách"`, `"tách"` hay bất kỳ từ nào khác):
 * 1. Khóa tổ hợp âm vị chuẩn khớp 100% bảng token `tokenizer.json` (0 UNK):
 *    - `"sách"` -> `s` (âm **s** rõ) + `ˈ` (trọng âm chính) + `aː` (nguyên âm **a** mở chuẩn Việt) + `ɜ` (thanh sắc) + `c` (âm cuối vòm **-ch** -> vần **ách**) = `"sˈaːɜc"`
 *    - `"cách"` -> `k` (âm **cờ** rõ) + `ˈ` (trọng âm chính) + `aː` (nguyên âm **a** mở chuẩn Việt) + `ɜ` (thanh sắc) + `c` (âm cuối vòm **-ch** -> vần **ách**) = `"kˈaːɜc"`
 * 2. Tách cụm ngữ nghĩa gọn hơn cho riêng câu dài có chứa `"sách"` / `"cách"` nhưng khóa chặt
 *    các cụm từ đi kèm (`cuốn sách`, `trang sách`, `một cách`, `bằng cách`, `tìm cách`...)
 *    để 2 từ này luôn nằm trong ngữ cảnh ngắn rõ nét, không bị trôi nguyên âm cuối câu dài.
 * 3. Siết nhẹ tham số lấy mẫu AR cho duy nhất cụm có chứa `"sách"` / `"cách"` để giữ vững
 *    phụ âm đầu (`s`, `k`) và vần mở `-ách` (`aːɜc`).
 */
object VieNeuAntiLispLibrary {

    data class AntiLispWordEntry(
        val word: String,
        val onsetIpa: String,
        val rhymeIpa: String,
        val fullIpa: String,
        val note: String
    )

    val ENTRIES: Map<String, AntiLispWordEntry> = linkedMapOf(
        "sách" to AntiLispWordEntry(
            word = "sách",
            onsetIpa = "s",
            rhymeIpa = "aːɜc",
            fullIpa = "sˈaːɜc",
            note = "Âm đầu s + vần ách mở (aːɜc), chống ngọng thành séc trong câu dài"
        ),
        "cách" to AntiLispWordEntry(
            word = "cách",
            onsetIpa = "k",
            rhymeIpa = "aːɜc",
            fullIpa = "kˈaːɜc",
            note = "Âm đầu cờ (k) + vần ách mở (aːɜc), chống ngọng thành cec trong câu dài"
        )
    )

    /** Tập 2 từ mục tiêu duy nhất của thư viện chỉnh ngọng. */
    val TARGET_WORDS: Set<String> = ENTRIES.keys

    /** Cửa sổ cụm ngữ nghĩa gọn hơn dành RIÊNG cho câu dài có chứa `"sách"` hoặc `"cách"`. */
    const val FOCUSED_MAX_CLAUSE_WORDS: Int = 10
    const val FOCUSED_HARD_MAX_CLAUSE_WORDS: Int = 14
    const val FOCUSED_TARGET_CLAUSE_WORDS: Int = 8

    /** Thông số lấy mẫu AR sắc nét dành RIÊNG cho cụm chứa `"sách"` hoặc `"cách"`. */
    const val SAMPLING_TEMPERATURE: Float = 0.34f
    const val SAMPLING_TOP_K: Int = 6
    const val SAMPLING_TOP_P: Float = 0.80f
    const val SAMPLING_REP_PENALTY: Float = 1.04f
    const val SAMPLING_REP_WINDOW: Int = 14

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
     * Tra cứu âm vị chỉnh ngọng cho đúng 1 token nguyên từ (NFC, không phân biệt hoa/thường).
     * Trả về `null` cho mọi từ khác ngoài `"sách"` và `"cách"`.
     */
    fun lookupIpa(rawToken: String): String? {
        if (rawToken.isBlank()) return null
        val key = Normalizer.normalize(rawToken.trim(), Normalizer.Form.NFC)
            .lowercase(Locale.ROOT)
            .trim('\'', '"', '“', '”', '‘', '’')
        return ENTRIES[key]?.fullIpa
    }

    /** Kiểm tra nhanh 1 từ đã chuẩn hóa thường (NFC lowercase) có thuộc thư viện không. */
    fun isTargetWord(normalizedLowerWord: String): Boolean {
        return normalizedLowerWord in TARGET_WORDS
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
