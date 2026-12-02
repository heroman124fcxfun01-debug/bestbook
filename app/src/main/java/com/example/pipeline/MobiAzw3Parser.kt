package com.example.pipeline

import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.charset.Charset
import java.nio.charset.StandardCharsets

data class MobiParseResult(
    val title: String,
    val author: String,
    val chapters: List<ChapterDescriptor>,
    val coverBytes: ByteArray?,
    val imageRelativePaths: List<String>
)

/**
 * Pure-Kotlin offline parser for DRM-free `.mobi` (Mobipocket) and `.azw3` / `.kf8` (Kindle Format 8) ebooks.
 * Supports PalmDOC uncompressed (1), PalmDOC LZ77 (2), and Huff/CDIC (17480) compression,
 * EXTH metadata extraction (Title, Author, Cover), and embedded image extraction.
 * Does NOT apply any text-cleaning filters so callers can choose between clean vs. original import.
 */
object MobiAzw3Parser {

    private const val COMPRESSION_NONE = 1
    private const val COMPRESSION_PALMDOC = 2
    private const val COMPRESSION_HUFFCDIC = 17480

    fun extractToXhtmlChapters(
        inputFile: File,
        fallbackTitle: String,
        outputTextDir: File,
        outputImagesDir: File,
        onProgress: (Float, String) -> Unit = { _, _ -> }
    ): MobiParseResult {
        outputTextDir.mkdirs()
        outputImagesDir.mkdirs()

        val bytes = inputFile.readBytes()
        if (bytes.size < 86) {
            throw IllegalArgumentException("Tệp MOBI/AZW3 bị hỏng hoặc không đúng định dạng PalmDB.")
        }

        val numRecords = readUInt16BE(bytes, 76)
        if (numRecords <= 0 || 78 + numRecords * 8 > bytes.size) {
            throw IllegalArgumentException("Cấu trúc bảng bản ghi PalmDB của tệp MOBI/AZW3 không hợp lệ.")
        }

        val recordOffsets = IntArray(numRecords)
        for (i in 0 until numRecords) {
            recordOffsets[i] = readUInt32BE(bytes, 78 + i * 8).toInt()
        }

        fun getRecord(index: Int): ByteArray {
            if (index !in 0 until numRecords) return ByteArray(0)
            val start = recordOffsets[index].coerceIn(0, bytes.size)
            val end = if (index + 1 < numRecords) {
                recordOffsets[index + 1].coerceIn(start, bytes.size)
            } else {
                bytes.size
            }
            return bytes.copyOfRange(start, end)
        }

        val palmDbName = String(bytes, 0, 32, StandardCharsets.ISO_8859_1)
            .substringBefore('\u0000')
            .trim()
            .replace('_', ' ')

        // Parse primary Record 0 header
        var headerRecordIdx = 0
        var headerInfo = parseMobiHeaderRecord(getRecord(0), 0)

        // Dual-format MOBI6 + KF8 container: if EXTH 121 points to a KF8 boundary with readable MOBI header, prefer it
        val boundaryIdx = headerInfo.kf8BoundaryRecord
        if (boundaryIdx != null && boundaryIdx in 1 until numRecords) {
            val boundaryBytes = getRecord(boundaryIdx)
            val nextIdx = if (isBoundaryMarker(boundaryBytes)) boundaryIdx + 1 else boundaryIdx
            if (nextIdx in 1 until numRecords) {
                val candidate = runCatching { parseMobiHeaderRecord(getRecord(nextIdx), nextIdx) }.getOrNull()
                if (candidate != null && candidate.encryptionType == 0 && candidate.recordCount > 0) {
                    headerRecordIdx = nextIdx
                    headerInfo = candidate
                }
            }
        }

        if (headerInfo.encryptionType != 0) {
            throw IllegalStateException("Tệp MOBI/AZW3 đang bị khóa DRM bản quyền nên không thể đọc trực tiếp.")
        }

        val title = headerInfo.exthTitle
            ?.takeIf { it.isNotBlank() }
            ?: headerInfo.fullName?.takeIf { it.isNotBlank() }
            ?: palmDbName.takeIf { it.isNotBlank() }
            ?: fallbackTitle.ifBlank { inputFile.nameWithoutExtension }

        val author = headerInfo.exthAuthor
            ?.takeIf { it.isNotBlank() }
            ?: "Không rõ tác giả"

        onProgress(0.25f, "Đang giải nén văn bản ${inputFile.extension.uppercase()}…")

        val huffDecoder = if (headerInfo.compression == COMPRESSION_HUFFCDIC) {
            buildHuffCdicDecoder(headerInfo, ::getRecord)
        } else {
            null
        }

        val textStream = ByteArrayOutputStream(headerInfo.textLength.coerceIn(4096, 16 * 1024 * 1024))
        val firstTextRec = headerRecordIdx + 1
        val lastTextRec = (headerRecordIdx + headerInfo.recordCount).coerceAtMost(numRecords - 1)
        val totalTextRecs = (lastTextRec - firstTextRec + 1).coerceAtLeast(1)

        for (recIdx in firstTextRec..lastTextRec) {
            val rawRec = getRecord(recIdx)
            if (rawRec.isEmpty()) continue
            val trimmedRec = stripTrailingDataEntries(rawRec, headerInfo.extraDataFlags)
            val decoded = when (headerInfo.compression) {
                COMPRESSION_NONE -> trimmedRec
                COMPRESSION_PALMDOC -> decompressPalmDoc(trimmedRec)
                COMPRESSION_HUFFCDIC -> huffDecoder?.decompress(trimmedRec)
                    ?: throw IllegalStateException("Không thể giải mã bảng nén HUFF/CDIC của tệp MOBI/AZW3.")
                else -> throw IllegalStateException("Định dạng nén MOBI/AZW3 (mã ${headerInfo.compression}) chưa được hỗ trợ.")
            }
            textStream.write(decoded)
            if ((recIdx - firstTextRec) % 24 == 0) {
                val frac = 0.25f + ((recIdx - firstTextRec + 1).toFloat() / totalTextRecs) * 0.45f
                onProgress(frac, "Đang giải nén nội dung (${recIdx - firstTextRec + 1}/$totalTextRecs)…")
            }
        }

        val rawHtmlBytes = textStream.toByteArray()
        val effectiveLen = if (headerInfo.textLength > 0 && headerInfo.textLength <= rawHtmlBytes.size) {
            headerInfo.textLength
        } else {
            rawHtmlBytes.size
        }
        val charset = if (headerInfo.textEncoding == 65001) {
            StandardCharsets.UTF_8
        } else {
            runCatching { Charset.forName("windows-1252") }.getOrDefault(StandardCharsets.ISO_8859_1)
        }
        val rawHtml = String(rawHtmlBytes, 0, effectiveLen, charset)

        // Extract embedded images & cover
        onProgress(0.75f, "Đang trích xuất ảnh minh họa & bìa sách…")
        val recIndexToRelativePath = LinkedHashMap<Int, String>()
        val imageRelativePaths = mutableListOf<String>()
        var coverBytes: ByteArray? = null

        val firstImageRec = headerInfo.firstImageIndex
        if (firstImageRec in 1 until numRecords) {
            var imgOrdinal = 0
            val coverOffset = headerInfo.exthCoverOffset
            for (recIdx in firstImageRec until numRecords) {
                val recData = getRecord(recIdx)
                val ext = detectImageExtension(recData) ?: continue
                imgOrdinal++
                val relOffset = recIdx - firstImageRec
                if (coverOffset != null && relOffset == coverOffset) {
                    coverBytes = recData
                } else if (coverBytes == null && imgOrdinal == 1) {
                    coverBytes = recData
                }
                val fileName = "img_%04d.%s".format(imgOrdinal, ext)
                val destFile = File(outputImagesDir, fileName)
                destFile.writeBytes(recData)
                recIndexToRelativePath[imgOrdinal] = "../Images/$fileName"
                imageRelativePaths.add("Images/$fileName")
            }
        }

        onProgress(0.88f, "Đang chia chương từ nội dung HTML…")
        val chapters = splitHtmlIntoXhtmlChapters(
            rawHtml = rawHtml,
            bookTitle = title,
            recIndexToRelativePath = recIndexToRelativePath,
            outputTextDir = outputTextDir
        )

        if (chapters.isEmpty()) {
            throw IllegalStateException("Không trích xuất được nội dung văn bản từ tệp MOBI/AZW3.")
        }

        return MobiParseResult(
            title = title,
            author = author,
            chapters = chapters,
            coverBytes = coverBytes,
            imageRelativePaths = imageRelativePaths
        )
    }

