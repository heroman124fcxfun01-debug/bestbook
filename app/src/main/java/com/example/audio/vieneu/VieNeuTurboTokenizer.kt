package com.example.audio.vieneu

import android.content.Context
import org.json.JSONObject
import java.io.File
import java.text.Normalizer
import java.util.regex.Pattern

// ==================== PHẦN 5: GIỌNG ĐỌC OFFLINE VIENEU-TTS (Engine ONNX, bảng âm vị G2P, trình phát & highlight) ====================

/**
 * Pure-Kotlin HuggingFace `tokenizer.json` Byte-Level BPE encoder for **VieNeu-TTS v3 Turbo**.
 *
 * Implements the exact 4-stage pipeline declared in `pnnbao-ump/VieNeu-TTS-v3-Turbo/onnx_update/tokenizer.json`:
 * 1. Added special tokens split (e.g. `<|emotion_0|>` .. `<|emotion_7|>`, `normalized = false`).
 * 2. Unicode `NFC` normalization.
 * 3. Pre-tokenizer `Split(behavior = Isolated)` with the exact GPT-4/Tiktoken regex, followed by
 *    GPT-2 `ByteLevel` (`add_prefix_space = false`, `bytes_to_unicode()`).
 * 4. Rank-ordered BPE merge loop over the 419-token IPA phoneme vocabulary.
 */
