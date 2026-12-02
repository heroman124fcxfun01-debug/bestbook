package com.example.data

import java.text.Normalizer

/**
 * Structured inline media token stored inside chapter paragraph lists so EPUB & PDF images
 * remain in exact reading order while staying 100% backwards compatible with existing JSON chapters.
 *
 * Format: `[[IMG:/absolute/path/to/image.jpg|Optional caption]]`
 */
object ReaderMediaToken {
    const val PREFIX = "[[IMG:"
    const val SUFFIX = "]]"

    data class ImageEntry(
        val absolutePath: String,
        val caption: String
    )

    fun formatImageToken(absolutePath: String, caption: String = ""): String {
        val cleanPath = absolutePath.trim().replace("\n", " ").replace("|", "_")
        val cleanCaption = normalizeUnicodeNfc(caption)
            .replace("\n", " ")
            .replace("]]", "]")
            .trim()
        return if (cleanCaption.isNotEmpty()) {
            "$PREFIX$cleanPath|$cleanCaption$SUFFIX"
        } else {
            "$PREFIX$cleanPath$SUFFIX"
        }
    }

    fun isImageParagraph(paragraph: String?): Boolean {
        val trimmed = paragraph?.trim() ?: return false
        return trimmed.startsWith(PREFIX) && trimmed.endsWith(SUFFIX) && trimmed.length > PREFIX.length + SUFFIX.length
    }

    fun parseImageParagraph(paragraph: String?): ImageEntry? {
        val trimmed = paragraph?.trim() ?: return null
        if (!isImageParagraph(trimmed)) return null
        val inner = trimmed.substring(PREFIX.length, trimmed.length - SUFFIX.length).trim()
        if (inner.isEmpty()) return null
        val sepIndex = inner.indexOf('|')
        return if (sepIndex >= 0) {
            val path = inner.substring(0, sepIndex).trim()
            val caption = inner.substring(sepIndex + 1).trim()
            if (path.isEmpty()) null else ImageEntry(path, caption)
        } else {
            ImageEntry(inner, "")
        }
    }

    /**
     * Ensures Vietnamese diacritics are precomposed (Unicode NFC) so every glyph renders
     * using the primary bundled typeface without mixed-stroke fallback glitches.
     */
    fun normalizeUnicodeNfc(text: String): String {
        if (text.isEmpty()) return text
        return if (Normalizer.isNormalized(text, Normalizer.Form.NFC)) {
            text
        } else {
            Normalizer.normalize(text, Normalizer.Form.NFC)
        }
    }
}