    private data class MobiHeaderInfo(
        val compression: Int,
        val textLength: Int,
        val recordCount: Int,
        val encryptionType: Int,
        val textEncoding: Int,
        val fullName: String?,
        val firstImageIndex: Int,
        val huffRecordOffset: Int,
        val huffRecordCount: Int,
        val extraDataFlags: Int,
        val exthTitle: String?,
        val exthAuthor: String?,
        val exthCoverOffset: Int?,
        val kf8BoundaryRecord: Int?
    )

    private fun parseMobiHeaderRecord(rec: ByteArray, baseRecordIndex: Int): MobiHeaderInfo {
        if (rec.size < 16) {
            throw IllegalArgumentException("Header PalmDOC của tệp MOBI/AZW3 quá ngắn.")
        }
        val compression = readUInt16BE(rec, 0)
        val textLength = readUInt32BE(rec, 4).toInt().coerceAtLeast(0)
        val recordCount = readUInt16BE(rec, 8)
        val encryptionType = readUInt16BE(rec, 12)

        val hasMobiMagic = rec.size >= 24 &&
            rec[16] == 'M'.code.toByte() &&
            rec[17] == 'O'.code.toByte() &&
            rec[18] == 'B'.code.toByte() &&
            rec[19] == 'I'.code.toByte()

        if (!hasMobiMagic) {
            return MobiHeaderInfo(
                compression = compression,
                textLength = textLength,
                recordCount = recordCount,
                encryptionType = encryptionType,
                textEncoding = 65001,
                fullName = null,
                firstImageIndex = -1,
                huffRecordOffset = -1,
                huffRecordCount = 0,
                extraDataFlags = 0,
                exthTitle = null,
                exthAuthor = null,
                exthCoverOffset = null,
                kf8BoundaryRecord = null
            )
        }

        val headerLen = readUInt32BE(rec, 20).toInt().coerceAtLeast(0)
        val textEncoding = if (rec.size >= 32) readUInt32BE(rec, 28).toInt() else 65001
        val fullNameOffset = if (rec.size >= 88) readUInt32BE(rec, 84).toInt() else 0
        val fullNameLength = if (rec.size >= 92) readUInt32BE(rec, 88).toInt() else 0
        val fullName = if (fullNameOffset > 0 && fullNameLength > 0 && fullNameOffset + fullNameLength <= rec.size) {
            val cs = if (textEncoding == 65001) StandardCharsets.UTF_8 else StandardCharsets.ISO_8859_1
            String(rec, fullNameOffset, fullNameLength, cs).trim().takeIf { it.isNotEmpty() }
        } else {
            null
        }

        val rawFirstImage = if (rec.size >= 112) readUInt32BE(rec, 108).toInt() else -1
        val firstImageIndex = if (rawFirstImage in 1..0x0FFFFFFF) {
            baseRecordIndex + rawFirstImage
        } else {
            -1
        }
        val rawHuffOffset = if (rec.size >= 116) readUInt32BE(rec, 112).toInt() else -1
        val huffRecordOffset = if (rawHuffOffset in 1..0x0FFFFFFF) {
            baseRecordIndex + rawHuffOffset
        } else {
            -1
        }
        val huffRecordCount = if (rec.size >= 120) readUInt32BE(rec, 116).toInt() else 0
        val exthFlags = if (rec.size >= 132) readUInt32BE(rec, 128).toInt() else 0
        val extraDataFlags = if (headerLen >= 228 && rec.size >= 244) readUInt16BE(rec, 242) else 0

        var exthTitle: String? = null
        var exthAuthor: String? = null
        var exthCoverOffset: Int? = null
        var kf8BoundaryRecord: Int? = null

        val exthStart = 16 + headerLen
        if ((exthFlags and 0x40) != 0 && exthStart + 12 <= rec.size &&
            rec[exthStart] == 'E'.code.toByte() &&
            rec[exthStart + 1] == 'X'.code.toByte() &&
            rec[exthStart + 2] == 'T'.code.toByte() &&
            rec[exthStart + 3] == 'H'.code.toByte()
        ) {
            val exthCount = readUInt32BE(rec, exthStart + 8).toInt().coerceIn(0, 512)
            var pos = exthStart + 12
            val cs = if (textEncoding == 65001) StandardCharsets.UTF_8 else StandardCharsets.ISO_8859_1
            for (i in 0 until exthCount) {
                if (pos + 8 > rec.size) break
                val recType = readUInt32BE(rec, pos).toInt()
                val recLen = readUInt32BE(rec, pos + 4).toInt()
                if (recLen < 8 || pos + recLen > rec.size) break
                val dataStart = pos + 8
                val dataLen = recLen - 8
                when (recType) {
                    100 -> if (exthAuthor == null && dataLen > 0) {
                        exthAuthor = String(rec, dataStart, dataLen, cs).trim()
                    }
                    503 -> if (dataLen > 0) {
                        exthTitle = String(rec, dataStart, dataLen, cs).trim()
                    }
                    201 -> if (dataLen == 4) {
                        val v = readUInt32BE(rec, dataStart).toInt()
                        if (v >= 0 && v != -1) exthCoverOffset = v
                    }
                    121 -> if (dataLen == 4) {
                        val v = readUInt32BE(rec, dataStart).toInt()
                        if (v > 0 && v < 0x0FFFFFFF) kf8BoundaryRecord = v
                    }
                }
                pos += recLen
            }
        }

        return MobiHeaderInfo(
            compression = compression,
            textLength = textLength,
            recordCount = recordCount,
            encryptionType = encryptionType,
            textEncoding = textEncoding,
            fullName = fullName,
            firstImageIndex = firstImageIndex,
            huffRecordOffset = huffRecordOffset,
            huffRecordCount = huffRecordCount,
            extraDataFlags = extraDataFlags,
            exthTitle = exthTitle,
            exthAuthor = exthAuthor,
            exthCoverOffset = exthCoverOffset,
            kf8BoundaryRecord = kf8BoundaryRecord
        )
    }

