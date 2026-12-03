package com.example.pipeline

import android.graphics.BitmapFactory
import java.io.File
import java.io.FileInputStream
import java.net.URLDecoder
import java.util.Locale

// ==================== PHẦN 4: NHẬP & ĐÓNG GÓI SÁCH (Import EPUB, PDF, TXT, MOBI, AZW3, FB2, CBZ, CBR và lưu tệp) ====================

/**
 * Bộ chuẩn hóa & phân giải đường dẫn hình ảnh EPUB toàn diện (PHẦN 4 & PHẦN 2):
 * - Giải mã ký tự URL (%20, %28, UTF-8...) mà không làm hỏng dấu `+` trong tên tệp.
 * - Chuẩn hóa tiền tố tương đối `../`, `./`, đường dẫn Windows `\`, thư mục `OEBPS/Images/`, `OPS/Images/`.
 * - Hỗ trợ đối chiếu không phân biệt chữ hoa/thường và kiểm tra dữ liệu ảnh hợp lệ trước khi hiển thị.
 */
object EpubImagePathResolver {

    private val COMMON_EPUB_ROOT_PREFIXES = listOf("oebps/", "ops/", "epub/", "content/")

    fun decodeUrlPathSafely(raw: String): String {
        val cleaned = raw
            .trim()
            .substringBefore('#')
            .substringBefore('?')
            .replace('\\', '/')
        if (cleaned.isEmpty()) return ""

        var current = cleaned
        repeat(2) {
            if (!current.contains('%')) return@repeat
            val decoded = runCatching {
                // Giữ nguyên dấu '+' thực trong tên tệp bằng cách mã hóa thành %2B trước khi giải mã
                URLDecoder.decode(current.replace("+", "%2B"), "UTF-8")
            }.getOrDefault(current)
            if (decoded == current) return@repeat
            current = decoded
        }
        return current.replace('\\', '/').trim()
    }

    /**
     * Phân giải đường dẫn tương đối [rawSrc] dựa theo thư mục chứa tệp chương [chapterRelativeDir]
     * (xử lý chuẩn xác `../`, `./`, dấu `/` đầu chuỗi và nhiều dấu `/` liên tiếp).
     */
    fun normalizeRelativePosixPath(
        chapterRelativeDir: String,
        rawSrc: String
    ): String {
        val decodedSrc = decodeUrlPathSafely(rawSrc)
        if (decodedSrc.isEmpty()) return ""

        val combined = if (decodedSrc.startsWith("/")) {
            decodedSrc.trimStart('/')
        } else {
            val base = decodeUrlPathSafely(chapterRelativeDir).trim('/')
            if (base.isEmpty()) decodedSrc else "$base/$decodedSrc"
        }

        val stack = ArrayDeque<String>()
        for (segment in combined.split('/')) {
            when {
                segment.isEmpty() || segment == "." -> Unit
                segment == ".." -> if (stack.isNotEmpty()) stack.removeLast()
                else -> stack.addLast(segment)
            }
        }
        return stack.joinToString("/")
    }

    /**
     * Đánh chỉ mục một tệp ảnh cục bộ theo nhiều mức khóa chuẩn hóa:
     * đường dẫn đầy đủ, đường dẫn bỏ tiền tố OEBPS/OPS, đường dẫn tương đối từ thư mục OPF, và tên tệp.
     */
    fun <T> indexImagePath(
        index: MutableMap<String, T>,
        relativePathFromRoot: String,
        value: T,
        opfBaseRelativeDir: String = ""
    ) {
        val norm = normalizeRelativePosixPath("", relativePathFromRoot)
        if (norm.isEmpty()) return
        val lowerNorm = norm.lowercase(Locale.ROOT)

        index[norm] = value
        index[lowerNorm] = value

        // Khóa không có tiền tố OEBPS/ / OPS/ / EPUB/
        for (prefix in COMMON_EPUB_ROOT_PREFIXES) {
            if (lowerNorm.startsWith(prefix)) {
                val stripped = norm.substring(prefix.length)
                if (stripped.isNotEmpty()) {
                    index.putIfAbsent(stripped, value)
                    index.putIfAbsent(stripped.lowercase(Locale.ROOT), value)
                }
            }
        }

        // Khóa tương đối so với thư mục OPF (nếu có)
        val cleanOpfBase = normalizeRelativePosixPath("", opfBaseRelativeDir).trim('/')
        if (cleanOpfBase.isNotEmpty() && lowerNorm.startsWith("${cleanOpfBase.lowercase(Locale.ROOT)}/")) {
            val relToOpf = norm.substring(cleanOpfBase.length + 1)
            if (relToOpf.isNotEmpty()) {
                index.putIfAbsent(relToOpf, value)
                index.putIfAbsent(relToOpf.lowercase(Locale.ROOT), value)
            }
        }

        // Khóa dự phòng theo tên tệp cuối (putIfAbsent để không ghi đè đường dẫn đầy đủ trùng tên)
        val baseName = norm.substringAfterLast('/')
        if (baseName.isNotEmpty()) {
            index.putIfAbsent(baseName, value)
            index.putIfAbsent(baseName.lowercase(Locale.ROOT), value)
        }
    }

