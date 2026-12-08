package com.example.wde

import java.text.Normalizer

/**
 * Kết quả tự động phân tích & tạo mục lục cho tập chương/trang quét từ WDE.
 */
data class WdeAutoTocOrganizationResult(
    val chapters: List<WdeScrapedChapter>,
    val tocEntries: List<WdeAutoTocItem>
)

/**
 * Bộ máy tự động phát hiện tiêu đề chương, phần và chữ to mục đề đầu để tạo Mục lục chuẩn
 * cho cả bản lưu tạm (Checkpoint / Bản quét gần đây) lẫn tệp EPUB chính thức khi ấn Lưu trong WDE.
 *
 * Hỗ trợ nhận diện:
 * 1. Mốc chương rõ ràng: "Chương 18", "Chương 19: ...", "Chương XVIII", "Chapter 18", "Hồi 5", "Tiết 2", "Bài 3", "Mục 4"...
 * 2. Mốc phần / quyển / tập: "Phần I", "Phần 2: ...", "Quyển 1", "Tập 3", "Part II", "Book 1", "Mở đầu", "Lời nói đầu", "Ngoại truyện", "Phụ lục", "Kết luận"...
 * 3. Mục đề chữ to từ DOM (`<h1>`–`<h4>` hoặc cỡ chữ computed lớn hơn thân bài >= 1.22x / chữ đậm nổi bật).
 * 4. Tiêu đề in hoa đứng độc lập đầu trang/mục (VD: "KHỞI ĐẦU MỚI", "PHẦN THỨ NHẤT").
 */
object WdeAutoTocBuilder {

    // Mốc Phần / Quyển / Tập / Sách (cấp cao)
    private val partHeadingRegex = Regex(
        """^(?:phần|phan|quyển|quyen|tập|tap|part|book|volume|vol\.?|tuyển\s+tập|chủ\s+đề)\s*(?:thứ\s+)?(?:[0-9]{1,4}|[ivxlcdm]{1,7}|một|hai|ba|bốn|tư|năm|sáu|bảy|tám|chín|mười|mở\s+đầu|kết)(?:[\s:.\-–—|]+.*)?$""",
        RegexOption.IGNORE_CASE
    )

    // Mốc Chương / Hồi / Tiết / Bài / Mục / Lời mở đầu / Phụ lục...
    private val chapterHeadingRegex = Regex(
        """^(?:(?:chương|chuong|chapter|chap\.?|hồi|hoi|tiết|tiet|bài|bai|mục|muc|cảnh|canh|đoạn|doan|section|episode|ep\.?)\s*(?:thứ\s+)?(?:[0-9]{1,5}(?:\.[0-9]+)?|[ivxlcdm]{1,7}|một|hai|ba|bốn|tư|năm|sáu|bảy|tám|chín|mười)(?:[\s:.\-–—|]+.*)?|(?:lời\s+(?:mở\s+đầu|nói\s+đầu|tựa|giới\s+thiệu|kết|cảm\s+ơn|nhắn|tác\s+giả|dịch\s+giả)|mở\s+đầu|dẫn\s+nhập|khởi\s+đầu|tựa\s+đề|ngoại\s+truyện|phiên\s+ngoại|phụ\s+lục|vĩ\s+thanh|kết\s+luận|kết\s+thúc|hậu\s+ký|prologue|epilogue|preface|introduction|appendix|afterword)(?:[\s:.\-–—|]+.*)?)$""",
        RegexOption.IGNORE_CASE
    )

    // Mốc số La Mã đứng đầu tiêu đề ngắn: "I. Khởi đầu", "II - Biến cố", "IV: Trở về"
    private val romanHeadingRegex = Regex(
        """^(?:[IVXLCDM]{1,6})\s*[.\-–—:]\s*\p{L}.{1,85}$"""
    )

    // Mốc số thứ tự đầu mục khi xuất hiện ở đầu trang hoặc chữ to: "18. Kiếm khí", "19 - Đột phá"
    private val numberedHeadingRegex = Regex(
        """^([0-9]{1,4})\s*[.\-–—:]\s*[\p{Lu}].{1,85}$"""
    )

    // Tiêu đề chung chung do lật trang hoặc lặp tên trang web tạo ra
    private val genericPageTitleRegex = Regex(
        """^(?:trang\s*\d+|page\s*\d+|chưa\s+có\s+tiêu\s+đề|untitled|truyện\s+web.*|đọc\s+truyện.*|đọc\s+sách.*)$""",
        RegexOption.IGNORE_CASE
    )