    private fun isBoundaryMarker(rec: ByteArray): Boolean {
        if (rec.size < 8) return false
        return String(rec, 0, 8, StandardCharsets.US_ASCII) == "BOUNDARY"
    }

    private fun stripTrailingDataEntries(data: ByteArray, extraFlags: Int): ByteArray {
        if (extraFlags == 0 || data.isEmpty()) return data
        var end = data.size
        var flags = extraFlags shr 1
        while (flags != 0 && end > 0) {
            if ((flags and 1) != 0) {
                val entrySize = readBackwardVarInt(data, end)
                if (entrySize <= 0 || entrySize > end) break
                end -= entrySize
            }
            flags = flags shr 1
        }
        if ((extraFlags and 1) != 0 && end > 0) {
            val multibyteCount = (data[end - 1].toInt() and 0x03) + 1
            if (multibyteCount <= end) {
                end -= multibyteCount
            }
        }
        return if (end == data.size) data else data.copyOfRange(0, end)
    }

    private fun readBackwardVarInt(data: ByteArray, endExclusive: Int): Int {
        var value = 0
        var shift = 0
        var pos = endExclusive - 1
        var count = 0
        while (pos >= 0 && count < 4) {
            val b = data[pos].toInt() and 0xFF
            value = value or ((b and 0x7F) shl shift)
            if ((b and 0x80) != 0) break
            shift += 7
            pos--
            count++
        }
        return value
    }

