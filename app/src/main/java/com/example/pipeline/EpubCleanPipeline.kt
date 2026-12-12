package com.example.pipeline

import android.content.Context
import com.example.data.CustomReplaceManager
import com.example.data.ErrorMemoryManager
import com.example.data.ParagraphDiffPair
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import java.io.File
import kotlin.coroutines.coroutineContext

private const val MAX_PREVIEW_DIFFS = 400
private const val MAX_SUSPICIOUS_SENTENCES = 200

class EpubCleanPipeline(
    private val context: Context,
    private val proofreader: OnDeviceVietnameseProofreader = OnDeviceVietnameseProofreader()
) {

    suspend fun run(
        source: SourceFileInfo,
        metadata: EpubMetadata? = null,
        options: CleaningOptions = CleaningOptions(),
        onUpdate: (ProcessingSnapshot) -> Unit
    ): ProcessingSnapshot = withContext(Dispatchers.IO) {
        val stepStates = PipelineStep.entries.associateWith { StepState.PENDING }.toMutableMap()
        var stats = RealtimeStats()
        var bookContext: BookContext? = null
        var tocInspection: TocInspectionResult? = null
        var defaultRegenerateToc = false
        val diffs = mutableListOf<DiffEntry>()
        val suspiciousSentences = mutableListOf<SuspiciousSentenceEntry>()
        val seenSuspiciousKeys = HashSet<String>()

        class SpellingGroupAcc(
            val wrongText: String,
            val rightText: String,
            var count: Int = 0,
            var source: SpellingFixSource = SpellingFixSource.AUTO_FIX,
            val chapters: LinkedHashSet<String> = linkedSetOf()
        )
        val spellingGroupMap = LinkedHashMap<String, SpellingGroupAcc>()
        fun recordGroupedSpelling(
            wrong: String,
            right: String,
            source: SpellingFixSource,
            count: Int,
            chapterFileName: String
        ) {
            if (count <= 0) return
            val w = wrong.trim().lowercase()
            val r = right.trim().lowercase()
            if (w.isEmpty() || r.isEmpty() || w == r) return
            val key = "$w->$r"
            val existing = spellingGroupMap[key]
            if (existing == null) {
                spellingGroupMap[key] = SpellingGroupAcc(
                    wrongText = w,
                    rightText = r,
                    count = count,
                    source = source,
                    chapters = linkedSetOf(chapterFileName)
                )
            } else {
                existing.count += count
                existing.chapters.add(chapterFileName)
                // Priority: USER_MEMORY > CONTEXTUAL_VERIFIED > AUTO_FIX
                if (source == SpellingFixSource.USER_MEMORY ||
                    (source == SpellingFixSource.CONTEXTUAL_VERIFIED && existing.source == SpellingFixSource.AUTO_FIX)
                ) {
                    existing.source = source
                }
            }
        }

        fun buildGroupedSpellingFixes(): List<GroupedSpellingFix> {
            return spellingGroupMap.values
                .sortedByDescending { it.count }
                .mapIndexed { index, acc ->
                    GroupedSpellingFix(
                        id = "spell_${index}_${acc.wrongText}_${acc.rightText}",
                        wrongText = acc.wrongText,
                        rightText = acc.rightText,
                        occurrenceCount = acc.count,
                        source = acc.source,
                        selected = true,
                        affectedChapterFiles = acc.chapters.toList()
                    )
                }
        }

        fun emit(
            step: PipelineStep,
            progress: Float,
            detail: String,
            phase: ProcessingPhase = ProcessingPhase.RUNNING,
            workspace: PreparedWorkspace? = null,
            error: String? = null
        ): ProcessingSnapshot {
            val sortedSuspicious = if (phase == ProcessingPhase.COMPLETED && suspiciousSentences.isNotEmpty()) {
                suspiciousSentences.sortedBy { it.semanticScore }.take(MAX_SUSPICIOUS_SENTENCES)
            } else {
                suspiciousSentences.toList()
            }
            val groupedSpelling = if (phase == ProcessingPhase.COMPLETED) {
                buildGroupedSpellingFixes()
            } else {
                emptyList()
            }
            val snap = ProcessingSnapshot(
                phase = phase,
                sourceFile = source,
                currentStep = step,
                stepStates = stepStates.toMap(),
                progressFraction = progress.coerceIn(0f, 1f),
                statusDetail = detail,
                stats = stats.copy(suspiciousSentenceCount = sortedSuspicious.size),
                bookContext = bookContext,
                diffs = diffs.toList(),
                groupedSpellingFixes = groupedSpelling,
                suspiciousSentences = sortedSuspicious,
                workspace = workspace,
                metadata = metadata ?: workspace?.metadata,
                tocInspection = tocInspection ?: workspace?.tocInspection,
                regenerateToc = defaultRegenerateToc,
                errorMessage = error
            )
            onUpdate(snap)
            return snap
        }

        // ------------------------------------------------------------------
        // BƯỚC 0: Giải nén / Trích xuất PDF, nạp Từ điển Việt + Anh + Từ ghép Lớp 2 & Đọc ngữ cảnh
        // ------------------------------------------------------------------
        stepStates[PipelineStep.STEP_0_UNPACK_CONTEXT] = StepState.RUNNING
        emit(PipelineStep.STEP_0_UNPACK_CONTEXT, 0.03f, "Đang nạp bộ từ điển Việt – Anh & từ ghép ngữ cảnh…")
        OfflineVietnameseDict.ensureLoaded(context)
        EnglishDictionary.ensureLoaded(context)
        if (options.enableSemanticLayer2) {
            VietnameseCompoundDictionary.ensureLoaded(context)
        }
        val unifiedEngine = UnifiedDeepCleanEngine(
            viDict = OfflineVietnameseDict,
            enDict = EnglishDictionary,
            compoundDict = VietnameseCompoundDictionary,
            proofreader = proofreader
        )

        emit(PipelineStep.STEP_0_UNPACK_CONTEXT, 0.05f, "Đang nạp tệp nguồn vào vùng xử lý tạm…")

        if (source.fileType.isComic) {
            throw IllegalArgumentException(
                "Truyện tranh ${source.fileType.label} không áp dụng bộ lọc làm sạch chữ. Hãy nhập trực tiếp vào Thư viện để đọc ảnh."
            )
        }

        val sessionDir = EpubWorkspaceManager.createSessionDir(context)
        val rawInputFile = File(sessionDir, "input.${source.fileType.extension}")
        FilePathResolver.copyInputToWorkFile(context, source, rawInputFile)
        coroutineContext.ensureActive()

        val fallbackTitle = metadata?.title?.ifBlank { source.baseNameWithoutExt } ?: source.baseNameWithoutExt
        val rawWorkspace: PreparedWorkspace = when (source.fileType) {
            InputFileType.EPUB -> {
                emit(PipelineStep.STEP_0_UNPACK_CONTEXT, 0.08f, "Đang giải nén cấu trúc EPUB…")
                EpubWorkspaceManager.unpackAndStageEpub(
                    sourceEpubFile = rawInputFile,
                    fallbackTitle = fallbackTitle,
                    sessionDir = sessionDir
                )
            }
            InputFileType.PDF -> {
                val stageTextDir = File(sessionDir, "stage/OEBPS/Text").apply { mkdirs() }
                val stageImagesDir = File(sessionDir, "stage/OEBPS/Images").apply { mkdirs() }
                val pdfChapters = PdfToXhtmlConverter.convertToXhtmlChapters(
                    context = context,
                    pdfFile = rawInputFile,
                    bookTitle = fallbackTitle,
                    outputTextDir = stageTextDir,
                    onPageProgress = { cur, total ->
                        val frac = 0.06f + (cur.toFloat() / total.coerceAtLeast(1)) * 0.08f
                        emit(
                            PipelineStep.STEP_0_UNPACK_CONTEXT,
                            frac,
                            "Đang trích xuất & nối dòng PDF (trang $cur/$total)…"
                        )
                    },
                    outputImagesDir = stageImagesDir
                )
                EpubWorkspaceManager.prepareConvertedBookWorkspace(
                    bookTitle = fallbackTitle,
                    bookAuthor = "Tài liệu PDF",
                    fileType = InputFileType.PDF,
                    sessionDir = sessionDir,
                    chapters = pdfChapters,
                    coverBytes = null
                )
            }
            InputFileType.TXT,
            InputFileType.MOBI,
            InputFileType.AZW3,
            InputFileType.FB2 -> {
                val stageTextDir = File(sessionDir, "stage/OEBPS/Text").apply { mkdirs() }
                val stageImagesDir = File(sessionDir, "stage/OEBPS/Images").apply { mkdirs() }
                emit(
                    PipelineStep.STEP_0_UNPACK_CONTEXT,
                    0.07f,
                    "Đang trích xuất văn bản từ tệp ${source.fileType.label}…"
                )
                val converted = MultiFormatBookConverter.extractTextBookToXhtmlChapters(
                    context = context,
                    inputFile = rawInputFile,
                    fileType = source.fileType,
                    fallbackTitle = fallbackTitle,
                    outputTextDir = stageTextDir,
                    outputImagesDir = stageImagesDir,
                    onProgress = { frac, msg ->
                        emit(
                            PipelineStep.STEP_0_UNPACK_CONTEXT,
                            0.06f + frac * 0.08f,
                            msg
                        )
                    }
                )
                EpubWorkspaceManager.prepareConvertedBookWorkspace(
                    bookTitle = converted.title,
                    bookAuthor = converted.author,
                    fileType = source.fileType,
                    sessionDir = sessionDir,
                    chapters = converted.chapters,
                    coverBytes = converted.coverBytes
                )
            }
            InputFileType.CBZ,
            InputFileType.CBR -> {
                throw IllegalArgumentException("Truyện tranh không áp dụng quét làm sạch chữ.")
            }
        }

        // Attach edited Metadata & Cover onto workspace and capture smart TOC inspection result
        val mergedMeta = when {
            metadata != null && metadata.existingCoverBytes == null && rawWorkspace.metadata?.existingCoverBytes != null -> {
                metadata.copy(existingCoverBytes = rawWorkspace.metadata.existingCoverBytes)
            }
            metadata != null -> metadata
            else -> rawWorkspace.metadata
        }
        val workspace = rawWorkspace.copy(
            bookTitle = metadata?.title?.ifBlank { rawWorkspace.bookTitle } ?: rawWorkspace.bookTitle,
            bookAuthor = metadata?.creator?.ifBlank { rawWorkspace.bookAuthor } ?: rawWorkspace.bookAuthor,
            metadata = mergedMeta
        )
        tocInspection = workspace.tocInspection
        defaultRegenerateToc = workspace.tocInspection?.shouldRegenerateByDefault ?: false

        // Remove raw input copy immediately to keep disk/RAM minimal
        rawInputFile.delete()

        val totalChapters = workspace.chapters.size
        stats = stats.copy(totalChapters = totalChapters, processedChapters = 0)

        emit(
            PipelineStep.STEP_0_UNPACK_CONTEXT,
            0.15f,
            "Đang quét ngữ cảnh & trích xuất Tên riêng trên máy ($totalChapters chương)…"
        )
        val contextSample = if (options.optimizeContent) {
            collectLightweightContextSample(workspace.chapters)
        } else {
            ""
        }
        bookContext = proofreader.analyzeGlobalContext(contextSample)
        stepStates[PipelineStep.STEP_0_UNPACK_CONTEXT] = StepState.COMPLETED
        emit(
            PipelineStep.STEP_0_UNPACK_CONTEXT,
            0.20f,
            "Thể loại: ${bookContext.genre} (${bookContext.properNouns.size} tên riêng)"
        )

        // ------------------------------------------------------------------
        // BƯỚC 1: Chuẩn hóa Unicode NFC & Dọn ký tự ẩn + Xóa số trang/Header-Footer lặp +
        //         Thư viện Ghi nhớ Lỗi + Dọn quảng cáo rác & liên kết
        // ------------------------------------------------------------------
        stepStates[PipelineStep.STEP_1_CLEAN_JUNK] = StepState.RUNNING
        val errorMemoryManager = ErrorMemoryManager(context)
        val learnedRules = if (errorMemoryManager.isAutoApplyEnabled()) {
            errorMemoryManager.getRules()
        } else {
            emptyList()
        }
        val customReplaceRules = CustomReplaceManager(context).getRules()

        // Bước 1.0 (Upgrade 1.4): Chuẩn hóa toàn bộ văn bản về Unicode NFC & xóa ký tự ẩn/chết ngay từ đầu
        emit(
            PipelineStep.STEP_1_CLEAN_JUNK,
            0.21f,
            "Đang chuẩn hóa Unicode NFC & dọn ký tự ẩn ($totalChapters chương)…"
        )
        var totalUnicodeSanitized = 0
        workspace.chapters.forEach { chapter ->
            coroutineContext.ensureActive()
            val file = File(chapter.filePath)
            if (file.exists()) {
                val doc = parseXhtml(file)
                val unicodeRes = UnicodeSanitizer.sanitizeDocument(doc)
                if (unicodeRes.modifiedNodes > 0) {
                    totalUnicodeSanitized += unicodeRes.sanitizedChars
                    saveXhtml(file, chapter.title, doc)
                }
            }
        }
        if (totalUnicodeSanitized > 0) {
            stats = stats.copy(unicodeSanitized = stats.unicodeSanitized + totalUnicodeSanitized)
        }

        // Bước 1.1 (Upgrade 1.4): Quét thống kê Header/Footer lặp lại toàn sách (>= 3 lần) TRƯỚC ParagraphMerger
        val shouldCleanHeaderFooter = options.cleanLinks || options.optimizeContent || options.fixWhitespace
        val crossChapterRepeatedHeaders = if (shouldCleanHeaderFooter) {
            emit(
                PipelineStep.STEP_1_CLEAN_JUNK,
                0.23f,
                "Đang phát hiện số trang kẹt & tiêu đề đầu/cuối trang lặp lại…"
            )
            HeaderFooterCleaner.detectRepeatedHeadersAcrossChapters(workspace.chapters)
        } else {
            emptySet()
        }

        if (shouldCleanHeaderFooter || learnedRules.isNotEmpty() || customReplaceRules.isNotEmpty() || options.cleanLinks) {
            workspace.chapters.forEachIndexed { idx, chapter ->
                coroutineContext.ensureActive()
                val file = File(chapter.filePath)
                val doc = parseXhtml(file)
                var chapterJunkRemoved = 0
                var chapterHeadersFootersRemoved = 0
                var chapterFootnotesRemoved = 0
                var chapterLearnedVocabFixes = 0

                // Xóa số trang đứng độc lập, tên chương lặp & Header/Footer lặp lại trước khi nối đoạn
                if (shouldCleanHeaderFooter) {
                    val hfResult = HeaderFooterCleaner.cleanDocument(
                        doc = doc,
                        crossChapterRepeatedHeaders = crossChapterRepeatedHeaders
                    )
                    chapterHeadersFootersRemoved += hfResult.totalRemoved
                    chapterJunkRemoved += hfResult.totalRemoved

                    // Bước 1.1b (Lớp 1): Phát hiện và xóa các dòng tên chương bị lặp lại (khác hoa/thường,
                    // dấu câu, số La Mã/Ả Rập/chữ, hoặc bản rút gọn giống nhau về cách đọc ngữ nghĩa) — chỉ giữ 1 cái.
                    val dupHeadingResult = DuplicateChapterHeadingCleaner.cleanDocument(
                        doc = doc,
                        chapterTitle = chapter.title
                    )
                    if (dupHeadingResult.removedCount > 0) {
                        chapterHeadersFootersRemoved += dupHeadingResult.removedCount
                        chapterJunkRemoved += dupHeadingResult.removedCount
                        for (rem in dupHeadingResult.removals) {
                            if (diffs.size < MAX_PREVIEW_DIFFS) {
                                diffs.add(
                                    DiffEntry(
                                        id = "dup_heading_${chapter.fileName}_${rem.blockIndex}_${diffs.size}",
                                        chapterFileName = chapter.fileName,
                                        chapterTitle = chapter.title,
                                        paragraphIndex = rem.blockIndex,
                                        beforeText = rem.removedText,
                                        afterText = "",
                                        reason = "Xóa tên chương lặp (Lớp 1)",
                                        accepted = true
                                    )
                                )
                            }
                        }
                    }

                    // Bước 1.2 (Upgrade 1.5): Dọn ký hiệu chú thích rác dính chữ ([1], [12], [a], (*), (**), [*])
                    // chạy TRƯỚC nối đoạn (ParagraphMerger) và chuẩn hóa dấu câu (PunctuationFixer)
                    val fnResult = FootnoteCleaner.cleanDocument(doc)
                    chapterFootnotesRemoved += fnResult.removedCount
                    chapterJunkRemoved += fnResult.removedCount
                }

                // Áp dụng Thư viện thay thế cá nhân (CustomReplaceManager) cho các lần quét sau (Upgrade 1.5)
                if (customReplaceRules.isNotEmpty()) {
                    val elements = TextCleaningEngine.extractEditableParagraphs(doc)
                    elements.forEachIndexed { pIdx, el ->
                        val beforeCustom = EpubXhtmlTextExtractor.extractElementText(el)
                        if (beforeCustom.isBlank()) return@forEachIndexed
                        val (replaced, hits) = CustomReplaceManager.applyRulesToText(beforeCustom, customReplaceRules)
                        if (hits > 0 && replaced != beforeCustom) {
                            chapterLearnedVocabFixes += hits
                            if (replaced.isBlank()) {
                                el.remove()
                            } else {
                                EpubXhtmlTextExtractor.applyTextPreservingInlineHtml(el, replaced)
                                if (diffs.size < MAX_PREVIEW_DIFFS) {
                                    diffs.add(
                                        DiffEntry(
                                            id = "custom_${chapter.fileName}_${pIdx}_${diffs.size}",
                                            chapterFileName = chapter.fileName,
                                            chapterTitle = chapter.title,
                                            paragraphIndex = pIdx,
                                            beforeText = beforeCustom,
                                            afterText = replaced,
                                            reason = "Thư viện thay thế",
                                            accepted = true
                                        )
                                    )
                                }
                            }
                        }
                    }
                }

                // Ưu tiên chạy qua Thư viện ghi nhớ lỗi trước (Upgrade 1.3)
                if (learnedRules.isNotEmpty()) {
                    val elements = TextCleaningEngine.extractEditableParagraphs(doc)
                    elements.forEachIndexed { pIdx, el ->
                        val beforeMem = EpubXhtmlTextExtractor.extractElementText(el)
                        if (beforeMem.isBlank()) return@forEachIndexed
                        val memRes = ErrorMemoryManager.applyRulesToText(beforeMem, learnedRules)
                        if (memRes.totalFixes > 0) {
                            chapterJunkRemoved += memRes.junkDeletionCount
                            chapterLearnedVocabFixes += memRes.vocabFixCount
                            for (m in memRes.appliedMatches) {
                                recordGroupedSpelling(
                                    wrong = m.wrongText,
                                    right = m.correctText,
                                    source = SpellingFixSource.USER_MEMORY,
                                    count = m.count,
                                    chapterFileName = chapter.fileName
                                )
                            }
                            if (memRes.cleanedText.isBlank()) {
                                el.remove()
                            } else if (memRes.cleanedText != beforeMem) {
                                EpubXhtmlTextExtractor.applyTextPreservingInlineHtml(el, memRes.cleanedText)
                                if (diffs.size < MAX_PREVIEW_DIFFS) {
                                    diffs.add(
                                        DiffEntry(
                                            id = "mem_${chapter.fileName}_${pIdx}_${diffs.size}",
                                            chapterFileName = chapter.fileName,
                                            chapterTitle = chapter.title,
                                            paragraphIndex = pIdx,
                                            beforeText = beforeMem,
                                            afterText = memRes.cleanedText,
                                            reason = "Thư viện ghi nhớ lỗi",
                                            accepted = true
                                        )
                                    )
                                }
                            }
                        }
                    }
                }

                if (options.cleanLinks) {
                    val adResult = AdCleaner.cleanDocument(doc)
                    val linkResult = TextCleaningEngine.cleanJunkAndLinks(doc)
                    chapterJunkRemoved += adResult.removedCount + linkResult.junkRemovedCount
                }

                saveXhtml(file, chapter.title, doc)

                stats = stats.copy(
                    junkLinksRemoved = stats.junkLinksRemoved + chapterJunkRemoved,
                    headersFootersRemoved = stats.headersFootersRemoved + chapterHeadersFootersRemoved,
                    footnotesRemoved = stats.footnotesRemoved + chapterFootnotesRemoved,
                    spellingFixes = stats.spellingFixes + chapterLearnedVocabFixes,
                    processedChapters = idx + 1
                )
                val frac = 0.23f + ((idx + 1).toFloat() / totalChapters) * 0.13f
                emit(
                    PipelineStep.STEP_1_CLEAN_JUNK,
                    frac,
                    if (learnedRules.isNotEmpty() || customReplaceRules.isNotEmpty()) {
                        "Đang dọn chú thích, số trang, thư viện lỗi & rác (${idx + 1}/$totalChapters chương)…"
                    } else {
                        "Đang dọn chú thích dính chữ, số trang & rác (${idx + 1}/$totalChapters chương)…"
                    }
                )
            }
        } else {
            emit(PipelineStep.STEP_1_CLEAN_JUNK, 0.36f, "Bỏ qua dọn link & quảng cáo theo tùy chọn.")
        }
        stepStates[PipelineStep.STEP_1_CLEAN_JUNK] = StepState.COMPLETED

        // ------------------------------------------------------------------
        // BƯỚC 2: Ép về duy nhất 1 Font chuẩn (Cấm chữ nghiêng)
        // ------------------------------------------------------------------
        stepStates[PipelineStep.STEP_2_UNIFY_FONT] = StepState.RUNNING
        if (options.fixFonts) {
            workspace.chapters.forEachIndexed { idx, chapter ->
                coroutineContext.ensureActive()
                val file = File(chapter.filePath)
                val doc = parseXhtml(file)
                TextCleaningEngine.enforceUnifiedTypography(doc)
                saveXhtml(file, chapter.title, doc)

                val frac = 0.36f + ((idx + 1).toFloat() / totalChapters) * 0.14f
                emit(
                    PipelineStep.STEP_2_UNIFY_FONT,
                    frac,
                    "Đang gỡ CSS cũ, bỏ chữ nghiêng & ép 1 font chuẩn (${idx + 1}/$totalChapters)…"
                )
            }
        } else {
            emit(PipelineStep.STEP_2_UNIFY_FONT, 0.50f, "Bỏ qua sửa phông theo tùy chọn.")
        }
        stepStates[PipelineStep.STEP_2_UNIFY_FONT] = StepState.COMPLETED

        // ------------------------------------------------------------------
        // BƯỚC 3: Chuẩn hóa khoảng trắng & Bộ lọc làm sạch sâu thống nhất (UnifiedDeepCleanEngine)
        // ------------------------------------------------------------------
        stepStates[PipelineStep.STEP_3_NORMALIZE_WHITESPACE] = StepState.RUNNING
        val activeContext = bookContext
        val diffIndexByKey = HashMap<String, Int>(MAX_PREVIEW_DIFFS)
        val typoFixer = if (options.fixSpelling) BookFrequencyTypoFixer.withAppDictionaries() else null
        val unifiedParagraphConfig = UnifiedDeepCleanConfig(
            bookTypoFixer = typoFixer,
            protectedProperNouns = activeContext.properNouns,
            bookContext = activeContext,
            customReplaceRules = customReplaceRules,
            errorMemoryRules = learnedRules,
            enableVietnameseSyllableRepair = options.fixWhitespace,
            enableEnglishRepair = options.fixSpelling || options.optimizeContent,
            enableVietnameseProofread = options.fixSpelling,
            enablePunctuationNormalize = options.fixWhitespace || options.fixSpelling || options.optimizeContent,
            enableSemanticLayer2 = options.enableSemanticLayer2,
            detectSuspiciousSentences = options.enableSemanticLayer2
        )

        if (options.fixWhitespace || options.optimizeContent) {
            workspace.chapters.forEachIndexed { idx, chapter ->
                coroutineContext.ensureActive()
                val file = File(chapter.filePath)
                val doc = parseXhtml(file)

                // Bước 3.0 (Upgrade 1.2): Tự động nối đoạn <p> bị ngắt dòng lỗi giữa câu
                val mergeResult = ParagraphMerger.mergeBrokenParagraphs(doc)
                // Bước 3.1 (Upgrade 1.4): Tách lời thoại dính chùm & chuẩn hóa gạch đầu dòng (— )
                val dialogueResult = DialogueFormatter.formatDocument(doc)
                var chapterWhitespaceFixes = mergeResult.mergedCount + dialogueResult.totalChanges

                if (options.fixWhitespace) {
                    val stepAResult = TextCleaningEngine.normalizeWhitespace(doc)
                    chapterWhitespaceFixes += stepAResult.whitespaceFixesCount
                }

                saveXhtml(file, chapter.title, doc)

                stats = stats.copy(
                    whitespaceFixes = stats.whitespaceFixes + chapterWhitespaceFixes,
                    mergedParagraphs = stats.mergedParagraphs + mergeResult.mergedCount,
                    dialoguesFormatted = stats.dialoguesFormatted + dialogueResult.totalChanges
                )
                val frac = 0.50f + ((idx + 1).toFloat() / totalChapters) * 0.14f
                emit(
                    PipelineStep.STEP_3_NORMALIZE_WHITESPACE,
                    frac,
                    "Đang nối đoạn, tách lời thoại & chuẩn hóa cấu trúc (${idx + 1}/$totalChapters)…"
                )
            }
        } else {
            emit(PipelineStep.STEP_3_NORMALIZE_WHITESPACE, 0.64f, "Bỏ qua sửa khoảng trắng theo tùy chọn.")
        }
        stepStates[PipelineStep.STEP_3_NORMALIZE_WHITESPACE] = StepState.COMPLETED

        // ------------------------------------------------------------------
        // BƯỚC 4: Chạy Bộ lọc làm sạch 2 lớp thống nhất (Lớp 1 Âm tiết + Lớp 2 Ngữ cảnh câu) & Đóng gói EPUB
        // ------------------------------------------------------------------
        stepStates[PipelineStep.STEP_4_AI_PROOFREAD_PACK] = StepState.RUNNING

        // Đếm cụm từ của cả cuốn trước khi sửa từng đoạn.
        if (typoFixer != null) {
            workspace.chapters.forEach { chapter ->
                coroutineContext.ensureActive()
                val doc = parseXhtml(File(chapter.filePath))
                TextCleaningEngine.extractEditableParagraphs(doc).forEach { el ->
                    typoFixer.learn(EpubXhtmlTextExtractor.extractElementText(el))
                }
            }
        }

        if (options.fixSpelling || options.fixWhitespace || options.optimizeContent || options.enableSemanticLayer2) {
            workspace.chapters.forEachIndexed { chapIdx, chapter ->
                coroutineContext.ensureActive()
                val file = File(chapter.filePath)
                val doc = parseXhtml(file)
                val editableElements = TextCleaningEngine.extractEditableParagraphs(doc)

                var chapterModified = false
                var chapterWsFixes = 0
                var chapterSpellFixes = 0
                var chapterSemanticFixes = 0
                var chapterJunkFixes = 0

                editableElements.forEachIndexed { pIdx, el ->
                    val beforeUnified = EpubXhtmlTextExtractor.extractElementText(el)
                    if (beforeUnified.isBlank()) return@forEachIndexed

                    val cleanRes = unifiedEngine.cleanParagraph(beforeUnified, unifiedParagraphConfig)
                    if (cleanRes.appliedSpellingChanges.isNotEmpty()) {
                        for (chg in cleanRes.appliedSpellingChanges) {
                            recordGroupedSpelling(
                                wrong = chg.wrongText,
                                right = chg.rightText,
                                source = chg.source,
                                count = chg.count,
                                chapterFileName = chapter.fileName
                            )
                        }
                    }
                    if (cleanRes.cleanedText != beforeUnified) {
                        chapterModified = true
                        chapterWsFixes += cleanRes.totalWhitespaceAndSyllableFixes
                        chapterSpellFixes += cleanRes.totalSpellingAndLibraryFixes
                        chapterSemanticFixes += cleanRes.semanticLayer2Fixes
                        chapterJunkFixes += cleanRes.errorMemoryJunkDeletions

                        if (cleanRes.cleanedText.isBlank()) {
                            el.remove()
                        } else {
                            EpubXhtmlTextExtractor.applyTextPreservingInlineHtml(el, cleanRes.cleanedText)
                            val combinedReason = cleanRes.reasons.joinToString(" · ")
                                .ifBlank { "Bộ lọc làm sạch 2 lớp thống nhất" }
                            val key = "${chapter.fileName}#$pIdx"
                            val existingIdx = diffIndexByKey[key]
                            if (existingIdx != null) {
                                val existing = diffs[existingIdx]
                                diffs[existingIdx] = existing.copy(
                                    afterText = cleanRes.cleanedText,
                                    reason = "${existing.reason} · $combinedReason"
                                )
                            } else if (diffs.size < MAX_PREVIEW_DIFFS) {
                                diffs.add(
                                    DiffEntry(
                                        id = "${chapter.fileName}_${pIdx}_${diffs.size}",
                                        chapterFileName = chapter.fileName,
                                        chapterTitle = chapter.title,
                                        paragraphIndex = pIdx,
                                        beforeText = beforeUnified,
                                        afterText = cleanRes.cleanedText,
                                        reason = combinedReason,
                                        accepted = true
                                    )
                                )
                                diffIndexByKey[key] = diffs.lastIndex
                            }
                        }
                    }

                    // Collect remaining low-probability / suspicious sentences from Layer 2
                    if (cleanRes.suspiciousSentences.isNotEmpty() &&
                        cleanRes.cleanedText.isNotBlank() &&
                        suspiciousSentences.size < MAX_SUSPICIOUS_SENTENCES * 2
                    ) {
                        for ((sIdx, detected) in cleanRes.suspiciousSentences.withIndex()) {
                            val dedupKey = "${chapter.fileName}#$pIdx#${detected.sentenceText}"
                            if (seenSuspiciousKeys.add(dedupKey)) {
                                suspiciousSentences.add(
                                    SuspiciousSentenceEntry(
                                        id = "sus_${chapter.fileName}_${pIdx}_$sIdx",
                                        chapterFileName = chapter.fileName,
                                        chapterTitle = chapter.title,
                                        paragraphIndex = pIdx,
                                        sentenceText = detected.sentenceText,
                                        paragraphText = cleanRes.cleanedText,
                                        semanticScore = detected.semanticScore,
                                        suspectTokens = detected.suspectTokens,
                                        reason = detected.reason,
                                        suggestedToken = detected.suggestedToken,
                                        suggestedSentence = detected.suggestedSentence,
                                        suggestionAccepted = false,
                                        resolved = false
                                    )
                                )
                            }
                        }
                    }
                }

                // Làm sạch đồng nhất các thẻ li, blockquote không chứa ảnh
                doc.body().select("li, blockquote").forEach { el ->
                    val before = EpubXhtmlTextExtractor.extractElementText(el)
                    if (el.select("img").isEmpty() && before.isNotBlank()) {
                        val cleanRes = unifiedEngine.cleanParagraph(before, unifiedParagraphConfig)
                        if (cleanRes.appliedSpellingChanges.isNotEmpty()) {
                            for (chg in cleanRes.appliedSpellingChanges) {
                                recordGroupedSpelling(
                                    wrong = chg.wrongText,
                                    right = chg.rightText,
                                    source = chg.source,
                                    count = chg.count,
                                    chapterFileName = chapter.fileName
                                )
                            }
                        }
                        if (cleanRes.cleanedText != before && cleanRes.cleanedText.isNotBlank()) {
                            EpubXhtmlTextExtractor.applyTextPreservingInlineHtml(el, cleanRes.cleanedText)
                            chapterModified = true
                            chapterWsFixes += cleanRes.totalWhitespaceAndSyllableFixes
                            chapterSpellFixes += cleanRes.totalSpellingAndLibraryFixes
                            chapterSemanticFixes += cleanRes.semanticLayer2Fixes
                        }
                    }
                }

                if (chapterModified) {
                    saveXhtml(file, chapter.title, doc)
                }

                stats = stats.copy(
                    whitespaceFixes = stats.whitespaceFixes + chapterWsFixes,
                    spellingFixes = stats.spellingFixes + chapterSpellFixes,
                    semanticLayer2Fixes = stats.semanticLayer2Fixes + chapterSemanticFixes,
                    junkLinksRemoved = stats.junkLinksRemoved + chapterJunkFixes
                )

                val frac = 0.64f + ((chapIdx + 1).toFloat() / totalChapters) * 0.30f
                val stepLabel = if (options.enableSemanticLayer2) {
                    "Đang chạy bộ lọc 2 lớp (Âm tiết + Ngữ cảnh câu) (${chapIdx + 1}/$totalChapters chương)…"
                } else {
                    "Đang chạy bộ lọc làm sạch Lớp 1 (${chapIdx + 1}/$totalChapters chương)…"
                }
                emit(
                    PipelineStep.STEP_4_AI_PROOFREAD_PACK,
                    frac,
                    stepLabel
                )
            }
        }

        // Bước 4D (Upgrade 1.2): Dọn ảnh lỗi/pixel theo dõi & nén ảnh minh họa dung lượng lớn
        var finalWorkspace = workspace
        if (options.optimizeContent || options.cleanLinks) {
            emit(
                PipelineStep.STEP_4_AI_PROOFREAD_PACK,
                0.95f,
                "Đang dọn ảnh lỗi & nén tối ưu ảnh minh họa…"
            )
            val imgOpt = ImageOptimizer.optimizeWorkspaceImages(workspace)
            finalWorkspace = workspace.copy(imageRelativePaths = imgOpt.updatedImageRelativePaths)
            stats = stats.copy(
                junkLinksRemoved = stats.junkLinksRemoved + imgOpt.brokenOrTinyTagsRemoved,
                imagesOptimized = stats.imagesOptimized + imgOpt.totalOptimizations
            )
        }

        emit(
            PipelineStep.STEP_4_AI_PROOFREAD_PACK,
            0.97f,
            "Đang ghi Metadata, mục lục, ảnh bìa & đóng gói EPUB chuẩn…"
        )
        EpubWorkspaceManager.packStandardEpub(finalWorkspace, regenerateToc = defaultRegenerateToc)
        stepStates[PipelineStep.STEP_4_AI_PROOFREAD_PACK] = StepState.COMPLETED

        emit(
            step = PipelineStep.STEP_4_AI_PROOFREAD_PACK,
            progress = 1.0f,
            detail = "Hoàn tất làm sạch & hiệu đính trên máy!",
            phase = ProcessingPhase.COMPLETED,
            workspace = finalWorkspace
        )
    }

    /**
     * Re-applies user's accept/reject diff selections, unchecked grouped spelling reverts,
     * accepted suspicious-sentence suggestions, and TOC regeneration toggle on Review screen,
     * then repacks the EPUB cleanly.
     */
    suspend fun rebuildEpubWithSelectedDiffs(
        workspace: PreparedWorkspace,
        diffs: List<DiffEntry>,
        regenerateToc: Boolean = workspace.tocInspection?.shouldRegenerateByDefault ?: true,
        groupedSpellingFixes: List<GroupedSpellingFix> = emptyList(),
        suspiciousSentences: List<SuspiciousSentenceEntry> = emptyList()
    ): File = withContext(Dispatchers.IO) {
        val chapterByFile = workspace.chapters.associateBy { it.fileName }

        // 1. Revert any unchecked GroupedSpellingFix safely (only on paragraphs where original text contained wrongText)
        val uncheckedSpelling = groupedSpellingFixes.filter { !it.selected }
        if (uncheckedSpelling.isNotEmpty()) {
            val originalDir = workspace.originalTextDirPath?.let { File(it) }
            val byChapter = LinkedHashMap<String, MutableList<GroupedSpellingFix>>()
            for (fix in uncheckedSpelling) {
                val targets = fix.affectedChapterFiles.ifEmpty { workspace.chapters.map { it.fileName } }
                for (chapFile in targets) {
                    byChapter.getOrPut(chapFile) { mutableListOf() }.add(fix)
                }
            }
            for ((fileName, fixesForChapter) in byChapter) {
                val chapter = chapterByFile[fileName] ?: continue
                val stagedFile = File(chapter.filePath)
                if (!stagedFile.exists()) continue
                val origFile = originalDir?.let { File(it, fileName) }?.takeIf { it.exists() }
                val origParagraphs = if (origFile != null) {
                    TextCleaningEngine.extractEditableParagraphs(parseXhtml(origFile))
                        .map { EpubXhtmlTextExtractor.extractElementText(it) }
                } else {
                    emptyList()
                }

                val doc = parseXhtml(stagedFile)
                val editable = TextCleaningEngine.extractEditableParagraphs(doc)
                var modified = false

                editable.forEachIndexed { pIdx, el ->
                    var currentText = EpubXhtmlTextExtractor.extractElementText(el)
                    val origText = origParagraphs.getOrNull(pIdx)
                    var changed = false
                    for (fix in fixesForChapter) {
                        val origHadWrong = origText == null || origText.contains(fix.wrongText, ignoreCase = true)
                        if (origHadWrong && currentText.contains(fix.rightText, ignoreCase = true)) {
                            val reverted = replaceWholeTokenPreservingCase(currentText, fix.rightText, fix.wrongText)
                            if (reverted != currentText) {
                                currentText = reverted
                                changed = true
                            }
                        }
                    }
                    if (changed) {
                        EpubXhtmlTextExtractor.applyTextPreservingInlineHtml(el, currentText)
                        modified = true
                    }
                }
                if (modified) {
                    saveXhtml(stagedFile, chapter.title, doc)
                }
            }
        }

        // 2. Apply any checked (accepted) auto-suggestions from "Câu cần kiểm tra"
        val pendingSuggestions = suspiciousSentences.filter {
            !it.resolved && it.suggestionAccepted && !it.suggestedSentence.isNullOrBlank()
        }
        if (pendingSuggestions.isNotEmpty()) {
            applyAcceptedSuspiciousSuggestions(workspace, pendingSuggestions)
        }

        // 3. Apply per-paragraph rejected diffs
        val rejectedByChapter = diffs.filter { !it.accepted }.groupBy { it.chapterFileName }
        if (rejectedByChapter.isNotEmpty()) {
            for ((fileName, rejectedList) in rejectedByChapter) {
                val chapter = chapterByFile[fileName] ?: continue
                val file = File(chapter.filePath)
                if (!file.exists()) continue
                val doc = parseXhtml(file)
                val editable = TextCleaningEngine.extractEditableParagraphs(doc)
                for (entry in rejectedList) {
                    val el = editable.getOrNull(entry.paragraphIndex)
                    if (el != null) {
                        el.text(entry.beforeText)
                    }
                }
                saveXhtml(file, chapter.title, doc)
            }
        }
        EpubWorkspaceManager.packStandardEpub(workspace, regenerateToc = regenerateToc)
    }

    /**
     * Batch-applies checked Layer 2 auto-suggestions from "Câu cần kiểm tra" directly into staged
     * XHTML chapters, returning a map of `entryId -> (updatedSentence, updatedParagraph)`.
     */
    suspend fun applyAcceptedSuspiciousSuggestions(
        workspace: PreparedWorkspace,
        entries: List<SuspiciousSentenceEntry>
    ): Map<String, Pair<String, String>> = withContext(Dispatchers.IO) {
        val results = LinkedHashMap<String, Pair<String, String>>()
        val chapterByFile = workspace.chapters.associateBy { it.fileName }
        val byChapter = entries.groupBy { it.chapterFileName }

        for ((fileName, chapterEntries) in byChapter) {
            val chapter = chapterByFile[fileName] ?: continue
            val file = File(chapter.filePath)
            if (!file.exists()) continue
            val doc = parseXhtml(file)
            val editable = TextCleaningEngine.extractEditableParagraphs(doc)
            var modified = false

            for (entry in chapterEntries) {
                val suggested = entry.suggestedSentence?.trim().orEmpty()
                if (suggested.isEmpty()) continue
                val el = editable.getOrNull(entry.paragraphIndex) ?: continue
                val currentPara = EpubXhtmlTextExtractor.extractElementText(el)
                val updatedPara = if (entry.sentenceText.isNotBlank() && currentPara.contains(entry.sentenceText)) {
                    currentPara.replaceFirst(entry.sentenceText, suggested)
                } else if (!entry.suggestedToken.isNullOrBlank() && entry.suspectTokens.isNotEmpty()) {
                    replaceWholeTokenPreservingCase(currentPara, entry.suspectTokens.first(), entry.suggestedToken)
                } else {
                    currentPara
                }
                if (updatedPara != currentPara) {
                    EpubXhtmlTextExtractor.applyTextPreservingInlineHtml(el, updatedPara)
                    modified = true
                    results[entry.id] = suggested to updatedPara
                }
            }
            if (modified) {
                saveXhtml(file, chapter.title, doc)
            }
        }
        results
    }

    private fun replaceWholeTokenPreservingCase(
        source: String,
        target: String,
        replacement: String
    ): String {
        if (target.isBlank() || target == replacement) return source
        val regex = Regex("""(?iu)(?<![\p{L}\p{N}])${Regex.escape(target)}(?![\p{L}\p{N}])""")
        return regex.replace(source) { match ->
            val matched = match.value
            when {
                matched.length >= 2 && matched == matched.uppercase() -> replacement.uppercase()
                matched.firstOrNull()?.isUpperCase() == true -> replacement.replaceFirstChar { it.uppercaseChar() }
                else -> replacement
            }
        }
    }

    /**
     * Applies a direct user edit from CleanBook's "Câu cần kiểm tra" quick-review card
     * straight into the staged chapter XHTML so saving or continuing to Manual Editor keeps the fix.
     */
    suspend fun applyDirectParagraphEdit(
        workspace: PreparedWorkspace,
        chapterFileName: String,
        paragraphIndex: Int,
        updatedParagraphText: String
    ): Boolean = withContext(Dispatchers.IO) {
        val chapter = workspace.chapters.firstOrNull { it.fileName == chapterFileName } ?: return@withContext false
        val file = File(chapter.filePath)
        if (!file.exists()) return@withContext false
        val doc = parseXhtml(file)
        val editable = TextCleaningEngine.extractEditableParagraphs(doc)
        val el = editable.getOrNull(paragraphIndex) ?: return@withContext false
        EpubXhtmlTextExtractor.applyTextPreservingInlineHtml(el, updatedParagraphText)
        saveXhtml(file, chapter.title, doc)
        true
    }

    /**
     * Loads both `originalParagraphs` (from pre-clean snapshot) and `currentParagraphs`
     * (either cleaned with user's Review diff choices or original) for every chapter
     * so ManualEditorScreen can support editing and 2-half Split-Screen Comparison.
     */
    suspend fun loadManualChapters(
        workspace: PreparedWorkspace,
        diffs: List<DiffEntry>,
        mode: ManualEditorMode
    ): List<ManualChapterContent> = withContext(Dispatchers.IO) {
        val originalDir = workspace.originalTextDirPath?.let { File(it) }
        val rejectedByChapter = diffs.filter { !it.accepted }.groupBy { it.chapterFileName }

        workspace.chapters.mapIndexed { idx, chapter ->
            val stagedFile = File(chapter.filePath)
            val originalFile = originalDir?.let { File(it, chapter.fileName) }
                ?.takeIf { it.exists() }
                ?: stagedFile

            val origParagraphs = if (originalFile.exists()) {
                extractDisplayParagraphs(parseXhtml(originalFile))
            } else {
                emptyList()
            }

            val cleanedParagraphs = if (stagedFile.exists()) {
                val doc = parseXhtml(stagedFile)
                val editable = TextCleaningEngine.extractEditableParagraphs(doc)
                val rejected = rejectedByChapter[chapter.fileName].orEmpty()
                for (entry in rejected) {
                    val el = editable.getOrNull(entry.paragraphIndex)
                    if (el != null) {
                        el.text(entry.beforeText)
                    }
                }
                extractDisplayParagraphs(doc)
            } else {
                origParagraphs
            }

            val safeOrig = if (origParagraphs.isEmpty() && cleanedParagraphs.isNotEmpty()) {
                cleanedParagraphs
            } else {
                origParagraphs
            }

            val chosenCurrent = when (mode) {
                ManualEditorMode.KEEP_CLEANED -> cleanedParagraphs.ifEmpty { safeOrig }
                ManualEditorMode.KEEP_ORIGINAL -> safeOrig.ifEmpty { cleanedParagraphs }
            }

            ManualChapterContent(
                chapterIndex = idx,
                fileName = chapter.fileName,
                title = chapter.title.ifBlank { "Chương ${idx + 1}" },
                filePath = chapter.filePath,
                originalParagraphs = safeOrig,
                currentParagraphs = chosenCurrent
            )
        }
    }

    /**
     * Writes user's manual paragraph edits, dynamic Chapter Splits / Merges, and manual TOC `#anchorId`
     * attributes back into staged XHTML chapters (preserving images and chapter headings), then repacks EPUB.
     */
    suspend fun writeManualEditsAndPackEpub(
        workspace: PreparedWorkspace,
        chapters: List<ManualChapterContent>,
        manualTocEntries: List<ManualTocEntry>,
        regenerateToc: Boolean = workspace.tocInspection?.shouldRegenerateByDefault ?: true,
        editableTocItems: List<EditableTocItem>? = null
    ): File = withContext(Dispatchers.IO) {
        val textDir = File(workspace.stageDirPath, "OEBPS/Text").apply { mkdirs() }
        val activeAnchors: List<ManualTocEntry> = if (editableTocItems != null) {
            editableTocItems.mapNotNull { item ->
                val anchor = item.anchorId ?: return@mapNotNull null
                ManualTocEntry(
                    id = item.id,
                    title = item.title,
                    chapterIndex = item.chapterIndex,
                    chapterFileName = item.chapterFileName,
                    paragraphIndex = item.paragraphIndex,
                    anchorId = anchor
                )
            }
        } else {
            manualTocEntries
        }
        val anchorsByChapter = activeAnchors.groupBy { it.chapterFileName }

        // Remove any merged-away chapter .xhtml files from OEBPS/Text so OPF spine/manifest stays clean
        val activeFileNames = chapters.map { it.fileName }.toSet()
        textDir.listFiles()?.forEach { existingFile ->
            if (existingFile.isFile && existingFile.extension.equals("xhtml", ignoreCase = true)) {
                if (existingFile.name !in activeFileNames) {
                    existingFile.delete()
                }
            }
        }

        val syncedDescriptors = ArrayList<ChapterDescriptor>(chapters.size)

        chapters.forEachIndexed { idx, chapter ->
            val file = chapter.filePath.takeIf { it.isNotBlank() }?.let { File(it) }
                ?: File(textDir, chapter.fileName)
            val chapterAnchors = anchorsByChapter[chapter.fileName]
                .orEmpty()
                .associateBy { it.paragraphIndex }
            val newParagraphs = chapter.currentParagraphs

            val doc: Document = if (file.exists()) {
                parseXhtml(file)
            } else {
                Jsoup.parse("<html><head></head><body></body></html>").apply {
                    outputSettings()
                        .syntax(Document.OutputSettings.Syntax.xml)
                        .charset(Charsets.UTF_8)
                        .prettyPrint(false)
                }
            }

            val editableElements = TextCleaningEngine.extractEditableParagraphs(doc)
            if (file.exists() && editableElements.size == newParagraphs.size) {
                // Fast in-place update: preserves exact tag hierarchy (h1/h2/h3/p), inline HTML/CSS, and images
                editableElements.forEachIndexed { pIdx, el ->
                    val updatedText = UnicodeSanitizer.sanitizeText(newParagraphs[pIdx]).cleanedText
                    EpubXhtmlTextExtractor.applyTextPreservingInlineHtml(el, updatedText)
                    val anchor = chapterAnchors[pIdx]
                    if (anchor != null) {
                        el.attr("id", anchor.anchorId)
                    }
                }
            } else {
                // Newly split chapter, merged chapter, or altered paragraph count: preserve existing images
                val preservedImages = doc.body().select("img").map { it.outerHtml() }
                val body = doc.body()
                body.empty()
                newParagraphs.forEachIndexed { pIdx, text ->
                    val trimmed = UnicodeSanitizer.sanitizeText(text).cleanedText.trim()
                    if (trimmed.isNotEmpty()) {
                        val tag = if (pIdx == 0 && trimmed.length <= 120) "h2" else "p"
                        val el = body.appendElement(tag).text(trimmed)
                        val anchor = chapterAnchors[pIdx]
                        if (anchor != null) {
                            el.attr("id", anchor.anchorId)
                        }
                    }
                }
                for (imgHtml in preservedImages) {
                    body.append(imgHtml)
                }
            }

            saveXhtml(file, chapter.title, doc)
            syncedDescriptors.add(
                ChapterDescriptor(
                    id = "chap_${idx + 1}",
                    fileName = chapter.fileName,
                    title = chapter.title,
                    filePath = file.absolutePath
                )
            )
        }

        val syncedWorkspace = workspace.copy(chapters = syncedDescriptors)
        val customEntries = editableTocItems?.let { TocGenerator.toTocEntries(it) }
        EpubWorkspaceManager.packStandardEpub(
            workspace = syncedWorkspace,
            regenerateToc = regenerateToc,
            manualTocEntries = activeAnchors,
            customTocEntries = customEntries
        )
    }

    /**
     * Upgrade 1.3: Extracts `(original, final)` paragraph pairs from manual editing chapters
     * (including fully deleted paragraphs for Group 5 junk deletion learning) to persist with History.
     */
    fun extractDiffPairsFromManualChapters(chapters: List<ManualChapterContent>): List<ParagraphDiffPair> {
        val pairs = mutableListOf<ParagraphDiffPair>()
        for (chap in chapters) {
            val orig = chap.originalParagraphs
            val curr = chap.currentParagraphs
            val maxLen = maxOf(orig.size, curr.size)
            for (i in 0 until maxLen) {
                val b = orig.getOrNull(i)?.trim().orEmpty()
                val a = curr.getOrNull(i)?.trim().orEmpty()
                if (b.isNotEmpty() && b != a) {
                    pairs.add(ParagraphDiffPair(beforeText = b, afterText = a))
                }
            }
        }
        return pairs
    }

    /**
     * Upgrade 1.3: Extracts `(original, final)` pairs from accepted ReviewScreen diffs
     * plus any deleted junk lines from the pre-clean original snapshot.
     */
    suspend fun extractDiffPairsFromReview(
        workspace: PreparedWorkspace,
        diffs: List<DiffEntry>
    ): List<ParagraphDiffPair> = withContext(Dispatchers.IO) {
        val pairs = mutableListOf<ParagraphDiffPair>()
        for (d in diffs) {
            if (d.accepted && d.beforeText.isNotBlank() && d.beforeText != d.afterText) {
                pairs.add(ParagraphDiffPair(beforeText = d.beforeText, afterText = d.afterText))
            }
        }

        // Also detect completely removed short junk/URL lines by comparing original_text vs staged chapter
        val originalDir = workspace.originalTextDirPath?.let { File(it) }
        if (originalDir != null && originalDir.exists()) {
            for (chap in workspace.chapters) {
                val origFile = File(originalDir, chap.fileName)
                val stagedFile = File(chap.filePath)
                if (!origFile.exists() || !stagedFile.exists()) continue
                val origParas = extractDisplayParagraphs(parseXhtml(origFile))
                val stagedSet = extractDisplayParagraphs(parseXhtml(stagedFile)).toHashSet()
                for (origLine in origParas) {
                    if (origLine.length in 5..150 && origLine !in stagedSet) {
                        val trimmed = origLine.trim()
                        val looksLikeJunk = trimmed.contains("http", true) ||
                            trimmed.contains("www.", true) ||
                            trimmed.contains(".vn", true) ||
                            trimmed.contains(".com", true) ||
                            trimmed.contains(".net", true) ||
                            trimmed.contains("sưu tầm", true) ||
                            trimmed.contains("truyện", true) ||
                            trimmed.contains("chúc các bạn", true) ||
                            trimmed.contains("fanpage", true)
                        if (looksLikeJunk) {
                            pairs.add(ParagraphDiffPair(beforeText = trimmed, afterText = ""))
                        }
                    }
                }
            }
        }
        pairs
    }

    private fun extractDisplayParagraphs(doc: Document): List<String> {
        val editable = TextCleaningEngine.extractEditableParagraphs(doc)
            .map { EpubXhtmlTextExtractor.extractElementText(it) }
            .filter { it.isNotEmpty() }
        if (editable.isNotEmpty()) return editable

        val fallback = EpubXhtmlTextExtractor.extractStructuredText(doc.body())
        return if (fallback.isNotEmpty()) listOf(fallback) else emptyList()
    }

    private fun collectLightweightContextSample(chapters: List<ChapterDescriptor>): String {
        if (chapters.isEmpty()) return ""
        val step = (chapters.size / 6).coerceAtLeast(1)
        val sb = StringBuilder(24_000)
        var i = 0
        while (i < chapters.size && sb.length < 22_000) {
            val file = File(chapters[i].filePath)
            if (file.exists()) {
                val text = EpubXhtmlTextExtractor.extractStructuredText(Jsoup.parse(file, "UTF-8").body())
                if (text.isNotBlank()) {
                    sb.appendLine(text.take(3500))
                }
            }
            i += step
        }
        return sb.toString()
    }

    private fun parseXhtml(file: File): Document {
        return Jsoup.parse(file, "UTF-8").apply {
            outputSettings()
                .syntax(Document.OutputSettings.Syntax.xml)
                .charset(Charsets.UTF_8)
                .prettyPrint(false)
        }
    }

    private fun saveXhtml(file: File, title: String, doc: Document) {
        val xhtml = EpubWorkspaceManager.buildValidXhtmlDocument(title, doc.body().html())
        file.writeText(xhtml, Charsets.UTF_8)
    }
}