    private val pageSuffixRegex = Regex("""\s*\(Trang\s*\d+\)\s*$""", RegexOption.IGNORE_CASE)

    private data class DetectedHeadingMatch(
        val title: String,
        val kind: String // "part" | "chapter" | "heading"
    )

    /**
     * Tính nhanh danh sách mục lục xem trước cho bản lưu tạm (Checkpoint / Results Popup / Save Dialog)
     * mà không làm thay đổi danh sách gốc đang quét.
     */
    fun buildPreviewToc(
        rawChapters: List<WdeScrapedChapter>,
        bookTitle: String = ""
    ): List<WdeAutoTocItem> {
        if (rawChapters.isEmpty()) return emptyList()
        return organizeChaptersWithAutoToc(rawChapters, bookTitle).tocEntries
    }

    /**
     * Tổ chức lại danh sách các trang/chương đã quét thành các chương có ranh giới & tiêu đề mục lục chuẩn:
     * - Nhận diện mốc Chương (VD: Chương 18, Chương 19), Phần (VD: Phần I, Phần 2), hoặc chữ to mục đề đầu.
     * - Tự động gộp các trang liên tiếp thuộc cùng một chương khi quét chế độ lật trang ("Trang 1", "Trang 2", hoặc lặp tên sách)
     *   và tách chương mới ngay tại điểm bắt đầu của Chương/Phần/Mục đề lớn.
     * - Không bao giờ làm mất bất kỳ đoạn văn bản nào đã quét.
     */
    fun organizeChaptersWithAutoToc(
        rawChapters: List<WdeScrapedChapter>,
        bookTitle: String = ""
    ): WdeAutoTocOrganizationResult {
        if (rawChapters.isEmpty()) {
            return WdeAutoTocOrganizationResult(emptyList(), emptyList())
        }

        val normalizedBookTitle = normalizeKey(bookTitle)
        val isPageFragmented = detectPageFragmentedScrape(rawChapters, normalizedBookTitle)

        val organized = if (isPageFragmented) {
            organizePageFragmentedChapters(rawChapters, normalizedBookTitle)
        } else {
            organizeStructuredChapters(rawChapters, normalizedBookTitle)
        }

        if (organized.isEmpty()) {
            val fallbackEntries = rawChapters.mapIndexed { idx, ch ->
                val cleanTitle = ch.title.trim().ifBlank { "Chương ${idx + 1}" }
                WdeAutoTocItem(
                    index = idx,
                    title = cleanTitle,
                    sourceChapterIndex = idx,
                    paragraphIndex = 0,
                    kind = classifyTitleKind(cleanTitle)
                )
            }
            return WdeAutoTocOrganizationResult(rawChapters, fallbackEntries)
        }

        val tocEntries = organized.mapIndexed { idx, ch ->
            WdeAutoTocItem(
                index = idx,
                title = ch.title,
                sourceChapterIndex = idx,
                paragraphIndex = 0,
                kind = classifyTitleKind(ch.title)
            )
        }
        return WdeAutoTocOrganizationResult(organized, tocEntries)
    }

    /**
     * Xác định xem tập chương vừa quét có phải dạng trang nối tiếp (lật trang WebView:
     * nhiều tiêu đề dạng "Trang N", "(Trang N)", lặp tên sách, hoặc lặp cùng một tiêu đề) hay không.
     */
    private fun detectPageFragmentedScrape(
        rawChapters: List<WdeScrapedChapter>,
        normalizedBookTitle: String
    ): Boolean {
        if (rawChapters.size <= 1) return false

        var genericOrRepeatedCount = 0
        val seenBaseTitles = HashSet<String>()
        for (ch in rawChapters) {
            val rawTitle = ch.title.trim()
            val strippedBase = pageSuffixRegex.replace(rawTitle, "").trim()
            val baseKey = normalizeKey(strippedBase)

            val isGeneric = rawTitle.isBlank() ||
                genericPageTitleRegex.matches(rawTitle) ||
                pageSuffixRegex.containsMatchIn(rawTitle) ||
                (normalizedBookTitle.length >= 3 && baseKey == normalizedBookTitle)
            val isRepeated = baseKey.isNotEmpty() && !seenBaseTitles.add(baseKey)

            if (isGeneric || isRepeated) {
                genericOrRepeatedCount++
            }
        }
        return genericOrRepeatedCount * 100 >= rawChapters.size * 35
    }

