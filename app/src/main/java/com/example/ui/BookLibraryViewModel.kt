package com.example.ui

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.audio.AmbientSoundTrack
import com.example.audio.DetectedCharacter
import com.example.audio.ExternalAudiobookPlaybackState
import com.example.audio.ExternalAudiobookPlayer
import com.example.audio.vieneu.VieNeuAudioDecoder
import com.example.audio.vieneu.VieNeuModelDownloadState
import com.example.audio.vieneu.VieNeuTurboModelManager
import com.example.audio.vieneu.VieNeuTurboVoiceRepository
import com.example.audio.vieneu.VieNeuVoiceCloner
import com.example.audio.vieneu.VieNeuVoiceMeta
import com.example.data.AudiobookCollection
import com.example.data.BookCollection
import com.example.data.BookIllustrationItem
import com.example.data.BookReadingStatus
import com.example.data.BookVoiceCastingConfig
import com.example.data.CustomAmbientTrack
import com.example.data.CustomImportedFont
import com.example.data.ExternalAudiobookItem
import com.example.data.HorizontalPageEffect
import com.example.data.LibraryBook
import com.example.data.LibraryChapterMeta
import com.example.data.LibraryManager
import com.example.data.ReaderBookmarkItem
import com.example.data.ReaderNoteItem
import com.example.data.ReaderFontWeight
import com.example.data.ReaderPaperTheme
import com.example.data.ReaderPreferences
import com.example.data.ReaderScrollDirection
import com.example.data.ReaderTranslationMode
import com.example.data.ReaderVoiceProfile
import com.example.data.TtsEngineType
import com.example.pipeline.CleaningOptions
import com.example.pipeline.EpubCleanPipeline
import com.example.pipeline.EpubMetadataEditor
import com.example.pipeline.FilePathResolver
import com.example.pipeline.PreparedWorkspace
import com.example.pipeline.ProcessingPhase
import com.example.pipeline.SaveResult
import com.example.pipeline.SourceFileInfo
import com.example.service.AudioPlaybackStateHolder
import com.example.service.BookAudioPlaybackService
import com.example.service.BookAudioPlaybackState
import com.example.data.CustomReplaceManager
import com.example.data.ErrorMemoryManager
import com.example.data.ExportableBookSpec
import com.example.data.ReaderMediaToken
import com.example.pipeline.EnglishDictionary
import com.example.pipeline.OfflineVietnameseDict
import com.example.pipeline.UnifiedDeepCleanConfig
import com.example.pipeline.UnifiedDeepCleanEngine
import com.example.pipeline.VietnameseCompoundDictionary
import com.example.translation.BookTranslationManager
import com.example.translation.ReaderTranslationStatus
import com.example.ui.components.BookCoverGenerator
import com.example.ui.components.BookCoverTemplate
import com.example.ui.theme.ReaderFontRegistry
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.roundToInt

data class ActiveBookReaderState(
    val book: LibraryBook? = null,
    val toc: List<LibraryChapterMeta> = emptyList(),
    val currentChapterIndex: Int = 0,
    val currentChapterTitle: String = "",
    val paragraphs: List<String> = emptyList(),
    val comicPagePaths: List<String> = emptyList(),
    val nativePdfFilePath: String? = null,
    val targetParagraphIndex: Int = 0,
    val targetCharOffset: Int = 0,
    val targetVerticalScrollOffsetPx: Int = 0,
    val chapterLoadNonce: Long = 0L,
    val isLoadingChapter: Boolean = false,
    val autoContinueAudioOnChapterReady: Boolean = false,
    val isScanningCharacters: Boolean = false,
    val characterScanProgress: Float = 0f,
    val characterScanStatusText: String = "",
    val scannedCharacters: List<DetectedCharacter> = emptyList(),
    val scannedMaleDialogueCount: Int = 0,
    val scannedFemaleDialogueCount: Int = 0,
    val showCharacterVoicePicker: Boolean = false,
    val voiceCastingConfig: BookVoiceCastingConfig = BookVoiceCastingConfig(),
    val characterVoiceAssignments: Map<String, ReaderVoiceProfile> = emptyMap(),
    val translatedParagraphs: Map<Int, String> = emptyMap(),
    val translationStatus: ReaderTranslationStatus = ReaderTranslationStatus.Idle,
    val detectedSourceLanguageName: String? = null,
    val bookmarks: List<ReaderBookmarkItem> = emptyList(),
    val notes: List<ReaderNoteItem> = emptyList(),
    val bookIllustrations: List<BookIllustrationItem> = emptyList()
)

data class VieNeuCloneUiState(
    val importedUri: Uri? = null,
    val importedFileName: String? = null,
    val customVoiceName: String = "",
    val customVoiceDescription: String = "",
    val cloneSteps: Int = 12,
    val cloneDenoiseEnabled: Boolean = true,
    val isCloning: Boolean = false,
    val cloneProgress: Float = 0f,
    val cloneStatusText: String? = null,
    val draftReady: Boolean = false,
    val draftDurationSec: Float = 0f,
    val draftSteps: Int = 12,
    val draftDenoised: Boolean = true,
    val draftDenoiseSummary: String? = null,
    val errorMessage: String? = null
) {
    /** True while an imported audio clip is loaded and ready for tuning/cloning (controls are lit). */
    val isTuningUnlocked: Boolean
        get() = importedUri != null && !isCloning

    /** True if user adjusted steps or noise reduction after creating the draft, prompting re-create. */
    val needsRecreateForNewSettings: Boolean
        get() = draftReady && (cloneSteps != draftSteps || cloneDenoiseEnabled != draftDenoised)
}

data class StagedCleanBookItem(
    val sourceUri: Uri,
    val source: SourceFileInfo,
    val workspace: PreparedWorkspace,
    val finalEpubPath: String,
    val totalFixes: Int,
    val statsSummary: String
)

data class PendingImportFile(
    val uri: Uri,
    val source: SourceFileInfo
)

sealed interface LibraryImportFlowState {
    data object Idle : LibraryImportFlowState

    /**
     * Step 1 for text books (.epub, .pdf, .txt, .mobi, .azw3, .fb2):
     * Concise 2-option prompt: "Quét làm sạch" vs "Không quét".
     */
    data class TextBookScanChoice(
        val items: List<PendingImportFile>,
        val importedComicCount: Int = 0
    ) : LibraryImportFlowState

    /**
     * Prompt user to enter a collection name after selecting multiple EPUB files
     * via "Nhập bộ sưu tập".
     */
    data class CollectionNamePrompt(
        val items: List<PendingImportFile>
    ) : LibraryImportFlowState

    /**
     * Step 2 when user chose "Không quét" and selected non-EPUB format(s)
     * (.pdf, .txt, .mobi, .azw3, .fb2):
     * 2 buttons: "Giữ nguyên file đọc" vs "Chuyển thành EPUB".
     */
    data class NonEpubFormatChoice(
        val items: List<PendingImportFile>
    ) : LibraryImportFlowState

    data class ScanningInProgress(
        val bookName: String,
        val progressFraction: Float,
        val statusDetail: String,
        val currentIndex: Int = 0,
        val totalCount: Int = 1,
        val isFormatConversionOnly: Boolean = false
    ) : LibraryImportFlowState

    data class ScanCompletedChoice(
        val stagedItem: StagedCleanBookItem
    ) : LibraryImportFlowState

    data class SaveModeSelection(
        val stagedItem: StagedCleanBookItem
    ) : LibraryImportFlowState

    data class BatchCompletedChoice(
        val stagedItems: List<StagedCleanBookItem>,
        val totalCount: Int,
        val failedCount: Int,
        val totalFixes: Int,
        val wasCancelled: Boolean
    ) : LibraryImportFlowState

    data class BatchSaveModeSelection(
        val stagedItems: List<StagedCleanBookItem>,
        val totalCount: Int,
        val failedCount: Int,
        val totalFixes: Int
    ) : LibraryImportFlowState

    data class SavingAndImporting(
        val title: String,
        val statusDetail: String
    ) : LibraryImportFlowState

    data class Error(
        val message: String,
        val canFallbackToSaveNew: Boolean = false,
        val suggestedSaveNewFileName: String? = null,
        val isBatchFallback: Boolean = false
    ) : LibraryImportFlowState
}

/**
 * Trạng thái cho các tác vụ trực tiếp từ menu 3 chấm (⋮) của từng cuốn sách trong Thư viện:
 * - Dịch toàn bộ sách trước (Dịch song ngữ / Dịch đè)
 * - Làm sạch tại chỗ bằng bộ lọc 2 lớp CleanBook (giữ nguyên vị trí đang đọc)
 */
sealed interface LibraryBookActionState {
    data object Idle : LibraryBookActionState

    data class TranslateModeChoice(
        val book: LibraryBook
    ) : LibraryBookActionState

    data class Translating(
        val bookTitle: String,
        val mode: ReaderTranslationMode,
        val currentChapter: Int,
        val totalChapters: Int,
        val statusDetail: String,
        val progressFraction: Float
    ) : LibraryBookActionState

    data class TranslateCompleted(
        val book: LibraryBook,
        val mode: ReaderTranslationMode,
        val translatedChapters: Int,
        val translatedParagraphs: Int,
        val summary: String
    ) : LibraryBookActionState

    data class Cleaning(
        val bookTitle: String,
        val currentChapter: Int,
        val totalChapters: Int,
        val statusDetail: String,
        val progressFraction: Float
    ) : LibraryBookActionState

    data class CleanCompleted(
        val book: LibraryBook,
        val totalFixes: Int,
        val cleanedChapters: Int,
        val summary: String
    ) : LibraryBookActionState

    data class Error(
        val title: String,
        val message: String
    ) : LibraryBookActionState
}

class BookLibraryViewModel(application: Application) : AndroidViewModel(application) {

    private val libraryManager = LibraryManager(application.applicationContext)

    private val _books = MutableStateFlow<List<LibraryBook>>(emptyList())
    val books: StateFlow<List<LibraryBook>> = _books.asStateFlow()

    private val _bookSizesBytes = MutableStateFlow<Map<String, Long>>(emptyMap())
    val bookSizesBytes: StateFlow<Map<String, Long>> = _bookSizesBytes.asStateFlow()

    private val _collections = MutableStateFlow<List<BookCollection>>(emptyList())
    val collections: StateFlow<List<BookCollection>> = _collections.asStateFlow()

    private val _audiobooks = MutableStateFlow<List<ExternalAudiobookItem>>(emptyList())
    val audiobooks: StateFlow<List<ExternalAudiobookItem>> = _audiobooks.asStateFlow()

    private val _audiobookCollections = MutableStateFlow<List<AudiobookCollection>>(emptyList())
    val audiobookCollections: StateFlow<List<AudiobookCollection>> = _audiobookCollections.asStateFlow()

    private val _pendingImportedAudiobookIds = MutableStateFlow<List<String>>(emptyList())
    val pendingImportedAudiobookIds: StateFlow<List<String>> = _pendingImportedAudiobookIds.asStateFlow()

    private val _isImportingAudiobook = MutableStateFlow(false)
    val isImportingAudiobook: StateFlow<Boolean> = _isImportingAudiobook.asStateFlow()

    val externalAudiobookState: StateFlow<ExternalAudiobookPlaybackState> = ExternalAudiobookPlayer.state

    private val _isImporting = MutableStateFlow(false)
    val isImporting: StateFlow<Boolean> = _isImporting.asStateFlow()

    private val _importFlowState = MutableStateFlow<LibraryImportFlowState>(LibraryImportFlowState.Idle)
    val importFlowState: StateFlow<LibraryImportFlowState> = _importFlowState.asStateFlow()

    private val _statusMessage = MutableStateFlow<String?>(null)
    val statusMessage: StateFlow<String?> = _statusMessage.asStateFlow()

    private val _autoOpenBookEvent = MutableStateFlow<LibraryBook?>(null)
    val autoOpenBookEvent: StateFlow<LibraryBook?> = _autoOpenBookEvent.asStateFlow()

    private val _readerPrefs = MutableStateFlow(libraryManager.getReaderPreferences())
    val readerPrefs: StateFlow<ReaderPreferences> = _readerPrefs.asStateFlow()

    private val _wdeWebReaderPrefs = MutableStateFlow(libraryManager.getWdeWebReaderPreferences())
    val wdeWebReaderPrefs: StateFlow<ReaderPreferences> = _wdeWebReaderPrefs.asStateFlow()

    private val _customFonts = MutableStateFlow<List<CustomImportedFont>>(emptyList())
    val customFonts: StateFlow<List<CustomImportedFont>> = _customFonts.asStateFlow()

    private val _customAmbientTracks = MutableStateFlow<List<CustomAmbientTrack>>(emptyList())
    val customAmbientTracks: StateFlow<List<CustomAmbientTrack>> = _customAmbientTracks.asStateFlow()

    private val _isImportingAmbient = MutableStateFlow(false)
    val isImportingAmbient: StateFlow<Boolean> = _isImportingAmbient.asStateFlow()

    private val _readerState = MutableStateFlow(ActiveBookReaderState())
    val readerState: StateFlow<ActiveBookReaderState> = _readerState.asStateFlow()

    val audioPlaybackState: StateFlow<BookAudioPlaybackState> = AudioPlaybackStateHolder.state

    val vieNeuModelState: StateFlow<VieNeuModelDownloadState> = VieNeuTurboModelManager.state

    private val _vieNeuVoices = MutableStateFlow<List<VieNeuVoiceMeta>>(emptyList())
    val vieNeuVoices: StateFlow<List<VieNeuVoiceMeta>> = _vieNeuVoices.asStateFlow()

    private val _vieNeuCloneState = MutableStateFlow(VieNeuCloneUiState())
    val vieNeuCloneState: StateFlow<VieNeuCloneUiState> = _vieNeuCloneState.asStateFlow()

    private val _bookActionState = MutableStateFlow<LibraryBookActionState>(LibraryBookActionState.Idle)
    val bookActionState: StateFlow<LibraryBookActionState> = _bookActionState.asStateFlow()

    private var importScanJob: Job? = null
    private var bookActionJob: Job? = null
    private var voiceCloneJob: Job? = null
    private var translationJob: Job? = null
    private var characterScanJob: Job? = null
    private var lastTranslatePriorityRange: IntRange = 0..8
    private var lastTranslatePrefetchEnd: Int = 24
    private var activeStagedItems: List<StagedCleanBookItem> = emptyList()

    init {
        refreshLibrary()
        refreshVieNeuAssetsAndStatus()
        viewModelScope.launch {
            BookTranslationManager.translationUpdates.collect { event ->
                _readerState.update { state ->
                    if (state.book?.id == event.bookId &&
                        state.currentChapterIndex == event.chapterIndex &&
                        state.translatedParagraphs[event.paragraphIndex] != event.translatedText
                    ) {
                        state.copy(
                            translatedParagraphs = state.translatedParagraphs + (event.paragraphIndex to event.translatedText),
                            detectedSourceLanguageName = event.sourceLanguageName
                        )
                    } else {
                        state
                    }
                }
            }
        }
    }

    // ==================== PHẦN 1: GIAO DIỆN CHÍNH & THƯ VIỆN SÁCH ====================