    /**
     * Standard PalmDOC LZ77 decompressor.
     */
    internal fun decompressPalmDoc(input: ByteArray): ByteArray {
        val out = ByteArrayOutputStream(input.size * 2)
        var i = 0
        while (i < input.size) {
            val c = input[i++].toInt() and 0xFF
            when {
                c == 0 -> out.write(0)
                c in 1..8 -> {
                    val count = c.coerceAtMost(input.size - i)
                    out.write(input, i, count)
                    i += count
                }
                c in 9..0x7F -> out.write(c)
                c in 0x80..0xBF -> {
                    if (i >= input.size) break
                    val next = input[i++].toInt() and 0xFF
                    val pair = ((c shl 8) or next) and 0x3FFF
                    val dist = pair shr 3
                    val len = (pair and 0x07) + 3
                    val current = out.toByteArray()
                    val start = current.size - dist
                    if (dist > 0 && start >= 0) {
                        for (k in 0 until len) {
                            val srcIdx = start + k
                            if (srcIdx < current.size) {
                                out.write(current[srcIdx].toInt())
                            } else {
                                // Overlapping RLE copy
                                val updated = out.toByteArray()
                                val overlapIdx = updated.size - dist
                                if (overlapIdx in updated.indices) {
                                    out.write(updated[overlapIdx].toInt())
                                }
                            }
                        }
                    }
                }
                else -> {
                    out.write(' '.code)
                    out.write(c xor 0x80)
                }
            }
        }
        return out.toByteArray()
    }