    /**
     * Chế độ quét lật trang (nhiều trang thuộc cùng một chương, xen kẽ mốc Chương 18, Chương 19, Phần..., chữ to đầu mục):
     * - Gom toàn bộ đoạn theo đúng thứ tự trang.
     * - Cắt chương mới chính xác tại mọi mốc Chương / Phần / Chữ to mục đề đầu phát hiện được.
     * - Nếu không phát hiện bất kỳ mốc mục lục nào trên toàn bộ các trang, giữ nguyên các trang ban đầu.
     */
    private fun organizePageFragmentedChapters(
        rawChapters: List<WdeScrapedChapter>,
        normalizedBookTitle: String
    ): List<WdeScrapedChapter> {
        data class SegBuilder(
            var title: String,
            var sourceUrl: String,
            var scrapedAtMillis: Long,
            val paragraphs: MutableList<String>,
            val headings: MutableList<String>,
            val isImplicitOpening: Boolean
        )

        val segments = mutableListOf<SegBuilder>()
        var detectedHeadingBoundaryCount = 0
        var lastHeadingKey = ""

        fun ensureActiveSegment(fallbackTitle: String, url: String, ts: Long): SegBuilder {
            if (segments.isEmpty()) {
                segments.add(
                    SegBuilder(
                        title = fallbackTitle,
                        sourceUrl = url,
                        scrapedAtMillis = ts,
                        paragraphs = mutableListOf(),
                        headings = mutableListOf(),
                        isImplicitOpening = true
                    )
                )
            }
            return segments.last()
        }

        for ((pageIdx, page) in rawChapters.withIndex()) {
            val headingKeySet = page.detectedHeadings
                .map { normalizeKey(it) }
                .filter { it.length >= 2 }
                .toSet()

            // Kiểm tra chính tiêu đề trang xem có phải là một mốc chương/phần thực (không lặp trang trước) không
            val cleanPageTitle = pageSuffixRegex.replace(page.title.trim(), "").trim()
            val pageTitleKey = normalizeKey(cleanPageTitle)
            val pageTitleMatch = if (
                cleanPageTitle.isNotBlank() &&
                !isGenericOrBookTitle(cleanPageTitle, normalizedBookTitle) &&
                pageTitleKey != lastHeadingKey
            ) {
                detectHeadingFromText(
                    line = cleanPageTitle,
                    isDomBigHeading = true,
                    isAtPageStart = true,
                    normalizedBookTitle = normalizedBookTitle
                )
            } else {
                null
            }

            if (pageTitleMatch != null) {
                // Kiểm tra xem đoạn đầu của trang có lặp lại đúng tiêu đề này không
                val firstParaKey = page.paragraphs.firstOrNull()?.let { normalizeKey(it) }.orEmpty()
                val sameAsFirstPara = firstParaKey.isNotEmpty() &&
                    (firstParaKey == pageTitleKey || firstParaKey.contains(pageTitleKey) && firstParaKey.length <= pageTitleKey.length + 12)
                if (!sameAsFirstPara) {
                    detectedHeadingBoundaryCount++
                    lastHeadingKey = pageTitleKey
                    segments.add(
                        SegBuilder(
                            title = pageTitleMatch.title,
                            sourceUrl = page.sourceUrl,
                            scrapedAtMillis = page.scrapedAtMillis,
                            paragraphs = mutableListOf(),
                            headings = mutableListOf(pageTitleMatch.title),
                            isImplicitOpening = false
                        )
                    )
                }
            }

            var pIdx = 0
            while (pIdx < page.paragraphs.size) {
                val para = page.paragraphs[pIdx].trim()
                if (para.isEmpty()) {
                    pIdx++
                    continue
                }
                val paraKey = normalizeKey(para)
                val isDomHeading = paraKey in headingKeySet
                val isAtPageStart = pIdx <= 2

                val headingMatch = detectHeadingFromText(
                    line = para,
                    isDomBigHeading = isDomHeading,
                    isAtPageStart = isAtPageStart,
                    normalizedBookTitle = normalizedBookTitle
                )

                if (headingMatch != null && paraKey != lastHeadingKey) {
                    // Nếu dòng ngay sau là tiêu đề phụ ngắn cho mốc Chương/Phần (VD: "Chương 18" + dòng sau "Kiếm khí tung hoành")
                    var finalHeadingTitle = headingMatch.title
                    var consumedNextSubtitle = false
                    if (pIdx + 1 < page.paragraphs.size && isBareNumberedMarker(finalHeadingTitle)) {
                        val nextLine = page.paragraphs[pIdx + 1].trim()
                        val nextKey = normalizeKey(nextLine)
                        if (isPlausibleSubtitleContinuation(
                                line = nextLine,
                                isDomBigHeading = nextKey in headingKeySet,
                                normalizedBookTitle = normalizedBookTitle
                            )
                        ) {
                            finalHeadingTitle = "$finalHeadingTitle: $nextLine"
                            consumedNextSubtitle = true
                        }
                    }

                    // Nếu segment trước là segment trống (VD: 2 tiêu đề liền nhau "Phần I" rồi "Chương 1"), vẫn giữ nếu đó là Phần -> Chương
                    detectedHeadingBoundaryCount++
                    lastHeadingKey = normalizeKey(finalHeadingTitle)
                    segments.add(
                        SegBuilder(
                            title = finalHeadingTitle,
                            sourceUrl = page.sourceUrl,
                            scrapedAtMillis = page.scrapedAtMillis,
                            paragraphs = mutableListOf(),
                            headings = mutableListOf(finalHeadingTitle),
                            isImplicitOpening = false
                        )
                    )
                    pIdx += if (consumedNextSubtitle) 2 else 1
                    continue
                }

                // Không phải tiêu đề mới -> ghép vào chương hiện hành
                val openingFallback = if (pageIdx == 0 && !isGenericOrBookTitle(cleanPageTitle, normalizedBookTitle)) {
                    cleanPageTitle
                } else {
                    "Mở đầu"
                }
                val active = ensureActiveSegment(openingFallback, page.sourceUrl, page.scrapedAtMillis)
                if (active.paragraphs.lastOrNull() != para) {
                    active.paragraphs.add(para)
                }
                pIdx++
            }
        }

        // Nếu không phát hiện được mốc Chương / Phần / Chữ to nào -> giữ nguyên danh sách gốc đã làm sạch tên
        if (detectedHeadingBoundaryCount == 0) {
            return rawChapters.mapIndexed { idx, ch ->
                ch.copy(index = idx, title = ch.title.trim().ifBlank { "Trang ${idx + 1}" })
            }
        }

        // Dọn segment rỗng không có nội dung (trừ khi là mốc Phần nằm ngay trước Chương — khi đó gộp nhãn ngắn hoặc giữ làm bìa Phần)
        val finalized = mutableListOf<WdeScrapedChapter>()
        var pendingPartPrefix: String? = null

        for (seg in segments) {
            if (seg.paragraphs.isEmpty()) {
                if (!seg.isImplicitOpening && classifyTitleKind(seg.title) == "part") {
                    pendingPartPrefix = seg.title
                }
                continue
            }
            val effectiveTitle = if (pendingPartPrefix != null && !seg.title.startsWith(pendingPartPrefix, ignoreCase = true)) {
                val combined = "$pendingPartPrefix — ${seg.title}".take(140)
                pendingPartPrefix = null
                combined
            } else {
                pendingPartPrefix = null
                seg.title
            }
            finalized.add(
                WdeScrapedChapter(
                    index = finalized.size,
                    sourceUrl = seg.sourceUrl,
                    title = effectiveTitle.ifBlank { "Chương ${finalized.size + 1}" },
                    paragraphs = seg.paragraphs.toList(),
                    scrapedAtMillis = seg.scrapedAtMillis,
                    detectedHeadings = seg.headings.toList()
                )
            )
        }

        // Đổi tên đoạn mở đầu ẩn nếu có chương thật nối tiếp (VD: "Phần đầu (trước Chương 18)")
        if (finalized.size >= 2 && segments.firstOrNull()?.isImplicitOpening == true && finalized[0].title == "Mở đầu") {
            val secondTitle = finalized[1].title
            val shortMarker = extractShortChapterMarker(secondTitle)
            if (shortMarker != null) {
                finalized[0] = finalized[0].copy(title = "Mở đầu (trước $shortMarker)")
            }
        }

        return finalized
    }