    /**
     * Tra cứu ảnh từ chỉ mục [index] cho thẻ `<img src="...">` hoặc `<image xlink:href="...">`.
     */
    fun <T> resolveFromIndex(
        rawSrc: String,
        chapterRelativeDir: String,
        index: Map<String, T>
    ): T? {
        if (rawSrc.isBlank() || index.isEmpty()) return null
        val trimmed = rawSrc.trim()
        if (trimmed.startsWith("data:", ignoreCase = true) ||
            trimmed.startsWith("http://", ignoreCase = true) ||
            trimmed.startsWith("https://", ignoreCase = true)
        ) {
            return null
        }

        val candidates = LinkedHashSet<String>(12)
        val resolved = normalizeRelativePosixPath(chapterRelativeDir, trimmed)
        if (resolved.isNotEmpty()) {
            candidates.add(resolved)
            candidates.add(resolved.lowercase(Locale.ROOT))
            for (prefix in COMMON_EPUB_ROOT_PREFIXES) {
                if (resolved.lowercase(Locale.ROOT).startsWith(prefix)) {
                    val stripped = resolved.substring(prefix.length)
                    candidates.add(stripped)
                    candidates.add(stripped.lowercase(Locale.ROOT))
                }
            }
        }

        val decodedRaw = decodeUrlPathSafely(trimmed)
        if (decodedRaw.isNotEmpty()) {
            val noLeadingDots = decodedRaw.replace(Regex("""^(?:\.\./|\./|/)+"""), "")
            if (noLeadingDots.isNotEmpty()) {
                candidates.add(noLeadingDots)
                candidates.add(noLeadingDots.lowercase(Locale.ROOT))
                candidates.add("OEBPS/$noLeadingDots")
                candidates.add("oebps/${noLeadingDots.lowercase(Locale.ROOT)}")
            }
            val baseName = decodedRaw.substringAfterLast('/')
            if (baseName.isNotEmpty()) {
                candidates.add(baseName)
                candidates.add(baseName.lowercase(Locale.ROOT))
            }
        }

        for (key in candidates) {
            val hit = index[key]
            if (hit != null) return hit
        }
        return null
    }

    /**
     * Kiểm tra tệp ảnh cục bộ thực sự tồn tại và giải mã được (không bị rỗng hoặc hỏng dữ liệu).
     */
    fun isDecodableImageFile(file: File): Boolean {
        if (!file.exists() || !file.isFile || file.length() <= 0L) return false
        val ext = file.extension.lowercase(Locale.ROOT)
        if (ext == "svg") {
            return runCatching {
                val head = FileInputStream(file).use { fis ->
                    val buf = ByteArray(512)
                    val n = fis.read(buf)
                    if (n > 0) String(buf, 0, n, Charsets.UTF_8) else ""
                }
                head.contains("<svg", ignoreCase = true)
            }.getOrDefault(false)
        }
        return try {
            val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.absolutePath, opts)
            opts.outWidth > 0 && opts.outHeight > 0
        } catch (_: Throwable) {
            // Dự phòng cho môi trường JVM unit test thuần không có Android BitmapFactory
            hasValidRasterMagicHeader(file)
        }
    }

    private fun hasValidRasterMagicHeader(file: File): Boolean {
        return runCatching {
            val header = ByteArray(12)
            val read = FileInputStream(file).use { it.read(header) }
            if (read < 4) return@runCatching false
            val b0 = header[0].toInt() and 0xFF
            val b1 = header[1].toInt() and 0xFF
            val b2 = header[2].toInt() and 0xFF
            val b3 = header[3].toInt() and 0xFF
            val isPng = b0 == 0x89 && b1 == 0x50 && b2 == 0x4E && b3 == 0x47
            val isJpeg = b0 == 0xFF && b1 == 0xD8 && b2 == 0xFF
            val isGif = b0 == 0x47 && b1 == 0x49 && b2 == 0x46 && b3 == 0x38
            val isBmp = b0 == 0x42 && b1 == 0x4D
            val isWebp = read >= 12 &&
                b0 == 0x52 && b1 == 0x49 && b2 == 0x46 && b3 == 0x46 &&
                (header[8].toInt() and 0xFF) == 0x57 &&
                (header[9].toInt() and 0xFF) == 0x45 &&
                (header[10].toInt() and 0xFF) == 0x42 &&
                (header[11].toInt() and 0xFF) == 0x50
            isPng || isJpeg || isGif || isBmp || isWebp
        }.getOrDefault(false)
    }
}