    /**
     * Compact HUFF/CDIC decompressor for Huffman-compressed MOBI/AZW3 ebooks.
     */
    private class HuffCdicDecoder(
        private val dict1: LongArray,
        private val minCode: LongArray,
        private val maxCode: LongArray,
        private val cdicRecords: List<ByteArray>,
        private val codeLength: Int
    ) {
        private val cache = HashMap<Int, ByteArray>()

        fun decompress(data: ByteArray): ByteArray {
            val out = ByteArrayOutputStream(data.size * 2)
            decodeSlice(data, 0, data.size * 8, out, 0)
            return out.toByteArray()
        }

        private fun decodeSlice(
            data: ByteArray,
            startBit: Int,
            totalBits: Int,
            out: ByteArrayOutputStream,
            depth: Int
        ) {
            if (depth > 32) return
            var bitPos = startBit
            while (bitPos < totalBits) {
                val peek = readBits32(data, bitPos)
                val v = dict1[(peek ushr 24).toInt() and 0xFF]
                var codelen = (v and 0x1FL).toInt()
                val term = (v and 0x80L) != 0L
                var maxcode = v ushr 8

                if (!term) {
                    while (codelen < 32 && peek < minCode[codelen]) {
                        codelen++
                    }
                    if (codelen >= 33) break
                    maxcode = maxCode[codelen]
                }
                if (codelen <= 0 || bitPos + codelen > totalBits) break
                bitPos += codelen

                val r = ((maxcode - (peek ushr (32 - codelen))) and 0xFFFFFFFFL).toInt()
                val dictIdx = r ushr codeLength
                val sliceIdx = r and ((1 shl codeLength) - 1)
                if (dictIdx !in cdicRecords.indices) break

                val cached = cache[r]
                if (cached != null) {
                    out.write(cached)
                } else {
                    val cdic = cdicRecords[dictIdx]
                    val offsetPos = 16 + sliceIdx * 2
                    if (offsetPos + 2 > cdic.size) break
                    val entryOff = 16 + readUInt16BE(cdic, offsetPos)
                    if (entryOff + 2 > cdic.size) break
                    val blen = readUInt16BE(cdic, entryOff)
                    val byteLen = blen and 0x7FFF
                    val flag = (blen and 0x8000) != 0
                    val entryStart = entryOff + 2
                    if (entryStart + byteLen > cdic.size) break
                    val entrySlice = cdic.copyOfRange(entryStart, entryStart + byteLen)
                    if (flag) {
                        cache[r] = entrySlice
                        out.write(entrySlice)
                    } else {
                        val sub = ByteArrayOutputStream()
                        decodeSlice(entrySlice, 0, entrySlice.size * 8, sub, depth + 1)
                        val expanded = sub.toByteArray()
                        cache[r] = expanded
                        out.write(expanded)
                    }
                }
            }
        }

        private fun readBits32(data: ByteArray, bitPos: Int): Long {
            val bytePos = bitPos ushr 3
            val bitOff = bitPos and 7
            var acc = 0L
            for (k in 0 until 5) {
                val b = if (bytePos + k < data.size) (data[bytePos + k].toInt() and 0xFF) else 0
                acc = (acc shl 8) or b.toLong()
            }
            return (acc ushr (8 - bitOff)) and 0xFFFFFFFFL
        }
    }