    /**
     * Chế độ quét theo từng chương đã có cấu trúc (VD: quét từ Mục lục nguồn hoặc bấm Chương sau):
     * - Nâng cấp tiêu đề nếu chương bị gán tiêu đề chung chung ("Trang 1", tên sách...) nhưng đầu chương có Chương X / Phần Y / chữ to.
     * - Tự tách thêm chương mới nếu bên trong một chương chứa rõ mốc Chương/Phần kế tiếp (VD: gộp Chương 18 và Chương 19 chung 1 trang web).
     */
    private fun organizeStructuredChapters(
        rawChapters: List<WdeScrapedChapter>,
        normalizedBookTitle: String
    ): List<WdeScrapedChapter> {
        val result = mutableListOf<WdeScrapedChapter>()

        for ((idx, chap) in rawChapters.withIndex()) {
            val headingKeySet = chap.detectedHeadings
                .map { normalizeKey(it) }
                .filter { it.length >= 2 }
                .toSet()

            var baseTitle = chap.title.trim()
            val mutableParas = chap.paragraphs.toMutableList()

            // 1. Nếu tiêu đề hiện tại chung chung hoặc trùng tên sách, thử lấy tiêu đề từ đầu nội dung (dòng 0..1)
            if (baseTitle.isBlank() || isGenericOrBookTitle(baseTitle, normalizedBookTitle)) {
                val leadIdx = mutableParas.indices.take(2).firstOrNull { pIdx ->
                    val line = mutableParas[pIdx].trim()
                    val key = normalizeKey(line)
                    detectHeadingFromText(
                        line = line,
                        isDomBigHeading = key in headingKeySet,
                        isAtPageStart = true,
                        normalizedBookTitle = normalizedBookTitle
                    ) != null
                }
                if (leadIdx != null) {
                    val leadLine = mutableParas[leadIdx].trim()
                    var promoted = leadLine
                    var removeCount = 1
                    if (leadIdx + 1 < mutableParas.size && isBareNumberedMarker(promoted)) {
                        val nextLine = mutableParas[leadIdx + 1].trim()
                        if (isPlausibleSubtitleContinuation(nextLine, normalizeKey(nextLine) in headingKeySet, normalizedBookTitle)) {
                            promoted = "$promoted: $nextLine"
                            removeCount = 2
                        }
                    }
                    baseTitle = promoted
                    if (mutableParas.size > leadIdx + removeCount) {
                        repeat(removeCount) { mutableParas.removeAt(leadIdx) }
                    }
                }
            }

            if (baseTitle.isBlank()) {
                baseTitle = "Chương ${result.size + 1}"
            }

            // 2. Quét bên trong thân chương xem có mốc Chương / Phần mới rõ ràng nằm giữa trang không
            //    (Chỉ tách khi đã có ít nhất 2 đoạn thân bài phía trước và >= 1 đoạn phía sau)
            val baseTitleKey = normalizeKey(baseTitle)
            var currentTitle = baseTitle
            val currentBuffer = mutableListOf<String>()
            var pIdx = 0

            while (pIdx < mutableParas.size) {
                val para = mutableParas[pIdx].trim()
                if (para.isEmpty()) {
                    pIdx++
                    continue
                }
                val paraKey = normalizeKey(para)
                val isDomBig = paraKey in headingKeySet

                val internalSplitCandidate = if (currentBuffer.size >= 2 && pIdx < mutableParas.lastIndex) {
                    val m = detectHeadingFromText(
                        line = para,
                        isDomBigHeading = isDomBig,
                        isAtPageStart = false,
                        normalizedBookTitle = normalizedBookTitle
                    )
                    // Trong chế độ đã có cấu trúc chương, chỉ tách nội bộ khi gặp mốc Chương/Phần rõ ràng
                    // HOẶC tiêu đề chữ to từ DOM (<h1>/<h2>/fontSize lớn) khác với tiêu đề chương hiện tại
                    if (m != null && paraKey != baseTitleKey && paraKey != normalizeKey(currentTitle) &&
                        (m.kind == "chapter" || m.kind == "part" || isDomBig)
                    ) {
                        m
                    } else {
                        null
                    }
                } else {
                    null
                }

                if (internalSplitCandidate != null) {
                    // Đóng chương trước
                    result.add(
                        WdeScrapedChapter(
                            index = result.size,
                            sourceUrl = chap.sourceUrl,
                            title = currentTitle,
                            paragraphs = currentBuffer.toList(),
                            scrapedAtMillis = chap.scrapedAtMillis,
                            detectedHeadings = chap.detectedHeadings
                        )
                    )
                    currentBuffer.clear()

                    var nextTitle = internalSplitCandidate.title
                    var step = 1
                    if (pIdx + 1 < mutableParas.size && isBareNumberedMarker(nextTitle)) {
                        val sub = mutableParas[pIdx + 1].trim()
                        if (isPlausibleSubtitleContinuation(sub, normalizeKey(sub) in headingKeySet, normalizedBookTitle)) {
                            nextTitle = "$nextTitle: $sub"
                            step = 2
                        }
                    }
                    currentTitle = nextTitle
                    pIdx += step
                    continue
                }

                currentBuffer.add(para)
                pIdx++
            }

            if (currentBuffer.isNotEmpty() || idx == rawChapters.lastIndex) {
                result.add(
                    WdeScrapedChapter(
                        index = result.size,
                        sourceUrl = chap.sourceUrl,
                        title = currentTitle,
                        paragraphs = currentBuffer.ifEmpty { chap.paragraphs }.toList(),
                        scrapedAtMillis = chap.scrapedAtMillis,
                        detectedHeadings = chap.detectedHeadings
                    )
                )
            }
        }

        return result
    }