class VieNeuTurboTokenizer private constructor(
    private val vocab: Map<String, Int>,
    private val mergeRanks: Map<Pair<String, String>, Int>,
    private val addedTokens: List<Pair<String, Int>>,
    private val unkTokenId: Int
) {

    private val addedTokenRegex: Pattern? = if (addedTokens.isEmpty()) {
        null
    } else {
        // Longest-first alternation so special tokens match greedily before normalizer/BPE.
        val alternation = addedTokens
            .sortedByDescending { it.first.length }
            .joinToString("|") { Pattern.quote(it.first) }
        Pattern.compile(alternation)
    }

    private val addedTokenMap: Map<String, Int> = addedTokens.toMap()

    /**
     * Encodes an IPA phoneme string (optionally containing inline `<|emotion_k|>` tags)
     * into exact token IDs matching `tokenizers.Tokenizer.from_file("tokenizer.json").encode(..., add_special_tokens=False).ids`.
     */
    fun encode(text: String): IntArray {
        if (text.isEmpty()) return IntArray(0)
        val out = ArrayList<Int>(text.length)

        val specialPattern = addedTokenRegex
        if (specialPattern == null) {
            encodeNormalSegment(text, out)
        } else {
            val matcher = specialPattern.matcher(text)
            var cursor = 0
            while (matcher.find()) {
                if (matcher.start() > cursor) {
                    encodeNormalSegment(text.substring(cursor, matcher.start()), out)
                }
                val matched = matcher.group()
                val specialId = addedTokenMap[matched]
                if (specialId != null) {
                    out.add(specialId)
                } else {
                    encodeNormalSegment(matched, out)
                }
                cursor = matcher.end()
            }
            if (cursor < text.length) {
                encodeNormalSegment(text.substring(cursor), out)
            }
        }

        val result = IntArray(out.size)
        for (i in out.indices) {
            result[i] = out[i]
        }
        return result
    }

    private fun encodeNormalSegment(segment: String, out: MutableList<Int>) {
        if (segment.isEmpty()) return
        val normalized = Normalizer.normalize(segment, Normalizer.Form.NFC)
        val matcher = SPLIT_PATTERN.matcher(normalized)
        var cursor = 0
        while (matcher.find()) {
            // Isolated Split preserves any unmatched gap before the match as its own piece.
            if (matcher.start() > cursor) {
                encodePiece(normalized.substring(cursor, matcher.start()), out)
            }
            encodePiece(matcher.group(), out)
            cursor = matcher.end()
        }
        if (cursor < normalized.length) {
            encodePiece(normalized.substring(cursor), out)
        }
    }

    private fun encodePiece(piece: String, out: MutableList<Int>) {
        if (piece.isEmpty()) return
        val utf8Bytes = piece.toByteArray(Charsets.UTF_8)
        if (utf8Bytes.isEmpty()) return

        val symbols = ArrayList<String>(utf8Bytes.size)
        for (b in utf8Bytes) {
            symbols.add(BYTE_TO_UNICODE[b.toInt() and 0xFF].toString())
        }

        if (symbols.size > 1 && mergeRanks.isNotEmpty()) {
            applyBpeMerges(symbols)
        }

        for (sym in symbols) {
            out.add(vocab[sym] ?: unkTokenId)
        }
    }

    private fun applyBpeMerges(symbols: ArrayList<String>) {
        while (symbols.size > 1) {
            var bestRank = Int.MAX_VALUE
            var bestLeft = ""
            var bestRight = ""
            for (i in 0 until symbols.size - 1) {
                val rank = mergeRanks[symbols[i] to symbols[i + 1]]
                if (rank != null && rank < bestRank) {
                    bestRank = rank
                    bestLeft = symbols[i]
                    bestRight = symbols[i + 1]
                }
            }
            if (bestRank == Int.MAX_VALUE) break

            val merged = bestLeft + bestRight
            var i = 0
            while (i < symbols.size - 1) {
                if (symbols[i] == bestLeft && symbols[i + 1] == bestRight) {
                    symbols[i] = merged
                    symbols.removeAt(i + 1)
                } else {
                    i++
                }
            }
        }
    }

    fun vocabSize(): Int = vocab.size

    companion object {
        private const val ASSET_TOKENIZER_PATH = "vieneu_turbo/tokenizer.json"

        // Exact regex from tokenizer.json -> pre_tokenizer.pretokenizers[0].pattern.Regex
        private val SPLIT_PATTERN: Pattern = Pattern.compile(
            "(?i:'s|'t|'re|'ve|'m|'ll|'d)|[^\\r\\n\\p{L}\\p{N}]?\\p{L}+|\\p{N}| ?[^\\s\\p{L}\\p{N}]+[\\r\\n]*|\\s*[\\r\\n]+|\\s+(?!\\S)|\\s+"
        )

        /**
         * Exact GPT-2 `bytes_to_unicode()` bijection (256 entries) used by HuggingFace ByteLevel BPE.
         * Printable bytes 33..126, 161..172, 174..255 map to themselves; the remaining 68 bytes map
         * sequentially to U+0100..U+0143 (e.g. 0x00 -> 'Ā', 0x20 space -> 'Ġ', 0x7F -> 'ġ', 0xAD -> 'Ń').
         */
        private val BYTE_TO_UNICODE: CharArray = buildByteToUnicodeTable()

        private fun buildByteToUnicodeTable(): CharArray {
            val table = CharArray(256)
            val direct = BooleanArray(256)
            for (b in 33..126) direct[b] = true
            for (b in 161..172) direct[b] = true
            for (b in 174..255) direct[b] = true
            var extraCodePoint = 256
            for (b in 0..255) {
                if (direct[b]) {
                    table[b] = b.toChar()
                } else {
                    table[b] = extraCodePoint.toChar()
                    extraCodePoint++
                }
            }
            return table
        }

        fun load(context: Context, modelDir: File = VieNeuTurboModelManager.getModelDir(context)): VieNeuTurboTokenizer {
            val localFile = File(modelDir, VieNeuTurboModelManager.FILE_TOKENIZER_JSON)
            val jsonText = if (localFile.exists() && localFile.isFile && localFile.length() > 128L) {
                runCatching { localFile.readText(Charsets.UTF_8) }.getOrNull()
            } else {
                null
            } ?: context.applicationContext.assets
                .open(ASSET_TOKENIZER_PATH)
                .bufferedReader(Charsets.UTF_8)
                .use { it.readText() }
            return fromJson(jsonText)
        }

        fun fromJson(jsonText: String): VieNeuTurboTokenizer {
            val root = JSONObject(jsonText)
            val model = root.getJSONObject("model")
            val vocabObj = model.getJSONObject("vocab")
            val vocabMap = HashMap<String, Int>(vocabObj.length() * 2)
            val keys = vocabObj.keys()
            while (keys.hasNext()) {
                val token = keys.next()
                vocabMap[token] = vocabObj.getInt(token)
            }

            val unkToken = model.optString("unk_token", "<|unk|>")
            val unkId = vocabMap[unkToken] ?: 43

            val mergesArr = model.optJSONArray("merges")
            val mergeRanks = HashMap<Pair<String, String>, Int>((mergesArr?.length() ?: 0) * 2)
            if (mergesArr != null) {
                for (i in 0 until mergesArr.length()) {
                    val item = mergesArr.get(i)
                    when (item) {
                        is org.json.JSONArray -> {
                            if (item.length() >= 2) {
                                mergeRanks[item.getString(0) to item.getString(1)] = i
                            }
                        }
                        is String -> {
                            val sp = item.indexOf(' ')
                            if (sp > 0 && sp < item.length - 1) {
                                mergeRanks[item.substring(0, sp) to item.substring(sp + 1)] = i
                            }
                        }
                    }
                }
            }

            val addedArr = root.optJSONArray("added_tokens")
            val addedList = ArrayList<Pair<String, Int>>(addedArr?.length() ?: 0)
            if (addedArr != null) {
                for (i in 0 until addedArr.length()) {
                    val obj = addedArr.getJSONObject(i)
                    val content = obj.optString("content")
                    val id = obj.optInt("id", -1)
                    if (content.isNotEmpty() && id >= 0) {
                        addedList.add(content to id)
                        vocabMap.putIfAbsent(content, id)
                    }
                }
            }

            return VieNeuTurboTokenizer(
                vocab = vocabMap,
                mergeRanks = mergeRanks,
                addedTokens = addedList,
                unkTokenId = unkId
            )
        }

        internal fun fromTables(
            vocab: Map<String, Int>,
            mergeRanks: Map<Pair<String, String>, Int>,
            addedTokens: List<Pair<String, Int>>,
            unkTokenId: Int
        ): VieNeuTurboTokenizer = VieNeuTurboTokenizer(
            vocab = vocab,
            mergeRanks = mergeRanks,
            addedTokens = addedTokens,
            unkTokenId = unkTokenId
        )
    }
}