    private fun buildHuffCdicDecoder(
        info: MobiHeaderInfo,
        getRecord: (Int) -> ByteArray
    ): HuffCdicDecoder? {
        if (info.huffRecordOffset < 0 || info.huffRecordCount < 2) return null
        val huff = getRecord(info.huffRecordOffset)
        if (huff.size < 24 || String(huff, 0, 4, StandardCharsets.US_ASCII) != "HUFF") return null

        val off1 = readUInt32BE(huff, 16).toInt()
        val off2 = readUInt32BE(huff, 20).toInt()
        if (off1 + 256 * 4 > huff.size || off2 + 64 * 4 > huff.size) return null

        val dict1 = LongArray(256) { idx -> readUInt32LE(huff, off1 + idx * 4) }
        val minCode = LongArray(33)
        val maxCode = LongArray(33)
        for (i in 1..32) {
            val minVal = readUInt32LE(huff, off2 + (i - 1) * 8)
            val maxVal = readUInt32LE(huff, off2 + (i - 1) * 8 + 4)
            minCode[i] = (minVal shl (32 - i)) and 0xFFFFFFFFL
            maxCode[i] = (((maxVal + 1L) shl (32 - i)) - 1L) and 0xFFFFFFFFL
        }

        val cdicList = ArrayList<ByteArray>(info.huffRecordCount - 1)
        var codeLen = 0
        for (i in 1 until info.huffRecordCount) {
            val cdic = getRecord(info.huffRecordOffset + i)
            if (cdic.size >= 16 && String(cdic, 0, 4, StandardCharsets.US_ASCII) == "CDIC") {
                if (cdicList.isEmpty()) {
                    codeLen = readUInt32BE(cdic, 12).toInt().coerceIn(1, 16)
                }
                cdicList.add(cdic)
            }
        }
        if (cdicList.isEmpty()) return null
        return HuffCdicDecoder(dict1, minCode, maxCode, cdicList, codeLen)
    }

    private fun splitHtmlIntoXhtmlChapters(
        rawHtml: String,
        bookTitle: String,
        recIndexToRelativePath: Map<Int, String>,
        outputTextDir: File
    ): List<ChapterDescriptor> {
        // Normalize Kindle pagebreak tags to a clean split marker
        val marker = "<!--MOBI_CHAPTER_BREAK-->"
        val preProcessed = rawHtml
            .replace(Regex("(?i)<mbp:pagebreak\\s*/?>"), marker)
            .replace(Regex("(?i)<div[^>]*page-break-before\\s*:\\s*always[^>]*>\\s*</div>"), marker)

        val rawSections = preProcessed
            .split(marker)
            .map { it.trim() }
            .filter { it.isNotEmpty() }

        val finalHtmlBlocks = mutableListOf<Pair<String, String>>() // (title, bodyInnerHtml)

        if (rawSections.size >= 2) {
            for (sec in rawSections) {
                val doc = parseCleanHtmlFragment(sec, recIndexToRelativePath)
                val plain = doc.body().text().trim()
                val hasImg = doc.body().select("img").isNotEmpty()
                if (plain.isEmpty() && !hasImg) continue
                val chapTitle = extractSectionTitle(doc, "Chương ${finalHtmlBlocks.size + 1}")
                finalHtmlBlocks.add(chapTitle to doc.body().html())
            }
        } else {
            // Single big HTML stream: split by headings (h1/h2) or ~120 block elements
            val doc = parseCleanHtmlFragment(preProcessed, recIndexToRelativePath)
            val bodyChildren = doc.body().children()
            if (bodyChildren.isEmpty()) {
                val plain = doc.body().text().trim()
                if (plain.isNotEmpty()) {
                    val escaped = escapeXml(plain)
                    finalHtmlBlocks.add(bookTitle.ifBlank { "Chương 1" } to "<p>$escaped</p>")
                }
            } else {
                val headingCount = bodyChildren.count { it.tagName().lowercase() in setOf("h1", "h2") }
                val currentChunk = StringBuilder()
                var currentTitle = ""
                var itemCount = 0

                fun flushChunk() {
                    val html = currentChunk.toString().trim()
                    if (html.isNotEmpty()) {
                        val t = currentTitle.ifBlank { "Phần ${finalHtmlBlocks.size + 1}" }
                        finalHtmlBlocks.add(t to html)
                    }
                    currentChunk.clear()
                    currentTitle = ""
                    itemCount = 0
                }

                for (el in bodyChildren) {
                    val tag = el.tagName().lowercase()
                    val isHeadingBreak = headingCount >= 2 && (tag == "h1" || tag == "h2") && itemCount > 0
                    val isSizeBreak = headingCount < 2 && itemCount >= 120
                    if (isHeadingBreak || isSizeBreak) {
                        flushChunk()
                    }
                    if (currentTitle.isEmpty() && tag in setOf("h1", "h2", "h3")) {
                        currentTitle = el.text().trim().take(90)
                    }
                    currentChunk.append(el.outerHtml()).append('\n')
                    itemCount++
                }
                flushChunk()
            }
        }

        val chapters = mutableListOf<ChapterDescriptor>()
        finalHtmlBlocks.forEachIndexed { idx, (chapTitle, innerHtml) ->
            val fileName = "chapter_%04d.xhtml".format(idx + 1)
            val file = File(outputTextDir, fileName)
            val xhtml = EpubWorkspaceManager.buildValidXhtmlDocument(chapTitle, innerHtml)
            file.writeText(xhtml, Charsets.UTF_8)
            chapters.add(
                ChapterDescriptor(
                    id = "chap_${idx + 1}",
                    fileName = fileName,
                    title = chapTitle,
                    filePath = file.absolutePath
                )
            )
        }
        return chapters
    }