    /**
     * Nhận diện một dòng văn bản có phải là mốc mục lục (Chương / Phần / Mục đề chữ to) hay không.
     */
    private fun detectHeadingFromText(
        line: String,
        isDomBigHeading: Boolean,
        isAtPageStart: Boolean,
        normalizedBookTitle: String
    ): DetectedHeadingMatch? {
        val trimmed = line.replace(Regex("""\s+"""), " ").trim()
        if (trimmed.length < 2 || trimmed.length > 140) return null
        if (trimmed.count { it.isLetter() } < 2) return null

        val norm = normalizeKey(trimmed)
        if (norm.isEmpty()) return null
        if (normalizedBookTitle.length >= 3 && norm == normalizedBookTitle) return null

        // Loại bỏ câu hội thoại rõ ràng (bắt đầu bằng dấu ngoặc kép hoặc gạch đầu dòng thoại)
        if (trimmed.startsWith("“") || trimmed.startsWith("\"") || trimmed.startsWith("«") ||
            trimmed.startsWith("- ") || trimmed.startsWith("– ") || trimmed.startsWith("— ")
        ) {
            return null
        }

        // 1. Mốc Phần / Quyển / Tập
        if (partHeadingRegex.matches(trimmed) && !looksLikeBodySentence(trimmed)) {
            return DetectedHeadingMatch(title = cleanHeadingOutput(trimmed), kind = "part")
        }

        // 2. Mốc Chương / Hồi / Tiết / Mở đầu / Phụ lục...
        if (chapterHeadingRegex.matches(trimmed) && !looksLikeBodySentence(trimmed)) {
            return DetectedHeadingMatch(title = cleanHeadingOutput(trimmed), kind = "chapter")
        }

        // 3. Mốc số La Mã: "I. Tên phần", "II - Khởi đầu"
        if (trimmed.length <= 95 && romanHeadingRegex.matches(trimmed) && !looksLikeBodySentence(trimmed)) {
            return DetectedHeadingMatch(title = cleanHeadingOutput(trimmed), kind = "part")
        }

        // 4. Chữ to mục đề đầu phát hiện trực tiếp từ DOM (`<h1>`..`<h4>` hoặc font-size >= 1.22x thân bài)
        if (isDomBigHeading && trimmed.length <= 115 && !looksLikeBodySentence(trimmed) && !genericPageTitleRegex.matches(trimmed)) {
            return DetectedHeadingMatch(title = cleanHeadingOutput(trimmed), kind = "heading")
        }

        // 5. Mục đánh số ở đầu trang (VD: "18. Kiếm khí tung hoành")
        if (isAtPageStart && trimmed.length <= 90 && numberedHeadingRegex.matches(trimmed) && !looksLikeBodySentence(trimmed)) {
            return DetectedHeadingMatch(title = cleanHeadingOutput(trimmed), kind = "chapter")
        }

        // 6. Tiêu đề IN HOA đứng độc lập (VD: "PHẦN MỞ ĐẦU", "CHƯƠNG MƯỜI TÁM", "CUỘC GẶP ĐỊNH MỆNH")
        if (isStandaloneAllCapsHeading(trimmed)) {
            return DetectedHeadingMatch(title = cleanHeadingOutput(trimmed), kind = "heading")
        }

        return null
    }