    fun refreshLibrary() {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                libraryManager.ensureSampleBookSeeded()
                val (loadedBooks, loadedCollections) = libraryManager.loadLibraryIndex()
                val loadedAudiobooks = libraryManager.loadExternalAudiobooks()
                val loadedAudiobookCollections = libraryManager.loadAudiobookCollections()
                val loadedFonts = libraryManager.loadCustomImportedFonts()
                val loadedCustomAmbient = libraryManager.loadCustomAmbientTracks()
                val reloadedReaderPrefs = libraryManager.getReaderPreferences()
                val reloadedWdeWebPrefs = libraryManager.getWdeWebReaderPreferences()
                val sizesMap = loadedBooks.associate { book ->
                    book.id to libraryManager.getBookStorageSizeBytes(book)
                }
                com.example.ui.components.ReaderPaperTextureCache.clearCustomBackgroundCache()
                _books.value = loadedBooks
                _bookSizesBytes.value = sizesMap
                _collections.value = loadedCollections
                _audiobooks.value = loadedAudiobooks
                _audiobookCollections.value = loadedAudiobookCollections
                _customFonts.value = loadedFonts
                _customAmbientTracks.value = loadedCustomAmbient
                _readerPrefs.value = reloadedReaderPrefs
                _wdeWebReaderPrefs.value = reloadedWdeWebPrefs

                // Tự động nâng cấp sắc nét một lần cho các ảnh bìa cũ trước đây bị nén nhỏ <= 360px
                val upgradedBooks = libraryManager.upgradeLegacyLowResCovers()
                if (upgradedBooks != null) {
                    _books.value = upgradedBooks
                }
            } catch (t: Throwable) {
                android.util.Log.e("BookLibraryViewModel", "refreshLibrary failed safely", t)
            }
        }
    }

    fun clearStatusMessage() {
        _statusMessage.value = null
    }

    fun consumeAutoOpenBookEvent() {
        _autoOpenBookEvent.value = null
    }

    fun deleteBook(bookId: String) {
        viewModelScope.launch(Dispatchers.IO) {
            val (updatedBooks, updatedCols) = libraryManager.deleteBook(bookId)
            _books.value = updatedBooks
            _bookSizesBytes.update { it - bookId }
            _collections.value = updatedCols
        }
    }

    fun deleteBooks(bookIds: Set<String>) {
        if (bookIds.isEmpty()) return
        viewModelScope.launch(Dispatchers.IO) {
            var updatedBooks = _books.value
            var updatedCols = _collections.value
            for (id in bookIds) {
                val res = libraryManager.deleteBook(id)
                updatedBooks = res.first
                updatedCols = res.second
            }
            _books.value = updatedBooks
            _bookSizesBytes.update { it - bookIds }
            _collections.value = updatedCols
            _statusMessage.value = "Đã xóa ${bookIds.size} phiên bản thừa"
        }
    }

    fun createCollection(name: String) {
        val clean = name.trim()
        if (clean.isEmpty()) return
        viewModelScope.launch(Dispatchers.IO) {
            _collections.value = libraryManager.createCollection(clean)
        }
    }

    fun setCollectionBooks(collectionId: String, selectedBookIds: Set<String>) {
        viewModelScope.launch(Dispatchers.IO) {
            _collections.value = libraryManager.setCollectionBooks(collectionId, selectedBookIds)
        }
    }

    fun addBookToCollection(collectionId: String, bookId: String) {
        viewModelScope.launch(Dispatchers.IO) {
            _collections.value = libraryManager.addBookToCollection(collectionId, bookId)
            _statusMessage.value = "Đã thêm sách vào bộ sưu tập"
        }
    }

    fun renameCollection(collectionId: String, newName: String) {
        val clean = newName.trim()
        if (clean.isEmpty()) return
        viewModelScope.launch(Dispatchers.IO) {
            _collections.value = libraryManager.renameCollection(collectionId, clean)
            _statusMessage.value = "Đã đổi tên bộ sưu tập"
        }
    }

    fun updateCollectionColor(collectionId: String, colorArgb: Long?) {
        viewModelScope.launch(Dispatchers.IO) {
            _collections.value = libraryManager.updateCollectionColor(collectionId, colorArgb)
            _statusMessage.value = "Đã đổi màu bộ sưu tập"
        }
    }

    fun deleteCollection(collectionId: String) {
        viewModelScope.launch(Dispatchers.IO) {
            _collections.value = libraryManager.deleteCollection(collectionId)
        }
    }

    // -------------------------------------------------------------------------
    // External Audiobooks ("Sách nói") Import & Playback Controls
    // -------------------------------------------------------------------------

    fun importExternalAudiobooks(uris: List<Uri>) {
        if (uris.isEmpty() || _isImportingAudiobook.value) return
        viewModelScope.launch(Dispatchers.IO) {
            _isImportingAudiobook.value = true
            val appCtx = getApplication<Application>()
            val importedIds = mutableListOf<String>()
            var lastErr: String? = null
            for (uri in uris) {
                libraryManager.importExternalAudiobookFromUri(appCtx, uri)
                    .onSuccess { item -> importedIds.add(item.id) }
                    .onFailure { lastErr = it.localizedMessage }
            }
            _audiobooks.value = libraryManager.loadExternalAudiobooks()
            _audiobookCollections.value = libraryManager.loadAudiobookCollections()
            _isImportingAudiobook.value = false
            if (importedIds.isNotEmpty()) {
                _pendingImportedAudiobookIds.value = importedIds
            }
            _statusMessage.value = when {
                importedIds.isNotEmpty() -> "Đã thêm ${importedIds.size} tệp sách nói vào thư viện"
                !lastErr.isNullOrBlank() -> "Không thêm được sách nói: $lastErr"
                else -> "Không thể nhập tệp âm thanh đã chọn"
            }
        }
    }

    fun dismissPendingAudiobookImportPrompt() {
        _pendingImportedAudiobookIds.value = emptyList()
    }

    fun createAudiobookCollection(name: String, initialAudiobookIds: List<String> = emptyList()) {
        val clean = name.trim()
        if (clean.isEmpty()) return
        viewModelScope.launch(Dispatchers.IO) {
            _audiobookCollections.value = libraryManager.createAudiobookCollection(clean, initialAudiobookIds)
            _pendingImportedAudiobookIds.value = emptyList()
            _statusMessage.value = "Đã tạo bộ sưu tập sách nói \"$clean\""
        }
    }

    fun addAudiobooksToCollections(audiobookIds: List<String>, targetCollectionIds: Set<String>) {
        if (audiobookIds.isEmpty() || targetCollectionIds.isEmpty()) {
            _pendingImportedAudiobookIds.value = emptyList()
            return
        }
        viewModelScope.launch(Dispatchers.IO) {
            _audiobookCollections.value = libraryManager.addAudiobooksToCollections(audiobookIds, targetCollectionIds)
            _pendingImportedAudiobookIds.value = emptyList()
            _statusMessage.value = "Đã thêm vào bộ sưu tập sách nói"
        }
    }

    fun setCollectionsForAudiobook(audiobookId: String, selectedCollectionIds: Set<String>) {
        viewModelScope.launch(Dispatchers.IO) {
            _audiobookCollections.value = libraryManager.setCollectionsForAudiobook(audiobookId, selectedCollectionIds)
            _statusMessage.value = "Đã cập nhật bộ sưu tập sách nói"
        }
    }

    fun renameAudiobookCollection(collectionId: String, newName: String) {
        val clean = newName.trim()
        if (clean.isEmpty()) return
        viewModelScope.launch(Dispatchers.IO) {
            _audiobookCollections.value = libraryManager.renameAudiobookCollection(collectionId, clean)
            _statusMessage.value = "Đã đổi tên bộ sưu tập sách nói"
        }
    }

    fun deleteAudiobookCollection(collectionId: String) {
        viewModelScope.launch(Dispatchers.IO) {
            _audiobookCollections.value = libraryManager.deleteAudiobookCollection(collectionId)
            _statusMessage.value = "Đã xóa bộ sưu tập sách nói"
        }
    }

    fun playOrToggleAudiobook(item: ExternalAudiobookItem) {
        val appCtx = getApplication<Application>()
        ExternalAudiobookPlayer.playOrToggle(appCtx, item, libraryManager)
    }

    fun stopAudiobook() {
        val appCtx = getApplication<Application>()
        ExternalAudiobookPlayer.stop(appCtx)
        viewModelScope.launch(Dispatchers.IO) {
            _audiobooks.value = libraryManager.loadExternalAudiobooks()
        }
    }

    fun seekAudiobookBy(deltaMs: Long) {
        ExternalAudiobookPlayer.seekBy(deltaMs)
    }

    fun setAudiobookSpeed(speed: Float) {
        ExternalAudiobookPlayer.setSpeed(speed)
    }

    fun toggleActiveAudiobook() {
        val appCtx = getApplication<Application>()
        ExternalAudiobookPlayer.toggleCurrent(appCtx)
    }

    fun renameAudiobook(id: String, newTitle: String) {
        val clean = newTitle.trim()
        if (clean.isEmpty()) return
        viewModelScope.launch(Dispatchers.IO) {
            _audiobooks.value = libraryManager.renameExternalAudiobook(id, clean)
            _statusMessage.value = "Đã đổi tên sách nói"
        }
    }

    fun updateAudiobookMetadataAndCover(
        audiobookId: String,
        newTitle: String,
        newAuthor: String,
        newGenre: String,
        selectedTemplate: BookCoverTemplate?,
        customCoverUri: Uri?,
        coverAccentColor: Int? = null,
        readingStatus: BookReadingStatus? = null
    ) {
        viewModelScope.launch(Dispatchers.IO) {
            val appCtx = getApplication<Application>()
            var baseBitmapForTemplate: android.graphics.Bitmap? = null
            val generatedBitmap = if (selectedTemplate != null) {
                if (selectedTemplate.preservesBaseCover) {
                    baseBitmapForTemplate = runCatching {
                        val decodeOpts = android.graphics.BitmapFactory.Options().apply {
                            inPreferredConfig = android.graphics.Bitmap.Config.ARGB_8888
                            inScaled = false
                        }
                        if (customCoverUri != null) {
                            appCtx.contentResolver.openInputStream(customCoverUri)?.use { input ->
                                val bytes = input.readBytes()
                                android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size, decodeOpts)
                            }
                        } else {
                            val existingPath = _audiobooks.value.firstOrNull { it.id == audiobookId }?.coverPath
                            if (!existingPath.isNullOrBlank() && File(existingPath).isFile) {
                                android.graphics.BitmapFactory.decodeFile(existingPath, decodeOpts)
                            } else null
                        }
                    }.getOrNull()
                }
                BookCoverGenerator.renderCoverBitmap(
                    template = selectedTemplate,
                    title = newTitle,
                    author = newAuthor,
                    genre = newGenre,
                    widthPx = 900,
                    heightPx = 1300,
                    baseCoverBitmap = baseBitmapForTemplate,
                    customAccentColor = coverAccentColor
                )
            } else null

            try {
                val (updatedList, updatedItem) = libraryManager.updateExternalAudiobookMetadataAndCover(
                    context = appCtx,
                    id = audiobookId,
                    newTitle = newTitle,
                    newAuthor = newAuthor,
                    newGenre = newGenre,
                    generatedCoverBitmap = generatedBitmap,
                    customCoverUri = if (selectedTemplate == null) customCoverUri else null,
                    readingStatus = readingStatus
                )
                _audiobooks.value = updatedList
                if (updatedItem != null) {
                    ExternalAudiobookPlayer.onAudiobookMetadataUpdated(
                        context = appCtx,
                        updatedId = updatedItem.id,
                        newTitle = updatedItem.title,
                        newAuthor = updatedItem.author,
                        newCoverPath = updatedItem.coverPath
                    )
                }
                _statusMessage.value = "Đã cập nhật thông tin & bìa sách nói"
            } finally {
                generatedBitmap?.recycle()
                baseBitmapForTemplate?.recycle()
            }
        }
    }

    fun resetAudiobookProgress(id: String) {
        ExternalAudiobookPlayer.resetPositionToStart(id)
        viewModelScope.launch(Dispatchers.IO) {
            _audiobooks.value = libraryManager.resetExternalAudiobookProgress(id)
            _statusMessage.value = "Đã đặt lại tiến độ nghe từ đầu"
        }
    }

    fun prepareAudiobookExport(item: ExternalAudiobookItem, onReady: (ExportableBookSpec) -> Unit) {
        val sourceFile = File(item.filePath)
        if (!sourceFile.isFile || sourceFile.length() <= 0L) {
            _statusMessage.value = "Không tìm thấy tệp âm thanh để xuất."
            return
        }
        val ext = sourceFile.extension.lowercase().ifBlank { "mp3" }
        val mime = when (ext) {
            "mp3" -> "audio/mpeg"
            "m4a", "m4b", "aac" -> "audio/mp4"
            "wav" -> "audio/wav"
            "ogg", "opus" -> "audio/ogg"
            "flac" -> "audio/flac"
            else -> "audio/*"
        }
        val safeTitle = item.title
            .replace(Regex("[\\\\/:*?\"<>|]"), "_")
            .trim()
            .ifBlank { "sach_noi" }
        onReady(
            ExportableBookSpec(
                file = sourceFile,
                extension = ext,
                mimeType = mime,
                suggestedFileName = "$safeTitle.$ext"
            )
        )
    }

    fun deleteAudiobook(id: String) {
        val appCtx = getApplication<Application>()
        ExternalAudiobookPlayer.onAudiobookDeleted(appCtx, id)
        viewModelScope.launch(Dispatchers.IO) {
            _audiobooks.value = libraryManager.deleteExternalAudiobook(id)
            _audiobookCollections.value = libraryManager.loadAudiobookCollections()
            _statusMessage.value = "Đã xóa sách nói"
        }
    }

    // -------------------------------------------------------------------------
    // Per-Book 3-Dot Menu Actions: Sửa (Metadata & Bìa), Dịch sách, Làm sạch, Xuất sách
    // -------------------------------------------------------------------------

    fun updateBookMetadataAndCover(
        bookId: String,
        newTitle: String,
        newAuthor: String,
        newGenre: String,
        selectedTemplate: BookCoverTemplate?,
        customCoverUri: Uri?,
        coverAccentColor: Int? = null,
        readingStatus: BookReadingStatus? = null
    ) {
        viewModelScope.launch(Dispatchers.IO) {
            val appCtx = getApplication<Application>()
            var baseBitmapForTemplate: android.graphics.Bitmap? = null
            val generatedBitmap = if (selectedTemplate != null) {
                if (selectedTemplate.preservesBaseCover) {
                    baseBitmapForTemplate = runCatching {
                        val decodeOpts = android.graphics.BitmapFactory.Options().apply {
                            inPreferredConfig = android.graphics.Bitmap.Config.ARGB_8888
                            inScaled = false
                        }
                        if (customCoverUri != null) {
                            appCtx.contentResolver.openInputStream(customCoverUri)?.use { input ->
                                val bytes = input.readBytes()
                                android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size, decodeOpts)
                            }
                        } else {
                            val existingPath = _books.value.firstOrNull { it.id == bookId }?.coverPath
                            if (!existingPath.isNullOrBlank() && File(existingPath).isFile) {
                                android.graphics.BitmapFactory.decodeFile(existingPath, decodeOpts)
                            } else null
                        }
                    }.getOrNull()
                }
                BookCoverGenerator.renderCoverBitmap(
                    template = selectedTemplate,
                    title = newTitle,
                    author = newAuthor,
                    genre = newGenre,
                    widthPx = 900,
                    heightPx = 1300,
                    baseCoverBitmap = baseBitmapForTemplate,
                    customAccentColor = coverAccentColor
                )
            } else null

            try {
                val (updatedBooks, updatedBook) = libraryManager.updateBookMetadataAndCover(
                    context = appCtx,
                    bookId = bookId,
                    newTitle = newTitle,
                    newAuthor = newAuthor,
                    newGenre = newGenre,
                    generatedCoverBitmap = generatedBitmap,
                    customCoverUri = if (selectedTemplate == null) customCoverUri else null,
                    readingStatus = readingStatus
                )
                _books.value = updatedBooks
                if (updatedBook != null && _readerState.value.book?.id == bookId) {
                    _readerState.update { it.copy(book = updatedBook) }
                }
                _statusMessage.value = "Đã cập nhật thông tin & ảnh bìa sách"
            } finally {
                generatedBitmap?.recycle()
                baseBitmapForTemplate?.recycle()
            }
        }
    }

    fun requestPreTranslateBook(book: LibraryBook) {
        if (book.isComic || book.isNativePdf) {
            _bookActionState.value = LibraryBookActionState.Error(
                title = "Không hỗ trợ dịch định dạng này",
                message = "Tính năng dịch toàn bộ sách chỉ áp dụng cho sách văn bản (EPUB, TXT, MOBI, AZW3, FB2 hoặc PDF đã chuyển chữ)."
            )
            return
        }
        _bookActionState.value = LibraryBookActionState.TranslateModeChoice(book)
    }

    fun startPreTranslateBook(book: LibraryBook, mode: ReaderTranslationMode) {
        if (!mode.isActive) return
        bookActionJob?.cancel()
        bookActionJob = viewModelScope.launch(Dispatchers.IO) {
            val appCtx = getApplication<Application>()
            val toc = libraryManager.loadBookToc(book.id)
            if (toc.isEmpty()) {
                _bookActionState.value = LibraryBookActionState.Error(
                    title = "Không thể dịch sách",
                    message = "Không tìm thấy chương văn bản nào trong cuốn sách này."
                )
                return@launch
            }

            _bookActionState.value = LibraryBookActionState.Translating(
                bookTitle = book.title,
                mode = mode,
                currentChapter = 0,
                totalChapters = toc.size,
                statusDetail = "Đang nhận diện ngôn ngữ gốc của sách…",
                progressFraction = 0.03f
            )

            try {
                val sampleParagraphs = toc.take(3).flatMap { meta ->
                    libraryManager.loadChapterContent(book.id, meta).paragraphs
                }
                val langInfo = BookTranslationManager.detectOrLoadSourceLanguage(
                    context = appCtx,
                    bookId = book.id,
                    paragraphs = sampleParagraphs
                )
                ensureActive()

                if (langInfo.isVietnamese || langInfo.mlKitLanguageCode == null) {
                    _bookActionState.value = LibraryBookActionState.TranslateCompleted(
                        book = book,
                        mode = mode,
                        translatedChapters = 0,
                        translatedParagraphs = 0,
                        summary = "Sách đã ở sẵn Tiếng Việt nên không cần dịch thêm."
                    )
                    return@launch
                }

                _bookActionState.value = LibraryBookActionState.Translating(
                    bookTitle = book.title,
                    mode = mode,
                    currentChapter = 0,
                    totalChapters = toc.size,
                    statusDetail = "Đang kiểm tra gói dịch ${langInfo.displayName} → Tiếng Việt…",
                    progressFraction = 0.06f
                )

                val translator = try {
                    BookTranslationManager.ensureModelReady(langInfo) { st ->
                        if (st is ReaderTranslationStatus.DownloadingModel) {
                            _bookActionState.value = LibraryBookActionState.Translating(
                                bookTitle = book.title,
                                mode = mode,
                                currentChapter = 0,
                                totalChapters = toc.size,
                                statusDetail = "Đang tải gói dịch ngoại tuyến ${st.sourceLanguageName}…",
                                progressFraction = 0.08f
                            )
                        }
                    }
                } catch (e: Exception) {
                    _bookActionState.value = LibraryBookActionState.Error(
                        title = "Không tải được gói dịch",
                        message = "Không tải được gói dịch ${langInfo.displayName}. Hãy kiểm tra kết nối mạng ở lần tải đầu tiên."
                    )
                    return@launch
                }
                if (translator == null) {
                    _bookActionState.value = LibraryBookActionState.Error(
                        title = "Không khởi tạo được bộ dịch",
                        message = "Chưa thể khởi tạo mô hình dịch cho ${langInfo.displayName}."
                    )
                    return@launch
                }

                var translatedChapters = 0
                var translatedParagraphs = 0
                val totalChapters = toc.size

                for ((chapIdx, meta) in toc.withIndex()) {
                    ensureActive()
                    val content = libraryManager.loadChapterContent(book.id, meta)
                    val paras = content.paragraphs
                    if (paras.isEmpty()) continue

                    val baseFrac = 0.10f + (chapIdx.toFloat() / totalChapters.toFloat()) * 0.88f
                    val chapterStep = 0.88f / totalChapters.toFloat()

                    _bookActionState.value = LibraryBookActionState.Translating(
                        bookTitle = book.title,
                        mode = mode,
                        currentChapter = chapIdx + 1,
                        totalChapters = totalChapters,
                        statusDetail = "Đang dịch Ch.${chapIdx + 1}/$totalChapters: ${content.title}",
                        progressFraction = baseFrac.coerceIn(0.10f, 0.98f)
                    )

                    var chapTranslatedCount = 0
                    BookTranslationManager.translateWindowPrioritized(
                        context = appCtx,
                        bookId = book.id,
                        chapterIndex = meta.index,
                        paragraphs = paras,
                        priorityRange = 0..paras.lastIndex,
                        prefetchRange = IntRange.EMPTY,
                        onStatusChanged = { st ->
                            if (st is ReaderTranslationStatus.Translating && st.total > 0) {
                                val sub = st.completed.toFloat() / st.total.toFloat()
                                _bookActionState.value = LibraryBookActionState.Translating(
                                    bookTitle = book.title,
                                    mode = mode,
                                    currentChapter = chapIdx + 1,
                                    totalChapters = totalChapters,
                                    statusDetail = "Ch.${chapIdx + 1}/$totalChapters · đoạn ${st.completed}/${st.total}",
                                    progressFraction = (baseFrac + sub * chapterStep).coerceIn(0.10f, 0.99f)
                                )
                            }
                        },
                        onParagraphTranslated = { _, _ ->
                            chapTranslatedCount++
                            translatedParagraphs++
                        }
                    )
                    if (chapTranslatedCount > 0 || paras.isNotEmpty()) {
                        translatedChapters++
                    }
                }

                // Lưu chế độ dịch mà người dùng đã chọn để mở đọc/nghe chạy ngay lập tức
                withContext(Dispatchers.Main) {
                    val updatedPrefs = _readerPrefs.value.copy(translationMode = mode)
                    _readerPrefs.value = updatedPrefs
                    libraryManager.saveReaderPreferences(updatedPrefs)
                    BookAudioPlaybackService.syncSettings(appCtx)
                }

                val modeLabel = if (mode == ReaderTranslationMode.BILINGUAL) "Dịch song ngữ" else "Dịch đè"
                _bookActionState.value = LibraryBookActionState.TranslateCompleted(
                    book = book,
                    mode = mode,
                    translatedChapters = translatedChapters,
                    translatedParagraphs = translatedParagraphs,
                    summary = "Đã dịch trước $translatedChapters/$totalChapters chương (${langInfo.displayName} → Tiếng Việt) ở chế độ $modeLabel và lưu sẵn vào bộ nhớ sách."
                )
            } catch (_: CancellationException) {
                _bookActionState.value = LibraryBookActionState.Idle
                _statusMessage.value = "Đã dừng dịch sách (các chương đã dịch vẫn được lưu lại)"
            } catch (e: Exception) {
                _bookActionState.value = LibraryBookActionState.Error(
                    title = "Lỗi khi dịch sách",
                    message = e.localizedMessage ?: "Không thể hoàn tất dịch cuốn sách này."
                )
            }
        }
    }

    fun startCleanLibraryBookInPlace(book: LibraryBook) {
        if (book.isComic || book.isNativePdf) {
            _bookActionState.value = LibraryBookActionState.Error(
                title = "Không hỗ trợ làm sạch định dạng này",
                message = "Bộ lọc CleanBook chỉ áp dụng cho sách văn bản (EPUB, TXT, MOBI, AZW3, FB2)."
            )
            return
        }

        bookActionJob?.cancel()
        bookActionJob = viewModelScope.launch(Dispatchers.IO) {
            val appCtx = getApplication<Application>()
            val toc = libraryManager.loadBookToc(book.id)
            if (toc.isEmpty()) {
                _bookActionState.value = LibraryBookActionState.Error(
                    title = "Không thể làm sạch",
                    message = "Không tìm thấy chương văn bản nào trong cuốn sách này."
                )
                return@launch
            }

            _bookActionState.value = LibraryBookActionState.Cleaning(
                bookTitle = book.title,
                currentChapter = 0,
                totalChapters = toc.size,
                statusDetail = "Đang nạp bộ lọc CleanBook 2 lớp & từ điển tiếng Việt…",
                progressFraction = 0.05f
            )

            try {
                OfflineVietnameseDict.ensureLoaded(appCtx)
                EnglishDictionary.ensureLoaded(appCtx)
                VietnameseCompoundDictionary.ensureLoaded(appCtx)
                val customRules = CustomReplaceManager(appCtx).getRules()
                val errorMemoryMgr = ErrorMemoryManager(appCtx)
                val errorMemoryRules = if (errorMemoryMgr.isAutoApplyEnabled()) {
                    errorMemoryMgr.getRules()
                } else {
                    emptyList()
                }

                val typoFixer = com.example.pipeline.BookFrequencyTypoFixer.withAppDictionaries()
                for (meta in toc) {
                    ensureActive()
                    libraryManager.loadChapterContent(book.id, meta).paragraphs.forEach { para ->
                        if (!ReaderMediaToken.isImageParagraph(para)) typoFixer.learn(para)
                    }
                }

                val engine = UnifiedDeepCleanEngine()
                val config = UnifiedDeepCleanConfig(
                    bookTypoFixer = typoFixer,
                    customReplaceRules = customRules,
                    errorMemoryRules = errorMemoryRules,
                    enableVietnameseSyllableRepair = true,
                    enableEnglishRepair = true,
                    enableVietnameseProofread = true,
                    enablePunctuationNormalize = true,
                    enableSemanticLayer2 = true
                )

                var totalFixes = 0
                var cleanedChapters = 0
                val totalChapters = toc.size

                for ((idx, meta) in toc.withIndex()) {
                    ensureActive()
                    val content = libraryManager.loadChapterContent(book.id, meta)
                    _bookActionState.value = LibraryBookActionState.Cleaning(
                        bookTitle = book.title,
                        currentChapter = idx + 1,
                        totalChapters = totalChapters,
                        statusDetail = "Đang làm sạch Ch.${idx + 1}/$totalChapters: ${content.title}",
                        progressFraction = (0.08f + (idx.toFloat() / totalChapters.toFloat()) * 0.84f)
                            .coerceIn(0.08f, 0.94f)
                    )

                    var chapterChanged = false
                    val newParagraphs = ArrayList<String>(content.paragraphs.size)
                    for (para in content.paragraphs) {
                        if (ReaderMediaToken.isImageParagraph(para)) {
                            newParagraphs.add(para)
                        } else {
                            val res = engine.cleanParagraph(para, config)
                            if (res.totalFixes > 0 || res.cleanedText != para) {
                                totalFixes += res.totalFixes.coerceAtLeast(if (res.cleanedText != para) 1 else 0)
                                chapterChanged = true
                            }
                            if (res.cleanedText.isNotBlank()) {
                                newParagraphs.add(res.cleanedText)
                            }
                        }
                    }

                    if (chapterChanged) {
                        libraryManager.overwriteChapterParagraphs(
                            bookId = book.id,
                            chapterMeta = meta,
                            title = content.title,
                            paragraphs = newParagraphs
                        )
                        cleanedChapters++
                    }
                }

                if (cleanedChapters > 0) {
                    _bookActionState.value = LibraryBookActionState.Cleaning(
                        bookTitle = book.title,
                        currentChapter = totalChapters,
                        totalChapters = totalChapters,
                        statusDetail = "Đang đồng bộ lại tệp sách sạch (giữ nguyên vị trí đang đọc)…",
                        progressFraction = 0.96f
                    )
                    libraryManager.refreshArchivedSourceAfterClean(book)
                }

                // Nếu cuốn sách đang mở sẵn trong trình đọc, nạp lại nội dung chương hiện tại tại đúng đoạn đang đọc
                val activeReader = _readerState.value
                if (activeReader.book?.id == book.id && activeReader.toc.isNotEmpty()) {
                    val safeIdx = activeReader.currentChapterIndex.coerceIn(0, activeReader.toc.lastIndex)
                    val refreshed = libraryManager.loadChapterContent(book.id, activeReader.toc[safeIdx])
                    _readerState.update { state ->
                        if (state.book?.id == book.id) {
                            state.copy(
                                paragraphs = refreshed.paragraphs,
                                chapterLoadNonce = System.nanoTime()
                            )
                        } else state
                    }
                }

                reloadLibraryIndexNow()
                val latestBook = _books.value.firstOrNull { it.id == book.id } ?: book
                val summary = if (totalFixes > 0) {
                    "Đã tự động làm sạch $totalFixes lỗi trên $cleanedChapters/$totalChapters chương bằng bộ lọc 2 lớp CleanBook và ghi đè tại chỗ (giữ nguyên tiến độ đọc & ghi chú)."
                } else {
                    "Đã kiểm tra toàn bộ $totalChapters chương — văn bản đã sạch chuẩn, không phát hiện lỗi cần sửa."
                }
                _bookActionState.value = LibraryBookActionState.CleanCompleted(
                    book = latestBook,
                    totalFixes = totalFixes,
                    cleanedChapters = cleanedChapters,
                    summary = summary
                )
            } catch (_: CancellationException) {
                _bookActionState.value = LibraryBookActionState.Idle
                _statusMessage.value = "Đã hủy quét làm sạch sách"
            } catch (e: Exception) {
                _bookActionState.value = LibraryBookActionState.Error(
                    title = "Lỗi khi làm sạch sách",
                    message = e.localizedMessage ?: "Không thể chạy bộ lọc làm sạch trên cuốn sách này."
                )
            }
        }
    }

    fun cancelBookAction() {
        bookActionJob?.cancel()
        bookActionJob = null
        _bookActionState.value = LibraryBookActionState.Idle
    }

    fun dismissBookAction() {
        bookActionJob?.cancel()
        bookActionJob = null
        _bookActionState.value = LibraryBookActionState.Idle
    }

    fun prepareBookExport(book: LibraryBook, onReady: (ExportableBookSpec) -> Unit) {
        viewModelScope.launch {
            val spec = withContext(Dispatchers.IO) {
                libraryManager.resolveExportableBookFile(book)
            }
            if (spec != null) {
                onReady(spec)
            } else {
                _statusMessage.value = "Không tìm thấy tệp nguồn (${book.sourceType}) để xuất cuốn sách này."
            }
        }
    }

    fun exportBookToUri(spec: ExportableBookSpec, destinationUri: Uri) {
        viewModelScope.launch {
            val appCtx = getApplication<Application>()
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val outStream = appCtx.contentResolver.openOutputStream(destinationUri, "wt")
                        ?: appCtx.contentResolver.openOutputStream(destinationUri)
                        ?: error("Không thể mở vị trí lưu tệp đã chọn.")
                    outStream.use { out ->
                        spec.file.inputStream().use { input ->
                            input.copyTo(out, bufferSize = 32 * 1024)
                        }
                        out.flush()
                    }
                }
            }
            result.onSuccess {
                _statusMessage.value = "Đã xuất \"${spec.suggestedFileName}\" (${spec.extension.uppercase()}) thành công"
            }.onFailure { err ->
                _statusMessage.value = "Lỗi xuất sách: ${err.localizedMessage ?: "Không ghi được tệp"}"
            }
        }
    }

    // ==================== PHẦN 4: NHẬP & ĐÓNG GÓI SÁCH (Import EPUB, PDF, TXT, MOBI, AZW3, FB2, CBZ, CBR và lưu tệp) ====================
    // Streamlined Multi-Format Book Import Flow (.epub, .pdf, .txt, .mobi, .azw3, .fb2, .cbz, .cbr):
    // 1. Auto-classify picked files:
    //    - Comics (.cbz, .cbr) -> bypass cleaning & conversion, import straight into Image Reader
    //    - Text books -> concise 2-option dialog: "Quét làm sạch" | "Không quét"
    // 2. "Không quét":
    //    - All .epub -> import straight into Library immediately
    //    - Contains non-.epub -> 2-option dialog: "Giữ nguyên file đọc" | "Chuyển thành EPUB" (no cleaning)
    // 3. "Quét làm sạch":
    //    - Run existing 1-layer Unified Deep-Clean Engine -> "Xong" | "Lưu lại"
    // -------------------------------------------------------------------------

    fun onLibraryFilePicked(uri: Uri) {
        onLibraryFilesPicked(listOf(uri))
    }

    fun onLibraryFilesPicked(uris: List<Uri>) {
        if (_isImporting.value || uris.isEmpty()) return
        val appCtx = getApplication<Application>()
        val valid = uris.mapNotNull { uri ->
            FilePathResolver.inspectSourceFile(appCtx, uri)?.let { source ->
                PendingImportFile(uri = uri, source = source)
            }
        }
        if (valid.isEmpty()) {
            _statusMessage.value = "Hỗ trợ các định dạng: ${com.example.pipeline.InputFileType.SUPPORTED_EXTENSIONS_LABEL}."
            return
        }

        val comics = valid.filter { it.source.fileType.isComic }
        val textBooks = valid.filter { it.source.fileType.isTextBook }

        if (comics.isNotEmpty()) {
            importComicsDirectly(comics = comics, remainingTextBooks = textBooks)
        } else if (textBooks.isNotEmpty()) {
            _importFlowState.value = LibraryImportFlowState.TextBookScanChoice(items = textBooks)
        }
    }

    /**
     * Luồng "Nhập bộ sưu tập": chọn nhiều file EPUB -> hiện hộp thoại đặt tên bộ sưu tập.
     */
    fun onCollectionEpubFilesPicked(uris: List<Uri>) {
        if (_isImporting.value || uris.isEmpty()) return
        val appCtx = getApplication<Application>()
        val validEpubs = uris.mapNotNull { uri ->
            FilePathResolver.inspectSourceFile(appCtx, uri)
                ?.takeIf { it.fileType == com.example.pipeline.InputFileType.EPUB }
                ?.let { source -> PendingImportFile(uri = uri, source = source) }
        }
        if (validEpubs.isEmpty()) {
            _statusMessage.value = "Vui lòng chọn các tệp .epub để nhập bộ sưu tập."
            return
        }
        _importFlowState.value = LibraryImportFlowState.CollectionNamePrompt(items = validEpubs)
    }

    /**
     * Xác nhận tên bộ sưu tập: nạp toàn bộ file EPUB vào "Tất cả sách",
     * đồng thời tạo mới hoặc tự động gộp vào bộ sưu tập trùng tên đã có.
     */
    fun confirmImportCollectionWithName(rawCollectionName: String) {
        val state = _importFlowState.value as? LibraryImportFlowState.CollectionNamePrompt ?: return
        val cleanName = rawCollectionName.trim()
        if (cleanName.isEmpty() || state.items.isEmpty()) return

        val items = state.items
        _isImporting.value = true
        _importFlowState.value = LibraryImportFlowState.SavingAndImporting(
            title = "Đang nhập bộ sưu tập (${items.size} sách)…",
            statusDetail = items.first().source.displayName
        )

        importScanJob?.cancel()
        importScanJob = viewModelScope.launch {
            val appCtx = getApplication<Application>()
            val importedBookIds = ArrayList<String>(items.size)
            var lastError: String? = null

            for ((idx, item) in items.withIndex()) {
                _importFlowState.value = LibraryImportFlowState.SavingAndImporting(
                    title = "Đang nhập bộ sưu tập (${idx + 1}/${items.size})…",
                    statusDetail = item.source.displayName
                )
                val res = libraryManager.importOriginalTextBookFromUri(appCtx, item.uri, item.source)
                res.onSuccess { book ->
                    importedBookIds.add(book.id)
                }.onFailure { err ->
                    lastError = err.localizedMessage
                }
            }

            if (importedBookIds.isNotEmpty()) {
                val (_, createdNew) = withContext(Dispatchers.IO) {
                    libraryManager.getOrCreateCollectionAndAddBooks(
                        rawName = cleanName,
                        bookIds = importedBookIds
                    )
                }
                reloadLibraryIndexNow()
                _isImporting.value = false
                _importFlowState.value = LibraryImportFlowState.Idle
                _statusMessage.value = if (createdNew) {
                    "Đã nhập ${importedBookIds.size} sách và tạo bộ sưu tập \"$cleanName\""
                } else {
                    "Đã nhập ${importedBookIds.size} sách vào bộ sưu tập \"$cleanName\""
                }
            } else {
                reloadLibraryIndexNow()
                _isImporting.value = false
                _importFlowState.value = LibraryImportFlowState.Error(
                    message = lastError ?: "Không thể nhập các tệp EPUB đã chọn vào bộ sưu tập."
                )
            }
        }
    }

    private fun importComicsDirectly(
        comics: List<PendingImportFile>,
        remainingTextBooks: List<PendingImportFile>
    ) {
        _isImporting.value = true
        _importFlowState.value = LibraryImportFlowState.SavingAndImporting(
            title = if (comics.size == 1) "Đang nạp truyện tranh…" else "Đang nạp ${comics.size} truyện tranh…",
            statusDetail = comics.first().source.displayName
        )

        importScanJob?.cancel()
        importScanJob = viewModelScope.launch {
            val appCtx = getApplication<Application>()
            val importedComics = mutableListOf<LibraryBook>()
            var lastError: String? = null

            for ((idx, item) in comics.withIndex()) {
                _importFlowState.value = LibraryImportFlowState.SavingAndImporting(
                    title = if (comics.size == 1) {
                        "Đang nạp truyện tranh vào trình đọc ảnh…"
                    } else {
                        "Đang nạp truyện tranh (${idx + 1}/${comics.size})…"
                    },
                    statusDetail = item.source.displayName
                )
                val res = libraryManager.importComicFromUri(appCtx, item.uri, item.source)
                res.onSuccess { book ->
                    importedComics.add(book)
                }.onFailure { err ->
                    lastError = err.localizedMessage
                }
            }

            reloadLibraryIndexNow()
            _isImporting.value = false

            if (remainingTextBooks.isNotEmpty()) {
                if (importedComics.isNotEmpty()) {
                    _statusMessage.value = "Đã nạp thẳng ${importedComics.size} truyện tranh vào trình đọc ảnh."
                }
                _importFlowState.value = LibraryImportFlowState.TextBookScanChoice(
                    items = remainingTextBooks,
                    importedComicCount = importedComics.size
                )
            } else if (importedComics.isNotEmpty()) {
                _importFlowState.value = LibraryImportFlowState.Idle
                if (importedComics.size == 1) {
                    val onlyComic = importedComics.first()
                    _statusMessage.value = "Đã nạp truyện tranh \"${onlyComic.title}\" (${onlyComic.chapterCount} trang)"
                    _autoOpenBookEvent.value = onlyComic
                } else {
                    _statusMessage.value = "Đã nạp thẳng ${importedComics.size}/${comics.size} truyện tranh vào Thư viện"
                }
            } else {
                _importFlowState.value = LibraryImportFlowState.Error(
                    message = lastError ?: "Không thể nạp tệp truyện tranh đã chọn."
                )
            }
        }
    }

    /**
     * User selected "Quét làm sạch" on the concise TextBookScanChoice dialog.
     */
    fun chooseScanAndCleanTextBooks() {
        val state = _importFlowState.value as? LibraryImportFlowState.TextBookScanChoice ?: return
        startAutoScanForPickedFiles(state.items.map { it.uri to it.source })
    }

    /**
     * User selected "Không quét" on the concise TextBookScanChoice dialog:
     * - If all selected items are `.epub` -> import straight into Library immediately.
     * - If any item is non-`.epub` (`.pdf`, `.txt`, `.mobi`, `.azw3`, `.fb2`) ->
     *   show 2-button prompt: "Giữ nguyên file đọc" | "Chuyển thành EPUB".
     */
    fun chooseSkipScanTextBooks() {
        val state = _importFlowState.value as? LibraryImportFlowState.TextBookScanChoice ?: return
        val hasNonEpub = state.items.any { !it.source.fileType.isNativeEpub }
        if (!hasNonEpub) {
            importOriginalBooksToLibrary(state.items)
        } else {
            _importFlowState.value = LibraryImportFlowState.NonEpubFormatChoice(items = state.items)
        }
    }

    /**
     * User selected "Giữ nguyên file đọc" on NonEpubFormatChoice:
     * Preserves original format (native rendered pages for PDF, untouched text/format for TXT/MOBI/AZW3/FB2).
     */
    fun chooseKeepOriginalFormat() {
        val state = _importFlowState.value as? LibraryImportFlowState.NonEpubFormatChoice ?: return
        importOriginalBooksToLibrary(state.items)
    }

    /**
     * User selected "Chuyển thành EPUB" on NonEpubFormatChoice:
     * Converts non-EPUB file(s) to standard EPUB WITHOUT running any text-cleaning filters,
     * then imports into Library.
     */
    fun chooseConvertToStandardEpub() {
        val state = _importFlowState.value as? LibraryImportFlowState.NonEpubFormatChoice ?: return
        convertToStandardEpubAndImportToLibrary(state.items)
    }

    private fun importOriginalBooksToLibrary(items: List<PendingImportFile>) {
        if (items.isEmpty()) {
            dismissImportFlow()
            return
        }
        _isImporting.value = true
        _importFlowState.value = LibraryImportFlowState.SavingAndImporting(
            title = if (items.size == 1) "Đang nạp sách vào Thư viện…" else "Đang nạp ${items.size} cuốn sách…",
            statusDetail = items.first().source.displayName
        )

        importScanJob?.cancel()
        importScanJob = viewModelScope.launch {
            val appCtx = getApplication<Application>()
            var importedCount = 0
            var lastTitle = ""
            var lastError: String? = null

            for ((idx, item) in items.withIndex()) {
                _importFlowState.value = LibraryImportFlowState.SavingAndImporting(
                    title = if (items.size == 1) {
                        "Đang nạp file gốc vào Thư viện…"
                    } else {
                        "Đang nạp file gốc (${idx + 1}/${items.size})…"
                    },
                    statusDetail = item.source.displayName
                )
                val res = libraryManager.importOriginalTextBookFromUri(appCtx, item.uri, item.source)
                res.onSuccess { book ->
                    importedCount++
                    lastTitle = book.title
                }.onFailure { err ->
                    lastError = err.localizedMessage
                }
            }

            reloadLibraryIndexNow()
            _isImporting.value = false

            if (importedCount > 0) {
                _importFlowState.value = LibraryImportFlowState.Idle
                _statusMessage.value = if (items.size == 1) {
                    "Đã thêm \"$lastTitle\" vào Thư viện sách"
                } else {
                    "Đã thêm $importedCount/${items.size} cuốn sách vào Thư viện"
                }
            } else {
                _importFlowState.value = LibraryImportFlowState.Error(
                    message = lastError ?: "Không thể nhập tệp đã chọn vào Thư viện."
                )
            }
        }
    }

    private fun convertToStandardEpubAndImportToLibrary(items: List<PendingImportFile>) {
        if (items.isEmpty()) {
            dismissImportFlow()
            return
        }
        _isImporting.value = true
        _importFlowState.value = LibraryImportFlowState.ScanningInProgress(
            bookName = items.first().source.displayName,
            progressFraction = 0.08f,
            statusDetail = "Đang chuyển đổi sang EPUB tiêu chuẩn…",
            currentIndex = 0,
            totalCount = items.size,
            isFormatConversionOnly = true
        )

        importScanJob?.cancel()
        importScanJob = viewModelScope.launch {
            val appCtx = getApplication<Application>()
            var importedCount = 0
            var lastTitle = ""
            var lastError: String? = null

            try {
                for ((idx, item) in items.withIndex()) {
                    coroutineContext.ensureActive()
                    _importFlowState.value = LibraryImportFlowState.ScanningInProgress(
                        bookName = item.source.displayName,
                        progressFraction = 0.08f,
                        statusDetail = "Đang chuyển ${item.source.fileType.label} sang EPUB tiêu chuẩn…",
                        currentIndex = idx,
                        totalCount = items.size,
                        isFormatConversionOnly = true
                    )
                    val res = libraryManager.convertNonEpubToStandardEpubAndImport(
                        context = appCtx,
                        uri = item.uri,
                        source = item.source,
                        onProgress = { frac, msg ->
                            _importFlowState.value = LibraryImportFlowState.ScanningInProgress(
                                bookName = item.source.displayName,
                                progressFraction = frac.coerceIn(0.08f, 0.96f),
                                statusDetail = msg,
                                currentIndex = idx,
                                totalCount = items.size,
                                isFormatConversionOnly = true
                            )
                        }
                    )
                    res.onSuccess { book ->
                        importedCount++
                        lastTitle = book.title
                    }.onFailure { err ->
                        lastError = err.localizedMessage
                    }
                }
            } catch (_: CancellationException) {
                // User cancelled conversion
            } finally {
                reloadLibraryIndexNow()
                _isImporting.value = false

                if (importedCount > 0) {
                    _importFlowState.value = LibraryImportFlowState.Idle
                    _statusMessage.value = if (items.size == 1) {
                        "Đã chuyển sang EPUB & thêm \"$lastTitle\" vào Thư viện"
                    } else {
                        "Đã chuyển sang EPUB & thêm $importedCount/${items.size} cuốn sách vào Thư viện"
                    }
                } else {
                    _importFlowState.value = LibraryImportFlowState.Error(
                        message = lastError ?: "Không thể chuyển đổi tệp sang EPUB."
                    )
                }
            }
        }
    }

    private fun startAutoScanForPickedFiles(items: List<Pair<Uri, SourceFileInfo>>) {
        cleanupStagedSessions(activeStagedItems)
        activeStagedItems = emptyList()

        val total = items.size
        val appCtx = getApplication<Application>()
        val cleaningOptions = CleaningOptions()
        _isImporting.value = true

        importScanJob?.cancel()
        importScanJob = viewModelScope.launch {
            val stagedList = mutableListOf<StagedCleanBookItem>()
            var failedCount = 0
            var totalFixesAccum = 0
            var cancelled = false
            var lastErrorMessage: String? = null

            try {
                for ((idx, pair) in items.withIndex()) {
                    coroutineContext.ensureActive()
                    val (uri, source) = pair
                    _importFlowState.value = LibraryImportFlowState.ScanningInProgress(
                        bookName = source.displayName,
                        progressFraction = 0.04f,
                        statusDetail = "Đang khởi tạo bộ lọc làm sạch sâu…",
                        currentIndex = idx,
                        totalCount = total
                    )

                    var sessionDirToCleanupOnFailure: File? = null
                    try {
                        val pipeline = EpubCleanPipeline(appCtx)
                        val meta = withContext(Dispatchers.IO) {
                            runCatching {
                                EpubMetadataEditor.readMetadataFromSource(appCtx, source)
                            }.getOrNull()
                        }
                        coroutineContext.ensureActive()

                        val snap = pipeline.run(
                            source = source,
                            metadata = meta,
                            options = cleaningOptions,
                            onUpdate = { update ->
                                _importFlowState.value = LibraryImportFlowState.ScanningInProgress(
                                    bookName = source.displayName,
                                    progressFraction = update.progressFraction.coerceIn(0.05f, 0.90f),
                                    statusDetail = update.statusDetail.ifBlank { "Đang quét & làm sạch sâu…" },
                                    currentIndex = idx,
                                    totalCount = total
                                )
                            }
                        )
                        coroutineContext.ensureActive()

                        val workspace = snap.workspace
                        if (snap.phase != ProcessingPhase.COMPLETED || workspace == null) {
                            failedCount++
                            lastErrorMessage = snap.errorMessage ?: "Không thể quét tệp \"${source.displayName}\"."
                            continue
                        }
                        sessionDirToCleanupOnFailure = File(workspace.sessionDirPath)

                        _importFlowState.value = LibraryImportFlowState.ScanningInProgress(
                            bookName = source.displayName,
                            progressFraction = 0.95f,
                            statusDetail = "Đang đóng gói bản EPUB sạch…",
                            currentIndex = idx,
                            totalCount = total
                        )

                        val finalTempEpub = pipeline.rebuildEpubWithSelectedDiffs(
                            workspace = workspace,
                            diffs = snap.diffs,
                            regenerateToc = snap.regenerateToc
                        )
                        coroutineContext.ensureActive()

                        val bookFixes = snap.stats.junkLinksRemoved +
                            snap.stats.whitespaceFixes +
                            snap.diffs.count { it.accepted } +
                            snap.stats.mergedParagraphs +
                            snap.stats.headersFootersRemoved +
                            snap.stats.footnotesRemoved +
                            snap.stats.unicodeSanitized +
                            snap.stats.dialoguesFormatted
                        totalFixesAccum += bookFixes

                        val summary = if (bookFixes > 0) {
                            "Đã tự động làm sạch $bookFixes lỗi (khoảng trắng, âm tiết, chính tả, thư viện thay thế & rác)."
                        } else {
                            "Nội dung đã chuẩn sạch và sẵn sàng đưa vào Thư viện sách."
                        }

                        stagedList.add(
                            StagedCleanBookItem(
                                sourceUri = uri,
                                source = source,
                                workspace = workspace,
                                finalEpubPath = finalTempEpub.absolutePath,
                                totalFixes = bookFixes,
                                statsSummary = summary
                            )
                        )
                        sessionDirToCleanupOnFailure = null
                    } catch (ce: CancellationException) {
                        cancelled = true
                        if (sessionDirToCleanupOnFailure != null) {
                            runCatching { sessionDirToCleanupOnFailure.deleteRecursively() }
                        }
                        throw ce
                    } catch (e: Exception) {
                        failedCount++
                        lastErrorMessage = e.localizedMessage ?: "Quá trình quét tệp gặp lỗi."
                        if (sessionDirToCleanupOnFailure != null) {
                            runCatching { sessionDirToCleanupOnFailure.deleteRecursively() }
                        }
                    }
                }
            } catch (_: CancellationException) {
                cancelled = true
            } finally {
                _isImporting.value = false
                if (cancelled && total == 1) {
                    cleanupStagedSessions(stagedList)
                    activeStagedItems = emptyList()
                    _importFlowState.value = LibraryImportFlowState.Idle
                } else if (stagedList.isEmpty()) {
                    activeStagedItems = emptyList()
                    _importFlowState.value = if (cancelled) {
                        LibraryImportFlowState.Idle
                    } else {
                        LibraryImportFlowState.Error(
                            message = lastErrorMessage ?: "Không thể quét và làm sạch tệp đã chọn."
                        )
                    }
                } else if (total == 1) {
                    val single = stagedList.first()
                    activeStagedItems = stagedList
                    _importFlowState.value = LibraryImportFlowState.ScanCompletedChoice(stagedItem = single)
                } else {
                    activeStagedItems = stagedList
                    _importFlowState.value = LibraryImportFlowState.BatchCompletedChoice(
                        stagedItems = stagedList,
                        totalCount = total,
                        failedCount = failedCount,
                        totalFixes = totalFixesAccum,
                        wasCancelled = cancelled
                    )
                }
            }
        }
    }

    fun cancelActiveImportScan() {
        importScanJob?.cancel()
    }

    /**
     * Nút "Xong" trên hộp thoại hoàn tất quét:
     * Nhập trực tiếp tệp EPUB đã làm sạch vào Thư viện ứng dụng để đọc & nghe TTS ngay.
     */
    fun finishImportDirectlyToLibrary() {
        val itemsToImport = when (val state = _importFlowState.value) {
            is LibraryImportFlowState.ScanCompletedChoice -> listOf(state.stagedItem)
            is LibraryImportFlowState.BatchCompletedChoice -> state.stagedItems
            else -> activeStagedItems
        }
        if (itemsToImport.isEmpty()) {
            dismissImportFlow()
            return
        }

        _isImporting.value = true
        _importFlowState.value = LibraryImportFlowState.SavingAndImporting(
            title = "Đang thêm vào Thư viện sách…",
            statusDetail = if (itemsToImport.size == 1) {
                itemsToImport.first().workspace.bookTitle
            } else {
                "Đang nhập ${itemsToImport.size} cuốn sách đã làm sạch…"
            }
        )

        viewModelScope.launch {
            val appCtx = getApplication<Application>()
            var importedCount = 0
            var lastImportedTitle = ""
            var lastFailureMsg: String? = null

            for (item in itemsToImport) {
                val cleanedFile = File(item.finalEpubPath)
                val res = libraryManager.importCleanedEpubFromFile(
                    context = appCtx,
                    cleanedEpubFile = cleanedFile,
                    fallbackTitle = item.workspace.bookTitle
                )
                res.onSuccess { book ->
                    importedCount++
                    lastImportedTitle = book.title
                }.onFailure { err ->
                    lastFailureMsg = err.localizedMessage
                }
            }

            reloadLibraryIndexNow()
            cleanupStagedSessions(itemsToImport)
            activeStagedItems = emptyList()
            _isImporting.value = false

            if (importedCount > 0) {
                _importFlowState.value = LibraryImportFlowState.Idle
                _statusMessage.value = if (itemsToImport.size == 1) {
                    "Đã thêm \"$lastImportedTitle\" vào Thư viện sách"
                } else {
                    "Đã thêm $importedCount/${itemsToImport.size} cuốn sách sạch vào Thư viện"
                }
            } else {
                _importFlowState.value = LibraryImportFlowState.Error(
                    message = lastFailureMsg ?: "Không thể thêm sách đã làm sạch vào Thư viện."
                )
            }
        }
    }

    /**
     * Nút "Lưu lại" trên hộp thoại hoàn tất quét:
     * Mở hộp thoại chọn chế độ lưu ("Lưu in đè tệp cũ" | "Lưu mới").
     */
    fun openSaveModeDialog() {
        when (val state = _importFlowState.value) {
            is LibraryImportFlowState.ScanCompletedChoice -> {
                _importFlowState.value = LibraryImportFlowState.SaveModeSelection(state.stagedItem)
            }
            is LibraryImportFlowState.BatchCompletedChoice -> {
                _importFlowState.value = LibraryImportFlowState.BatchSaveModeSelection(
                    stagedItems = state.stagedItems,
                    totalCount = state.totalCount,
                    failedCount = state.failedCount,
                    totalFixes = state.totalFixes
                )
            }
            else -> Unit
        }
    }

    fun backToScanCompletedDialog() {
        when (val state = _importFlowState.value) {
            is LibraryImportFlowState.SaveModeSelection -> {
                _importFlowState.value = LibraryImportFlowState.ScanCompletedChoice(state.stagedItem)
            }
            is LibraryImportFlowState.BatchSaveModeSelection -> {
                _importFlowState.value = LibraryImportFlowState.BatchCompletedChoice(
                    stagedItems = state.stagedItems,
                    totalCount = state.totalCount,
                    failedCount = state.failedCount,
                    totalFixes = state.totalFixes,
                    wasCancelled = false
                )
            }
            else -> Unit
        }
    }

    /**
     * Nút "Lưu in đè tệp cũ":
     * Dùng SAF DocumentFile ghi đè trực tiếp tệp gốc trên bộ nhớ điện thoại, sau đó lập tức
     * nhập CHÍNH tệp/URI vừa ghi đè vào Thư viện ứng dụng để đảm bảo đồng bộ 100%.
     */
    fun overwriteOriginalAndImportToLibrary() {
        when (val state = _importFlowState.value) {
            is LibraryImportFlowState.SaveModeSelection -> {
                overwriteSingleAndImport(state.stagedItem)
            }
            is LibraryImportFlowState.BatchSaveModeSelection -> {
                overwriteBatchAndImport(state.stagedItems)
            }
            else -> Unit
        }
    }

    private fun overwriteSingleAndImport(item: StagedCleanBookItem) {
        _isImporting.value = true
        _importFlowState.value = LibraryImportFlowState.SavingAndImporting(
            title = "Đang lưu in đè tệp gốc…",
            statusDetail = item.source.displayName
        )

        viewModelScope.launch {
            val appCtx = getApplication<Application>()
            val saveRes = withContext(Dispatchers.IO) {
                FilePathResolver.overwriteOriginalViaDocumentFile(
                    context = appCtx,
                    tempEpubFile = File(item.finalEpubPath),
                    sourceUri = item.sourceUri,
                    source = item.source
                )
            }

            when (saveRes) {
                is SaveResult.Success -> {
                    _importFlowState.value = LibraryImportFlowState.SavingAndImporting(
                        title = "Đang đồng bộ vào Thư viện sách…",
                        statusDetail = saveRes.outputFileName
                    )
                    val importRes = importExactSavedResult(appCtx, saveRes, item.workspace.bookTitle)
                    reloadLibraryIndexNow()
                    cleanupStagedSessions(listOf(item))
                    activeStagedItems = emptyList()
                    _isImporting.value = false

                    importRes.onSuccess { book ->
                        _importFlowState.value = LibraryImportFlowState.Idle
                        _statusMessage.value = "Đã lưu in đè tệp gốc & thêm \"${book.title}\" vào Thư viện"
                    }.onFailure { err ->
                        _importFlowState.value = LibraryImportFlowState.Error(
                            message = err.localizedMessage ?: "Đã ghi đè tệp gốc nhưng không thể nhập vào Thư viện."
                        )
                    }
                }

                is SaveResult.Failure -> {
                    // Giữ nguyên bản sạch trong bộ nhớ tạm để người dùng bấm "Lưu mới" ngay mà không cần quét lại!
                    _isImporting.value = false
                    _importFlowState.value = LibraryImportFlowState.Error(
                        message = saveRes.message,
                        canFallbackToSaveNew = true,
                        suggestedSaveNewFileName = item.source.cleanCopyFileName,
                        isBatchFallback = false
                    )
                }
            }
        }
    }

    private fun overwriteBatchAndImport(items: List<StagedCleanBookItem>) {
        _isImporting.value = true
        _importFlowState.value = LibraryImportFlowState.SavingAndImporting(
            title = "Đang lưu in đè ${items.size} tệp gốc…",
            statusDetail = "Đang ghi đè & đồng bộ vào Thư viện sách…"
        )

        viewModelScope.launch {
            val appCtx = getApplication<Application>()
            var savedAndImported = 0
            val failedItems = mutableListOf<StagedCleanBookItem>()

            for ((idx, item) in items.withIndex()) {
                _importFlowState.value = LibraryImportFlowState.SavingAndImporting(
                    title = "Đang lưu in đè (${idx + 1}/${items.size})…",
                    statusDetail = item.source.displayName
                )
                val saveRes = withContext(Dispatchers.IO) {
                    FilePathResolver.overwriteOriginalViaDocumentFile(
                        context = appCtx,
                        tempEpubFile = File(item.finalEpubPath),
                        sourceUri = item.sourceUri,
                        source = item.source
                    )
                }
                if (saveRes is SaveResult.Success) {
                    val importRes = importExactSavedResult(appCtx, saveRes, item.workspace.bookTitle)
                    if (importRes.isSuccess) {
                        savedAndImported++
                        cleanupStagedSessions(listOf(item))
                    } else {
                        failedItems.add(item)
                    }
                } else {
                    failedItems.add(item)
                }
            }

            reloadLibraryIndexNow()
            _isImporting.value = false

            if (failedItems.isEmpty()) {
                activeStagedItems = emptyList()
                _importFlowState.value = LibraryImportFlowState.Idle
                _statusMessage.value = "Đã lưu in đè & đồng bộ $savedAndImported/${items.size} sách vào Thư viện"
            } else {
                activeStagedItems = failedItems
                _importFlowState.value = LibraryImportFlowState.Error(
                    message = "Đã lưu in đè $savedAndImported/${items.size} tệp. Còn ${failedItems.size} tệp chỉ đọc (hoặc PDF) không thể ghi đè tại chỗ — bấm \"Lưu mới\" để chọn thư mục lưu tiếp.",
                    canFallbackToSaveNew = true,
                    suggestedSaveNewFileName = failedItems.firstOrNull()?.source?.cleanCopyFileName,
                    isBatchFallback = failedItems.size > 1
                )
            }
        }
    }

    /**
     * Nút "Lưu mới" (1 sách) sau khi người dùng chọn vị trí lưu bằng SAF `CreateDocument`:
     * Lưu tệp EPUB sạch sang URI mới (giữ nguyên tệp gốc), rồi nhập CHÍNH tệp vừa tạo vào Thư viện.
     */
    fun saveNewToUriAndImportToLibrary(destinationUri: Uri) {
        val item = when (val state = _importFlowState.value) {
            is LibraryImportFlowState.SaveModeSelection -> state.stagedItem
            else -> activeStagedItems.firstOrNull()
        } ?: return

        _isImporting.value = true
        _importFlowState.value = LibraryImportFlowState.SavingAndImporting(
            title = "Đang lưu tệp EPUB mới…",
            statusDetail = item.source.cleanCopyFileName
        )

        viewModelScope.launch {
            val appCtx = getApplication<Application>()
            val saveRes = withContext(Dispatchers.IO) {
                FilePathResolver.saveCleanedEpubToCreatedUri(
                    context = appCtx,
                    tempEpubFile = File(item.finalEpubPath),
                    destinationUri = destinationUri,
                    fallbackFileName = item.source.cleanCopyFileName
                )
            }

            when (saveRes) {
                is SaveResult.Success -> {
                    _importFlowState.value = LibraryImportFlowState.SavingAndImporting(
                        title = "Đang đồng bộ vào Thư viện sách…",
                        statusDetail = saveRes.outputFileName
                    )
                    val importRes = libraryManager.importSavedEpubFromUri(
                        context = appCtx,
                        epubUri = destinationUri,
                        fallbackTitle = item.workspace.bookTitle
                    )
                    reloadLibraryIndexNow()
                    cleanupStagedSessions(listOf(item))
                    activeStagedItems = emptyList()
                    _isImporting.value = false

                    importRes.onSuccess { book ->
                        _importFlowState.value = LibraryImportFlowState.Idle
                        _statusMessage.value = "Đã lưu mới \"${saveRes.outputFileName}\" & thêm \"${book.title}\" vào Thư viện"
                    }.onFailure { err ->
                        _importFlowState.value = LibraryImportFlowState.Error(
                            message = err.localizedMessage ?: "Đã lưu tệp mới nhưng không thể đồng bộ vào Thư viện."
                        )
                    }
                }

                is SaveResult.Failure -> {
                    _isImporting.value = false
                    _importFlowState.value = LibraryImportFlowState.Error(
                        message = saveRes.message,
                        canFallbackToSaveNew = true,
                        suggestedSaveNewFileName = item.source.cleanCopyFileName,
                        isBatchFallback = false
                    )
                }
            }
        }
    }

    /**
     * Nút "Lưu mới" (nhiều sách) sau khi người dùng chọn thư mục đích bằng SAF `OpenDocumentTree`:
     * Lưu từng tệp EPUB sạch vào thư mục đó (giữ nguyên các tệp gốc) và lập tức nhập từng URI vừa lưu vào Thư viện.
     */
    fun saveBatchNewToTreeAndImport(treeUri: Uri) {
        val items = when (val state = _importFlowState.value) {
            is LibraryImportFlowState.BatchSaveModeSelection -> state.stagedItems
            else -> activeStagedItems
        }
        if (items.isEmpty()) return

        _isImporting.value = true
        _importFlowState.value = LibraryImportFlowState.SavingAndImporting(
            title = "Đang lưu mới ${items.size} tệp EPUB…",
            statusDetail = FilePathResolver.resolveTreeUriDisplayPath(treeUri)
        )

        viewModelScope.launch {
            val appCtx = getApplication<Application>()
            var successCount = 0
            var lastError: String? = null

            for ((idx, item) in items.withIndex()) {
                _importFlowState.value = LibraryImportFlowState.SavingAndImporting(
                    title = "Đang lưu & đồng bộ (${idx + 1}/${items.size})…",
                    statusDetail = item.source.cleanCopyFileName
                )
                val saveRes = withContext(Dispatchers.IO) {
                    FilePathResolver.saveCleanedEpubToTreeViaDocumentFile(
                        context = appCtx,
                        tempEpubFile = File(item.finalEpubPath),
                        treeUri = treeUri,
                        desiredFileName = item.source.cleanCopyFileName
                    )
                }
                if (saveRes is SaveResult.Success) {
                    val savedUri = Uri.parse(saveRes.savedUriString)
                    val importRes = libraryManager.importSavedEpubFromUri(
                        context = appCtx,
                        epubUri = savedUri,
                        fallbackTitle = item.workspace.bookTitle
                    )
                    if (importRes.isSuccess) {
                        successCount++
                    } else {
                        lastError = importRes.exceptionOrNull()?.localizedMessage
                    }
                } else if (saveRes is SaveResult.Failure) {
                    lastError = saveRes.message
                }
            }

            reloadLibraryIndexNow()
            cleanupStagedSessions(items)
            activeStagedItems = emptyList()
            _isImporting.value = false

            if (successCount > 0) {
                _importFlowState.value = LibraryImportFlowState.Idle
                _statusMessage.value = "Đã lưu mới & đồng bộ $successCount/${items.size} cuốn sách vào Thư viện"
            } else {
                _importFlowState.value = LibraryImportFlowState.Error(
                    message = lastError ?: "Không thể lưu các tệp EPUB mới vào thư mục đã chọn."
                )
            }
        }
    }

    private suspend fun importExactSavedResult(
        context: Application,
        saveRes: SaveResult.Success,
        fallbackTitle: String
    ): Result<LibraryBook> {
        val savedUri = runCatching { Uri.parse(saveRes.savedUriString) }.getOrNull()
        if (savedUri != null && savedUri.scheme.equals("content", ignoreCase = true)) {
            val uriImport = libraryManager.importSavedEpubFromUri(
                context = context,
                epubUri = savedUri,
                fallbackTitle = fallbackTitle
            )
            if (uriImport.isSuccess) return uriImport
        }
        val absPath = saveRes.savedAbsolutePath
        if (!absPath.isNullOrBlank()) {
            val absFile = File(absPath)
            if (absFile.exists() && absFile.length() > 0L) {
                return libraryManager.importCleanedEpubFromFile(
                    context = context,
                    cleanedEpubFile = absFile,
                    fallbackTitle = fallbackTitle
                )
            }
        }
        if (savedUri != null) {
            return libraryManager.importSavedEpubFromUri(
                context = context,
                epubUri = savedUri,
                fallbackTitle = fallbackTitle
            )
        }
        return Result.failure(IllegalStateException("Không thể đọc lại tệp EPUB vừa lưu."))
    }

    private suspend fun reloadLibraryIndexNow() {
        val (loadedBooks, loadedCollections, sizesMap) = withContext(Dispatchers.IO) {
            val (b, c) = libraryManager.loadLibraryIndex()
            val sizes = b.associate { it.id to libraryManager.getBookStorageSizeBytes(it) }
            Triple(b, c, sizes)
        }
        _books.value = loadedBooks
        _bookSizesBytes.value = sizesMap
        _collections.value = loadedCollections
    }

    private fun cleanupStagedSessions(items: List<StagedCleanBookItem>) {
        if (items.isEmpty()) return
        val dirs = items.map { File(it.workspace.sessionDirPath) }
        viewModelScope.launch(Dispatchers.IO) {
            for (dir in dirs) {
                runCatching { dir.deleteRecursively() }
            }
        }
    }

    fun dismissImportFlow() {
        importScanJob?.cancel()
        cleanupStagedSessions(activeStagedItems)
        activeStagedItems = emptyList()
        _isImporting.value = false
        _importFlowState.value = LibraryImportFlowState.Idle
    }

    // ==================== PHẦN 2: MÀN HÌNH ĐỌC SÁCH (Font chữ, nền vân giấy, chạm lật trang, hiệu ứng, phóng to ảnh) ====================
    // Book Reader Session & On-Demand Chapter Loading

    fun openBookForReading(book: LibraryBook, onReady: () -> Unit) {
        openBookForReading(
            book = book,
            waitForContentBeforeReady = false,
            onReady = onReady
        )
    }

    fun openBookForReading(
        book: LibraryBook,
        waitForContentBeforeReady: Boolean,
        onReady: () -> Unit,
        overridePosition: Triple<Int, Int, Int>? = null
    ) {
        if (!waitForContentBeforeReady) {
            _readerState.value = ActiveBookReaderState(
                book = book,
                isLoadingChapter = true
            )
            onReady()
        }
        viewModelScope.launch {
            val loaded = withContext(Dispatchers.IO) {
                val updated = libraryManager.markBookOpened(book.id)
                val freshBook = updated.firstOrNull { it.id == book.id } ?: book
                when {
                    freshBook.isComic -> {
                        val pages = libraryManager.loadComicPagePaths(freshBook.id)
                        val pageIdx = freshBook.lastChapterIndex.coerceIn(0, (pages.size - 1).coerceAtLeast(0))
                        BookOpenBundle(
                            updatedBooks = updated,
                            toc = emptyList(),
                            content = null,
                            comicPagePaths = pages,
                            nativePdfFilePath = null,
                            chapterIndex = pageIdx,
                            paragraphIndex = 0,
                            charOffset = 0,
                            verticalScrollOffsetPx = 0,
                            savedCharacterVoices = emptyMap(),
                            savedScannedCharacters = emptyList()
                        )
                    }
                    freshBook.isNativePdf -> {
                        val pdfFile = libraryManager.getNativePdfFile(freshBook.id)
                        val pageIdx = freshBook.lastChapterIndex.coerceIn(0, (freshBook.chapterCount - 1).coerceAtLeast(0))
                        BookOpenBundle(
                            updatedBooks = updated,
                            toc = emptyList(),
                            content = null,
                            comicPagePaths = emptyList(),
                            nativePdfFilePath = pdfFile?.absolutePath,
                            chapterIndex = pageIdx,
                            paragraphIndex = 0,
                            charOffset = 0,
                            verticalScrollOffsetPx = 0,
                            savedCharacterVoices = emptyMap(),
                            savedScannedCharacters = emptyList()
                        )
                    }
                    else -> {
                        val tocList = libraryManager.loadBookToc(freshBook.id)
                        val desiredChap = overridePosition?.first ?: freshBook.lastChapterIndex
                        val chapIdx = desiredChap.coerceIn(0, (tocList.size - 1).coerceAtLeast(0))
                        val chapContent = if (tocList.isNotEmpty()) {
                            libraryManager.loadChapterContent(freshBook.id, tocList[chapIdx])
                        } else {
                            null
                        }
                        val paras = chapContent?.paragraphs.orEmpty()
                        val desiredPara = overridePosition?.second ?: freshBook.lastParagraphIndex
                        val paraIdx = desiredPara.coerceIn(0, (paras.size - 1).coerceAtLeast(0))
                        val maxCharForPara = (paras.getOrNull(paraIdx)?.length ?: 0).coerceAtLeast(0)
                        val desiredChar = overridePosition?.third ?: freshBook.lastCharOffset
                        val safeChar = desiredChar.coerceIn(0, maxCharForPara)
                        val safeVerticalScroll = if (overridePosition != null) {
                            0
                        } else {
                            freshBook.lastVerticalScrollOffsetPx.coerceAtLeast(0)
                        }
                        val currentPrefs = _readerPrefs.value
                        val catalog = if (currentPrefs.ttsEngineType.isVieNeu) {
                            _vieNeuVoices.value.ifEmpty {
                                runCatching { VieNeuTurboVoiceRepository.loadVoiceCatalog(getApplication()) }
                                    .getOrDefault(emptyList())
                            }
                        } else {
                            emptyList()
                        }
                        val savedCasting = libraryManager.loadBookVoiceCastingConfig(
                            bookId = book.id,
                            activeEngine = currentPrefs.ttsEngineType,
                            vieNeuVoices = catalog,
                            globalMaleDefault = currentPrefs.defaultMaleVoiceId,
                            globalFemaleDefault = currentPrefs.defaultFemaleVoiceId
                        )
                        val savedCharVoices = if (!currentPrefs.ttsEngineType.isVieNeu) {
                            savedCasting.characterVoiceIds.mapValues { ReaderVoiceProfile.fromKey(it.value) }
                        } else {
                            emptyMap()
                        }
                        val savedScannedChars = libraryManager.loadScannedCharacters(book.id)
                        val cachedTrans = BookTranslationManager.loadCachedChapterTranslations(
                            context = getApplication(),
                            bookId = book.id,
                            chapterIndex = chapIdx,
                            paragraphs = paras
                        )
                        val cachedLang = BookTranslationManager.getCachedBookLanguage(
                            context = getApplication(),
                            bookId = book.id
                        )
                        val loadedBookmarks = libraryManager.loadBookBookmarks(book.id)
                        val loadedNotes = libraryManager.loadBookNotes(book.id)
                        val loadedIllustrations = libraryManager.extractBookIllustrations(book, tocList)
                        BookOpenBundle(
                            updatedBooks = updated,
                            toc = tocList,
                            content = chapContent,
                            comicPagePaths = emptyList(),
                            nativePdfFilePath = null,
                            chapterIndex = chapIdx,
                            paragraphIndex = paraIdx,
                            charOffset = safeChar,
                            verticalScrollOffsetPx = safeVerticalScroll,
                            savedVoiceCasting = savedCasting,
                            savedCharacterVoices = savedCharVoices,
                            savedScannedCharacters = savedScannedChars,
                            cachedTranslations = cachedTrans,
                            detectedLanguageName = cachedLang?.displayName,
                            bookmarks = loadedBookmarks,
                            notes = loadedNotes,
                            illustrations = loadedIllustrations
                        )
                    }
                }
            }
            translationJob?.cancel()
            characterScanJob?.cancel()
            _books.value = loaded.updatedBooks
            _readerState.value = ActiveBookReaderState(
                book = loaded.updatedBooks.firstOrNull { it.id == book.id } ?: book,
                toc = loaded.toc,
                currentChapterIndex = loaded.chapterIndex,
                currentChapterTitle = loaded.content?.title
                    ?: loaded.toc.getOrNull(loaded.chapterIndex)?.title
                    ?: book.title,
                paragraphs = loaded.content?.paragraphs ?: listOf("(Sách chưa có nội dung hiển thị.)"),
                comicPagePaths = loaded.comicPagePaths,
                nativePdfFilePath = loaded.nativePdfFilePath,
                targetParagraphIndex = loaded.paragraphIndex,
                targetCharOffset = loaded.charOffset,
                targetVerticalScrollOffsetPx = loaded.verticalScrollOffsetPx,
                chapterLoadNonce = System.nanoTime(),
                isLoadingChapter = false,
                autoContinueAudioOnChapterReady = false,
                isScanningCharacters = false,
                characterScanProgress = 0f,
                characterScanStatusText = "",
                scannedCharacters = loaded.savedScannedCharacters,
                showCharacterVoicePicker = false,
                voiceCastingConfig = loaded.savedVoiceCasting,
                characterVoiceAssignments = loaded.savedCharacterVoices,
                translatedParagraphs = loaded.cachedTranslations,
                translationStatus = ReaderTranslationStatus.Idle,
                detectedSourceLanguageName = loaded.detectedLanguageName,
                bookmarks = loaded.bookmarks,
                notes = loaded.notes,
                bookIllustrations = loaded.illustrations
            )
            if (_readerPrefs.value.translationMode.isActive &&
                !book.isComic &&
                !book.isNativePdf &&
                loaded.content?.paragraphs?.isNotEmpty() == true
            ) {
                val startP = loaded.paragraphIndex
                requestTranslationForRange(
                    priorityStart = startP,
                    priorityEnd = startP + 8,
                    prefetchEnd = startP + 24
                )
            }
            if (waitForContentBeforeReady) {
                onReady()
            }
        }
    }

    fun toggleBookmarkAt(chapterIndex: Int, chapterTitle: String, paragraphIndex: Int, excerpt: String) {
        val book = _readerState.value.book ?: return
        val currentList = _readerState.value.bookmarks
        val existing = currentList.firstOrNull {
            it.chapterIndex == chapterIndex && it.paragraphIndex == paragraphIndex
        }
        val updated = if (existing != null) {
            currentList.filterNot { it.id == existing.id }
        } else {
            val cleanExcerpt = excerpt.replace(Regex("\\s+"), " ").trim().take(160)
            val created = ReaderBookmarkItem(
                id = java.util.UUID.randomUUID().toString(),
                chapterIndex = chapterIndex,
                chapterTitle = chapterTitle.ifBlank { "Chương ${chapterIndex + 1}" },
                paragraphIndex = paragraphIndex,
                excerpt = cleanExcerpt.ifBlank { "Đoạn ${paragraphIndex + 1}" },
                createdAtMillis = System.currentTimeMillis()
            )
            listOf(created) + currentList
        }
        _readerState.update { it.copy(bookmarks = updated) }
        _statusMessage.value = if (existing != null) "Đã bỏ dấu trang" else "Đã lưu dấu trang"
        viewModelScope.launch(Dispatchers.IO) {
            libraryManager.saveBookBookmarks(book.id, updated)
        }
    }

    fun deleteBookmark(bookmarkId: String) {
        val book = _readerState.value.book ?: return
        val updated = _readerState.value.bookmarks.filterNot { it.id == bookmarkId }
        _readerState.update { it.copy(bookmarks = updated) }
        viewModelScope.launch(Dispatchers.IO) {
            libraryManager.saveBookBookmarks(book.id, updated)
        }
    }

    fun addNoteAt(
        chapterIndex: Int,
        chapterTitle: String,
        paragraphIndex: Int,
        excerpt: String,
        noteText: String
    ) {
        val book = _readerState.value.book ?: return
        val cleanNote = noteText.trim()
        if (cleanNote.isEmpty()) return
        val cleanExcerpt = excerpt.replace(Regex("\\s+"), " ").trim().take(180)
        val created = ReaderNoteItem(
            id = java.util.UUID.randomUUID().toString(),
            chapterIndex = chapterIndex,
            chapterTitle = chapterTitle.ifBlank { "Chương ${chapterIndex + 1}" },
            paragraphIndex = paragraphIndex,
            excerpt = cleanExcerpt,
            noteText = cleanNote,
            createdAtMillis = System.currentTimeMillis()
        )
        val updated = listOf(created) + _readerState.value.notes
        _readerState.update { it.copy(notes = updated) }
        _statusMessage.value = "Đã lưu ghi chú"
        viewModelScope.launch(Dispatchers.IO) {
            libraryManager.saveBookNotes(book.id, updated)
        }
    }

    fun deleteNote(noteId: String) {
        val book = _readerState.value.book ?: return
        val updated = _readerState.value.notes.filterNot { it.id == noteId }
        _readerState.update { it.copy(notes = updated) }
        viewModelScope.launch(Dispatchers.IO) {
            libraryManager.saveBookNotes(book.id, updated)
        }
    }

    fun openCurrentlyPlayingBook(onReady: () -> Unit) {
        val active = AudioPlaybackStateHolder.state.value
        val activeBookId = active.bookId ?: return
        val targetChap = active.chapterIndex.coerceAtLeast(0)
        val targetPara = active.paragraphIndex.coerceAtLeast(0)
        val targetChar = active.activeWordStartInParagraph.coerceAtLeast(0)

        // Đường tắt tức thì (0ms IO, không nháy loading, không khựng animation):
        // Nếu sách & chương đang phát đã nằm sẵn trong RAM của trình đọc, chỉ cần đồng bộ đoạn + đúng ký tự đang đọc
        // và mở màn hình đọc ngay lập tức.
        val currentState = _readerState.value
        if (currentState.book?.id == activeBookId &&
            currentState.currentChapterIndex == targetChap &&
            currentState.paragraphs.isNotEmpty() &&
            !currentState.isLoadingChapter
        ) {
            val clampedPara = targetPara.coerceIn(0, (currentState.paragraphs.size - 1).coerceAtLeast(0))
            val clampedChar = targetChar.coerceIn(0, (currentState.paragraphs.getOrNull(clampedPara)?.length ?: 0))
            if (currentState.targetParagraphIndex != clampedPara || currentState.targetCharOffset != clampedChar) {
                _readerState.update {
                    it.copy(
                        targetParagraphIndex = clampedPara,
                        targetCharOffset = clampedChar,
                        targetVerticalScrollOffsetPx = 0
                    )
                }
            }
            onReady()
            return
        }

        // Nếu chương đang phát đã sang chương mới trong lúc nghe nền, nạp xong dữ liệu trên IO trước
        // rồi mới kích hoạt hiệu ứng chuyển màn hình để tránh khựng vì đổi state giữa chừng animation.
        val existing = _books.value.firstOrNull { it.id == activeBookId }
        if (existing != null) {
            openBookForReading(
                book = existing,
                waitForContentBeforeReady = true,
                overridePosition = Triple(targetChap, targetPara, targetChar),
                onReady = onReady
            )
        } else {
            viewModelScope.launch {
                val found = withContext(Dispatchers.IO) {
                    libraryManager.loadLibraryIndex().first.firstOrNull { it.id == activeBookId }
                }
                if (found != null) {
                    openBookForReading(
                        book = found,
                        waitForContentBeforeReady = true,
                        overridePosition = Triple(targetChap, targetPara, targetChar),
                        onReady = onReady
                    )
                }
            }
        }
    }

    fun openBookById(bookId: String, onReady: () -> Unit) {
        val existing = _books.value.firstOrNull { it.id == bookId }
        if (existing != null) {
            openBookForReading(existing, onReady)
        } else {
            viewModelScope.launch {
                val (allBooks, allCollections) = withContext(Dispatchers.IO) {
                    libraryManager.loadLibraryIndex()
                }
                _books.value = allBooks
                _collections.value = allCollections
                val found = allBooks.firstOrNull { it.id == bookId }
                if (found != null) {
                    openBookForReading(found, onReady)
                }
            }
        }
    }

    fun selectChapter(
        chapterIndex: Int,
        startParagraphIndex: Int = 0,
        continueAudio: Boolean = false,
        startCharOffset: Int = 0
    ) {
        val current = _readerState.value
        val book = current.book ?: return
        val toc = current.toc
        if (toc.isEmpty()) return
        val safeIdx = chapterIndex.coerceIn(0, toc.lastIndex)

        _readerState.update {
            it.copy(
                currentChapterIndex = safeIdx,
                isLoadingChapter = true,
                autoContinueAudioOnChapterReady = continueAudio
            )
        }

        translationJob?.cancel()
        viewModelScope.launch {
            val (content, updatedBooks, cachedTrans) = withContext(Dispatchers.IO) {
                val loaded = libraryManager.loadChapterContent(book.id, toc[safeIdx])
                val safePara = startParagraphIndex.coerceIn(0, (loaded.paragraphs.size - 1).coerceAtLeast(0))
                val safeChar = startCharOffset.coerceIn(0, (loaded.paragraphs.getOrNull(safePara)?.length ?: 0))
                val updated = libraryManager.updateReadingProgress(
                    bookId = book.id,
                    chapterIndex = safeIdx,
                    paragraphIndex = safePara,
                    charOffset = safeChar,
                    verticalScrollOffsetPx = 0
                )
                val cached = BookTranslationManager.loadCachedChapterTranslations(
                    context = getApplication(),
                    bookId = book.id,
                    chapterIndex = safeIdx,
                    paragraphs = loaded.paragraphs
                )
                Triple(loaded, updated, cached)
            }
            _books.value = updatedBooks
            val safePara = startParagraphIndex.coerceIn(0, (content.paragraphs.size - 1).coerceAtLeast(0))
            val safeChar = startCharOffset.coerceIn(0, (content.paragraphs.getOrNull(safePara)?.length ?: 0))
            _readerState.update { state ->
                state.copy(
                    book = updatedBooks.firstOrNull { it.id == book.id } ?: state.book,
                    currentChapterIndex = safeIdx,
                    currentChapterTitle = content.title,
                    paragraphs = content.paragraphs,
                    targetParagraphIndex = safePara,
                    targetCharOffset = safeChar,
                    targetVerticalScrollOffsetPx = 0,
                    chapterLoadNonce = System.nanoTime(),
                    isLoadingChapter = false,
                    autoContinueAudioOnChapterReady = continueAudio,
                    translatedParagraphs = cachedTrans,
                    translationStatus = ReaderTranslationStatus.Idle
                )
            }
            if (_readerPrefs.value.translationMode.isActive && content.paragraphs.isNotEmpty()) {
                requestTranslationForRange(
                    priorityStart = safePara,
                    priorityEnd = safePara + 8,
                    prefetchEnd = safePara + 24
                )
            }
        }
    }

    fun consumeAutoContinueAudioFlag() {
        _readerState.update { it.copy(autoContinueAudioOnChapterReady = false) }
    }

    fun saveReadingProgress(
        chapterIndex: Int,
        paragraphIndex: Int,
        charOffset: Int = 0,
        verticalScrollOffsetPx: Int = 0
    ) {
        val book = _readerState.value.book ?: return
        viewModelScope.launch(Dispatchers.IO) {
            val updated = libraryManager.updateReadingProgress(
                bookId = book.id,
                chapterIndex = chapterIndex,
                paragraphIndex = paragraphIndex,
                charOffset = charOffset.coerceAtLeast(0),
                verticalScrollOffsetPx = verticalScrollOffsetPx.coerceAtLeast(0)
            )
            _books.value = updated
            val fresh = updated.firstOrNull { it.id == book.id }
            if (fresh != null) {
                _readerState.update { st ->
                    if (st.book?.id == book.id) st.copy(book = fresh) else st
                }
            }
        }
    }

    // -------------------------------------------------------------------------
    // Reader Appearance, Layout & Audio Controls
    // -------------------------------------------------------------------------

    fun setReaderFontSize(newSizeSp: Float) {
        val clamped = newSizeSp.roundToInt().toFloat().coerceIn(
            LibraryManager.MIN_FONT_SIZE_SP,
            LibraryManager.MAX_FONT_SIZE_SP
        )
        val updated = _readerPrefs.value.copy(fontSizeSp = clamped)
        _readerPrefs.value = updated
        libraryManager.saveReaderPreferences(updated)
    }

    fun adjustReaderFontSize(delta: Float) {
        setReaderFontSize(_readerPrefs.value.fontSizeSp + delta)
    }

    fun selectReaderPaperTheme(theme: ReaderPaperTheme) {
        val updated = _readerPrefs.value.copy(paperTheme = theme)
        _readerPrefs.value = updated
        libraryManager.saveReaderPreferences(updated)
    }

    fun selectScrollDirection(direction: ReaderScrollDirection) {
        val updated = _readerPrefs.value.copy(scrollDirection = direction)
        _readerPrefs.value = updated
        libraryManager.saveReaderPreferences(updated)
    }

    fun adjustPageMargin(deltaDp: Float) {
        val next = (_readerPrefs.value.pageMarginDp + deltaDp)
            .coerceIn(LibraryManager.MIN_PAGE_MARGIN_DP, LibraryManager.MAX_PAGE_MARGIN_DP)
        val updated = _readerPrefs.value.copy(pageMarginDp = next)
        _readerPrefs.value = updated
        libraryManager.saveReaderPreferences(updated)
    }

    fun setTopMarginDp(valueDp: Float) {
        val snapped = LibraryManager.snapFloatStep(
            value = valueDp,
            min = LibraryManager.MIN_TOP_MARGIN_DP,
            max = LibraryManager.MAX_TOP_MARGIN_DP,
            step = LibraryManager.STEP_TOP_MARGIN_DP
        )
        if (_readerPrefs.value.topMarginDp == snapped) return
        val updated = _readerPrefs.value.copy(topMarginDp = snapped)
        _readerPrefs.value = updated
        libraryManager.saveReaderPreferences(updated)
    }

    fun adjustTopMarginDp(deltaDp: Float) {
        setTopMarginDp(_readerPrefs.value.topMarginDp + deltaDp)
    }

    fun setBottomMarginDp(valueDp: Float) {
        val snapped = LibraryManager.snapFloatStep(
            value = valueDp,
            min = LibraryManager.MIN_BOTTOM_MARGIN_DP,
            max = LibraryManager.MAX_BOTTOM_MARGIN_DP,
            step = LibraryManager.STEP_BOTTOM_MARGIN_DP
        )
        if (_readerPrefs.value.bottomMarginDp == snapped) return
        val updated = _readerPrefs.value.copy(bottomMarginDp = snapped)
        _readerPrefs.value = updated
        libraryManager.saveReaderPreferences(updated)
    }

    fun adjustBottomMarginDp(deltaDp: Float) {
        setBottomMarginDp(_readerPrefs.value.bottomMarginDp + deltaDp)
    }

    fun setParagraphSpacingDp(valueDp: Float) {
        val snapped = LibraryManager.snapFloatStep(
            value = valueDp,
            min = LibraryManager.MIN_PARAGRAPH_SPACING_DP,
            max = LibraryManager.MAX_PARAGRAPH_SPACING_DP,
            step = LibraryManager.STEP_PARAGRAPH_SPACING_DP
        )
        if (_readerPrefs.value.paragraphSpacingDp == snapped) return
        val updated = _readerPrefs.value.copy(paragraphSpacingDp = snapped)
        _readerPrefs.value = updated
        libraryManager.saveReaderPreferences(updated)
    }

    fun adjustParagraphSpacingDp(deltaDp: Float) {
        setParagraphSpacingDp(_readerPrefs.value.paragraphSpacingDp + deltaDp)
    }

    fun adjustLineHeightMultiplier(delta: Float) {
        val raw = _readerPrefs.value.lineHeightMultiplier + delta
        val rounded = (raw * 10f).roundToInt() / 10f
        val next = rounded.coerceIn(
            LibraryManager.MIN_LINE_HEIGHT_MULT,
            LibraryManager.MAX_LINE_HEIGHT_MULT
        )
        val updated = _readerPrefs.value.copy(lineHeightMultiplier = next)
        _readerPrefs.value = updated
        libraryManager.saveReaderPreferences(updated)
    }

    fun adjustLetterSpacing(deltaSp: Float) {
        val raw = _readerPrefs.value.letterSpacingSp + deltaSp
        val rounded = (raw * 4f).roundToInt() / 4f
        val next = rounded.coerceIn(
            LibraryManager.MIN_LETTER_SPACING_SP,
            LibraryManager.MAX_LETTER_SPACING_SP
        )
        val updated = _readerPrefs.value.copy(letterSpacingSp = next)
        _readerPrefs.value = updated
        libraryManager.saveReaderPreferences(updated)
    }

    fun selectReaderFont(fontId: String) {
        val cleanId = fontId.ifBlank { LibraryManager.DEFAULT_FONT_ID }
        val updated = _readerPrefs.value.copy(fontId = cleanId)
        _readerPrefs.value = updated
        libraryManager.saveReaderPreferences(updated)
    }

    fun selectReaderFontWeight(weight: ReaderFontWeight) {
        val updated = _readerPrefs.value.copy(fontWeight = weight)
        _readerPrefs.value = updated
        libraryManager.saveReaderPreferences(updated)
    }

    fun importCustomFont(uri: Uri) {
        viewModelScope.launch {
            val result = libraryManager.importCustomFontFromUri(getApplication(), uri)
            result.onSuccess { imported ->
                val refreshed = withContext(Dispatchers.IO) {
                    libraryManager.loadCustomImportedFonts()
                }
                _customFonts.value = refreshed
                selectReaderFont(imported.id)
                _statusMessage.value = "Đã nhập font \"${imported.displayName}\""
            }.onFailure { err ->
                _statusMessage.value = err.message ?: "Không thể nhập tệp font này (.ttf / .otf)."
            }
        }
    }

    // -------------------------------------------------------------------------
    // Independent WDE Web Reader Display Settings (Separate from Main Book Reader)
    // -------------------------------------------------------------------------

    fun setWdeWebFontSize(newSizeSp: Float) {
        val clamped = newSizeSp.roundToInt().toFloat().coerceIn(
            LibraryManager.MIN_FONT_SIZE_SP,
            LibraryManager.MAX_FONT_SIZE_SP
        )
        val updated = _wdeWebReaderPrefs.value.copy(fontSizeSp = clamped)
        _wdeWebReaderPrefs.value = updated
        libraryManager.saveWdeWebReaderPreferences(updated)
    }

    fun adjustWdeWebFontSize(delta: Float) {
        setWdeWebFontSize(_wdeWebReaderPrefs.value.fontSizeSp + delta)
    }

    fun selectWdeWebFont(fontId: String) {
        val cleanId = fontId.ifBlank { LibraryManager.DEFAULT_FONT_ID }
        val updated = _wdeWebReaderPrefs.value.copy(fontId = cleanId)
        _wdeWebReaderPrefs.value = updated
        libraryManager.saveWdeWebReaderPreferences(updated)
    }

    fun selectWdeWebPaperTheme(theme: ReaderPaperTheme) {
        val updated = _wdeWebReaderPrefs.value.copy(paperTheme = theme)
        _wdeWebReaderPrefs.value = updated
        libraryManager.saveWdeWebReaderPreferences(updated)
    }

    fun selectWdeWebFontWeight(weight: ReaderFontWeight) {
        val updated = _wdeWebReaderPrefs.value.copy(fontWeight = weight)
        _wdeWebReaderPrefs.value = updated
        libraryManager.saveWdeWebReaderPreferences(updated)
    }

    fun setWdeWebJustifyText(enabled: Boolean) {
        val updated = _wdeWebReaderPrefs.value.copy(justifyText = enabled)
        _wdeWebReaderPrefs.value = updated
        libraryManager.saveWdeWebReaderPreferences(updated)
    }

    fun selectWdeWebScrollDirection(direction: ReaderScrollDirection) {
        val updated = _wdeWebReaderPrefs.value.copy(scrollDirection = direction)
        _wdeWebReaderPrefs.value = updated
        libraryManager.saveWdeWebReaderPreferences(updated)
    }

    fun selectWdeWebHorizontalPageEffect(effect: HorizontalPageEffect) {
        val updated = _wdeWebReaderPrefs.value.copy(horizontalPageEffect = effect)
        _wdeWebReaderPrefs.value = updated
        libraryManager.saveWdeWebReaderPreferences(updated)
    }

    fun setWdeWebPageTurnSpeed(speed: Float) {
        val clamped = LibraryManager.snapFloatStep(
            value = speed,
            step = 0.1f,
            min = LibraryManager.MIN_PAGE_TURN_SPEED,
            max = LibraryManager.MAX_PAGE_TURN_SPEED
        )
        val updated = _wdeWebReaderPrefs.value.copy(pageTurnSpeed = clamped)
        _wdeWebReaderPrefs.value = updated
        libraryManager.saveWdeWebReaderPreferences(updated)
    }

    fun resetWdeWebPageTurnSpeed() {
        val updated = _wdeWebReaderPrefs.value.copy(pageTurnSpeed = LibraryManager.DEFAULT_PAGE_TURN_SPEED)
        _wdeWebReaderPrefs.value = updated
        libraryManager.saveWdeWebReaderPreferences(updated)
    }

    fun adjustWdeWebPageMargin(deltaDp: Float) {
        val next = (_wdeWebReaderPrefs.value.pageMarginDp + deltaDp)
            .coerceIn(LibraryManager.MIN_PAGE_MARGIN_DP, LibraryManager.MAX_PAGE_MARGIN_DP)
        val updated = _wdeWebReaderPrefs.value.copy(pageMarginDp = next)
        _wdeWebReaderPrefs.value = updated
        libraryManager.saveWdeWebReaderPreferences(updated)
    }

    fun setWdeWebTopMarginDp(valueDp: Float) {
        val snapped = LibraryManager.snapFloatStep(
            value = valueDp,
            min = LibraryManager.MIN_TOP_MARGIN_DP,
            max = LibraryManager.MAX_TOP_MARGIN_DP,
            step = LibraryManager.STEP_TOP_MARGIN_DP
        )
        if (_wdeWebReaderPrefs.value.topMarginDp == snapped) return
        val updated = _wdeWebReaderPrefs.value.copy(topMarginDp = snapped)
        _wdeWebReaderPrefs.value = updated
        libraryManager.saveWdeWebReaderPreferences(updated)
    }

    fun adjustWdeWebTopMarginDp(deltaDp: Float) {
        setWdeWebTopMarginDp(_wdeWebReaderPrefs.value.topMarginDp + deltaDp)
    }

    fun setWdeWebBottomMarginDp(valueDp: Float) {
        val snapped = LibraryManager.snapFloatStep(
            value = valueDp,
            min = LibraryManager.MIN_BOTTOM_MARGIN_DP,
            max = LibraryManager.MAX_BOTTOM_MARGIN_DP,
            step = LibraryManager.STEP_BOTTOM_MARGIN_DP
        )
        if (_wdeWebReaderPrefs.value.bottomMarginDp == snapped) return
        val updated = _wdeWebReaderPrefs.value.copy(bottomMarginDp = snapped)
        _wdeWebReaderPrefs.value = updated
        libraryManager.saveWdeWebReaderPreferences(updated)
    }

    fun adjustWdeWebBottomMarginDp(deltaDp: Float) {
        setWdeWebBottomMarginDp(_wdeWebReaderPrefs.value.bottomMarginDp + deltaDp)
    }

    fun adjustWdeWebLineHeightMultiplier(delta: Float) {
        val raw = _wdeWebReaderPrefs.value.lineHeightMultiplier + delta
        val rounded = (raw * 10f).roundToInt() / 10f
        val next = rounded.coerceIn(
            LibraryManager.MIN_LINE_HEIGHT_MULT,
            LibraryManager.MAX_LINE_HEIGHT_MULT
        )
        val updated = _wdeWebReaderPrefs.value.copy(lineHeightMultiplier = next)
        _wdeWebReaderPrefs.value = updated
        libraryManager.saveWdeWebReaderPreferences(updated)
    }

    fun setWdeWebParagraphSpacingDp(valueDp: Float) {
        val snapped = LibraryManager.snapFloatStep(
            value = valueDp,
            min = LibraryManager.MIN_PARAGRAPH_SPACING_DP,
            max = LibraryManager.MAX_PARAGRAPH_SPACING_DP,
            step = LibraryManager.STEP_PARAGRAPH_SPACING_DP
        )
        if (_wdeWebReaderPrefs.value.paragraphSpacingDp == snapped) return
        val updated = _wdeWebReaderPrefs.value.copy(paragraphSpacingDp = snapped)
        _wdeWebReaderPrefs.value = updated
        libraryManager.saveWdeWebReaderPreferences(updated)
    }

    fun adjustWdeWebParagraphSpacingDp(deltaDp: Float) {
        setWdeWebParagraphSpacingDp(_wdeWebReaderPrefs.value.paragraphSpacingDp + deltaDp)
    }

    fun adjustWdeWebLetterSpacing(deltaSp: Float) {
        val raw = _wdeWebReaderPrefs.value.letterSpacingSp + deltaSp
        val rounded = (raw * 4f).roundToInt() / 4f
        val next = rounded.coerceIn(
            LibraryManager.MIN_LETTER_SPACING_SP,
            LibraryManager.MAX_LETTER_SPACING_SP
        )
        val updated = _wdeWebReaderPrefs.value.copy(letterSpacingSp = next)
        _wdeWebReaderPrefs.value = updated
        libraryManager.saveWdeWebReaderPreferences(updated)
    }

    fun importWdeCustomReaderBackground(uri: Uri, sourceContext: android.content.Context? = null) {
        viewModelScope.launch {
            val result = libraryManager.importCustomReaderBackgroundFromUri(
                context = sourceContext ?: getApplication(),
                uri = uri,
                targetFileName = LibraryManager.WDE_CUSTOM_READER_BG_FILE_NAME
            )
            result.onSuccess { (savedPath, updatedAt) ->
                com.example.ui.components.ReaderPaperTextureCache.clearCustomBackgroundCache()
                val updated = _wdeWebReaderPrefs.value.copy(
                    paperTheme = ReaderPaperTheme.CUSTOM_IMAGE,
                    customPaperBgPath = savedPath,
                    customPaperBgUpdatedAt = updatedAt
                )
                _wdeWebReaderPrefs.value = updated
                libraryManager.saveWdeWebReaderPreferences(updated)
                _statusMessage.value = "Đã áp dụng Ảnh nền đọc web WDE"
            }.onFailure { err ->
                _statusMessage.value = err.message ?: "Không thể nhập ảnh nền đọc web."
            }
        }
    }

    fun clearWdeCustomReaderBackground() {
        val current = _wdeWebReaderPrefs.value
        val oldPath = current.customPaperBgPath
        com.example.ui.components.ReaderPaperTextureCache.clearCustomBackgroundCache()
        viewModelScope.launch(Dispatchers.IO) {
            libraryManager.deleteWdeCustomReaderBackgroundFile(oldPath)
        }
        val nextTheme = if (current.paperTheme == ReaderPaperTheme.CUSTOM_IMAGE) {
            ReaderPaperTheme.CLASSIC_SAMPLE
        } else {
            current.paperTheme
        }
        val updated = current.copy(
            paperTheme = nextTheme,
            customPaperBgPath = null,
            customPaperBgUpdatedAt = 0L
        )
        _wdeWebReaderPrefs.value = updated
        libraryManager.saveWdeWebReaderPreferences(updated)
        _statusMessage.value = "Đã xóa ảnh nền đọc web WDE"
    }

    fun setWdeCustomPaperBgOverlayAlpha(alpha: Float) {
        val snapped = ((alpha.coerceIn(
            LibraryManager.MIN_CUSTOM_BG_OVERLAY_ALPHA,
            LibraryManager.MAX_CUSTOM_BG_OVERLAY_ALPHA
        ) * 100f).roundToInt() / 100f)
        if (_wdeWebReaderPrefs.value.customPaperBgOverlayAlpha == snapped) return
        val updated = _wdeWebReaderPrefs.value.copy(customPaperBgOverlayAlpha = snapped)
        _wdeWebReaderPrefs.value = updated
        libraryManager.saveWdeWebReaderPreferences(updated)
    }

    fun setWdeCustomPaperBgOverlayDark(isDarkOverlay: Boolean) {
        if (_wdeWebReaderPrefs.value.customPaperBgOverlayDark == isDarkOverlay) return
        val updated = _wdeWebReaderPrefs.value.copy(customPaperBgOverlayDark = isDarkOverlay)
        _wdeWebReaderPrefs.value = updated
        libraryManager.saveWdeWebReaderPreferences(updated)
    }

    fun deleteCustomFont(fontId: String) {
        viewModelScope.launch(Dispatchers.IO) {
            val targetPath = _customFonts.value.firstOrNull { it.id == fontId }?.filePath
            val remaining = libraryManager.deleteCustomImportedFont(fontId)
            if (targetPath != null) {
                ReaderFontRegistry.evictCachedFont(targetPath)
            }
            _customFonts.value = remaining
            if (_readerPrefs.value.fontId == fontId) {
                val updated = _readerPrefs.value.copy(fontId = LibraryManager.DEFAULT_FONT_ID)
                _readerPrefs.value = updated
                libraryManager.saveReaderPreferences(updated)
            }
            if (_wdeWebReaderPrefs.value.fontId == fontId) {
                val updatedWde = _wdeWebReaderPrefs.value.copy(fontId = LibraryManager.DEFAULT_FONT_ID)
                _wdeWebReaderPrefs.value = updatedWde
                libraryManager.saveWdeWebReaderPreferences(updatedWde)
            }
        }
    }

    fun importCustomReaderBackground(uri: Uri, sourceContext: android.content.Context? = null) {
        viewModelScope.launch {
            val result = libraryManager.importCustomReaderBackgroundFromUri(sourceContext ?: getApplication(), uri)
            result.onSuccess { (savedPath, updatedAt) ->
                com.example.ui.components.ReaderPaperTextureCache.clearCustomBackgroundCache()
                val updated = _readerPrefs.value.copy(
                    paperTheme = ReaderPaperTheme.CUSTOM_IMAGE,
                    customPaperBgPath = savedPath,
                    customPaperBgUpdatedAt = updatedAt
                )
                _readerPrefs.value = updated
                libraryManager.saveReaderPreferences(updated)
                _statusMessage.value = "Đã áp dụng Ảnh nền tùy chỉnh"
            }.onFailure { err ->
                _statusMessage.value = err.message ?: "Không thể nhập ảnh nền đọc sách."
            }
        }
    }

    fun clearCustomReaderBackground() {
        val current = _readerPrefs.value
        val oldPath = current.customPaperBgPath
        com.example.ui.components.ReaderPaperTextureCache.clearCustomBackgroundCache()
        viewModelScope.launch(Dispatchers.IO) {
            libraryManager.deleteCustomReaderBackgroundFile(oldPath)
        }
        val nextTheme = if (current.paperTheme == ReaderPaperTheme.CUSTOM_IMAGE) {
            ReaderPaperTheme.CLASSIC_SAMPLE
        } else {
            current.paperTheme
        }
        val updated = current.copy(
            paperTheme = nextTheme,
            customPaperBgPath = null,
            customPaperBgUpdatedAt = 0L
        )
        _readerPrefs.value = updated
        libraryManager.saveReaderPreferences(updated)
        _statusMessage.value = "Đã xóa ảnh nền tùy chỉnh"
    }

    fun setCustomPaperBgOverlayAlpha(alpha: Float) {
        val snapped = ((alpha.coerceIn(
            LibraryManager.MIN_CUSTOM_BG_OVERLAY_ALPHA,
            LibraryManager.MAX_CUSTOM_BG_OVERLAY_ALPHA
        ) * 100f).roundToInt() / 100f)
        if (_readerPrefs.value.customPaperBgOverlayAlpha == snapped) return
        val updated = _readerPrefs.value.copy(customPaperBgOverlayAlpha = snapped)
        _readerPrefs.value = updated
        libraryManager.saveReaderPreferences(updated)
    }

    fun setCustomPaperBgOverlayDark(isDarkOverlay: Boolean) {
        if (_readerPrefs.value.customPaperBgOverlayDark == isDarkOverlay) return
        val updated = _readerPrefs.value.copy(customPaperBgOverlayDark = isDarkOverlay)
        _readerPrefs.value = updated
        libraryManager.saveReaderPreferences(updated)
    }

    fun selectHorizontalPageEffect(effect: HorizontalPageEffect) {
        val updated = _readerPrefs.value.copy(horizontalPageEffect = effect)
        _readerPrefs.value = updated
        libraryManager.saveReaderPreferences(updated)
    }

    fun setPageTurnSpeed(speed: Float) {
        val clamped = LibraryManager.snapFloatStep(
            value = speed,
            step = 0.1f,
            min = LibraryManager.MIN_PAGE_TURN_SPEED,
            max = LibraryManager.MAX_PAGE_TURN_SPEED
        )
        val updated = _readerPrefs.value.copy(pageTurnSpeed = clamped)
        _readerPrefs.value = updated
        libraryManager.saveReaderPreferences(updated)
    }

    fun resetPageTurnSpeed() {
        val updated = _readerPrefs.value.copy(pageTurnSpeed = LibraryManager.DEFAULT_PAGE_TURN_SPEED)
        _readerPrefs.value = updated
        libraryManager.saveReaderPreferences(updated)
    }

    // ==================== PHẦN 6: DỊCH THUẬT TẠI CHỖ (ML Kit dịch đè, dịch song ngữ & bộ nhớ đệm) ====================

    fun selectTranslationMode(mode: ReaderTranslationMode) {
        val previous = _readerPrefs.value.translationMode
        if (previous == mode) return
        val updated = _readerPrefs.value.copy(translationMode = mode)
        _readerPrefs.value = updated
        libraryManager.saveReaderPreferences(updated)
        // Đồng bộ tức thì với dịch vụ đọc sách (VieNeu-TTS / TTS hệ thống) để đổi nguồn văn bản tại đúng đoạn đang đọc
        BookAudioPlaybackService.syncSettings(getApplication())

        if (!mode.isActive) {
            translationJob?.cancel()
            _readerState.update { it.copy(translationStatus = ReaderTranslationStatus.Idle) }
            return
        }

        val state = _readerState.value
        val book = state.book ?: return
        if (book.isComic || book.isNativePdf || state.paragraphs.isEmpty()) return

        viewModelScope.launch {
            val cached = withContext(Dispatchers.IO) {
                BookTranslationManager.loadCachedChapterTranslations(
                    context = getApplication(),
                    bookId = book.id,
                    chapterIndex = state.currentChapterIndex,
                    paragraphs = state.paragraphs
                )
            }
            if (cached.isNotEmpty()) {
                _readerState.update { s ->
                    if (s.book?.id == book.id && s.currentChapterIndex == state.currentChapterIndex) {
                        s.copy(translatedParagraphs = s.translatedParagraphs + cached)
                    } else {
                        s
                    }
                }
            }
            requestTranslationForRange(
                priorityStart = lastTranslatePriorityRange.first,
                priorityEnd = lastTranslatePriorityRange.last,
                prefetchEnd = lastTranslatePrefetchEnd
            )
        }
    }

    fun requestTranslationForRange(
        priorityStart: Int,
        priorityEnd: Int,
        prefetchEnd: Int
    ) {
        val state = _readerState.value
        val book = state.book ?: return
        if (book.isComic || book.isNativePdf || state.isLoadingChapter || state.paragraphs.isEmpty()) return

        val maxIdx = state.paragraphs.lastIndex
        val pStart = priorityStart.coerceIn(0, maxIdx)
        val pEnd = priorityEnd.coerceIn(pStart, maxIdx)
        val preEnd = prefetchEnd.coerceIn(pEnd, maxIdx)
        lastTranslatePriorityRange = pStart..pEnd
        lastTranslatePrefetchEnd = preEnd

        if (!_readerPrefs.value.translationMode.isActive) return

        val targetBookId = book.id
        val targetChapterIndex = state.currentChapterIndex
        val chapterParagraphs = state.paragraphs

        translationJob?.cancel()
        translationJob = viewModelScope.launch {
            BookTranslationManager.translateWindowPrioritized(
                context = getApplication(),
                bookId = targetBookId,
                chapterIndex = targetChapterIndex,
                paragraphs = chapterParagraphs,
                priorityRange = pStart..pEnd,
                prefetchRange = pStart..preEnd,
                onStatusChanged = { status ->
                    _readerState.update { current ->
                        if (current.book?.id == targetBookId && current.currentChapterIndex == targetChapterIndex) {
                            val langName = when (status) {
                                is ReaderTranslationStatus.DownloadingModel -> status.sourceLanguageName
                                is ReaderTranslationStatus.Translating -> status.sourceLanguageName
                                is ReaderTranslationStatus.Ready -> status.sourceLanguageName
                                is ReaderTranslationStatus.AlreadyVietnamese -> "Tiếng Việt"
                                else -> current.detectedSourceLanguageName
                            }
                            current.copy(
                                translationStatus = status,
                                detectedSourceLanguageName = langName
                            )
                        } else {
                            current
                        }
                    }
                },
                onParagraphTranslated = { idx, translated ->
                    _readerState.update { current ->
                        if (current.book?.id == targetBookId && current.currentChapterIndex == targetChapterIndex) {
                            current.copy(
                                translatedParagraphs = current.translatedParagraphs + (idx to translated)
                            )
                        } else {
                            current
                        }
                    }
                }
            )
        }
    }

    fun retryTranslation() {
        if (!_readerPrefs.value.translationMode.isActive) return
        requestTranslationForRange(
            priorityStart = lastTranslatePriorityRange.first,
            priorityEnd = lastTranslatePriorityRange.last,
            prefetchEnd = lastTranslatePrefetchEnd
        )
    }

    // ==================== PHẦN 5: GIỌNG ĐỌC OFFLINE VIENEU-TTS (Engine ONNX, bảng âm vị G2P, trình phát & highlight) ====================

    fun refreshVieNeuAssetsAndStatus() {
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                val app = getApplication<Application>()
                VieNeuTurboModelManager.refreshStatus(app)
                _vieNeuVoices.value = VieNeuTurboVoiceRepository.loadVoiceCatalog(app)
                com.example.audio.vieneu.PronunciationDictionaryManager.reloadFromDisk(app)
            }
        }
    }

    fun cycleSpeechRate() {
        val nextRate = LibraryManager.nextSpeechRate(_readerPrefs.value.speechRate)
        val updated = _readerPrefs.value.copy(speechRate = nextRate)
        _readerPrefs.value = updated
        libraryManager.saveReaderPreferences(updated)
        BookAudioPlaybackService.syncSettings(getApplication())
    }

    fun selectSpeechRate(rate: Float) {
        val snapped = LibraryManager.snapFloatStep(
            value = rate,
            step = LibraryManager.STEP_SPEECH_RATE,
            min = LibraryManager.MIN_ADVANCED_RATE,
            max = LibraryManager.MAX_ADVANCED_RATE
        )
        val current = _readerPrefs.value
        val updated = current.copy(
            speechRate = snapped,
            customSpeechRate = if (current.advancedCustomEnabled) snapped else current.customSpeechRate
        )
        _readerPrefs.value = updated
        libraryManager.saveReaderPreferences(updated)
        BookAudioPlaybackService.syncSettings(getApplication())
    }

    fun cycleVoiceProfile() {
        if (_readerPrefs.value.ttsEngineType.isVieNeu) {
            cycleVieNeuVoice()
        } else {
            val nextVoice: ReaderVoiceProfile = _readerPrefs.value.voiceProfile.next()
            selectNarratorVoice(nextVoice)
        }
    }

    fun cycleVieNeuVoice() {
        val catalog = _vieNeuVoices.value
        if (catalog.isEmpty()) return
        val current = _readerPrefs.value.activeVieNeuVoiceName
        val idx = catalog.indexOfFirst { it.name == current }
        val nextName = catalog[(idx + 1).coerceAtLeast(0) % catalog.size].name
        selectVieNeuVoice(nextName)
    }

    fun selectVieNeuVoice(voiceName: String) {
        val clean = voiceName.trim().ifBlank { LibraryManager.DEFAULT_VIENEU_TURBO_VOICE_NAME }
        BookAudioPlaybackService.stopPreview(getApplication())
        val updated = _readerPrefs.value.copy(vieNeuTurboVoiceName = clean)
        _readerPrefs.value = updated
        libraryManager.saveReaderPreferences(updated)
        BookAudioPlaybackService.syncSettings(getApplication())
    }

    fun selectVieNeuSteps(steps: Int) {
        val clamped = steps.coerceIn(LibraryManager.MIN_VIENEU_STEPS, LibraryManager.MAX_VIENEU_STEPS)
        val updated = _readerPrefs.value.copy(vieNeuSteps = clamped)
        _readerPrefs.value = updated
        libraryManager.saveReaderPreferences(updated)
        BookAudioPlaybackService.syncSettings(getApplication())
    }

    fun selectVieNeuCfg(cfg: Float) {
        val clamped = cfg.coerceIn(LibraryManager.MIN_VIENEU_CFG, LibraryManager.MAX_VIENEU_CFG)
        val updated = _readerPrefs.value.copy(vieNeuCfg = clamped)
        _readerPrefs.value = updated
        libraryManager.saveReaderPreferences(updated)
        BookAudioPlaybackService.syncSettings(getApplication())
    }

    fun setVieNeuClarityBoost(enabled: Boolean) {
        val updated = _readerPrefs.value.copy(vieNeuClarityBoost = enabled)
        _readerPrefs.value = updated
        libraryManager.saveReaderPreferences(updated)
        BookAudioPlaybackService.syncSettings(getApplication())
    }

    fun downloadVieNeuModels() {
        VieNeuTurboModelManager.startDownload(getApplication())
    }

    fun cancelVieNeuDownload() {
        VieNeuTurboModelManager.cancelDownload(getApplication())
    }

    fun deleteVieNeuModels() {
        val app = getApplication<Application>()
        voiceCloneJob?.cancel()
        voiceCloneJob = null
        BookAudioPlaybackService.releaseVieNeuEngine(app)
        VieNeuTurboModelManager.deleteModels(app)
        _statusMessage.value = "Đã xóa các tệp mô hình VieNeu v3 Turbo (48 kHz) để giải phóng bộ nhớ"
    }

    fun onImportVieNeuCloneAudio(uri: Uri) {
        val app = getApplication<Application>()
        voiceCloneJob?.cancel()
        voiceCloneJob = null
        BookAudioPlaybackService.stopPreview(app)
        VieNeuTurboVoiceRepository.clearDraftVoice()

        val displayName = VieNeuAudioDecoder.queryDisplayName(app, uri)
        val suggestedVoiceName = displayName
            .substringBeforeLast('.')
            .replace('_', ' ')
            .replace('-', ' ')
            .trim()
            .take(32)
            .ifBlank { "Giọng tự tạo" }

        val prevState = _vieNeuCloneState.value
        val resolvedVoiceName = prevState.customVoiceName.trim().ifBlank { suggestedVoiceName }
        _vieNeuCloneState.value = VieNeuCloneUiState(
            importedUri = uri,
            importedFileName = displayName,
            customVoiceName = resolvedVoiceName,
            customVoiceDescription = prevState.customVoiceDescription,
            cloneSteps = 12,
            cloneDenoiseEnabled = true,
            isCloning = false,
            cloneProgress = 0f,
            cloneStatusText = null,
            draftReady = false,
            draftDurationSec = 0f,
            draftSteps = 12,
            draftDenoised = true,
            draftDenoiseSummary = null,
            errorMessage = null
        )
    }

    fun onSelectVieNeuCloneSteps(steps: Int) {
        val current = _vieNeuCloneState.value
        if (!current.isTuningUnlocked) return
        val normalized = when {
            steps <= 8 -> 8
            steps <= 12 -> 12
            else -> 16
        }
        _vieNeuCloneState.update { it.copy(cloneSteps = normalized) }
    }

    fun onToggleVieNeuCloneDenoise(enabled: Boolean) {
        val current = _vieNeuCloneState.value
        if (!current.isTuningUnlocked) return
        _vieNeuCloneState.update { it.copy(cloneDenoiseEnabled = enabled) }
    }

    fun onUpdateVieNeuCloneVoiceName(name: String) {
        val clipped = name.take(36)
        _vieNeuCloneState.update { it.copy(customVoiceName = clipped) }
        val existingTurboDraft = VieNeuTurboVoiceRepository.getDraftVoice()
        if (existingTurboDraft != null) {
            val updatedName = clipped.trim().ifBlank { existingTurboDraft.meta.name }
            VieNeuTurboVoiceRepository.setDraftVoice(
                existingTurboDraft.copy(meta = existingTurboDraft.meta.copy(name = updatedName))
            )
        }
    }

    fun onUpdateVieNeuCloneVoiceDescription(description: String) {
        val clipped = description.take(120)
        _vieNeuCloneState.update { it.copy(customVoiceDescription = clipped) }
        val existingTurboDraft = VieNeuTurboVoiceRepository.getDraftVoice()
        if (existingTurboDraft != null) {
            VieNeuTurboVoiceRepository.setDraftVoice(
                existingTurboDraft.copy(meta = existingTurboDraft.meta.copy(description = clipped.trim()))
            )
        }
    }

    fun createClonedVieNeuVoice() {
        val current = _vieNeuCloneState.value
        val uri = current.importedUri ?: run {
            _vieNeuCloneState.update {
                it.copy(errorMessage = "Vui lòng bấm Import để chọn tệp âm thanh mẫu trước.")
            }
            return
        }
        if (current.isCloning) return

        val chosenDenoise = current.cloneDenoiseEnabled
        val app = getApplication<Application>()
        BookAudioPlaybackService.stopPreview(app)
        VieNeuTurboVoiceRepository.clearDraftVoice()

        voiceCloneJob?.cancel()
        voiceCloneJob = viewModelScope.launch(Dispatchers.IO) {
            _vieNeuCloneState.update {
                it.copy(
                    isCloning = true,
                    draftReady = false,
                    cloneProgress = 0.03f,
                    cloneStatusText = "Đang chuẩn bị tạo giọng nhân bản Turbo 48 kHz...",
                    errorMessage = null
                )
            }
            try {
                val draft = VieNeuVoiceCloner.cloneTurboFromUri(
                    context = app,
                    audioUri = uri,
                    voiceName = _vieNeuCloneState.value.customVoiceName,
                    enableNoiseReduction = chosenDenoise
                ) { statusText, progress ->
                    _vieNeuCloneState.update {
                        it.copy(
                            cloneStatusText = statusText,
                            cloneProgress = progress.coerceIn(0f, 1f)
                        )
                    }
                }
                ensureActive()
                VieNeuTurboVoiceRepository.setDraftVoice(draft.voiceData)
                val secLabel = String.format(java.util.Locale.US, "%.1f", draft.durationSec)
                _vieNeuCloneState.update {
                    it.copy(
                        isCloning = false,
                        draftReady = true,
                        draftDurationSec = draft.durationSec,
                        draftSteps = current.cloneSteps,
                        draftDenoised = draft.denoised,
                        draftDenoiseSummary = draft.denoiseSummary,
                        cloneProgress = 1f,
                        cloneStatusText = "Đã tạo xong giọng Turbo 48 kHz (${draft.denoiseSummary} • ${secLabel}s). Bấm Nghe thử hoặc Lưu!",
                        errorMessage = null
                    )
                }
            } catch (_: CancellationException) {
                _vieNeuCloneState.update {
                    it.copy(isCloning = false, cloneStatusText = null, cloneProgress = 0f)
                }
            } catch (e: Exception) {
                val friendly = when {
                    e.message?.contains("Unable to resolve host", ignoreCase = true) == true ->
                        "Cần kết nối mạng lần đầu để tải encoder nhân bản giọng Turbo (speaker_encoder & MOSS encoder) từ HuggingFace."
                    e.message?.contains("timeout", ignoreCase = true) == true ->
                        "Quá thời gian tải bộ encoder nhân bản giọng. Vui lòng bấm Tạo lại."
                    else -> e.message ?: "Không thể tạo giọng từ tệp âm thanh này."
                }
                _vieNeuCloneState.update {
                    it.copy(
                        isCloning = false,
                        draftReady = false,
                        cloneProgress = 0f,
                        cloneStatusText = null,
                        errorMessage = friendly
                    )
                }
            }
        }
    }

    fun saveClonedVieNeuVoice() {
        val state = _vieNeuCloneState.value
        val app = getApplication<Application>()
        val draft = VieNeuTurboVoiceRepository.getDraftVoice()
        if (!state.draftReady || draft == null) {
            _statusMessage.value = "Hãy bấm Tạo giọng trước khi lưu"
            return
        }
        BookAudioPlaybackService.stopPreview(app)
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                val savedMeta = VieNeuTurboVoiceRepository.saveCustomVoice(
                    context = app,
                    rawName = state.customVoiceName.ifBlank { draft.meta.name },
                    rawDescription = state.customVoiceDescription,
                    speakerEmb = draft.speakerEmb,
                    refCodes = draft.refCodes,
                    refFrames = draft.refFrames,
                    refSeconds = state.draftDurationSec.takeIf { it > 0f } ?: draft.meta.refSeconds,
                    sourceFileName = state.importedFileName ?: "audio_sample",
                    denoised = state.draftDenoised
                )
                val refreshedCatalog = VieNeuTurboVoiceRepository.loadVoiceCatalog(app)
                VieNeuTurboVoiceRepository.clearDraftVoice()
                _vieNeuVoices.value = refreshedCatalog
                withContext(Dispatchers.Main) {
                    val updatedPrefs = _readerPrefs.value.copy(
                        vieNeuTurboVoiceName = savedMeta.name
                    )
                    _readerPrefs.value = updatedPrefs
                    libraryManager.saveReaderPreferences(updatedPrefs)
                    BookAudioPlaybackService.syncSettings(app)
                    _vieNeuCloneState.value = VieNeuCloneUiState()
                    _statusMessage.value = "Đã lưu giọng Turbo 48 kHz \"${savedMeta.name}\""
                }
            }.onFailure { err ->
                _statusMessage.value = "Lỗi lưu giọng đọc: ${err.message}"
            }
        }
    }

    fun deleteCustomVieNeuVoice(voiceName: String) {
        val app = getApplication<Application>()
        BookAudioPlaybackService.stopPreview(app)
        viewModelScope.launch(Dispatchers.IO) {
            val refreshed = VieNeuTurboVoiceRepository.deleteCustomVoice(app, voiceName)
            _vieNeuVoices.value = refreshed
            withContext(Dispatchers.Main) {
                val curPrefs = _readerPrefs.value
                if (curPrefs.vieNeuTurboVoiceName == voiceName) {
                    selectVieNeuVoice(VieNeuTurboVoiceRepository.DEFAULT_VOICE_NAME)
                }
                if (curPrefs.ttsEngineType.isVieNeu) {
                    val sanitizedMale = if (curPrefs.defaultMaleVoiceId == voiceName) {
                        BookVoiceCastingConfig.defaultMaleVoiceIdFor(TtsEngineType.VIENEU_TURBO, refreshed)
                    } else curPrefs.defaultMaleVoiceId
                    val sanitizedFemale = if (curPrefs.defaultFemaleVoiceId == voiceName) {
                        BookVoiceCastingConfig.defaultFemaleVoiceIdFor(TtsEngineType.VIENEU_TURBO, refreshed)
                    } else curPrefs.defaultFemaleVoiceId
                    if (sanitizedMale != curPrefs.defaultMaleVoiceId || sanitizedFemale != curPrefs.defaultFemaleVoiceId) {
                        val updatedPrefs = _readerPrefs.value.copy(
                            defaultMaleVoiceId = sanitizedMale,
                            defaultFemaleVoiceId = sanitizedFemale
                        )
                        _readerPrefs.value = updatedPrefs
                        libraryManager.saveReaderPreferences(updatedPrefs)
                    }
                    val openBook = _readerState.value.book
                    if (openBook != null) {
                        val sanitizedCasting = BookVoiceCastingConfig.sanitizeForEngine(
                            config = _readerState.value.voiceCastingConfig,
                            activeEngine = TtsEngineType.VIENEU_TURBO,
                            vieNeuVoices = refreshed,
                            fallbackMaleId = sanitizedMale,
                            fallbackFemaleId = sanitizedFemale
                        )
                        _readerState.update { it.copy(voiceCastingConfig = sanitizedCasting) }
                        viewModelScope.launch(Dispatchers.IO) {
                            libraryManager.saveBookVoiceCastingConfig(openBook.id, sanitizedCasting)
                            BookAudioPlaybackService.syncSettings(app)
                        }
                    }
                }
                _statusMessage.value = "Đã xóa giọng tự tạo \"$voiceName\""
            }
        }
    }

    fun selectNarratorVoice(profile: ReaderVoiceProfile) {
        val updated = _readerPrefs.value.copy(voiceProfile = profile)
        _readerPrefs.value = updated
        libraryManager.saveReaderPreferences(updated)
        BookAudioPlaybackService.syncSettings(getApplication())
    }

    fun saveCustomVoicePitch(profile: ReaderVoiceProfile, pitch: Float) {
        val clamped = ((pitch * 20f).roundToInt() / 20f)
            .coerceIn(LibraryManager.MIN_VOICE_PITCH, LibraryManager.MAX_VOICE_PITCH)
        val updatedMap = _readerPrefs.value.customVoicePitches.toMutableMap().apply {
            put(profile.storageKey, clamped)
        }
        val updated = _readerPrefs.value.copy(customVoicePitches = updatedMap)
        _readerPrefs.value = updated
        libraryManager.saveReaderPreferences(updated)
        BookAudioPlaybackService.syncSettings(getApplication())
        _statusMessage.value = "Đã lưu độ cao bổng cho ${profile.shortLabel}"
    }

    fun resetCustomVoicePitch(profile: ReaderVoiceProfile) {
        val updatedMap = _readerPrefs.value.customVoicePitches.toMutableMap().apply {
            remove(profile.storageKey)
        }
        val updated = _readerPrefs.value.copy(customVoicePitches = updatedMap)
        _readerPrefs.value = updated
        libraryManager.saveReaderPreferences(updated)
        BookAudioPlaybackService.syncSettings(getApplication())
        _statusMessage.value = "Đã đặt lại mặc định cho ${profile.shortLabel}"
    }

    fun selectSystemDeviceVoice(voiceName: String?) {
        val cleanName = voiceName?.takeIf { it.isNotBlank() }
        val updated = _readerPrefs.value.copy(selectedSystemVoiceName = cleanName)
        _readerPrefs.value = updated
        libraryManager.saveReaderPreferences(updated)
        BookAudioPlaybackService.syncSettings(getApplication())
    }

    fun setAdvancedVoiceCustomEnabled(enabled: Boolean) {
        val current = _readerPrefs.value
        val updated = current.copy(
            advancedCustomEnabled = enabled,
            speechRate = if (enabled) current.customSpeechRate else current.speechRate
        )
        _readerPrefs.value = updated
        libraryManager.saveReaderPreferences(updated)
        BookAudioPlaybackService.syncSettings(getApplication())
    }

    fun setAdvancedCustomPitch(pitch: Float) {
        val snapped = LibraryManager.snapFloatStep(
            value = pitch,
            step = LibraryManager.STEP_ADVANCED_PITCH,
            min = LibraryManager.MIN_ADVANCED_PITCH,
            max = LibraryManager.MAX_ADVANCED_PITCH
        )
        val updated = _readerPrefs.value.copy(
            advancedCustomEnabled = true,
            customPitch = snapped
        )
        _readerPrefs.value = updated
        libraryManager.saveReaderPreferences(updated)
        BookAudioPlaybackService.syncSettings(getApplication())
    }

    fun setAdvancedCustomSpeechRate(rate: Float) {
        val snapped = LibraryManager.snapFloatStep(
            value = rate,
            step = LibraryManager.STEP_ADVANCED_RATE,
            min = LibraryManager.MIN_ADVANCED_RATE,
            max = LibraryManager.MAX_ADVANCED_RATE
        )
        val updated = _readerPrefs.value.copy(
            advancedCustomEnabled = true,
            customSpeechRate = snapped,
            speechRate = snapped
        )
        _readerPrefs.value = updated
        libraryManager.saveReaderPreferences(updated)
        BookAudioPlaybackService.syncSettings(getApplication())
    }

    fun setSentencePauseMs(pauseMs: Int) {
        val snapped = ((pauseMs / LibraryManager.STEP_SENTENCE_PAUSE_MS.toFloat()).roundToInt() *
            LibraryManager.STEP_SENTENCE_PAUSE_MS)
            .coerceIn(LibraryManager.MIN_SENTENCE_PAUSE_MS, LibraryManager.MAX_SENTENCE_PAUSE_MS)
        val updated = _readerPrefs.value.copy(sentencePauseMs = snapped)
        _readerPrefs.value = updated
        libraryManager.saveReaderPreferences(updated)
        BookAudioPlaybackService.syncSettings(getApplication())
    }

    fun resetAdvancedVoiceSettings() {
        val updated = _readerPrefs.value.copy(
            selectedSystemVoiceName = null,
            advancedCustomEnabled = false,
            customPitch = LibraryManager.DEFAULT_ADVANCED_PITCH,
            customSpeechRate = LibraryManager.DEFAULT_ADVANCED_RATE,
            speechRate = LibraryManager.DEFAULT_ADVANCED_RATE,
            sentencePauseMs = LibraryManager.DEFAULT_SENTENCE_PAUSE_MS
        )
        _readerPrefs.value = updated
        libraryManager.saveReaderPreferences(updated)
        BookAudioPlaybackService.syncSettings(getApplication())
        _statusMessage.value = "Đã khôi phục mặc định thông số giọng đọc"
    }

    fun setCharacterVoicesEnabled(enabled: Boolean) {
        val updated = _readerPrefs.value.copy(characterVoicesEnabled = enabled)
        _readerPrefs.value = updated
        libraryManager.saveReaderPreferences(updated)
        BookAudioPlaybackService.syncSettings(getApplication())
    }

    fun selectTtsEngineType(engineType: TtsEngineType) {
        val app = getApplication<Application>()
        val prevEngine = _readerPrefs.value.ttsEngineType
        BookAudioPlaybackService.stopPreview(app)
        if (prevEngine != engineType) {
            voiceCloneJob?.cancel()
            voiceCloneJob = null
            VieNeuTurboVoiceRepository.clearDraftVoice()
            _vieNeuCloneState.value = VieNeuCloneUiState()
        }

        val knownVieNeuCatalog = _vieNeuVoices.value
        val resetMaleId = BookVoiceCastingConfig.defaultMaleVoiceIdFor(engineType, knownVieNeuCatalog)
        val resetFemaleId = BookVoiceCastingConfig.defaultFemaleVoiceIdFor(engineType, knownVieNeuCatalog)

        val updated = _readerPrefs.value.copy(
            ttsEngineType = engineType,
            defaultMaleVoiceId = if (prevEngine != engineType || !BookVoiceCastingConfig.isVoiceIdValidForEngine(_readerPrefs.value.defaultMaleVoiceId, engineType, knownVieNeuCatalog)) {
                resetMaleId
            } else {
                _readerPrefs.value.defaultMaleVoiceId
            },
            defaultFemaleVoiceId = if (prevEngine != engineType || !BookVoiceCastingConfig.isVoiceIdValidForEngine(_readerPrefs.value.defaultFemaleVoiceId, engineType, knownVieNeuCatalog)) {
                resetFemaleId
            } else {
                _readerPrefs.value.defaultFemaleVoiceId
            }
        )
        _readerPrefs.value = updated
        libraryManager.saveReaderPreferences(updated)

        // Khi đổi Engine -> tự động đặt lại toàn bộ ô chọn giọng Nam/Nữ và nhân vật về giọng hợp lệ của Engine mới
        val openBook = _readerState.value.book
        if (prevEngine != engineType) {
            val prevCasting = _readerState.value.voiceCastingConfig
            val resetCasting = BookVoiceCastingConfig(
                engineType = engineType,
                defaultMaleVoiceId = updated.defaultMaleVoiceId,
                defaultFemaleVoiceId = updated.defaultFemaleVoiceId,
                characterVoiceIds = emptyMap(),
                part1GenderVoicesEnabled = prevCasting.part1GenderVoicesEnabled,
                part2CharacterVoicesEnabled = prevCasting.part2CharacterVoicesEnabled
            )
            _readerState.update { state ->
                state.copy(
                    voiceCastingConfig = resetCasting,
                    characterVoiceAssignments = emptyMap()
                )
            }
            if (openBook != null) {
                viewModelScope.launch(Dispatchers.IO) {
                    libraryManager.saveBookVoiceCastingConfig(openBook.id, resetCasting)
                    BookAudioPlaybackService.syncSettings(app)
                }
            } else {
                BookAudioPlaybackService.syncSettings(app)
            }
        } else {
            BookAudioPlaybackService.syncSettings(app)
        }

        if (engineType.isVieNeu) {
            viewModelScope.launch(Dispatchers.IO) {
                runCatching {
                    VieNeuTurboModelManager.refreshStatus(app)
                    val loadedCatalog = VieNeuTurboVoiceRepository.loadVoiceCatalog(app)
                    _vieNeuVoices.value = loadedCatalog
                    // Nếu catalog vừa nạp xong -> chuẩn hóa lại ID mặc định nếu cần
                    val cur = _readerPrefs.value
                    if (cur.ttsEngineType.isVieNeu) {
                        val validMale = if (BookVoiceCastingConfig.isVoiceIdValidForEngine(cur.defaultMaleVoiceId, TtsEngineType.VIENEU_TURBO, loadedCatalog)) {
                            cur.defaultMaleVoiceId
                        } else {
                            BookVoiceCastingConfig.defaultMaleVoiceIdFor(TtsEngineType.VIENEU_TURBO, loadedCatalog)
                        }
                        val validFemale = if (BookVoiceCastingConfig.isVoiceIdValidForEngine(cur.defaultFemaleVoiceId, TtsEngineType.VIENEU_TURBO, loadedCatalog)) {
                            cur.defaultFemaleVoiceId
                        } else {
                            BookVoiceCastingConfig.defaultFemaleVoiceIdFor(TtsEngineType.VIENEU_TURBO, loadedCatalog)
                        }
                        if (validMale != cur.defaultMaleVoiceId || validFemale != cur.defaultFemaleVoiceId) {
                            val syncedPrefs = cur.copy(
                                defaultMaleVoiceId = validMale,
                                defaultFemaleVoiceId = validFemale
                            )
                            _readerPrefs.value = syncedPrefs
                            libraryManager.saveReaderPreferences(syncedPrefs)
                        }
                        val bookNow = _readerState.value.book
                        if (bookNow != null) {
                            val sanitized = BookVoiceCastingConfig.sanitizeForEngine(
                                config = _readerState.value.voiceCastingConfig,
                                activeEngine = TtsEngineType.VIENEU_TURBO,
                                vieNeuVoices = loadedCatalog,
                                fallbackMaleId = validMale,
                                fallbackFemaleId = validFemale
                            )
                            if (sanitized != _readerState.value.voiceCastingConfig) {
                                _readerState.update { it.copy(voiceCastingConfig = sanitized) }
                                libraryManager.saveBookVoiceCastingConfig(bookNow.id, sanitized)
                                BookAudioPlaybackService.syncSettings(app)
                            }
                        }
                    }
                }
            }
        }
    }

    fun setAutoPlayAmbientWithAudio(enabled: Boolean) {
        val current = _readerPrefs.value
        val updated = if (enabled) {
            if (!current.isAnyAmbientActive) {
                current.copy(
                    autoPlayAmbientWithAudio = true,
                    ambientSound = AmbientSoundTrack.EVENING_PIANO,
                    selectedCustomAmbientId = null
                )
            } else {
                current.copy(autoPlayAmbientWithAudio = true)
            }
        } else {
            current.copy(autoPlayAmbientWithAudio = false)
        }
        _readerPrefs.value = updated
        libraryManager.saveReaderPreferences(updated)
        BookAudioPlaybackService.syncSettings(getApplication())
    }

    fun selectAmbientSound(track: AmbientSoundTrack) {
        val updated = _readerPrefs.value.copy(
            ambientSound = track,
            selectedCustomAmbientId = null,
            autoPlayAmbientWithAudio = track != AmbientSoundTrack.NONE
        )
        _readerPrefs.value = updated
        libraryManager.saveReaderPreferences(updated)
        BookAudioPlaybackService.syncSettings(getApplication())
    }

    fun selectCustomAmbientTrack(trackId: String) {
        val updated = _readerPrefs.value.copy(
            ambientSound = AmbientSoundTrack.NONE,
            selectedCustomAmbientId = trackId,
            autoPlayAmbientWithAudio = true
        )
        _readerPrefs.value = updated
        libraryManager.saveReaderPreferences(updated)
        BookAudioPlaybackService.syncSettings(getApplication())
    }

    fun importCustomAmbientTrack(uri: Uri) {
        if (_isImportingAmbient.value) return
        _isImportingAmbient.value = true
        viewModelScope.launch {
            try {
                val result = libraryManager.importCustomAmbientFromUri(getApplication(), uri)
                result.onSuccess { imported ->
                    val refreshed = withContext(Dispatchers.IO) {
                        libraryManager.loadCustomAmbientTracks()
                    }
                    _customAmbientTracks.value = refreshed
                    selectCustomAmbientTrack(imported.id)
                    _statusMessage.value = "Đã import nhạc nền \"${imported.displayName}\""
                }.onFailure { err ->
                    _statusMessage.value = err.message ?: "Không thể import tệp nhạc nền này."
                }
            } finally {
                _isImportingAmbient.value = false
            }
        }
    }

    fun deleteCustomAmbientTrack(trackId: String) {
        viewModelScope.launch(Dispatchers.IO) {
            val remaining = libraryManager.deleteCustomAmbientTrack(trackId)
            _customAmbientTracks.value = remaining
            if (_readerPrefs.value.selectedCustomAmbientId == trackId) {
                val updated = _readerPrefs.value.copy(
                    selectedCustomAmbientId = null,
                    ambientSound = AmbientSoundTrack.NONE,
                    autoPlayAmbientWithAudio = false
                )
                _readerPrefs.value = updated
                libraryManager.saveReaderPreferences(updated)
                BookAudioPlaybackService.syncSettings(getApplication())
            }
        }
    }

    fun setAmbientVolume(volume: Float) {
        val pctSteps = kotlin.math.round((volume / LibraryManager.MAX_AMBIENT_VOLUME) * 100f).toInt().coerceIn(1, 100)
        val snapped = (pctSteps * LibraryManager.STEP_AMBIENT_VOLUME)
            .coerceIn(LibraryManager.MIN_AMBIENT_VOLUME, LibraryManager.MAX_AMBIENT_VOLUME)
        val updated = _readerPrefs.value.copy(ambientVolume = snapped)
        _readerPrefs.value = updated
        libraryManager.saveReaderPreferences(updated)
        BookAudioPlaybackService.syncSettings(getApplication())
    }

    fun scanCharactersForCurrentBook() {
        val book = _readerState.value.book ?: return
        if (book.isComic || book.isNativePdf) {
            _statusMessage.value = "Chức năng quét hội thoại chỉ áp dụng cho sách chữ (EPUB/TXT/PDF chữ)."
            return
        }
        if (_readerState.value.isScanningCharacters) return
        characterScanJob?.cancel()

        _readerState.update {
            it.copy(
                isScanningCharacters = true,
                characterScanProgress = 0.02f,
                characterScanStatusText = "Đang chuẩn bị quét hội thoại toàn bộ sách…"
            )
        }

        characterScanJob = viewModelScope.launch(Dispatchers.Default) {
            try {
                val summary = libraryManager.scanBookCharactersStreaming(
                    bookId = book.id,
                    maxCharacters = 7,
                    onProgress = { scanned, total ->
                        val frac = if (total > 0) (scanned.toFloat() / total.toFloat()).coerceIn(0.02f, 1f) else 0f
                        _readerState.update { st ->
                            if (st.book?.id == book.id) {
                                st.copy(
                                    characterScanProgress = frac,
                                    characterScanStatusText = if (total > 0) {
                                        "Đang phân tích hội thoại: chương $scanned/$total"
                                    } else {
                                        "Đang quét nhân vật và thoại nam/nữ…"
                                    }
                                )
                            } else {
                                st
                            }
                        }
                    }
                )

                val currentPrefs = _readerPrefs.value
                val catalog = if (currentPrefs.ttsEngineType.isVieNeu) {
                    _vieNeuVoices.value.ifEmpty {
                        runCatching { VieNeuTurboVoiceRepository.loadVoiceCatalog(getApplication()) }
                            .getOrDefault(emptyList())
                    }
                } else {
                    emptyList()
                }
                val sanitizedCasting = BookVoiceCastingConfig.sanitizeForEngine(
                    config = _readerState.value.voiceCastingConfig,
                    activeEngine = currentPrefs.ttsEngineType,
                    vieNeuVoices = catalog,
                    fallbackMaleId = currentPrefs.defaultMaleVoiceId,
                    fallbackFemaleId = currentPrefs.defaultFemaleVoiceId
                )

                withContext(Dispatchers.IO) {
                    libraryManager.saveBookVoiceCastingConfig(book.id, sanitizedCasting)
                }
                BookAudioPlaybackService.syncSettings(getApplication())

                _readerState.update { state ->
                    if (state.book?.id != book.id) return@update state
                    state.copy(
                        isScanningCharacters = false,
                        characterScanProgress = 1f,
                        characterScanStatusText = "",
                        scannedCharacters = summary.characters,
                        scannedMaleDialogueCount = summary.maleDialogues,
                        scannedFemaleDialogueCount = summary.femaleDialogues,
                        voiceCastingConfig = sanitizedCasting,
                        showCharacterVoicePicker = true
                    )
                }
                _statusMessage.value = if (summary.characters.isEmpty()) {
                    "Đã quét xong — chưa thấy tên nhân vật nổi bật, bạn vẫn có thể chọn Giọng Nam/Nữ mặc định."
                } else {
                    buildString {
                        append("Đã quét ${summary.characters.size} nhân vật thoại nhiều nhất")
                        if (summary.maleDialogues > 0 || summary.femaleDialogues > 0) {
                            append(" • ${summary.maleDialogues} thoại Nam · ${summary.femaleDialogues} thoại Nữ")
                        }
                    }
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                _readerState.update {
                    it.copy(
                        isScanningCharacters = false,
                        characterScanProgress = 0f,
                        characterScanStatusText = ""
                    )
                }
                throw e
            } catch (t: Throwable) {
                _readerState.update {
                    it.copy(
                        isScanningCharacters = false,
                        characterScanProgress = 0f,
                        characterScanStatusText = ""
                    )
                }
                _statusMessage.value = "Lỗi quét hội thoại: ${t.message ?: "Vui lòng thử lại"}"
            } finally {
                _readerState.update {
                    if (it.isScanningCharacters) {
                        it.copy(
                            isScanningCharacters = false,
                            characterScanProgress = 0f,
                            characterScanStatusText = ""
                        )
                    } else {
                        it
                    }
                }
            }
        }
    }

    fun updateVoiceCastingConfig(
        updatedConfig: BookVoiceCastingConfig,
        closePicker: Boolean = false
    ) {
        val currentPrefs = _readerPrefs.value
        val activeEngine = currentPrefs.ttsEngineType
        val catalog = if (activeEngine.isVieNeu) _vieNeuVoices.value else emptyList()
        val sanitized = BookVoiceCastingConfig.sanitizeForEngine(
            config = updatedConfig.copy(engineType = activeEngine),
            activeEngine = activeEngine,
            vieNeuVoices = catalog,
            fallbackMaleId = currentPrefs.defaultMaleVoiceId,
            fallbackFemaleId = currentPrefs.defaultFemaleVoiceId
        )

        // Đồng bộ giọng Nam/Nữ mặc định vào ReaderPreferences toàn cục
        val updatedPrefs = currentPrefs.copy(
            defaultMaleVoiceId = sanitized.defaultMaleVoiceId,
            defaultFemaleVoiceId = sanitized.defaultFemaleVoiceId
        )
        _readerPrefs.value = updatedPrefs
        libraryManager.saveReaderPreferences(updatedPrefs)

        val legacyMap = if (!activeEngine.isVieNeu) {
            sanitized.characterVoiceIds.mapValues { ReaderVoiceProfile.fromKey(it.value) }
        } else {
            emptyMap()
        }

        _readerState.update { state ->
            state.copy(
                voiceCastingConfig = sanitized,
                characterVoiceAssignments = legacyMap,
                showCharacterVoicePicker = if (closePicker) false else state.showCharacterVoicePicker
            )
        }

        val book = _readerState.value.book
        viewModelScope.launch(Dispatchers.IO) {
            if (book != null) {
                libraryManager.saveBookVoiceCastingConfig(book.id, sanitized)
            }
            BookAudioPlaybackService.syncSettings(getApplication())
        }

        if (closePicker) {
            val assignedCount = sanitized.characterVoiceIds.count { it.value.isNotBlank() }
            _statusMessage.value = if (assignedCount > 0) {
                "Đã lưu giọng Nam/Nữ mặc định & $assignedCount nhân vật (${activeEngine.label})"
            } else {
                "Đã lưu giọng Nam/Nữ mặc định (${activeEngine.label})"
            }
        }
    }

    fun confirmCharacterVoiceAssignments(assignments: Map<String, ReaderVoiceProfile>) {
        val current = _readerState.value.voiceCastingConfig
        updateVoiceCastingConfig(
            updatedConfig = current.copy(
                engineType = _readerPrefs.value.ttsEngineType,
                characterVoiceIds = assignments.mapValues { it.value.storageKey }
            ),
            closePicker = true
        )
    }

    fun toggleCharacterVoicePicker() {
        _readerState.update { state ->
            state.copy(showCharacterVoicePicker = !state.showCharacterVoicePicker)
        }
    }

    fun hideCharacterVoicePicker() {
        _readerState.update { it.copy(showCharacterVoicePicker = false) }
    }

    override fun onCleared() {
        super.onCleared()
        importScanJob?.cancel()
        bookActionJob?.cancel()
        translationJob?.cancel()
        characterScanJob?.cancel()
        activeStagedItems.forEach { item ->
            runCatching { File(item.workspace.sessionDirPath).deleteRecursively() }
        }
        activeStagedItems = emptyList()
    }

    private data class BookOpenBundle(
        val updatedBooks: List<LibraryBook>,
        val toc: List<LibraryChapterMeta>,
        val content: com.example.data.LibraryChapterContent?,
        val comicPagePaths: List<String>,
        val nativePdfFilePath: String?,
        val chapterIndex: Int,
        val paragraphIndex: Int,
        val charOffset: Int = 0,
        val verticalScrollOffsetPx: Int = 0,
        val savedVoiceCasting: BookVoiceCastingConfig = BookVoiceCastingConfig(),
        val savedCharacterVoices: Map<String, ReaderVoiceProfile>,
        val savedScannedCharacters: List<DetectedCharacter>,
        val cachedTranslations: Map<Int, String> = emptyMap(),
        val detectedLanguageName: String? = null,
        val bookmarks: List<ReaderBookmarkItem> = emptyList(),
        val notes: List<ReaderNoteItem> = emptyList(),
        val illustrations: List<BookIllustrationItem> = emptyList()
    )
}