    private fun parseCleanHtmlFragment(
        html: String,
        recIndexToRelativePath: Map<Int, String>
    ): Document {
        val doc = Jsoup.parse(html)
        doc.outputSettings()
            .syntax(Document.OutputSettings.Syntax.xml)
            .charset(Charsets.UTF_8)
            .prettyPrint(false)

        doc.select("script, style, meta, link").remove()
        doc.select("img").forEach { img ->
            val recAttr = img.attr("recindex").ifBlank { img.attr("mediarecindex") }.trim()
            val recNum = recAttr.toIntOrNull()
            val mapped = if (recNum != null) recIndexToRelativePath[recNum] else null
            if (mapped != null) {
                img.attr("src", mapped)
                img.removeAttr("recindex")
                img.removeAttr("mediarecindex")
            } else if (!img.attr("src").startsWith("../Images/")) {
                img.remove()
            }
        }
        return doc
    }

    private fun extractSectionTitle(doc: Document, fallback: String): String {
        val heading = doc.selectFirst("h1, h2, h3")?.text()?.trim()
        if (!heading.isNullOrBlank() && heading.length <= 100) return heading
        val firstP = doc.selectFirst("p")?.text()?.trim()
        if (!firstP.isNullOrBlank() && firstP.length in 3..70) return firstP
        return fallback
    }

    private fun detectImageExtension(data: ByteArray): String? {
        if (data.size < 12) return null
        val b0 = data[0].toInt() and 0xFF
        val b1 = data[1].toInt() and 0xFF
        val b2 = data[2].toInt() and 0xFF
        val b3 = data[3].toInt() and 0xFF
        return when {
            b0 == 0xFF && b1 == 0xD8 && b2 == 0xFF -> "jpg"
            b0 == 0x89 && b1 == 0x50 && b2 == 0x4E && b3 == 0x47 -> "png"
            b0 == 0x47 && b1 == 0x49 && b2 == 0x46 && b3 == 0x38 -> "gif"
            b0 == 0x52 && b1 == 0x49 && b2 == 0x46 && b3 == 0x46 &&
                data[8] == 'W'.code.toByte() && data[9] == 'E'.code.toByte() &&
                data[10] == 'B'.code.toByte() && data[11] == 'P'.code.toByte() -> "webp"
            b0 == 0x42 && b1 == 0x4D -> "bmp"
            else -> null
        }
    }

    private fun readUInt16BE(data: ByteArray, offset: Int): Int {
        return ((data[offset].toInt() and 0xFF) shl 8) or (data[offset + 1].toInt() and 0xFF)
    }

    private fun readUInt32BE(data: ByteArray, offset: Int): Long {
        return ByteBuffer.wrap(data, offset, 4).order(ByteOrder.BIG_ENDIAN).int.toLong() and 0xFFFFFFFFL
    }

    private fun readUInt32LE(data: ByteArray, offset: Int): Long {
        return ByteBuffer.wrap(data, offset, 4).order(ByteOrder.LITTLE_ENDIAN).int.toLong() and 0xFFFFFFFFL
    }

    private fun escapeXml(text: String): String {
        return text
            .replace("&", "&amp;")
            .replace("<", "&lt;")
            .replace(">", "&gt;")
            .replace("\"", "&quot;")
            .replace("'", "&#39;")
    }
}