    private fun looksLikeBodySentence(text: String): Boolean {
        val wordCount = text.split(Regex("""\s+""")).size
        if (wordCount > 22) return true
        if (text.endsWith(",") || text.endsWith(";")) return true
        // Nếu có nhiều dấu chấm câu ngắt câu bên trong -> là đoạn văn kể chuyện chứ không phải tiêu đề
        val sentenceStops = Regex("""[.!?]\s+\p{L}""").findAll(text).count()
        if (sentenceStops >= 1 && wordCount > 10) return true
        // Nếu là câu dài kết thúc bằng dấu chấm mà không bắt đầu bằng Chương/Phần
        if (text.endsWith(".") && wordCount > 11 && !chapterHeadingRegex.matches(text) && !partHeadingRegex.matches(text)) {
            return true
        }
        return false
    }

    private fun isStandaloneAllCapsHeading(text: String): Boolean {
        if (text.length !in 4..78) return false
        val words = text.split(Regex("""\s+"""))
        if (words.size > 11) return false
        if (text.endsWith(",") || text.endsWith(";") || text.endsWith(".")) return false
        val letters = text.filter { it.isLetter() }
        if (letters.length < 4) return false
        val upperCount = letters.count { it.isUpperCase() }
        return upperCount.toFloat() / letters.length >= 0.85f
    }

    private fun isBareNumberedMarker(title: String): Boolean {
        return Regex(
            """^(?:chương|chuong|chapter|chap\.?|phần|phan|quyển|quyen|tập|tap|hồi|hoi|part|book|volume)\s*(?:thứ\s+)?(?:[0-9]{1,5}|[ivxlcdm]{1,7}|một|hai|ba|bốn|tư|năm|sáu|bảy|tám|chín|mười)\s*[:.\-–—]?$""",
            RegexOption.IGNORE_CASE
        ).matches(title.trim())
    }

    private fun isPlausibleSubtitleContinuation(
        line: String,
        isDomBigHeading: Boolean,
        normalizedBookTitle: String
    ): Boolean {
        val trimmed = line.trim()
        if (trimmed.length !in 2..80) return false
        if (trimmed.count { it.isLetter() } < 2) return false
        if (normalizeKey(trimmed) == normalizedBookTitle) return false
        if (trimmed.startsWith("“") || trimmed.startsWith("\"") || trimmed.startsWith("- ") || trimmed.startsWith("– ")) return false
        if (trimmed.endsWith(",") || trimmed.endsWith(";")) return false
        if (partHeadingRegex.matches(trimmed) || chapterHeadingRegex.matches(trimmed)) return false
        val words = trimmed.split(Regex("""\s+""")).size
        if (isDomBigHeading && words <= 14) return true
        if (trimmed.endsWith(".") && words > 8) return false
        return words <= 10 && !trimmed.contains(". ")
    }

    private fun isGenericOrBookTitle(title: String, normalizedBookTitle: String): Boolean {
        val t = title.trim()
        if (t.isBlank()) return true
        if (genericPageTitleRegex.matches(t)) return true
        if (pageSuffixRegex.containsMatchIn(t)) return true
        val norm = normalizeKey(t)
        return normalizedBookTitle.length >= 3 && norm == normalizedBookTitle
    }

    private fun extractShortChapterMarker(title: String): String? {
        val m = Regex(
            """^((?:chương|chuong|chapter|phần|phan|quyển|quyen|tập|tap|hồi|hoi|part)\s*(?:thứ\s+)?(?:[0-9]{1,5}|[ivxlcdm]{1,7}))""",
            RegexOption.IGNORE_CASE
        ).find(title.trim())
        return m?.groupValues?.getOrNull(1)?.trim()
    }

    private fun cleanHeadingOutput(raw: String): String {
        return raw.replace(Regex("""\s+"""), " ")
            .trim(' ', '|', '•', '·', '*', '=', '~', '#')
            .take(140)
    }

    private fun classifyTitleKind(title: String): String {
        val t = title.trim()
        return when {
            partHeadingRegex.matches(t) || romanHeadingRegex.matches(t) -> "part"
            chapterHeadingRegex.matches(t) || numberedHeadingRegex.matches(t) -> "chapter"
            else -> "heading"
        }
    }

    private fun normalizeKey(text: String): String {
        val nfc = Normalizer.normalize(text, Normalizer.Form.NFC)
        return nfc.lowercase()
            .replace(Regex("""[^\p{L}\d]+"""), " ")
            .trim()
    }
}
