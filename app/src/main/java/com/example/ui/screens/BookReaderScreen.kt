package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed as gridItemsIndexed
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowBackIosNew
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.BookmarkBorder
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material.icons.rounded.UnfoldMore
import androidx.compose.material.icons.rounded.ZoomIn
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import android.net.Uri
import com.example.R
import com.example.audio.AmbientSoundTrack
import com.example.audio.vieneu.PronunciationDictionaryManager
import com.example.audio.vieneu.PronunciationScope
import com.example.audio.vieneu.VieNeuModelDownloadState
import com.example.audio.vieneu.VieNeuVoiceMeta
import com.example.audio.vieneu.VieNeuVoiceRepository
import com.example.data.BookIllustrationItem
import com.example.data.CustomAmbientTrack
import com.example.data.CustomImportedFont
import com.example.data.HorizontalPageEffect
import com.example.data.LibraryChapterMeta
import com.example.data.LibraryManager
import com.example.data.ReaderBookmarkItem
import com.example.data.ReaderNoteItem
import com.example.data.ReaderPaperTheme
import com.example.data.ReaderMediaToken
import com.example.data.ReaderPreferences
import com.example.data.ReaderScrollDirection
import com.example.data.ReaderTranslationMode
import com.example.data.ReaderVoiceProfile
import com.example.data.TtsEngineType
import com.example.service.BookAudioPlaybackService
import com.example.service.BookAudioPlaybackState
import com.example.translation.BookTranslationLogic
import com.example.translation.ReaderTranslationStatus
import com.example.ui.ActiveBookReaderState
import com.example.ui.VieNeuCloneUiState
import com.example.ui.components.AnimatedAudioPlayingBars
import com.example.ui.components.ComicImageReaderView
import com.example.ui.components.NativePdfReaderView
import com.example.ui.components.Neo3DDropdownMenu
import com.example.ui.components.NeoBrutalistPressBox
import com.example.ui.components.PronunciationDictionarySheetContent
import com.example.ui.components.ReaderAudioSettingsSheetContent
import com.example.ui.components.ReaderImageCache
import com.example.ui.components.ReaderImageLightboxDialog
import com.example.ui.components.ReaderInlineImageCard
import com.example.ui.components.ReaderPaperBackgroundLayer
import com.example.ui.components.TapPageTurnContainer
import com.example.ui.components.VieNeuVoiceLibraryContent
import com.example.ui.components.neoHardOffsetShadow
import com.example.ui.components.neoHardShadowColor
import com.example.ui.components.neoInkBorderColor
import com.example.ui.components.neoPaperSurfaceColor
import com.example.ui.components.neoSecondaryPaperColor
import com.example.ui.theme.IosBlue
import com.example.ui.theme.IosGreen
import com.example.ui.theme.IosOrange
import com.example.ui.theme.NeoInkDark
import com.example.ui.theme.NeoInkLight
import com.example.ui.theme.NeoShadowDark
import com.example.ui.theme.NeoShadowLight
import com.example.ui.theme.ReaderBrownInk
import com.example.ui.theme.ReaderBrownPaper
import com.example.ui.theme.ReaderCreamInk
import com.example.ui.theme.ReaderCreamPaper
import com.example.ui.theme.ReaderDarkInk
import com.example.ui.theme.ReaderDarkPaper
import com.example.ui.theme.ReaderFontRegistry
import com.example.ui.theme.ReaderWhiteInk
import com.example.ui.theme.ReaderWhitePaper
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.math.abs
import kotlin.math.ceil

private data class ReaderPageSlice(
    val paragraphIndex: Int,
    val text: String,
    val translatedText: String? = null
)

private data class ReaderPageData(
    val isFirstPageOfChapter: Boolean,
    val slices: List<ReaderPageSlice>
) {
    val firstParagraphIndex: Int
        get() = slices.firstOrNull()?.paragraphIndex ?: 0
}

// ==================== PHẦN 2: MÀN HÌNH ĐỌC SÁCH (Font chữ, nền vân giấy, chạm lật trang, hiệu ứng, phóng to ảnh) ====================

@OptIn(ExperimentalMaterial3Api::class, kotlinx.coroutines.FlowPreview::class)
@Composable
fun BookReaderScreen(
    readerState: ActiveBookReaderState,
    readerPrefs: ReaderPreferences,
    customFonts: List<CustomImportedFont>,
    audioPlaybackState: BookAudioPlaybackState,
    onBackClick: (chapterIndex: Int, paragraphIndex: Int) -> Unit,
    onSelectChapter: (chapterIndex: Int, startParagraphIndex: Int, continueAudio: Boolean) -> Unit,
    onConsumeAutoContinueAudio: () -> Unit,
    onSaveProgress: (chapterIndex: Int, paragraphIndex: Int) -> Unit,
    onSelectFont: (String) -> Unit,
    onSetFontSize: (Float) -> Unit,
    onAdjustFontSize: (Float) -> Unit,
    onSelectPaperTheme: (ReaderPaperTheme) -> Unit,
    onSelectScrollDirection: (ReaderScrollDirection) -> Unit,
    onSelectHorizontalPageEffect: (HorizontalPageEffect) -> Unit,
    onSetPageTurnSpeed: (Float) -> Unit = {},
    onResetPageTurnSpeed: () -> Unit = {},
    onAdjustPageMargin: (Float) -> Unit,
    onAdjustLineHeight: (Float) -> Unit,
    onAdjustLetterSpacing: (Float) -> Unit,
    onSelectSpeechRate: (Float) -> Unit,
    onCycleVoiceProfile: () -> Unit,
    onSelectNarratorVoice: (ReaderVoiceProfile) -> Unit,
    onSelectSystemVoice: (String?) -> Unit,
    onToggleAdvancedCustom: (Boolean) -> Unit,
    onAdvancedPitchChanged: (Float) -> Unit,
    onAdvancedRateChanged: (Float) -> Unit,
    onSentencePauseChanged: (Int) -> Unit,
    onResetAdvancedDefaults: () -> Unit,
    onToggleCharacterVoicesEnabled: (Boolean) -> Unit,
    onScanCharacters: () -> Unit,
    onToggleCharacterPickerExpanded: () -> Unit = {},
    onConfirmCharacterAssignments: (Map<String, ReaderVoiceProfile>) -> Unit,
    onHideCharacterPicker: () -> Unit,
    onSelectAmbientSound: (AmbientSoundTrack) -> Unit,
    onChangeAmbientVolume: (Float) -> Unit,
    customAmbientTracks: List<CustomAmbientTrack> = emptyList(),
    onImportCustomAmbientClick: () -> Unit = {},
    onSelectCustomAmbient: (String) -> Unit = {},
    onDeleteCustomAmbient: (String) -> Unit = {},
    vieNeuModelState: VieNeuModelDownloadState = VieNeuModelDownloadState.NotDownloaded(),
    vieNeuVoices: List<VieNeuVoiceMeta> = emptyList(),
    vieNeuCloneState: VieNeuCloneUiState = VieNeuCloneUiState(),
    onSelectTtsEngine: (TtsEngineType) -> Unit = {},
    onSelectVieNeuVoice: (String) -> Unit = {},
    onDeleteCustomVieNeuVoice: (String) -> Unit = {},
    onSelectVieNeuSteps: (Int) -> Unit = {},
    onSelectVieNeuCfg: (Float) -> Unit = {},
    onToggleVieNeuClarityBoost: (Boolean) -> Unit = {},
    onDownloadVieNeuModels: () -> Unit = {},
    onCancelVieNeuDownload: () -> Unit = {},
    onDeleteVieNeuModels: () -> Unit = {},
    onImportVieNeuCloneAudio: (Uri) -> Unit = {},
    onUpdateVieNeuCloneVoiceName: (String) -> Unit = {},
    onCreateClonedVieNeuVoice: () -> Unit = {},
    onSaveClonedVieNeuVoice: () -> Unit = {},
    onSelectTranslationMode: (ReaderTranslationMode) -> Unit = {},
    onRequestTranslateRange: (priorityStart: Int, priorityEnd: Int, prefetchEnd: Int) -> Unit = { _, _, _ -> },
    onRetryTranslation: () -> Unit = {},
    onToggleBookmark: (chapterIndex: Int, chapterTitle: String, paragraphIndex: Int, excerpt: String) -> Unit = { _, _, _, _ -> },
    onDeleteBookmark: (String) -> Unit = {},
    onAddNote: (chapterIndex: Int, chapterTitle: String, paragraphIndex: Int, excerpt: String, noteText: String) -> Unit = { _, _, _, _, _ -> },
    onDeleteNote: (String) -> Unit = {}
) {
    val activeBook = readerState.book
    if (activeBook?.isComic == true) {
        if (readerState.isLoadingChapter) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0xFF101114)),
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator(color = Color.White, strokeWidth = 2.8.dp)
            }
        } else {
            ComicImageReaderView(
                bookTitle = activeBook.title,
                pagePaths = readerState.comicPagePaths,
                initialPageIndex = readerState.currentChapterIndex,
                onPageChanged = { pageIdx -> onSaveProgress(pageIdx, 0) },
                onBackClick = { pageIdx -> onBackClick(pageIdx, 0) }
            )
        }
        return
    }
    if (activeBook?.isNativePdf == true) {
        if (readerState.isLoadingChapter || readerState.nativePdfFilePath.isNullOrBlank()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0xFF1F2126)),
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator(color = Color.White, strokeWidth = 2.8.dp)
            }
        } else {
            NativePdfReaderView(
                bookTitle = activeBook.title,
                pdfFilePath = readerState.nativePdfFilePath,
                initialPageIndex = readerState.currentChapterIndex,
                onPageChanged = { pageIdx -> onSaveProgress(pageIdx, 0) },
                onBackClick = { pageIdx -> onBackClick(pageIdx, 0) }
            )
        }
        return
    }

    val context = LocalContext.current
    val listState = rememberLazyListState()
    val coroutineScope = rememberCoroutineScope()
    val activeFontFamily = remember(readerPrefs.fontId, customFonts) {
        ReaderFontRegistry.resolveFontFamily(readerPrefs.fontId, customFonts)
    }

    val notifPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
        onResult = { /* Service continues cleanly regardless */ }
    )

    var showTopChrome by remember { mutableStateOf(true) }
    var showTocSheet by remember { mutableStateOf(false) }
    var showAppearancePopover by remember { mutableStateOf(false) }
    var showAudioBar by remember { mutableStateOf(false) }
    var isTtsReadingModeActive by remember { mutableStateOf(false) }
    var showAudioSettingsSheet by remember { mutableStateOf(false) }
    var showPronunciationSheet by remember { mutableStateOf(false) }
    var showPillVoicePickerSheet by remember { mutableStateOf(false) }

    val allPronunciationRules by PronunciationDictionaryManager.rulesFlow.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) {
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            PronunciationDictionaryManager.ensureLoaded(context)
        }
    }
    val currentBookId = activeBook?.id
    val bookPronunciationRules = remember(allPronunciationRules, currentBookId) {
        if (currentBookId.isNullOrBlank()) {
            emptyList()
        } else {
            allPronunciationRules.filter {
                it.scope == PronunciationScope.THIS_BOOK && it.bookId == currentBookId
            }
        }
    }
    val globalPronunciationRules = remember(allPronunciationRules) {
        allPronunciationRules.filter { it.scope == PronunciationScope.ALL_BOOKS }
    }
    var zoomedImageEntry by remember { mutableStateOf<ReaderMediaToken.ImageEntry?>(null) }
    var paragraphActionTarget by remember { mutableStateOf<Int?>(null) }
    var pendingNoteTarget by remember { mutableStateOf<Pair<Int, String>?>(null) }

    // Track current visible paragraph cleanly across BOTH Vertical and Horizontal reading modes
    var currentTrackedParagraphIndex by remember(readerState.currentChapterIndex) {
        mutableIntStateOf(readerState.targetParagraphIndex)
    }

    // Derive reactive audio states from persistent background BookAudioPlaybackService
    val isThisBookActiveInService = readerState.book?.id != null &&
        audioPlaybackState.bookId == readerState.book.id
    val isPlayingAudio = audioPlaybackState.isPlaying && isThisBookActiveInService
    val isAnyAudioPlaying = audioPlaybackState.isPlaying
    val speakingParagraphIndex = if (
        isThisBookActiveInService &&
        audioPlaybackState.chapterIndex == readerState.currentChapterIndex
    ) {
        audioPlaybackState.paragraphIndex
    } else {
        -1
    }
    val speakingSentenceText = if (
        isThisBookActiveInService &&
        audioPlaybackState.chapterIndex == readerState.currentChapterIndex
    ) {
        audioPlaybackState.activeSentenceText
    } else {
        ""
    }
    val activeSpeakerName = if (isThisBookActiveInService) audioPlaybackState.activeSpeakerName else null

    val latestState by rememberUpdatedState(readerState)
    val latestSpeakingIdx by rememberUpdatedState(speakingParagraphIndex)
    val latestTrackedPara by rememberUpdatedState(currentTrackedParagraphIndex)

    // Resolve paper & ink colors from selected theme (solid archival papers, Dark Night, or textured image papers)
    val isDarkReaderPaper = readerPrefs.paperTheme == ReaderPaperTheme.DARK_NIGHT
    val paperBg = when (readerPrefs.paperTheme) {
        ReaderPaperTheme.BOOK_BROWN -> ReaderBrownPaper
        ReaderPaperTheme.WARM_CREAM -> ReaderCreamPaper
        ReaderPaperTheme.PURE_WHITE -> ReaderWhitePaper
        ReaderPaperTheme.DARK_NIGHT -> ReaderDarkPaper
        ReaderPaperTheme.VINTAGE_FLORAL -> Color(0xFFDFD2B8)
        ReaderPaperTheme.OLD_BOOK_PAPER -> Color(0xFFE2D3B8)
        ReaderPaperTheme.YELLOWED_BOOK_PAPER -> Color(0xFFECE3CE)
        ReaderPaperTheme.AGED_BOOK_PAPER -> Color(0xFFD5B176)
        ReaderPaperTheme.MULBERRY_BOOK_PAPER -> Color(0xFFF2EBDC)
        ReaderPaperTheme.ANTIQUE_PARCHMENT -> Color(0xFFDDC397)
    }
    val paperBackgroundDrawableRes: Int? = when (readerPrefs.paperTheme) {
        ReaderPaperTheme.VINTAGE_FLORAL -> R.drawable.bg_reader_vintage_floral
        ReaderPaperTheme.OLD_BOOK_PAPER -> R.drawable.img_paper_old_book
        ReaderPaperTheme.YELLOWED_BOOK_PAPER -> R.drawable.img_paper_yellowed_book
        ReaderPaperTheme.AGED_BOOK_PAPER -> R.drawable.img_paper_aged_book
        ReaderPaperTheme.MULBERRY_BOOK_PAPER -> R.drawable.img_paper_mulberry_book
        ReaderPaperTheme.ANTIQUE_PARCHMENT -> R.drawable.img_paper_antique_parchment
        else -> null
    }
    val paperBackgroundScale = ContentScale.Crop
    val paperReadabilityVeil = when (readerPrefs.paperTheme) {
        ReaderPaperTheme.VINTAGE_FLORAL -> Color(0x14F8F2E4)
        ReaderPaperTheme.OLD_BOOK_PAPER -> Color(0x14FFF9EE)
        ReaderPaperTheme.YELLOWED_BOOK_PAPER -> Color(0x0CFDF8EB)
        ReaderPaperTheme.AGED_BOOK_PAPER -> Color(0x22FFF6E3)
        ReaderPaperTheme.MULBERRY_BOOK_PAPER -> Color(0x0EFFFDF7)
        ReaderPaperTheme.ANTIQUE_PARCHMENT -> Color(0x1AFDF4E2)
        else -> Color.Transparent
    }
    val inkColor = when (readerPrefs.paperTheme) {
        ReaderPaperTheme.BOOK_BROWN -> ReaderBrownInk
        ReaderPaperTheme.WARM_CREAM -> ReaderCreamInk
        ReaderPaperTheme.PURE_WHITE -> ReaderWhiteInk
        ReaderPaperTheme.DARK_NIGHT -> ReaderDarkInk
        ReaderPaperTheme.VINTAGE_FLORAL -> Color(0xFF282017)
        ReaderPaperTheme.OLD_BOOK_PAPER -> Color(0xFF23180E)
        ReaderPaperTheme.YELLOWED_BOOK_PAPER -> Color(0xFF241D14)
        ReaderPaperTheme.AGED_BOOK_PAPER -> Color(0xFF221408)
        ReaderPaperTheme.MULBERRY_BOOK_PAPER -> Color(0xFF1F1912)
        ReaderPaperTheme.ANTIQUE_PARCHMENT -> Color(0xFF2C2318)
    }
    val subtleInk = inkColor.copy(alpha = 0.62f)
    val subtleSurface = when (readerPrefs.paperTheme) {
        ReaderPaperTheme.BOOK_BROWN -> Color(0xFFDFD3BE)
        ReaderPaperTheme.WARM_CREAM -> Color(0xFFEBE0C8)
        ReaderPaperTheme.PURE_WHITE -> Color(0xFFEDE8DC)
        ReaderPaperTheme.DARK_NIGHT -> Color(0xFF1F1F23)
        ReaderPaperTheme.VINTAGE_FLORAL -> Color(0xFFD6C7AA)
        ReaderPaperTheme.OLD_BOOK_PAPER -> Color(0xFFD7C5A5)
        ReaderPaperTheme.YELLOWED_BOOK_PAPER -> Color(0xFFE2D7BE)
        ReaderPaperTheme.AGED_BOOK_PAPER -> Color(0xFFC9A366)
        ReaderPaperTheme.MULBERRY_BOOK_PAPER -> Color(0xFFE6DEC9)
        ReaderPaperTheme.ANTIQUE_PARCHMENT -> Color(0xFFD2B587)
    }
    val keycapBg = if (isDarkReaderPaper) Color(0xFF1F1F23) else Color(0xFFFAF7F0)
    val keycapBorder = if (isDarkReaderPaper) NeoInkDark else NeoInkLight
    val keycapShadow = if (isDarkReaderPaper) NeoShadowDark else NeoShadowLight
    val keycapIconTint = if (isDarkReaderPaper) ReaderDarkInk else NeoInkLight

    fun requestNotifPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    fun currentVisibleParagraphIndex(): Int {
        val maxIdx = (readerState.paragraphs.size - 1).coerceAtLeast(0)
        return if (readerPrefs.scrollDirection == ReaderScrollDirection.VERTICAL) {
            (listState.firstVisibleItemIndex - 1).coerceIn(0, maxIdx)
        } else {
            latestTrackedPara.coerceIn(0, maxIdx)
        }
    }

    fun playFromParagraph(paraIdx: Int) {
        val bookId = readerState.book?.id ?: return
        requestNotifPermissionIfNeeded()
        BookAudioPlaybackService.playAt(
            context = context,
            bookId = bookId,
            chapterIndex = readerState.currentChapterIndex,
            paragraphIndex = paraIdx.coerceAtLeast(0)
        )
    }

    LaunchedEffect(isPlayingAudio) {
        if (isPlayingAudio) {
            isTtsReadingModeActive = true
        }
    }

    /**
     * Khóa tuyệt đối việc chạm vào chữ làm tự kích hoạt giọng đọc:
     * - Khi chưa chủ động bật nút Nghe (Headphones): chạm bất kỳ đoạn văn nào chỉ ẩn/hiện thanh công cụ,
     *   tuyệt đối KHÔNG tự phát giọng đọc TTS.
     * - Chỉ sau khi người dùng chủ động nhấn nút Nghe (hoặc đang phát âm thanh): chạm vào đoạn văn nào
     *   sẽ chuyển và đọc tiếp ngay từ đoạn đó.
     * - Nhấn giữ đoạn văn: mở tùy chọn Đánh dấu trang / Thêm ghi chú (KHÔNG tự phát giọng đọc).
     */
    fun handleParagraphTap(paraIdx: Int) {
        if (showAppearancePopover) {
            showAppearancePopover = false
            return
        }
        val ttsExplicitlyEnabled = isTtsReadingModeActive || showAudioBar || isPlayingAudio
        if (ttsExplicitlyEnabled) {
            if (paraIdx == speakingParagraphIndex && isPlayingAudio) {
                showTopChrome = !showTopChrome
            } else {
                showAudioBar = true
                isTtsReadingModeActive = true
                playFromParagraph(paraIdx)
            }
        } else {
            showTopChrome = !showTopChrome
        }
    }

    fun handleParagraphLongPress(paraIdx: Int) {
        showAppearancePopover = false
        paragraphActionTarget = paraIdx
    }

    // Save reading progress on leaving reader WITHOUT stopping background playback!
    DisposableEffect(Unit) {
        onDispose {
            BookAudioPlaybackService.setAmbientPreview(context, false)
            onSaveProgress(
                latestState.currentChapterIndex,
                if (latestSpeakingIdx >= 0) latestSpeakingIdx else currentVisibleParagraphIndex()
            )
        }
    }

    // Quét danh sách giọng offline trên máy khi mở Cài đặt nghe sách.
    // KHÔNG tự phát âm thanh nền một mình — âm thanh nền chỉ phát cùng lúc khi giọng đọc sách đang phát!
    LaunchedEffect(showAudioSettingsSheet) {
        if (showAudioSettingsSheet) {
            BookAudioPlaybackService.refreshDeviceVoices(context)
            BookAudioPlaybackService.setAmbientPreview(context, false)
        }
    }

    // Auto-sync visual reader chapter whenever background service advances to another chapter
    LaunchedEffect(
        audioPlaybackState.bookId,
        audioPlaybackState.chapterIndex,
        audioPlaybackState.isPlaying,
        readerState.book?.id
    ) {
        val openBookId = readerState.book?.id
        if (openBookId != null &&
            audioPlaybackState.bookId == openBookId &&
            audioPlaybackState.isPlaying &&
            audioPlaybackState.chapterIndex != readerState.currentChapterIndex &&
            !readerState.isLoadingChapter
        ) {
            onSelectChapter(
                audioPlaybackState.chapterIndex,
                audioPlaybackState.paragraphIndex.coerceAtLeast(0),
                false
            )
        }
    }

    // Scroll to saved/target paragraph whenever a chapter finishes loading (Vertical mode)
    LaunchedEffect(readerState.chapterLoadNonce, readerPrefs.scrollDirection) {
        if (readerState.chapterLoadNonce == 0L || readerState.isLoadingChapter) return@LaunchedEffect
        currentTrackedParagraphIndex = readerState.targetParagraphIndex
        if (readerPrefs.scrollDirection == ReaderScrollDirection.VERTICAL) {
            val targetItem = (readerState.targetParagraphIndex + 1)
                .coerceIn(0, readerState.paragraphs.size)
            listState.scrollToItem(targetItem)
        }
        if (readerState.autoContinueAudioOnChapterReady) {
            onConsumeAutoContinueAudio()
            playFromParagraph(readerState.targetParagraphIndex)
        }
    }

    // Smoothly scroll to the active spoken paragraph when background TTS advances (Vertical mode)
    LaunchedEffect(speakingParagraphIndex, isPlayingAudio, readerPrefs.scrollDirection) {
        if (isPlayingAudio &&
            speakingParagraphIndex >= 0 &&
            speakingParagraphIndex < readerState.paragraphs.size
        ) {
            currentTrackedParagraphIndex = speakingParagraphIndex
            if (readerPrefs.scrollDirection == ReaderScrollDirection.VERTICAL) {
                val targetItemIndex = speakingParagraphIndex + 1
                val visibleIndices = listState.layoutInfo.visibleItemsInfo.map { it.index }
                if (targetItemIndex !in visibleIndices) {
                    runCatching { listState.animateScrollToItem(targetItemIndex) }
                }
            }
        }
    }

    // Debounced auto-save scroll progress as the user reads (Vertical mode)
    LaunchedEffect(listState, readerState.currentChapterIndex, readerState.book?.id, readerPrefs.scrollDirection) {
        if (readerPrefs.scrollDirection != ReaderScrollDirection.VERTICAL) return@LaunchedEffect
        snapshotFlow { listState.firstVisibleItemIndex }
            .distinctUntilChanged()
            .debounce(900L)
            .collect { firstIdx ->
                if (!readerState.isLoadingChapter && readerState.paragraphs.isNotEmpty()) {
                    val paraIdx = (firstIdx - 1).coerceIn(0, readerState.paragraphs.lastIndex)
                    currentTrackedParagraphIndex = paraIdx
                    onSaveProgress(readerState.currentChapterIndex, paraIdx)
                }
            }
    }

    // Dịch ưu tiên vùng đang hiển thị + dịch trước 1–2 màn hình kế tiếp khi cuộn dọc
    LaunchedEffect(
        listState,
        readerState.book?.id,
        readerState.currentChapterIndex,
        readerState.chapterLoadNonce,
        readerPrefs.translationMode,
        readerPrefs.scrollDirection
    ) {
        if (readerPrefs.scrollDirection != ReaderScrollDirection.VERTICAL ||
            !readerPrefs.translationMode.isActive ||
            readerState.isLoadingChapter ||
            readerState.paragraphs.isEmpty()
        ) return@LaunchedEffect
        snapshotFlow {
            val visible = listState.layoutInfo.visibleItemsInfo
            val maxIdx = readerState.paragraphs.lastIndex
            val firstVis = ((visible.firstOrNull()?.index ?: 1) - 1).coerceIn(0, maxIdx)
            val lastVis = ((visible.lastOrNull()?.index ?: (firstVis + 6)) - 1).coerceIn(firstVis, maxIdx)
            firstVis to lastVis
        }
            .distinctUntilChanged()
            .debounce(120L)
            .collect { (firstVis, lastVis) ->
                val maxIdx = readerState.paragraphs.lastIndex
                val visibleSpan = (lastVis - firstVis + 1).coerceAtLeast(5)
                val prefetchEnd = (lastVis + visibleSpan * 2).coerceAtMost(maxIdx)
                onRequestTranslateRange(firstVis, lastVis, prefetchEnd)
            }
    }

    fun exitReader() {
        val paraToSave = if (speakingParagraphIndex >= 0) {
            speakingParagraphIndex
        } else {
            currentVisibleParagraphIndex()
        }
        // Keep background audio running smoothly when returning to Library / Main Screen!
        BookAudioPlaybackService.setAmbientPreview(context, false)
        onBackClick(readerState.currentChapterIndex, paraToSave)
    }

    BackHandler {
        when {
            zoomedImageEntry != null -> zoomedImageEntry = null
            showPronunciationSheet -> {
                BookAudioPlaybackService.stopPreview(context)
                showPronunciationSheet = false
            }
            showPillVoicePickerSheet -> showPillVoicePickerSheet = false
            showAudioSettingsSheet -> {
                showAudioSettingsSheet = false
                onHideCharacterPicker()
            }
            showAppearancePopover -> showAppearancePopover = false
            showTocSheet -> showTocSheet = false
            else -> exitReader()
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(paperBg),
        contentAlignment = Alignment.TopCenter
    ) {
        // Textured paper grain + 4-edge anti-glare vignette shadow (or photo paper / dark night)
        ReaderPaperBackgroundLayer(
            theme = readerPrefs.paperTheme,
            modifier = Modifier.fillMaxSize()
        )

        // 1. Reading Content Area (Full-bleed archival page; center tap toggles top 3D keycap bar)
        Column(
            modifier = Modifier
                .widthIn(max = 680.dp)
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
        ) {
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {
                            if (showAppearancePopover || showAudioBar) {
                                showAppearancePopover = false
                                showAudioBar = false
                            } else {
                                showTopChrome = !showTopChrome
                            }
                        }
                    )
            ) {
                val viewportWidthDp = maxWidth.value
                val viewportHeightDp = maxHeight.value

                if (readerState.isLoadingChapter && readerState.paragraphs.isEmpty()) {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(24.dp),
                            strokeWidth = 2.dp,
                            color = inkColor.copy(alpha = 0.6f)
                        )
                    }
                } else {
                    val fontSize = readerPrefs.fontSizeSp
                    val lineHeightSp = (fontSize * readerPrefs.lineHeightMultiplier).sp
                    val letterSpacingSp = readerPrefs.letterSpacingSp.sp
                    val pageMarginDp = readerPrefs.pageMarginDp.dp
                    val paragraphGapDp = (fontSize * 0.55f).coerceIn(8f, 22f).dp
                    val densityLocal = LocalDensity.current
                    val swipeThresholdPx = with(densityLocal) { 64.dp.toPx() }
                    val edgeOverscrollThresholdPx = with(densityLocal) { 78.dp.toPx() }
                    val latestIsPlayingForSwipe by rememberUpdatedState(isPlayingAudio)
                    val latestOnSelectChapterSwipe by rememberUpdatedState(onSelectChapter)
                    var lastSwipedChapterNonce by remember { mutableStateOf(-1L) }

                    fun triggerSwipeChapterTurn(delta: Int) {
                        if (readerState.isLoadingChapter) return
                        val nonce = readerState.chapterLoadNonce
                        if (lastSwipedChapterNonce == nonce) return
                        val target = readerState.currentChapterIndex + delta
                        if (target in 0 until readerState.toc.size) {
                            lastSwipedChapterNonce = nonce
                            latestOnSelectChapterSwipe(target, 0, latestIsPlayingForSwipe)
                        }
                    }

                    if (readerPrefs.scrollDirection == ReaderScrollDirection.VERTICAL) {
                        // --- VERTICAL SCROLL READING MODE ---
                        val verticalEdgeNestedScroll = remember(
                            readerState.chapterLoadNonce,
                            readerState.currentChapterIndex,
                            readerState.toc.size,
                            edgeOverscrollThresholdPx
                        ) {
                            object : NestedScrollConnection {
                                private var pullAccumY = 0f

                                override fun onPostScroll(
                                    consumed: Offset,
                                    available: Offset,
                                    source: NestedScrollSource
                                ): Offset {
                                    if (source != NestedScrollSource.UserInput) return Offset.Zero
                                    if (abs(consumed.y) > 0.5f) {
                                        pullAccumY = 0f
                                        return Offset.Zero
                                    }
                                    if (available.y < 0f && !listState.canScrollForward &&
                                        readerState.currentChapterIndex + 1 < readerState.toc.size
                                    ) {
                                        pullAccumY += available.y
                                        if (pullAccumY <= -edgeOverscrollThresholdPx) {
                                            pullAccumY = 0f
                                            triggerSwipeChapterTurn(+1)
                                        }
                                    } else if (available.y > 0f && !listState.canScrollBackward &&
                                        readerState.currentChapterIndex > 0
                                    ) {
                                        pullAccumY += available.y
                                        if (pullAccumY >= edgeOverscrollThresholdPx) {
                                            pullAccumY = 0f
                                            triggerSwipeChapterTurn(-1)
                                        }
                                    }
                                    return Offset.Zero
                                }

                                override suspend fun onPreFling(available: Velocity): Velocity {
                                    pullAccumY = 0f
                                    return Velocity.Zero
                                }
                            }
                        }

                        LazyColumn(
                            state = listState,
                            modifier = Modifier
                                .fillMaxSize()
                                .nestedScroll(verticalEdgeNestedScroll)
                                .pointerInput(
                                    readerState.chapterLoadNonce,
                                    readerState.currentChapterIndex,
                                    readerState.toc.size,
                                    swipeThresholdPx
                                ) {
                                    awaitEachGesture {
                                        val down = awaitFirstDown(
                                            requireUnconsumed = false,
                                            pass = PointerEventPass.Final
                                        )
                                        val startPos = down.position
                                        var triggered = false
                                        while (true) {
                                            val event = awaitPointerEvent(PointerEventPass.Final)
                                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                            val dx = change.position.x - startPos.x
                                            val dy = change.position.y - startPos.y
                                            if (!triggered) {
                                                // Cho phép lướt ngang trực tiếp (đặc biệt trên mục Bìa hoặc chương ngắn) để sang trang/chương
                                                if (abs(dx) >= swipeThresholdPx && abs(dx) > abs(dy) * 1.35f) {
                                                    triggered = true
                                                    if (dx < 0f) triggerSwipeChapterTurn(+1) else triggerSwipeChapterTurn(-1)
                                                } else if (!listState.canScrollForward && !listState.canScrollBackward &&
                                                    abs(dy) >= swipeThresholdPx && abs(dy) > abs(dx) * 1.25f
                                                ) {
                                                    // Trang bìa / chương ngắn không đủ dài để cuộn: lướt dọc lên/xuống cũng qua trang ngay
                                                    triggered = true
                                                    if (dy < 0f) triggerSwipeChapterTurn(+1) else triggerSwipeChapterTurn(-1)
                                                }
                                            }
                                            if (!change.pressed) break
                                        }
                                    }
                                }
                                .testTag("reader_paragraphs_list"),
                            contentPadding = PaddingValues(
                                start = pageMarginDp,
                                end = pageMarginDp,
                                top = 56.dp,
                                bottom = 68.dp
                            ),
                            verticalArrangement = Arrangement.spacedBy(paragraphGapDp)
                        ) {
                            item(key = "chapter_header_${readerState.currentChapterIndex}") {
                                ChapterTitleBlock(
                                    bookTitle = readerState.book?.title.orEmpty(),
                                    chapterTitle = readerState.currentChapterTitle.ifBlank {
                                        "Chương ${readerState.currentChapterIndex + 1}"
                                    },
                                    fontSize = fontSize,
                                    letterSpacingSp = readerPrefs.letterSpacingSp,
                                    fontFamily = activeFontFamily,
                                    inkColor = inkColor,
                                    subtleInk = subtleInk
                                )
                            }

                            itemsIndexed(
                                items = readerState.paragraphs,
                                key = { idx, _ -> "p_${readerState.currentChapterIndex}_$idx" }
                            ) { index, paragraph ->
                                val imageEntry = remember(paragraph) {
                                    ReaderMediaToken.parseImageParagraph(paragraph)
                                }
                                if (imageEntry != null) {
                                    ReaderInlineImageCard(
                                        entry = imageEntry,
                                        inkColor = inkColor,
                                        fontFamily = activeFontFamily,
                                        onOpenZoom = { zoomedImageEntry = it }
                                    )
                                } else {
                                    val isSpeakingThis = speakingParagraphIndex == index &&
                                        (isPlayingAudio || showAudioBar)
                                    val translatedPara = readerState.translatedParagraphs[index]
                                    val isPendingTrans = readerPrefs.translationMode.isActive &&
                                        translatedPara == null &&
                                        readerState.translationStatus != ReaderTranslationStatus.AlreadyVietnamese
                                    ReaderParagraphBox(
                                        text = paragraph,
                                        translatedText = translatedPara,
                                        translationMode = readerPrefs.translationMode,
                                        isPendingTranslation = isPendingTrans,
                                        fontSize = fontSize,
                                        lineHeightMultiplier = readerPrefs.lineHeightMultiplier,
                                        lineHeightSp = lineHeightSp,
                                        letterSpacingSp = letterSpacingSp,
                                        fontFamily = activeFontFamily,
                                        inkColor = inkColor,
                                        highlighted = isSpeakingThis,
                                        activeSentenceText = if (isSpeakingThis) speakingSentenceText else null,
                                        onClick = { handleParagraphTap(index) },
                                        onLongClick = { handleParagraphLongPress(index) }
                                    )
                                }
                            }

                            item(key = "chapter_footer_${readerState.currentChapterIndex}") {
                                ChapterFooterNavigation(
                                    currentChapterIndex = readerState.currentChapterIndex,
                                    totalChapters = readerState.toc.size.coerceAtLeast(1),
                                    inkColor = inkColor,
                                    subtleInk = subtleInk,
                                    subtleSurface = subtleSurface,
                                    onPrevChapter = {
                                        val keepPlaying = isPlayingAudio
                                        onSelectChapter(readerState.currentChapterIndex - 1, 0, keepPlaying)
                                    },
                                    onNextChapter = {
                                        val keepPlaying = isPlayingAudio
                                        onSelectChapter(readerState.currentChapterIndex + 1, 0, keepPlaying)
                                    }
                                )
                            }
                        }
                    } else {
                        // --- TAP-TO-TURN PAGED MODE (Swipe disabled; Left 30% Prev | Center 40% Toolbar | Right 30% Next) ---
                        val pages = remember(
                            readerState.paragraphs,
                            readerState.currentChapterIndex,
                            readerState.translatedParagraphs,
                            readerPrefs.translationMode,
                            viewportWidthDp,
                            viewportHeightDp,
                            readerPrefs.fontId,
                            readerPrefs.fontSizeSp,
                            readerPrefs.pageMarginDp,
                            readerPrefs.lineHeightMultiplier,
                            readerPrefs.letterSpacingSp
                        ) {
                            paginateChapterIntoPages(
                                paragraphs = readerState.paragraphs,
                                viewportWidthDp = viewportWidthDp,
                                viewportHeightDp = viewportHeightDp,
                                marginDp = readerPrefs.pageMarginDp,
                                fontSizeSp = readerPrefs.fontSizeSp,
                                lineHeightMultiplier = readerPrefs.lineHeightMultiplier,
                                letterSpacingSp = readerPrefs.letterSpacingSp,
                                translationMode = readerPrefs.translationMode,
                                translatedParagraphs = readerState.translatedParagraphs
                            )
                        }

                        val initialPage = remember(readerState.chapterLoadNonce, pages.size) {
                            findPageIndexForParagraph(pages, readerState.targetParagraphIndex)
                        }
                        var currentPageIndex by remember(readerState.chapterLoadNonce) {
                            mutableIntStateOf(initialPage.coerceIn(0, (pages.size - 1).coerceAtLeast(0)))
                        }
                        val safePageIndex = currentPageIndex.coerceIn(0, (pages.size - 1).coerceAtLeast(0))

                        // Jump to saved paragraph when chapter changes or layout re-paginates (e.g. font/translation switch)
                        LaunchedEffect(
                            readerState.chapterLoadNonce,
                            pages.size,
                            readerPrefs.fontId,
                            readerPrefs.translationMode
                        ) {
                            val targetPage = findPageIndexForParagraph(
                                pages,
                                if (isPlayingAudio && speakingParagraphIndex >= 0) {
                                    speakingParagraphIndex
                                } else {
                                    currentTrackedParagraphIndex
                                }
                            )
                            val clamped = targetPage.coerceIn(0, (pages.size - 1).coerceAtLeast(0))
                            if (currentPageIndex != clamped) {
                                currentPageIndex = clamped
                            }
                        }

                        // Auto-turn page when TTS advances to a paragraph on another page
                        LaunchedEffect(speakingParagraphIndex, isPlayingAudio, pages.size) {
                            if (isPlayingAudio && speakingParagraphIndex >= 0) {
                                val targetPage = findPageIndexForParagraph(pages, speakingParagraphIndex)
                                    .coerceIn(0, (pages.size - 1).coerceAtLeast(0))
                                if (currentPageIndex != targetPage) {
                                    currentPageIndex = targetPage
                                }
                            }
                        }

                        // Save progress whenever user taps to a new page
                        LaunchedEffect(pages, readerState.currentChapterIndex) {
                            snapshotFlow { currentPageIndex }
                                .distinctUntilChanged()
                                .debounce(450L)
                                .collect { pageIdx ->
                                    val paraIdx = pages.getOrNull(pageIdx)?.firstParagraphIndex ?: 0
                                    currentTrackedParagraphIndex = paraIdx
                                    onSaveProgress(readerState.currentChapterIndex, paraIdx)
                                }
                        }

                        // Dịch ưu tiên trang hiện tại + dịch trước 1–2 trang kế tiếp vào bộ nhớ đệm
                        LaunchedEffect(
                            safePageIndex,
                            pages.size,
                            readerState.chapterLoadNonce,
                            readerPrefs.translationMode
                        ) {
                            if (!readerPrefs.translationMode.isActive ||
                                readerState.isLoadingChapter ||
                                readerState.paragraphs.isEmpty() ||
                                pages.isEmpty()
                            ) return@LaunchedEffect
                            val curPage = pages.getOrNull(safePageIndex) ?: return@LaunchedEffect
                            val priorityStart = curPage.slices.minOfOrNull { it.paragraphIndex } ?: 0
                            val priorityEnd = curPage.slices.maxOfOrNull { it.paragraphIndex } ?: priorityStart
                            val prefetchPageLimit = (safePageIndex + 2).coerceAtMost(pages.lastIndex)
                            val prefetchEnd = (safePageIndex..prefetchPageLimit)
                                .mapNotNull { pIdx -> pages.getOrNull(pIdx)?.slices?.maxOfOrNull { it.paragraphIndex } }
                                .maxOrNull()
                                ?: priorityEnd
                            onRequestTranslateRange(priorityStart, priorityEnd, prefetchEnd)
                        }

                        fun turnToPreviousPage() {
                            if (showAppearancePopover) {
                                showAppearancePopover = false
                                return
                            }
                            if (safePageIndex > 0) {
                                currentPageIndex = safePageIndex - 1
                            } else if (readerState.currentChapterIndex > 0) {
                                triggerSwipeChapterTurn(-1)
                            }
                        }

                        fun turnToNextPage() {
                            if (showAppearancePopover) {
                                showAppearancePopover = false
                                return
                            }
                            if (safePageIndex < pages.lastIndex) {
                                currentPageIndex = safePageIndex + 1
                            } else if (readerState.currentChapterIndex + 1 < readerState.toc.size) {
                                triggerSwipeChapterTurn(+1)
                            }
                        }

                        fun toggleCenterChrome() {
                            if (showAppearancePopover) {
                                showAppearancePopover = false
                            } else {
                                showTopChrome = !showTopChrome
                            }
                        }

                        val currentPageObj = pages.getOrNull(safePageIndex)
                            ?: ReaderPageData(isFirstPageOfChapter = true, slices = emptyList())
                        val maxImageHeightDp = (viewportHeightDp * 0.50f).coerceIn(180f, 380f).dp

                        Column(modifier = Modifier.fillMaxSize()) {
                            TapPageTurnContainer(
                                pageKey = "${readerState.currentChapterIndex}_${readerState.chapterLoadNonce}_$safePageIndex",
                                pageData = currentPageObj,
                                pageOrdinal = readerState.currentChapterIndex * 10000 + safePageIndex,
                                effect = readerPrefs.horizontalPageEffect,
                                pageTurnSpeed = readerPrefs.pageTurnSpeed,
                                onTapPrevious = ::turnToPreviousPage,
                                onTapNext = ::turnToNextPage,
                                onTapCenter = ::toggleCenterChrome,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .weight(1f)
                                    .testTag("reader_horizontal_pager")
                            ) { renderedPage ->
                                Box(modifier = Modifier.fillMaxSize()) {
                                    // Each page carries its own textured paper sheet so 3D curl/fold/slide looks like real paper
                                    ReaderPaperBackgroundLayer(
                                        theme = readerPrefs.paperTheme,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                    Column(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .padding(
                                                start = pageMarginDp,
                                                end = pageMarginDp,
                                                top = 56.dp,
                                                bottom = 8.dp
                                            ),
                                        verticalArrangement = Arrangement.spacedBy(paragraphGapDp)
                                    ) {
                                        if (renderedPage.isFirstPageOfChapter) {
                                            ChapterTitleBlock(
                                                bookTitle = readerState.book?.title.orEmpty(),
                                                chapterTitle = readerState.currentChapterTitle.ifBlank {
                                                    "Chương ${readerState.currentChapterIndex + 1}"
                                                },
                                                fontSize = fontSize,
                                                letterSpacingSp = readerPrefs.letterSpacingSp,
                                                fontFamily = activeFontFamily,
                                                inkColor = inkColor,
                                                subtleInk = subtleInk
                                            )
                                        }

                                        renderedPage.slices.forEach { slice ->
                                            val imageEntry = remember(slice.text) {
                                                ReaderMediaToken.parseImageParagraph(slice.text)
                                            }
                                            if (imageEntry != null) {
                                                ReaderInlineImageCard(
                                                    entry = imageEntry,
                                                    inkColor = inkColor,
                                                    fontFamily = activeFontFamily,
                                                    onOpenZoom = { zoomedImageEntry = it },
                                                    maxHeightDp = maxImageHeightDp
                                                )
                                            } else {
                                                val isSpeakingThis = speakingParagraphIndex == slice.paragraphIndex &&
                                                    (isPlayingAudio || showAudioBar)
                                                val sliceTranslated = slice.translatedText
                                                    ?: readerState.translatedParagraphs[slice.paragraphIndex]
                                                val isPendingTrans = readerPrefs.translationMode.isActive &&
                                                    sliceTranslated == null &&
                                                    readerState.translationStatus != ReaderTranslationStatus.AlreadyVietnamese
                                                ReaderParagraphBox(
                                                    text = slice.text,
                                                    translatedText = sliceTranslated,
                                                    translationMode = readerPrefs.translationMode,
                                                    isPendingTranslation = isPendingTrans,
                                                    fontSize = fontSize,
                                                    lineHeightMultiplier = readerPrefs.lineHeightMultiplier,
                                                    lineHeightSp = lineHeightSp,
                                                    letterSpacingSp = letterSpacingSp,
                                                    fontFamily = activeFontFamily,
                                                    inkColor = inkColor,
                                                    highlighted = isSpeakingThis,
                                                    activeSentenceText = if (isSpeakingThis) speakingSentenceText else null,
                                                    onClick = { handleParagraphTap(slice.paragraphIndex) },
                                                    onLongClick = { handleParagraphLongPress(slice.paragraphIndex) },
                                                    onPagedTapZone = { tapFraction ->
                                                        when {
                                                            tapFraction < 0.30f -> turnToPreviousPage()
                                                            tapFraction > 0.70f -> turnToNextPage()
                                                            else -> handleParagraphTap(slice.paragraphIndex)
                                                        }
                                                    }
                                                )
                                            }
                                        }
                                    }
                                }
                            }

                            // Compact Tap-Page Indicator + Prev/Next Chapter pills on edge pages
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 6.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                val hasPrevChap = readerState.currentChapterIndex > 0
                                val hasNextChap = readerState.currentChapterIndex + 1 < readerState.toc.size
                                val onFirstPage = safePageIndex == 0
                                val onLastPage = safePageIndex >= pages.lastIndex

                                if (onFirstPage && hasPrevChap) {
                                    NeoBrutalistPressBox(
                                        onClick = {
                                            val keepPlaying = isPlayingAudio
                                            onSelectChapter(readerState.currentChapterIndex - 1, 0, keepPlaying)
                                        },
                                        isPill = true,
                                        shadowOffset = 3.dp,
                                        pressDepth = 2.dp,
                                        borderWidth = 1.5.dp,
                                        containerColor = paperBg,
                                        borderColor = inkColor,
                                        shadowColor = inkColor
                                    ) {
                                        Text(
                                            text = "← Chương trước",
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = inkColor,
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                        )
                                    }
                                } else {
                                    Spacer(modifier = Modifier.width(64.dp))
                                }

                                Text(
                                    text = "Trang ${safePageIndex + 1} / ${pages.size.coerceAtLeast(1)}  •  Ch.${readerState.currentChapterIndex + 1}/${readerState.toc.size.coerceAtLeast(1)}",
                                    fontSize = 11.sp,
                                    color = subtleInk,
                                    maxLines = 1
                                )

                                if (onLastPage && hasNextChap) {
                                    NeoBrutalistPressBox(
                                        onClick = {
                                            val keepPlaying = isPlayingAudio
                                            onSelectChapter(readerState.currentChapterIndex + 1, 0, keepPlaying)
                                        },
                                        isPill = true,
                                        shadowOffset = 3.dp,
                                        pressDepth = 2.dp,
                                        borderWidth = 1.5.dp,
                                        containerColor = paperBg,
                                        borderColor = inkColor,
                                        shadowColor = inkColor
                                    ) {
                                        Text(
                                            text = "Chương sau →",
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = inkColor,
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                        )
                                    }
                                } else {
                                    Spacer(modifier = Modifier.width(64.dp))
                                }
                            }
                        }
                    }
                }
            }
        }

        // 2. Auto-hiding Swiss Neo-Brutalist 3D Keycap Top Toolbar (32dp square 3D keycaps)
        AnimatedVisibility(
            visible = showTopChrome || showAppearancePopover,
            enter = slideInVertically(initialOffsetY = { -it }) + fadeIn(),
            exit = slideOutVertically(targetOffsetY = { -it }) + fadeOut(),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .widthIn(max = 680.dp)
                .fillMaxWidth()
                .statusBarsPadding()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                // Control 1: 3D Keycap Back (<)
                Reader3DKeycapButton(
                    onClick = ::exitReader,
                    containerColor = keycapBg,
                    borderColor = keycapBorder,
                    shadowColor = keycapShadow,
                    modifier = Modifier.testTag("reader_back_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.ArrowBackIosNew,
                        contentDescription = "Quay lại thư viện",
                        tint = keycapIconTint,
                        modifier = Modifier.size(16.dp)
                    )
                }

                // Controls 2..5: ☰ TOC | + Appearance | 🎧 Listen TTS | ⚙️ Audio Settings
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Reader3DKeycapButton(
                        onClick = {
                            showAppearancePopover = false
                            showTocSheet = true
                        },
                        containerColor = if (showTocSheet) IosOrange else keycapBg,
                        borderColor = keycapBorder,
                        shadowColor = keycapShadow,
                        modifier = Modifier.testTag("reader_toc_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Menu,
                            contentDescription = "Mục lục",
                            tint = if (showTocSheet) NeoInkLight else keycapIconTint,
                            modifier = Modifier.size(18.dp)
                        )
                    }

                    Reader3DKeycapButton(
                        onClick = { showAppearancePopover = !showAppearancePopover },
                        containerColor = if (showAppearancePopover) IosBlue else keycapBg,
                        borderColor = keycapBorder,
                        shadowColor = keycapShadow,
                        modifier = Modifier.testTag("reader_appearance_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Add,
                            contentDescription = "Tùy chỉnh chữ, lề và kiểu lật trang",
                            tint = if (showAppearancePopover) Color.White else keycapIconTint,
                            modifier = Modifier.size(19.dp)
                        )
                    }

                    // 🎧 Headphones 3D keycap (expands neatly with live bars when playing!)
                    val audioActive = showAudioBar || isAnyAudioPlaying
                    NeoBrutalistPressBox(
                        onClick = {
                            showAppearancePopover = false
                            if (!showAudioBar) {
                                showAudioBar = true
                                isTtsReadingModeActive = true
                                if (!isPlayingAudio) {
                                    val startIdx = if (speakingParagraphIndex in readerState.paragraphs.indices) {
                                        speakingParagraphIndex
                                    } else {
                                        currentVisibleParagraphIndex()
                                    }
                                    playFromParagraph(startIdx)
                                }
                            } else {
                                showAudioBar = false
                                if (!isPlayingAudio) {
                                    isTtsReadingModeActive = false
                                }
                            }
                        },
                        cornerRadius = 9.dp,
                        shadowOffset = 2.dp,
                        pressDepth = 2.dp,
                        borderWidth = 1.5.dp,
                        containerColor = if (audioActive) IosBlue else keycapBg,
                        borderColor = keycapBorder,
                        shadowColor = keycapShadow,
                        modifier = Modifier
                            .height(34.dp)
                            .widthIn(min = 34.dp)
                            .testTag("reader_audio_button")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = if (isAnyAudioPlaying) 8.dp else 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Headphones,
                                contentDescription = "Nghe đọc sách",
                                tint = if (audioActive) Color.White else keycapIconTint,
                                modifier = Modifier.size(18.dp)
                            )
                            if (isAnyAudioPlaying) {
                                AnimatedAudioPlayingBars(
                                    color = Color.White,
                                    maxHeight = 12.dp,
                                    barWidth = 2.2.dp,
                                    modifier = Modifier.testTag("reader_audio_running_indicator")
                                )
                            }
                        }
                    }

                    // ⚙️ Audio Settings 3D Keycap
                    val settingsActive = showAudioSettingsSheet ||
                        readerPrefs.isAnyAmbientActive ||
                        readerState.characterVoiceAssignments.isNotEmpty()
                    Reader3DKeycapButton(
                        onClick = {
                            showAppearancePopover = false
                            showTocSheet = false
                            showAudioSettingsSheet = true
                        },
                        containerColor = if (settingsActive) IosOrange else keycapBg,
                        borderColor = keycapBorder,
                        shadowColor = keycapShadow,
                        modifier = Modifier.testTag("reader_audio_settings_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Settings,
                            contentDescription = "Cài đặt nghe sách",
                            tint = if (settingsActive) NeoInkLight else keycapIconTint,
                            modifier = Modifier.size(17.dp)
                        )
                    }
                }
            }
        }

        // 2b. Thông báo viên thuốc gọn nhẹ khi đang tải gói ngôn ngữ dịch ML Kit ngoại tuyến hoặc dịch trang hiện tại
        val showTranslationStatusPill = readerPrefs.translationMode.isActive &&
            when (readerState.translationStatus) {
                is ReaderTranslationStatus.DetectingLanguage,
                is ReaderTranslationStatus.DownloadingModel,
                is ReaderTranslationStatus.Translating,
                is ReaderTranslationStatus.AlreadyVietnamese,
                is ReaderTranslationStatus.Error -> true
                else -> false
            }
        AnimatedVisibility(
            visible = showTranslationStatusPill && !showAppearancePopover,
            enter = slideInVertically(initialOffsetY = { -it }) + fadeIn(),
            exit = slideOutVertically(targetOffsetY = { -it }) + fadeOut(),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .statusBarsPadding()
                .padding(top = if (showTopChrome) 54.dp else 10.dp, start = 16.dp, end = 16.dp)
        ) {
            ReaderTranslationStatusPill(
                status = readerState.translationStatus,
                isDarkReaderPaper = isDarkReaderPaper,
                onRetry = onRetryTranslation
            )
        }

        // 3. Thẻ điều khiển Nghe Sách Mini nổi khối 3D ở PHÍA DƯỚI GIỮA MÀN HÌNH
        AnimatedVisibility(
            visible = showAudioBar,
            enter = slideInVertically(initialOffsetY = { it }) + fadeIn(),
            exit = slideOutVertically(targetOffsetY = { it }) + fadeOut(),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(horizontal = 12.dp, vertical = 14.dp)
        ) {
            IosFloatingAudioPill(
                isDarkReaderPaper = isDarkReaderPaper,
                isPlaying = isPlayingAudio,
                speechRate = if (readerPrefs.advancedCustomEnabled) {
                    readerPrefs.customSpeechRate
                } else {
                    readerPrefs.speechRate
                },
                voiceLabel = when {
                    audioPlaybackState.isSynthesizingAi && isPlayingAudio -> "Đang tạo…"
                    !activeSpeakerName.isNullOrBlank() -> activeSpeakerName
                    readerPrefs.ttsEngineType == TtsEngineType.VIENEU_NANO -> readerPrefs.vieNeuVoiceName
                    else -> readerPrefs.voiceProfile.shortLabel
                },
                sleepTimerActive = audioPlaybackState.hasActiveSleepTimer,
                sleepTimerBadge = when {
                    audioPlaybackState.sleepTimerEndOfChapter -> "Hết ch."
                    audioPlaybackState.sleepTimerRemainingMinutes > 0 -> "${audioPlaybackState.sleepTimerRemainingMinutes}p"
                    else -> null
                },
                onPrevParagraph = {
                    if (isThisBookActiveInService) {
                        BookAudioPlaybackService.prevParagraph(context)
                    } else {
                        val prev = (currentVisibleParagraphIndex() - 1).coerceAtLeast(0)
                        playFromParagraph(prev)
                    }
                },
                onTogglePlayPause = {
                    if (isPlayingAudio) {
                        BookAudioPlaybackService.pause(context)
                    } else {
                        val startIdx = if (speakingParagraphIndex in readerState.paragraphs.indices) {
                            speakingParagraphIndex
                        } else {
                            currentVisibleParagraphIndex()
                        }
                        playFromParagraph(startIdx)
                    }
                },
                onNextParagraph = {
                    if (isThisBookActiveInService) {
                        BookAudioPlaybackService.nextParagraph(context)
                    } else {
                        val next = (currentVisibleParagraphIndex() + 1)
                            .coerceAtMost((readerState.paragraphs.size - 1).coerceAtLeast(0))
                        playFromParagraph(next)
                    }
                },
                onSelectSpeed = onSelectSpeechRate,
                onOpenVoicePicker = { showPillVoicePickerSheet = true },
                onSelectSleepTimerMinutes = { mins ->
                    BookAudioPlaybackService.setSleepTimer(context, mins)
                },
                onStopAndClose = {
                    BookAudioPlaybackService.stop(context)
                    showAudioBar = false
                    isTtsReadingModeActive = false
                }
            )
        }

        // 4. Floating 3D Paper Popover for "+" (Font, A-/A+ Cỡ chữ, Lật trang, Lề/Giãn dòng, 4 thẻ vuông màu giấy)
        if (showAppearancePopover) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = { showAppearancePopover = false }
                    )
            ) {
                Box(
                    modifier = Modifier
                        .widthIn(max = 680.dp)
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .padding(top = 52.dp, end = 14.dp)
                        .align(Alignment.TopCenter),
                    contentAlignment = Alignment.TopEnd
                ) {
                    IosReaderAppearancePopover(
                        prefs = readerPrefs,
                        customFonts = customFonts,
                        translationStatus = readerState.translationStatus,
                        detectedSourceLanguageName = readerState.detectedSourceLanguageName,
                        onSelectTranslationMode = onSelectTranslationMode,
                        onSelectFont = onSelectFont,
                        onSetFontSize = onSetFontSize,
                        onDecreaseFont = { onAdjustFontSize(-1f) },
                        onIncreaseFont = { onAdjustFontSize(1f) },
                        onSelectScrollDirection = onSelectScrollDirection,
                        onSelectHorizontalPageEffect = onSelectHorizontalPageEffect,
                        onSetPageTurnSpeed = onSetPageTurnSpeed,
                        onResetPageTurnSpeed = onResetPageTurnSpeed,
                        onDecreaseMargin = { onAdjustPageMargin(-4f) },
                        onIncreaseMargin = { onAdjustPageMargin(4f) },
                        onDecreaseLineHeight = { onAdjustLineHeight(-0.1f) },
                        onIncreaseLineHeight = { onAdjustLineHeight(0.1f) },
                        onDecreaseLetterSpacing = { onAdjustLetterSpacing(-0.25f) },
                        onIncreaseLetterSpacing = { onAdjustLetterSpacing(0.25f) },
                        onSelectTheme = onSelectPaperTheme
                    )
                }
            }
        }

        // 5. Expanded 4-Tab Navigation Sheet (Mục lục · Dấu trang · Ghi chú · Hình ảnh)
        AnimatedVisibility(
            visible = showTocSheet,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.fillMaxSize()
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0x66000000))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = { showTocSheet = false }
                    )
            )
        }
        AnimatedVisibility(
            visible = showTocSheet,
            enter = slideInVertically(initialOffsetY = { it }) + fadeIn(),
            exit = slideOutVertically(targetOffsetY = { it }) + fadeOut(),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .fillMaxHeight(0.90f)
        ) {
            val currentDensity = LocalDensity.current
            val curParaIdx = currentVisibleParagraphIndex()
            val curParaRaw = readerState.paragraphs.getOrNull(curParaIdx).orEmpty()
            val curParaExcerpt = if (ReaderMediaToken.isImageParagraph(curParaRaw)) {
                "Hình minh họa trong ${readerState.currentChapterTitle.ifBlank { "chương ${readerState.currentChapterIndex + 1}" }}"
            } else {
                curParaRaw
            }
            val isCurrentPositionBookmarked = readerState.bookmarks.any {
                it.chapterIndex == readerState.currentChapterIndex && it.paragraphIndex == curParaIdx
            }
            CompositionLocalProvider(
                LocalDensity provides Density(
                    density = currentDensity.density,
                    fontScale = currentDensity.fontScale.coerceAtMost(1.0f)
                )
            ) {
                ReaderTocNotebookDrawer(
                    bookTitle = readerState.book?.title.orEmpty(),
                    chapters = readerState.toc,
                    currentChapterIndex = readerState.currentChapterIndex,
                    currentChapterTitle = readerState.currentChapterTitle,
                    currentParagraphIndex = curParaIdx,
                    isCurrentPositionBookmarked = isCurrentPositionBookmarked,
                    bookmarks = readerState.bookmarks,
                    notes = readerState.notes,
                    illustrations = readerState.bookIllustrations,
                    isDarkPaper = isDarkReaderPaper,
                    onSelectChapter = { idx ->
                        showTocSheet = false
                        val keepPlaying = isPlayingAudio
                        onSelectChapter(idx, 0, keepPlaying)
                    },
                    onJumpToLocation = { chapIdx, paraIdx ->
                        showTocSheet = false
                        val keepPlaying = isPlayingAudio
                        onSelectChapter(chapIdx, paraIdx, keepPlaying)
                    },
                    onToggleCurrentBookmark = {
                        onToggleBookmark(
                            readerState.currentChapterIndex,
                            readerState.currentChapterTitle.ifBlank { "Chương ${readerState.currentChapterIndex + 1}" },
                            curParaIdx,
                            curParaExcerpt
                        )
                    },
                    onDeleteBookmark = onDeleteBookmark,
                    onOpenAddNoteAtCurrent = {
                        showTocSheet = false
                        pendingNoteTarget = curParaIdx to curParaExcerpt
                    },
                    onDeleteNote = onDeleteNote,
                    onPreviewIllustration = { item ->
                        zoomedImageEntry = ReaderMediaToken.ImageEntry(
                            absolutePath = item.absolutePath,
                            caption = item.caption.ifBlank { item.chapterTitle }
                        )
                    },
                    onClose = { showTocSheet = false }
                )
            }
        }
    }

    // 6. iOS Audio Settings Sheet (Narrator, All Voices + Pitch Lưu/Reset, Scan 7 Characters -> OK, Ambient Sound)
    if (showAudioSettingsSheet) {
        val audioSheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = {
                showAudioSettingsSheet = false
                onHideCharacterPicker()
            },
            sheetState = audioSheetState,
            shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp),
            containerColor = MaterialTheme.colorScheme.background,
            contentColor = MaterialTheme.colorScheme.onSurface
        ) {
            val currentDensity = LocalDensity.current
            CompositionLocalProvider(
                LocalDensity provides Density(
                    density = currentDensity.density,
                    fontScale = currentDensity.fontScale.coerceAtMost(1.0f)
                )
            ) {
                ReaderAudioSettingsSheetContent(
                    readerPrefs = readerPrefs,
                    availableDeviceVoices = audioPlaybackState.availableDeviceVoices,
                    isScanningCharacters = readerState.isScanningCharacters,
                    scannedCharacters = readerState.scannedCharacters,
                    showCharacterVoicePicker = readerState.showCharacterVoicePicker,
                    savedCharacterAssignments = readerState.characterVoiceAssignments,
                    activePreviewTag = audioPlaybackState.activePreviewTag,
                    onSelectNarratorVoice = onSelectNarratorVoice,
                    onSelectSystemVoice = onSelectSystemVoice,
                    onRefreshDeviceVoices = {
                        BookAudioPlaybackService.refreshDeviceVoices(context)
                    },
                    onPreviewSystemVoice = { voiceName ->
                        BookAudioPlaybackService.previewVoice(
                            context = context,
                            profile = readerPrefs.voiceProfile,
                            pitch = readerPrefs.resolvePlaybackPitch(readerPrefs.voiceProfile),
                            rate = readerPrefs.resolvePlaybackRate(readerPrefs.voiceProfile),
                            pauseMs = readerPrefs.sentencePauseMs,
                            systemVoiceName = voiceName,
                            previewTag = "device_voice_${voiceName.orEmpty()}"
                        )
                    },
                    onToggleAdvancedCustom = { enabled ->
                        if (enabled && isAnyAudioPlaying) {
                            BookAudioPlaybackService.pause(context)
                        }
                        onToggleAdvancedCustom(enabled)
                    },
                    onAdvancedPitchChanged = onAdvancedPitchChanged,
                    onAdvancedRateChanged = onAdvancedRateChanged,
                    onSentencePauseChanged = onSentencePauseChanged,
                    onPreviewAdvanced = { pitch, rate, pauseMs ->
                        BookAudioPlaybackService.previewVoice(
                            context = context,
                            profile = readerPrefs.voiceProfile,
                            pitch = pitch,
                            rate = rate,
                            pauseMs = pauseMs,
                            systemVoiceName = readerPrefs.selectedSystemVoiceName,
                            previewTag = "reader_advanced_preview"
                        )
                    },
                    onResetAdvancedDefaults = onResetAdvancedDefaults,
                    onPreviewVoice = { profile, pitch ->
                        BookAudioPlaybackService.previewVoice(
                            context = context,
                            profile = profile,
                            pitch = pitch,
                            pauseMs = readerPrefs.sentencePauseMs,
                            previewTag = "reader_narrator_sys"
                        )
                    },
                    onToggleCharacterVoicesEnabled = onToggleCharacterVoicesEnabled,
                    onScanCharactersClick = onScanCharacters,
                    onToggleCharacterPickerExpanded = onToggleCharacterPickerExpanded,
                    onConfirmCharacterAssignments = onConfirmCharacterAssignments,
                    onSelectAmbientSound = onSelectAmbientSound,
                    onChangeAmbientVolume = onChangeAmbientVolume,
                    customAmbientTracks = customAmbientTracks,
                    onImportCustomAmbientClick = onImportCustomAmbientClick,
                    onSelectCustomAmbient = onSelectCustomAmbient,
                    onDeleteCustomAmbient = onDeleteCustomAmbient,
                    vieNeuModelState = vieNeuModelState,
                    vieNeuVoices = vieNeuVoices,
                    vieNeuCloneState = vieNeuCloneState,
                    isSynthesizingAi = audioPlaybackState.isSynthesizingAi,
                    onSelectTtsEngine = onSelectTtsEngine,
                    onSelectVieNeuVoice = onSelectVieNeuVoice,
                    onDeleteCustomVieNeuVoice = onDeleteCustomVieNeuVoice,
                    onSelectVieNeuSteps = onSelectVieNeuSteps,
                    onSelectVieNeuCfg = onSelectVieNeuCfg,
                    onToggleVieNeuClarityBoost = onToggleVieNeuClarityBoost,
                    onDownloadVieNeuModels = onDownloadVieNeuModels,
                    onCancelVieNeuDownload = onCancelVieNeuDownload,
                    onDeleteVieNeuModels = onDeleteVieNeuModels,
                    onPreviewVieNeuVoice = { voiceName, steps, speed ->
                        BookAudioPlaybackService.previewVieNeuVoice(
                            context = context,
                            voiceName = voiceName,
                            steps = steps,
                            speed = speed,
                            previewTag = "reader_vieneu_preview"
                        )
                    },
                    onPreviewVieNeuLibraryVoice = { voiceName, steps, speed, tag ->
                        BookAudioPlaybackService.previewVieNeuVoice(
                            context = context,
                            voiceName = voiceName,
                            steps = steps,
                            speed = speed,
                            previewTag = tag
                        )
                    },
                    onPreviewVieNeuCloneDraft = { steps, speed ->
                        BookAudioPlaybackService.previewVieNeuVoice(
                            context = context,
                            voiceName = VieNeuVoiceRepository.DRAFT_VOICE_KEY,
                            steps = steps,
                            speed = speed,
                            previewTag = "reader_vieneu_preview_clone_draft"
                        )
                    },
                    onImportVieNeuCloneAudio = onImportVieNeuCloneAudio,
                    onUpdateVieNeuCloneVoiceName = onUpdateVieNeuCloneVoiceName,
                    onCreateClonedVieNeuVoice = onCreateClonedVieNeuVoice,
                    onSaveClonedVieNeuVoice = onSaveClonedVieNeuVoice,
                    pronunciationRuleCount = bookPronunciationRules.size + globalPronunciationRules.size,
                    onOpenPronunciationDictionary = {
                        BookAudioPlaybackService.stopPreview(context)
                        showPronunciationSheet = true
                    },
                    onClose = {
                        BookAudioPlaybackService.stopPreview(context)
                        showAudioSettingsSheet = false
                        onHideCharacterPicker()
                    }
                )
            }
        }
    }

    // 6.5 Cửa sổ trượt từ dưới lên "Sửa cách đọc" (Pronunciation Dictionary)
    if (showPronunciationSheet) {
        val pronunciationSheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        val isDarkSheet = isSystemInDarkTheme() || MaterialTheme.colorScheme.background.red < 0.25f
        val sheetContainerColor = if (isDarkSheet) Color(0xFF18181B) else Color(0xFFF2F2F7)
        ModalBottomSheet(
            onDismissRequest = {
                BookAudioPlaybackService.stopPreview(context)
                showPronunciationSheet = false
            },
            sheetState = pronunciationSheetState,
            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
            containerColor = sheetContainerColor,
            contentColor = MaterialTheme.colorScheme.onSurface,
            dragHandle = {
                BottomSheetDefaults.DragHandle(
                    color = if (isDarkSheet) Color(0xFF52525B) else Color(0xFFC7C7CC)
                )
            }
        ) {
            val currentDensity = LocalDensity.current
            CompositionLocalProvider(
                LocalDensity provides Density(
                    density = currentDensity.density,
                    fontScale = currentDensity.fontScale.coerceAtMost(1.0f)
                )
            ) {
                PronunciationDictionarySheetContent(
                    bookId = currentBookId,
                    bookRules = bookPronunciationRules,
                    globalRules = globalPronunciationRules,
                    isPreviewingPhrase = audioPlaybackState.activePreviewTag == BookAudioPlaybackService.PRONUNCIATION_PREVIEW_TAG,
                    isSynthesizingPreview = audioPlaybackState.isSynthesizingAi,
                    onSaveRule = { sourceText, spokenText, scope, editingRuleId ->
                        coroutineScope.launch(kotlinx.coroutines.Dispatchers.IO) {
                            PronunciationDictionaryManager.upsertRule(
                                context = context,
                                sourceText = sourceText,
                                spokenText = spokenText,
                                scope = scope,
                                bookId = currentBookId,
                                editingRuleId = editingRuleId
                            )
                        }
                    },
                    onDeleteRule = { ruleId ->
                        coroutineScope.launch(kotlinx.coroutines.Dispatchers.IO) {
                            PronunciationDictionaryManager.deleteRule(context, ruleId)
                        }
                    },
                    onPreviewPhrase = { phrase ->
                        BookAudioPlaybackService.previewPronunciationPhrase(
                            context = context,
                            phraseText = phrase
                        )
                    },
                    onClose = {
                        BookAudioPlaybackService.stopPreview(context)
                        showPronunciationSheet = false
                    }
                )
            }
        }
    }

    // 7. Cửa sổ nổi khối 3D bo tròn chọn giọng đọc nhanh khi nhấn vào tên giọng trên thanh viên thuốc nghe sách
    if (showPillVoicePickerSheet) {
        Dialog(
            onDismissRequest = { showPillVoicePickerSheet = false },
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            val popupBg = if (isDarkReaderPaper) Color(0xFF1F1F23) else neoPaperSurfaceColor()
            val popupBorder = if (isDarkReaderPaper) NeoInkDark else neoInkBorderColor()
            val popupShadow = if (isDarkReaderPaper) NeoShadowDark else neoHardShadowColor()
            val cardShape = RoundedCornerShape(22.dp)

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = { showPillVoicePickerSheet = false }
                    )
                    .navigationBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 20.dp),
                contentAlignment = Alignment.BottomCenter
            ) {
                Box(
                    modifier = Modifier
                        .widthIn(max = 460.dp)
                        .fillMaxWidth()
                        .padding(end = 4.dp, bottom = 4.dp)
                        .neoHardOffsetShadow(
                            cornerRadius = 22.dp,
                            offsetX = 4.dp,
                            offsetY = 4.dp,
                            shadowColor = popupShadow
                        )
                        .clip(cardShape)
                        .background(popupBg)
                        .border(width = 1.8.dp, color = popupBorder, shape = cardShape)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = {}
                        )
                ) {
                    ReaderPillVoicePickerSheetContent(
                        isDarkReaderPaper = isDarkReaderPaper,
                        readerPrefs = readerPrefs,
                        vieNeuVoices = vieNeuVoices,
                        activePreviewTag = audioPlaybackState.activePreviewTag,
                        isSynthesizingAi = audioPlaybackState.isSynthesizingAi,
                        onSelectVieNeuVoice = { name ->
                            BookAudioPlaybackService.stopPreview(context)
                            onSelectVieNeuVoice(name)
                            showPillVoicePickerSheet = false
                        },
                        onPreviewVieNeuVoice = { voice ->
                            val previewSpeed = if (readerPrefs.advancedCustomEnabled) {
                                readerPrefs.customSpeechRate
                            } else {
                                readerPrefs.speechRate
                            }
                            BookAudioPlaybackService.previewVieNeuVoice(
                                context = context,
                                voiceName = voice.name,
                                steps = voice.preferredSteps ?: readerPrefs.vieNeuSteps,
                                speed = previewSpeed,
                                previewTag = "vieneu_lib_${voice.name}"
                            )
                        },
                        onDeleteCustomVieNeuVoice = onDeleteCustomVieNeuVoice,
                        onSelectNarratorVoice = { profile ->
                            onSelectNarratorVoice(profile)
                            showPillVoicePickerSheet = false
                        },
                        onClose = {
                            BookAudioPlaybackService.stopPreview(context)
                            showPillVoicePickerSheet = false
                        }
                    )
                }
            }
        }
    }

    // 8. Full-screen interactive Zoom Lightbox for EPUB/PDF charts, diagrams & illustrations
    // (Must live at top-level of BookReaderScreen, outside showPillVoicePickerSheet!)
    val activeZoomImage = zoomedImageEntry
    if (activeZoomImage != null) {
        ReaderImageLightboxDialog(
            entry = activeZoomImage,
            onDismiss = { zoomedImageEntry = null }
        )
    }

    // 9. Paragraph Long-Press Quick Action Dialog (Bookmark / Add Note — never auto-plays TTS)
    val actionParaIdx = paragraphActionTarget
    if (actionParaIdx != null) {
        val rawPara = readerState.paragraphs.getOrNull(actionParaIdx).orEmpty()
        val excerpt = if (ReaderMediaToken.isImageParagraph(rawPara)) {
            "Hình minh họa"
        } else {
            rawPara.trim()
        }
        val alreadyBookmarked = readerState.bookmarks.any {
            it.chapterIndex == readerState.currentChapterIndex && it.paragraphIndex == actionParaIdx
        }
        Dialog(onDismissRequest = { paragraphActionTarget = null }) {
            Surface(
                shape = RoundedCornerShape(22.dp),
                color = if (isDarkReaderPaper) Color(0xFF1F1F23) else Color.White,
                shadowElevation = 8.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = "Thao tác đoạn văn",
                        fontSize = 16.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = if (isDarkReaderPaper) Color.White else Color(0xFF18181B)
                    )
                    if (excerpt.isNotBlank()) {
                        Text(
                            text = "“${excerpt.take(120)}${if (excerpt.length > 120) "…" else ""}”",
                            fontSize = 12.5.sp,
                            lineHeight = 18.sp,
                            color = if (isDarkReaderPaper) Color(0xFFA1A1AA) else Color(0xFF52525B),
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Surface(
                            onClick = {
                                onToggleBookmark(
                                    readerState.currentChapterIndex,
                                    readerState.currentChapterTitle.ifBlank { "Chương ${readerState.currentChapterIndex + 1}" },
                                    actionParaIdx,
                                    excerpt
                                )
                                paragraphActionTarget = null
                            },
                            shape = RoundedCornerShape(14.dp),
                            color = if (isDarkReaderPaper) Color(0xFF2B2B30) else Color(0xFFF3F4F6),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("reader_para_action_bookmark")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center
                            ) {
                                Icon(
                                    imageVector = if (alreadyBookmarked) Icons.Rounded.Bookmark else Icons.Rounded.BookmarkBorder,
                                    contentDescription = null,
                                    tint = Color(0xFFA81E2B),
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = if (alreadyBookmarked) "Bỏ dấu trang" else "Dấu trang",
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (isDarkReaderPaper) Color.White else Color(0xFF18181B),
                                    maxLines = 1
                                )
                            }
                        }
                        Surface(
                            onClick = {
                                paragraphActionTarget = null
                                pendingNoteTarget = actionParaIdx to excerpt
                            },
                            shape = RoundedCornerShape(14.dp),
                            color = Color(0xFFA81E2B),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("reader_para_action_note")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.EditNote,
                                    contentDescription = null,
                                    tint = Color.White,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = "Ghi chú",
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    // 10. Add Note / Highlight Dialog
    val noteTarget = pendingNoteTarget
    if (noteTarget != null) {
        var noteInput by remember(noteTarget) { mutableStateOf("") }
        Dialog(onDismissRequest = { pendingNoteTarget = null }) {
            Surface(
                shape = RoundedCornerShape(22.dp),
                color = if (isDarkReaderPaper) Color(0xFF1F1F23) else Color.White,
                shadowElevation = 8.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = "Thêm ghi chú",
                        fontSize = 17.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = if (isDarkReaderPaper) Color.White else Color(0xFF18181B)
                    )
                    if (noteTarget.second.isNotBlank()) {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = if (isDarkReaderPaper) Color(0xFF28282D) else Color(0xFFF6F6F8)
                        ) {
                            Text(
                                text = noteTarget.second.take(140),
                                fontSize = 12.sp,
                                lineHeight = 17.sp,
                                color = if (isDarkReaderPaper) Color(0xFFA1A1AA) else Color(0xFF52525B),
                                maxLines = 3,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(10.dp)
                            )
                        }
                    }
                    OutlinedTextField(
                        value = noteInput,
                        onValueChange = { noteInput = it },
                        placeholder = { Text("Nhập nội dung ghi chú của bạn…", fontSize = 13.sp) },
                        minLines = 3,
                        maxLines = 5,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("reader_add_note_input")
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        TextButton(onClick = { pendingNoteTarget = null }) {
                            Text("Hủy", fontWeight = FontWeight.SemiBold)
                        }
                        Spacer(modifier = Modifier.width(6.dp))
                        Button(
                            onClick = {
                                if (noteInput.isNotBlank()) {
                                    onAddNote(
                                        readerState.currentChapterIndex,
                                        readerState.currentChapterTitle.ifBlank { "Chương ${readerState.currentChapterIndex + 1}" },
                                        noteTarget.first,
                                        noteTarget.second,
                                        noteInput
                                    )
                                    pendingNoteTarget = null
                                }
                            },
                            enabled = noteInput.isNotBlank(),
                            shape = RoundedCornerShape(999.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFA81E2B)),
                            modifier = Modifier.testTag("reader_save_note_button")
                        ) {
                            Text("Lưu ghi chú", fontWeight = FontWeight.Bold, color = Color.White)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ChapterTitleBlock(
    bookTitle: String,
    chapterTitle: String,
    fontSize: Float,
    letterSpacingSp: Float,
    fontFamily: FontFamily,
    inkColor: Color,
    subtleInk: Color
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 6.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Text(
            text = bookTitle,
            fontSize = 11.sp,
            lineHeight = 14.sp,
            fontFamily = fontFamily,
            color = subtleInk,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = chapterTitle,
            fontSize = (fontSize + 3f).coerceAtMost(50f).sp,
            lineHeight = ((fontSize + 3f).coerceAtMost(50f) * 1.25f).sp,
            letterSpacing = letterSpacingSp.sp,
            fontFamily = fontFamily,
            fontWeight = FontWeight.Bold,
            color = inkColor
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ReaderParagraphBox(
    text: String,
    translatedText: String? = null,
    translationMode: ReaderTranslationMode = ReaderTranslationMode.OFF,
    isPendingTranslation: Boolean = false,
    fontSize: Float,
    lineHeightMultiplier: Float = 1.56f,
    lineHeightSp: androidx.compose.ui.unit.TextUnit,
    letterSpacingSp: androidx.compose.ui.unit.TextUnit,
    fontFamily: FontFamily,
    inkColor: Color,
    highlighted: Boolean,
    activeSentenceText: String? = null,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null,
    onPagedTapZone: ((tapFraction: Float) -> Unit)? = null
) {
    val highlightBg = if (highlighted) {
        IosBlue.copy(alpha = 0.08f)
    } else {
        Color.Transparent
    }
    val sentenceHighlightBg = IosOrange.copy(alpha = 0.34f)

    // Xác định đoạn văn bản sẽ áp dụng tô sáng TTS:
    // - Tắt: tô sáng trên văn bản gốc
    // - Dịch đè: thay thế hoàn toàn bằng tiếng Việt và tô sáng trên bản dịch
    // - Dịch song ngữ: chỉ tô sáng trên phần tiếng Việt bên dưới (bỏ qua ngoại ngữ phía trên)
    val effectiveSingleText = if (translationMode == ReaderTranslationMode.REPLACE) {
        translatedText?.takeIf { it.isNotBlank() } ?: text
    } else {
        text
    }
    val highlightTargetText = when (translationMode) {
        ReaderTranslationMode.BILINGUAL -> translatedText?.takeIf { it.isNotBlank() } ?: text
        else -> effectiveSingleText
    }

    val annotated = remember(highlightTargetText, highlighted, activeSentenceText, sentenceHighlightBg) {
        if (!highlighted || activeSentenceText.isNullOrBlank()) {
            null
        } else {
            val matchRange = findActiveSentenceRange(highlightTargetText, activeSentenceText)
            if (matchRange != null) {
                buildAnnotatedString {
                    append(highlightTargetText)
                    addStyle(
                        style = SpanStyle(
                            background = sentenceHighlightBg,
                            fontWeight = FontWeight.SemiBold
                        ),
                        start = matchRange.first,
                        end = matchRange.last + 1
                    )
                }
            } else {
                null
            }
        }
    }
    val latestOnPagedTapZone by rememberUpdatedState(onPagedTapZone)
    val latestOnLongClick by rememberUpdatedState(onLongClick)
    val interactionModifier = if (onPagedTapZone != null) {
        Modifier.pointerInput(Unit) {
            detectTapGestures(
                onTap = { offset ->
                    val w = size.width.coerceAtLeast(1).toFloat()
                    latestOnPagedTapZone?.invoke((offset.x / w).coerceIn(0f, 1f))
                },
                onLongPress = {
                    latestOnLongClick?.invoke()
                }
            )
        }
    } else {
        Modifier.combinedClickable(
            interactionSource = remember { MutableInteractionSource() },
            indication = null,
            onClick = onClick,
            onLongClick = onLongClick
        )
    }

    if (translationMode == ReaderTranslationMode.BILINGUAL) {
        val viFontSize = (fontSize * 0.88f).coerceAtLeast(12f)
        val viLineHeightSp = (viFontSize * lineHeightMultiplier).sp
        val viInk = inkColor.copy(alpha = 0.78f)
        val hasVietnamese = !translatedText.isNullOrBlank()
        val viAccentColor = if (highlighted) IosBlue.copy(alpha = 0.85f) else IosBlue.copy(alpha = 0.36f)

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .then(interactionModifier),
            verticalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            // Đoạn gốc ngoại ngữ phía trên (không tô sáng khi TTS đang đọc phần dịch song ngữ)
            Text(
                text = text,
                fontSize = fontSize.sp,
                lineHeight = lineHeightSp,
                letterSpacing = letterSpacingSp,
                fontFamily = fontFamily,
                color = inkColor,
                textAlign = TextAlign.Justify
            )

            // Đoạn dịch Tiếng Việt song song ngay bên dưới (cỡ nhỏ hơn ~12%, màu dịu hơn, tô sáng TTS chính xác)
            if (hasVietnamese) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(highlightBg)
                        .padding(
                            horizontal = if (highlighted) 8.dp else 2.dp,
                            vertical = if (highlighted) 5.dp else 1.dp
                        ),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .width(2.dp)
                            .height(18.dp)
                            .padding(top = 3.dp)
                            .clip(CircleShape)
                            .background(viAccentColor)
                    )
                    if (annotated != null) {
                        Text(
                            text = annotated,
                            fontSize = viFontSize.sp,
                            lineHeight = viLineHeightSp,
                            letterSpacing = letterSpacingSp,
                            fontFamily = fontFamily,
                            color = viInk,
                            textAlign = TextAlign.Justify,
                            modifier = Modifier.weight(1f)
                        )
                    } else {
                        Text(
                            text = translatedText.orEmpty(),
                            fontSize = viFontSize.sp,
                            lineHeight = viLineHeightSp,
                            letterSpacing = letterSpacingSp,
                            fontFamily = fontFamily,
                            color = viInk,
                            textAlign = TextAlign.Justify,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            } else if (isPendingTranslation) {
                Text(
                    text = "Đang dịch…",
                    fontSize = (viFontSize - 2f).coerceAtLeast(11f).sp,
                    lineHeight = (viFontSize * 1.2f).sp,
                    fontFamily = fontFamily,
                    color = inkColor.copy(alpha = 0.42f),
                    modifier = Modifier.padding(start = 10.dp)
                )
            }
        }
        return
    }

    val effectiveInk = if (translationMode == ReaderTranslationMode.REPLACE && isPendingTranslation) {
        inkColor.copy(alpha = 0.68f)
    } else {
        inkColor
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(highlightBg)
            .then(interactionModifier)
            .padding(
                horizontal = if (highlighted) 8.dp else 0.dp,
                vertical = if (highlighted) 5.dp else 0.dp
            )
    ) {
        if (annotated != null) {
            Text(
                text = annotated,
                fontSize = fontSize.sp,
                lineHeight = lineHeightSp,
                letterSpacing = letterSpacingSp,
                fontFamily = fontFamily,
                color = effectiveInk,
                textAlign = TextAlign.Justify
            )
        } else {
            Text(
                text = effectiveSingleText,
                fontSize = fontSize.sp,
                lineHeight = lineHeightSp,
                letterSpacing = letterSpacingSp,
                fontFamily = fontFamily,
                color = effectiveInk,
                textAlign = TextAlign.Justify
            )
        }
    }
}

@Composable
private fun ChapterFooterNavigation(
    currentChapterIndex: Int,
    totalChapters: Int,
    inkColor: Color,
    subtleInk: Color,
    subtleSurface: Color,
    onPrevChapter: () -> Unit,
    onNextChapter: () -> Unit
) {
    val hasPrev = currentChapterIndex > 0
    val hasNext = currentChapterIndex + 1 < totalChapters
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 20.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (hasPrev) {
            NeoBrutalistPressBox(
                onClick = onPrevChapter,
                isPill = true,
                shadowOffset = 3.dp,
                pressDepth = 2.dp,
                borderWidth = 1.5.dp,
                containerColor = subtleSurface,
                borderColor = inkColor,
                shadowColor = inkColor,
                modifier = Modifier.testTag("reader_prev_chapter_button")
            ) {
                Text(
                    text = "← Chương trước",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    color = inkColor,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                )
            }
        } else {
            Spacer(modifier = Modifier.width(1.dp))
        }

        Text(
            text = "${currentChapterIndex + 1} / $totalChapters",
            fontSize = 11.sp,
            color = subtleInk
        )

        if (hasNext) {
            NeoBrutalistPressBox(
                onClick = onNextChapter,
                isPill = true,
                shadowOffset = 3.dp,
                pressDepth = 2.dp,
                borderWidth = 1.5.dp,
                containerColor = subtleSurface,
                borderColor = inkColor,
                shadowColor = inkColor,
                modifier = Modifier.testTag("reader_next_chapter_button")
            ) {
                Text(
                    text = "Chương sau →",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    color = inkColor,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                )
            }
        } else {
            Spacer(modifier = Modifier.width(1.dp))
        }
    }
}

/**
 * 32dp x 32dp Swiss Neo-Brutalist 3D Rounded-Square Keycap Icon Button
 * (`1.5.dp` solid ink border, `2.dp` hard offset shadow, tactile `translate(2dp, 2dp)` press depression).
 */
@Composable
private fun Reader3DKeycapButton(
    onClick: () -> Unit,
    containerColor: Color,
    borderColor: Color,
    shadowColor: Color,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    NeoBrutalistPressBox(
        onClick = onClick,
        cornerRadius = 9.dp,
        shadowOffset = 2.dp,
        pressDepth = 2.dp,
        borderWidth = 1.5.dp,
        containerColor = containerColor,
        borderColor = borderColor,
        shadowColor = shadowColor,
        modifier = modifier.size(34.dp)
    ) {
        content()
    }
}

// ==================== PHẦN 6: DỊCH THUẬT TẠI CHỖ (ML Kit dịch đè, dịch song ngữ & bộ nhớ đệm) ====================

@Composable
private fun ReaderTranslationStatusPill(
    status: ReaderTranslationStatus,
    isDarkReaderPaper: Boolean,
    onRetry: () -> Unit
) {
    val pillBg = if (isDarkReaderPaper) Color(0xFF1F1F23) else Color(0xFFFAF7F0)
    val borderCol = if (isDarkReaderPaper) NeoInkDark else NeoInkLight
    val shadowCol = if (isDarkReaderPaper) NeoShadowDark else NeoShadowLight
    val ink = if (isDarkReaderPaper) Color(0xFFF4F1EA) else NeoInkLight

    val (message, showSpinner, isError) = when (status) {
        is ReaderTranslationStatus.DetectingLanguage -> Triple("Đang nhận diện ngôn ngữ…", true, false)
        is ReaderTranslationStatus.DownloadingModel -> Triple(
            "Đang tải gói dịch ngoại tuyến (${status.sourceLanguageName})…",
            true,
            false
        )
        is ReaderTranslationStatus.Translating -> Triple(
            "Đang dịch ${status.sourceLanguageName} (${status.completed}/${status.total})…",
            true,
            false
        )
        is ReaderTranslationStatus.AlreadyVietnamese -> Triple("Sách đã là Tiếng Việt", false, false)
        is ReaderTranslationStatus.Error -> Triple(status.message, false, true)
        else -> return
    }

    val shape = CircleShape
    Row(
        modifier = Modifier
            .padding(end = 2.dp, bottom = 2.dp)
            .neoHardOffsetShadow(
                cornerRadius = 999.dp,
                offsetX = 2.dp,
                offsetY = 2.dp,
                shadowColor = shadowCol
            )
            .clip(shape)
            .background(pillBg)
            .border(1.4.dp, borderCol, shape)
            .padding(horizontal = 12.dp, vertical = 6.dp)
            .testTag("reader_translation_status_pill"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(7.dp)
    ) {
        if (showSpinner) {
            CircularProgressIndicator(
                modifier = Modifier.size(13.dp),
                strokeWidth = 2.dp,
                color = IosBlue
            )
        } else {
            Icon(
                imageVector = Icons.Rounded.Translate,
                contentDescription = null,
                tint = if (isError) IosOrange else IosBlue,
                modifier = Modifier.size(14.dp)
            )
        }
        Text(
            text = message,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            color = ink,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.widthIn(max = 220.dp)
        )
        if (isError) {
            Text(
                text = "Thử lại",
                fontSize = 11.sp,
                fontWeight = FontWeight.ExtraBold,
                color = IosBlue,
                modifier = Modifier
                    .clip(CircleShape)
                    .clickable(onClick = onRetry)
                    .padding(horizontal = 6.dp, vertical = 2.dp)
                    .testTag("reader_translation_retry_button")
            )
        }
    }
}

// ==================== PHẦN 5: GIỌNG ĐỌC OFFLINE VIENEU-TTS (Engine ONNX, bảng âm vị G2P, trình phát & highlight) ====================

/**
 * Định vị câu đang đọc trong đoạn văn gốc để tô sáng chính xác từng câu.
 */
private fun findActiveSentenceRange(paragraph: String, sentence: String): IntRange? {
    val query = sentence.trim()
    if (query.isEmpty() || paragraph.isEmpty()) return null

    // 1. Khớp trực tiếp (không phân biệt hoa/thường)
    val directIdx = paragraph.indexOf(query, ignoreCase = true)
    if (directIdx >= 0) {
        return directIdx until (directIdx + query.length).coerceAtMost(paragraph.length)
    }

    // 2. Khớp theo tiền tố 3-4 từ đầu tiên (hữu ích khi văn bản đã qua chuẩn hóa chữ viết tắt)
    val words = query.split(Regex("\\s+")).filter { it.length >= 2 }
    if (words.isEmpty()) return null
    val anchor = words.take(3).joinToString(" ")
    val startIdx = paragraph.indexOf(anchor, ignoreCase = true)
        .takeIf { it >= 0 }
        ?: paragraph.indexOf(words.first(), ignoreCase = true)
    if (startIdx < 0) return null

    var endIdx = startIdx + anchor.length
    while (endIdx < paragraph.length) {
        val ch = paragraph[endIdx]
        endIdx++
        if (ch == '.' || ch == '!' || ch == '?' || ch == '…' || ch == '\n') break
    }
    val safeEnd = (endIdx - 1).coerceIn(startIdx, paragraph.lastIndex)
    return startIdx..safeEnd
}

/**
 * Thẻ điều khiển Nghe Sách Mini nổi khối 3D (Swiss Neo-Brutalist Art-Paper Floating Card)
 * đặt gọn gàng ở phía dưới giữa màn hình:
 * - 3 nút phím vuông nổi khối 3D: Lùi | Phát/Tạm dừng (Xanh Cobalt #1D5CD6) | Tiến
 * - Nút viên thuốc 3D chỉnh Tốc độ (1.0x...) & Giọng đọc (Nữ 1, Nam...)
 * - Nút Đồng hồ hẹn giờ tự tắt & Nút Dừng X
 */
@Composable
private fun IosFloatingAudioPill(
    isDarkReaderPaper: Boolean,
    isPlaying: Boolean,
    speechRate: Float,
    voiceLabel: String,
    sleepTimerActive: Boolean,
    sleepTimerBadge: String?,
    onPrevParagraph: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onNextParagraph: () -> Unit,
    onSelectSpeed: (Float) -> Unit,
    onOpenVoicePicker: () -> Unit,
    onSelectSleepTimerMinutes: (Int) -> Unit,
    onStopAndClose: () -> Unit
) {
    val cardShape = RoundedCornerShape(16.dp)
    val cardBg = if (isDarkReaderPaper) Color(0xFF1F1F23) else Color(0xFFFAF7F0)
    val keyBg = if (isDarkReaderPaper) Color(0xFF28282E) else Color(0xFFF3EFE6)
    val inkColor = if (isDarkReaderPaper) Color(0xFFF4F1EA) else NeoInkLight
    val borderColor = if (isDarkReaderPaper) NeoInkDark else NeoInkLight
    val shadowColor = if (isDarkReaderPaper) NeoShadowDark else NeoShadowLight
    var showSpeedMenu by remember { mutableStateOf(false) }
    var showTimerMenu by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .padding(end = 3.dp, bottom = 3.dp)
            .neoHardOffsetShadow(
                cornerRadius = 16.dp,
                offsetX = 3.dp,
                offsetY = 3.dp,
                shadowColor = shadowColor
            )
            .clip(cardShape)
            .background(cardBg)
            .border(
                width = 1.5.dp,
                color = borderColor,
                shape = cardShape
            )
            .padding(horizontal = 10.dp, vertical = 8.dp)
            .testTag("reader_floating_audio_pill"),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(7.dp)
    ) {
        // Row 1: 3 Tactile 3D Keycaps (Lùi | Phát/Tạm dừng Xanh Cobalt | Tiến) + Speed + Voice + Timer + Stop
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            NeoBrutalistPressBox(
                onClick = onPrevParagraph,
                cornerRadius = 9.dp,
                shadowOffset = 2.dp,
                pressDepth = 2.dp,
                borderWidth = 1.5.dp,
                containerColor = keyBg,
                borderColor = borderColor,
                shadowColor = shadowColor,
                modifier = Modifier
                    .size(34.dp)
                    .testTag("audio_prev_button")
            ) {
                Icon(
                    imageVector = Icons.Rounded.SkipPrevious,
                    contentDescription = "Lùi đoạn",
                    tint = inkColor,
                    modifier = Modifier.size(18.dp)
                )
            }

            NeoBrutalistPressBox(
                onClick = onTogglePlayPause,
                cornerRadius = 10.dp,
                shadowOffset = 2.dp,
                pressDepth = 2.dp,
                borderWidth = 1.5.dp,
                containerColor = IosBlue,
                borderColor = borderColor,
                shadowColor = shadowColor,
                modifier = Modifier
                    .size(36.dp)
                    .testTag("audio_play_pause_button")
            ) {
                Icon(
                    imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                    contentDescription = if (isPlaying) "Tạm dừng" else "Phát",
                    tint = Color.White,
                    modifier = Modifier.size(20.dp)
                )
            }

            NeoBrutalistPressBox(
                onClick = onNextParagraph,
                cornerRadius = 9.dp,
                shadowOffset = 2.dp,
                pressDepth = 2.dp,
                borderWidth = 1.5.dp,
                containerColor = keyBg,
                borderColor = borderColor,
                shadowColor = shadowColor,
                modifier = Modifier
                    .size(34.dp)
                    .testTag("audio_next_button")
            ) {
                Icon(
                    imageVector = Icons.Rounded.SkipNext,
                    contentDescription = "Tới đoạn",
                    tint = inkColor,
                    modifier = Modifier.size(18.dp)
                )
            }

            Box(
                modifier = Modifier
                    .width(1.dp)
                    .height(20.dp)
                    .background(borderColor.copy(alpha = 0.28f))
            )

            // 3D Speed Pill (xổ lên danh sách chọn số tốc độ bước 0.1)
            Box {
                NeoBrutalistPressBox(
                    onClick = { showSpeedMenu = true },
                    isPill = true,
                    shadowOffset = 2.dp,
                    pressDepth = 2.dp,
                    borderWidth = 1.5.dp,
                    containerColor = if (showSpeedMenu) IosOrange else keyBg,
                    borderColor = borderColor,
                    shadowColor = shadowColor,
                    modifier = Modifier
                        .height(31.dp)
                        .testTag("audio_speed_button")
                ) {
                    Row(
                        modifier = Modifier.padding(start = 8.dp, end = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            text = LibraryManager.formatSpeechRate(speechRate),
                            fontSize = 11.5.sp,
                            lineHeight = 14.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = if (showSpeedMenu) NeoInkLight else inkColor,
                            maxLines = 1,
                            softWrap = false
                        )
                        Icon(
                            imageVector = Icons.Rounded.UnfoldMore,
                            contentDescription = "Chọn tốc độ đọc",
                            tint = if (showSpeedMenu) NeoInkLight else inkColor.copy(alpha = 0.72f),
                            modifier = Modifier.size(12.dp)
                        )
                    }
                }

                Neo3DDropdownMenu(
                    expanded = showSpeedMenu,
                    onDismissRequest = { showSpeedMenu = false },
                    containerColor = cardBg,
                    borderColor = borderColor,
                    shadowColor = shadowColor,
                    modifier = Modifier
                        .width(136.dp)
                        .testTag("audio_speed_menu")
                ) {
                    val speedOptions = LibraryManager.SPEECH_RATE_PICKER_OPTIONS
                    val speedScrollState = rememberScrollState()
                    val density = LocalDensity.current
                    LaunchedEffect(showSpeedMenu) {
                        if (showSpeedMenu) {
                            val selectedIndex = speedOptions
                                .indexOfFirst { kotlin.math.abs(it - speechRate) < 0.05f }
                                .takeIf { it >= 0 }
                                ?: speedOptions.indexOf(1.0f).coerceAtLeast(0)
                            val itemHeightPx = with(density) { 48.dp.roundToPx() }
                            speedScrollState.scrollTo(((selectedIndex - 2).coerceAtLeast(0)) * itemHeightPx)
                        }
                    }

                    Text(
                        text = "Tốc độ đọc",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = inkColor.copy(alpha = 0.65f),
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                    )
                    HorizontalDivider(
                        thickness = 0.8.dp,
                        color = borderColor.copy(alpha = 0.18f)
                    )
                    Column(
                        modifier = Modifier
                            .heightIn(max = 264.dp)
                            .verticalScroll(speedScrollState)
                    ) {
                        speedOptions.forEach { rateOption ->
                            val isSelected = kotlin.math.abs(rateOption - speechRate) < 0.04f
                            val rateLabel = LibraryManager.formatSpeechRate(rateOption)
                            DropdownMenuItem(
                                text = {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(
                                            text = rateLabel,
                                            fontSize = 13.sp,
                                            fontWeight = if (isSelected) FontWeight.ExtraBold else FontWeight.SemiBold,
                                            color = if (isSelected) IosBlue else inkColor
                                        )
                                        if (isSelected) {
                                            Icon(
                                                imageVector = Icons.Rounded.Check,
                                                contentDescription = "Đang chọn",
                                                tint = IosBlue,
                                                modifier = Modifier.size(16.dp)
                                            )
                                        } else if (kotlin.math.abs(rateOption - 1.0f) < 0.01f) {
                                            Text(
                                                text = "Chuẩn",
                                                fontSize = 10.sp,
                                                fontWeight = FontWeight.Medium,
                                                color = inkColor.copy(alpha = 0.52f)
                                            )
                                        }
                                    }
                                },
                                onClick = {
                                    showSpeedMenu = false
                                    onSelectSpeed(rateOption)
                                },
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .background(if (isSelected) IosBlue.copy(alpha = 0.12f) else Color.Transparent)
                                    .testTag("audio_speed_option_$rateLabel")
                            )
                        }
                    }
                }
            }

            // 3D Voice Pill (mở cửa sổ chọn giọng đọc thay vì tự chuyển giọng)
            NeoBrutalistPressBox(
                onClick = onOpenVoicePicker,
                isPill = true,
                shadowOffset = 2.dp,
                pressDepth = 2.dp,
                borderWidth = 1.5.dp,
                containerColor = keyBg,
                borderColor = borderColor,
                shadowColor = shadowColor,
                modifier = Modifier
                    .height(31.dp)
                    .widthIn(max = 104.dp)
                    .testTag("audio_voice_button")
            ) {
                Row(
                    modifier = Modifier.padding(start = 9.dp, end = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = voiceLabel,
                        fontSize = 11.5.sp,
                        lineHeight = 14.sp,
                        fontWeight = FontWeight.Bold,
                        color = inkColor,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    Icon(
                        imageVector = Icons.Rounded.UnfoldMore,
                        contentDescription = "Chọn giọng đọc",
                        tint = inkColor.copy(alpha = 0.72f),
                        modifier = Modifier.size(13.dp)
                    )
                }
            }

            // 3D Sleep Timer Keycap/Pill
            Box {
                NeoBrutalistPressBox(
                    onClick = { showTimerMenu = true },
                    isPill = true,
                    shadowOffset = 2.dp,
                    pressDepth = 2.dp,
                    borderWidth = 1.5.dp,
                    containerColor = if (sleepTimerActive) IosOrange else keyBg,
                    borderColor = borderColor,
                    shadowColor = shadowColor,
                    modifier = Modifier
                        .height(31.dp)
                        .testTag("audio_sleep_timer_button")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = if (sleepTimerBadge != null) 8.dp else 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Timer,
                            contentDescription = "Hẹn giờ tự tắt nghe sách",
                            tint = if (sleepTimerActive) NeoInkLight else inkColor,
                            modifier = Modifier.size(14.dp)
                        )
                        if (sleepTimerBadge != null) {
                            Text(
                                text = sleepTimerBadge,
                                fontSize = 10.5.sp,
                                lineHeight = 13.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = NeoInkLight,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                }

                Neo3DDropdownMenu(
                    expanded = showTimerMenu,
                    onDismissRequest = { showTimerMenu = false },
                    containerColor = cardBg,
                    borderColor = borderColor,
                    shadowColor = shadowColor
                ) {
                    val options = listOf(
                        BookAudioPlaybackService.SLEEP_TIMER_OFF to "Tắt hẹn giờ",
                        15 to "Tắt sau 15 phút",
                        30 to "Tắt sau 30 phút",
                        45 to "Tắt sau 45 phút",
                        60 to "Tắt sau 60 phút",
                        BookAudioPlaybackService.SLEEP_TIMER_END_OF_CHAPTER to "Tắt khi hết chương này"
                    )
                    options.forEach { (mins, label) ->
                        DropdownMenuItem(
                            text = {
                                Text(
                                    text = label,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = inkColor
                                )
                            },
                            onClick = {
                                showTimerMenu = false
                                onSelectSleepTimerMinutes(mins)
                            }
                        )
                    }
                }
            }

            // 3D Stop Keycap
            NeoBrutalistPressBox(
                onClick = onStopAndClose,
                cornerRadius = 9.dp,
                shadowOffset = 2.dp,
                pressDepth = 2.dp,
                borderWidth = 1.5.dp,
                containerColor = keyBg,
                borderColor = borderColor,
                shadowColor = shadowColor,
                modifier = Modifier
                    .size(31.dp)
                    .testTag("audio_stop_button")
            ) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = "Dừng đọc sách",
                    tint = inkColor,
                    modifier = Modifier.size(14.dp)
                )
            }
        }

        // Micro hint: tap any paragraph in the book text to jump audio playback directly there
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.TouchApp,
                contentDescription = null,
                tint = inkColor.copy(alpha = 0.58f),
                modifier = Modifier.size(11.dp)
            )
            Text(
                text = "Chạm vào đoạn văn bất kỳ để phát từ đoạn đó",
                fontSize = 10.sp,
                lineHeight = 12.sp,
                fontWeight = FontWeight.Medium,
                color = inkColor.copy(alpha = 0.62f),
                maxLines = 1
            )
        }
    }
}

/**
 * Cửa sổ chọn giọng đọc nổi khối 3D bo tròn đồng bộ giao diện khi bấm vào tên giọng trên thanh viên thuốc.
 * Hiển thị danh sách giọng VieNeu v3 Nano (gồm cả giọng tự tạo + preset) hoặc giọng Hệ thống.
 */
@Composable
private fun ReaderPillVoicePickerSheetContent(
    isDarkReaderPaper: Boolean,
    readerPrefs: ReaderPreferences,
    vieNeuVoices: List<VieNeuVoiceMeta>,
    activePreviewTag: String? = null,
    isSynthesizingAi: Boolean = false,
    onSelectVieNeuVoice: (String) -> Unit,
    onPreviewVieNeuVoice: (VieNeuVoiceMeta) -> Unit = {},
    onDeleteCustomVieNeuVoice: (String) -> Unit = {},
    onSelectNarratorVoice: (ReaderVoiceProfile) -> Unit,
    onClose: () -> Unit
) {
    val isNano = readerPrefs.ttsEngineType == TtsEngineType.VIENEU_NANO
    if (isNano) {
        VieNeuVoiceLibraryContent(
            voices = vieNeuVoices,
            selectedVoiceName = readerPrefs.vieNeuVoiceName,
            onSelectVoice = onSelectVieNeuVoice,
            onClose = onClose,
            isDarkOverride = isDarkReaderPaper,
            activePreviewTag = activePreviewTag,
            isSynthesizingAi = isSynthesizingAi,
            onPreviewVoice = onPreviewVieNeuVoice,
            onDeleteCustomVoice = onDeleteCustomVieNeuVoice
        )
        return
    }

    val itemBg = if (isDarkReaderPaper) Color(0xFF28282E) else neoSecondaryPaperColor()
    val selectedBg = if (isDarkReaderPaper) IosBlue.copy(alpha = 0.24f) else IosBlue.copy(alpha = 0.14f)
    val borderCol = if (isDarkReaderPaper) NeoInkDark else neoInkBorderColor()
    val shadowCol = if (isDarkReaderPaper) NeoShadowDark else neoHardShadowColor()
    val primaryInk = if (isDarkReaderPaper) Color(0xFFF4F1EA) else NeoInkLight
    val secondaryInk = if (isDarkReaderPaper) Color(0xFFA1A1AA) else MaterialTheme.colorScheme.onSurfaceVariant

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 14.dp)
            .testTag("reader_pill_voice_picker_sheet"),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(IosBlue.copy(alpha = 0.16f))
                        .border(1.4.dp, borderCol, RoundedCornerShape(10.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.RecordVoiceOver,
                        contentDescription = null,
                        tint = IosBlue,
                        modifier = Modifier.size(17.dp)
                    )
                }
                Column {
                    Text(
                        text = "Chọn giọng đọc sách",
                        fontSize = 15.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = primaryInk
                    )
                    Text(
                        text = "Giọng Hệ thống Offline",
                        fontSize = 11.sp,
                        color = secondaryInk
                    )
                }
            }
            NeoBrutalistPressBox(
                onClick = onClose,
                cornerRadius = 10.dp,
                shadowOffset = 2.dp,
                pressDepth = 1.5.dp,
                borderWidth = 1.4.dp,
                containerColor = itemBg,
                borderColor = borderCol,
                shadowColor = shadowCol,
                modifier = Modifier
                    .size(34.dp)
                    .testTag("reader_pill_voice_picker_close")
            ) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = "Đóng cửa sổ chọn giọng",
                    tint = primaryInk,
                    modifier = Modifier.size(16.dp)
                )
            }
        }

        HorizontalDivider(thickness = 1.dp, color = borderCol.copy(alpha = 0.22f))

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 360.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (false) {
                Unit
            } else {
                ReaderVoiceProfile.entries.forEach { profile ->
                    val selected = profile == readerPrefs.voiceProfile
                    NeoBrutalistPressBox(
                        onClick = { onSelectNarratorVoice(profile) },
                        cornerRadius = 13.dp,
                        shadowOffset = if (selected) 3.dp else 2.dp,
                        pressDepth = 1.5.dp,
                        borderWidth = if (selected) 1.6.dp else 1.2.dp,
                        containerColor = if (selected) selectedBg else itemBg,
                        borderColor = if (selected) IosBlue else borderCol,
                        shadowColor = shadowCol,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 52.dp)
                            .testTag("pill_voice_option_${profile.storageKey}")
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .padding(end = 8.dp),
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Text(
                                    text = profile.displayName,
                                    fontSize = 13.5.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = if (selected) IosBlue else primaryInk,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = if (profile.isMale) "Giọng Nam • TTS Offline" else "Giọng Nữ • TTS Offline",
                                    fontSize = 11.sp,
                                    color = secondaryInk,
                                    maxLines = 1
                                )
                            }
                            if (selected) {
                                Icon(
                                    imageVector = Icons.Rounded.Check,
                                    contentDescription = "Đang chọn",
                                    tint = IosBlue,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

// ==================== PHẦN 2: MÀN HÌNH ĐỌC SÁCH (Font chữ, nền vân giấy, chạm lật trang, hiệu ứng, phóng to ảnh) ====================

/**
 * Floating iOS Popover (`RoundedCornerShape(16.dp)`, frosted card, soft shadow):
 * - Chọn Font chữ (font tích hợp + font đã nhập)
 * - Cỡ chữ (13..48sp) with `-`/`+` & quick Slider
 * - Kiểu lật trang (`Cuộn dọc` | `Lật ngang` + 3 hiệu ứng ngang)
 * - Lề trang (`8..44 dp`)
 * - Giãn dòng (`1.2x..2.4x`)
 * - Giãn chữ (`0.0..3.0 sp`)
 * - 3 màu trang giấy (`#E6D5B8`, `#FAF3DD`, `#FFFFFF`)
 */
@Composable
private fun IosReaderAppearancePopover(
    prefs: ReaderPreferences,
    customFonts: List<CustomImportedFont>,
    translationStatus: ReaderTranslationStatus,
    detectedSourceLanguageName: String?,
    onSelectTranslationMode: (ReaderTranslationMode) -> Unit,
    onSelectFont: (String) -> Unit,
    onSetFontSize: (Float) -> Unit,
    onDecreaseFont: () -> Unit,
    onIncreaseFont: () -> Unit,
    onSelectScrollDirection: (ReaderScrollDirection) -> Unit,
    onSelectHorizontalPageEffect: (HorizontalPageEffect) -> Unit,
    onSetPageTurnSpeed: (Float) -> Unit,
    onResetPageTurnSpeed: () -> Unit,
    onDecreaseMargin: () -> Unit,
    onIncreaseMargin: () -> Unit,
    onDecreaseLineHeight: () -> Unit,
    onIncreaseLineHeight: () -> Unit,
    onDecreaseLetterSpacing: () -> Unit,
    onIncreaseLetterSpacing: () -> Unit,
    onSelectTheme: (ReaderPaperTheme) -> Unit
) {
    val shape = RoundedCornerShape(16.dp)
    val cardBg = neoPaperSurfaceColor()
    val trayBg = neoSecondaryPaperColor()
    val inkBorder = neoInkBorderColor()
    val hardShadow = neoHardShadowColor()
    val primaryInk = MaterialTheme.colorScheme.onSurface
    val secondaryInk = MaterialTheme.colorScheme.onSurfaceVariant

    Box(
        modifier = Modifier
            .width(264.dp)
            .heightIn(max = 468.dp)
            .padding(end = 4.dp, bottom = 4.dp)
            .neoHardOffsetShadow(
                cornerRadius = 16.dp,
                offsetX = 4.dp,
                offsetY = 4.dp,
                shadowColor = hardShadow
            )
            .clip(shape)
            .background(cardBg)
            .border(1.5.dp, inkBorder, shape)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = {}
            )
            .testTag("reader_appearance_popover")
    ) {
        Column(
            modifier = Modifier
                .verticalScroll(rememberScrollState())
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // 0. Chọn Font chữ (Dropdown hiện toàn bộ font tích hợp + font đã nhập)
            var fontMenuExpanded by remember { mutableStateOf(false) }
            val allFontOptions = remember(customFonts) { ReaderFontRegistry.allFontOptions(customFonts) }
            val currentFontName = remember(prefs.fontId, customFonts) {
                ReaderFontRegistry.findFontDisplayName(prefs.fontId, customFonts)
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Font chữ",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    color = primaryInk
                )
                Box {
                    NeoBrutalistPressBox(
                        onClick = { fontMenuExpanded = true },
                        isPill = true,
                        shadowOffset = 2.dp,
                        pressDepth = 1.5.dp,
                        borderWidth = 1.5.dp,
                        containerColor = trayBg,
                        borderColor = inkBorder,
                        shadowColor = hardShadow,
                        modifier = Modifier.testTag("reader_font_family_selector")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Text(
                                text = currentFontName,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = IosBlue,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.widthIn(max = 112.dp)
                            )
                            Icon(
                                imageVector = Icons.Rounded.KeyboardArrowDown,
                                contentDescription = "Chọn font chữ",
                                tint = IosBlue,
                                modifier = Modifier.size(14.dp)
                            )
                        }
                    }

                    Neo3DDropdownMenu(
                        expanded = fontMenuExpanded,
                        onDismissRequest = { fontMenuExpanded = false },
                        containerColor = cardBg,
                        borderColor = inkBorder,
                        shadowColor = hardShadow,
                        modifier = Modifier.heightIn(max = 320.dp)
                    ) {
                        allFontOptions.forEach { fontOpt ->
                            val selected = prefs.fontId == fontOpt.id
                            val itemFamily = remember(fontOpt.id, customFonts) {
                                ReaderFontRegistry.resolveFontFamily(fontOpt.id, customFonts)
                            }
                            DropdownMenuItem(
                                text = {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Column(
                                            modifier = Modifier.weight(1f),
                                            verticalArrangement = Arrangement.spacedBy(1.dp)
                                        ) {
                                            Text(
                                                text = fontOpt.displayName,
                                                fontSize = 12.5.sp,
                                                fontFamily = itemFamily,
                                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                                color = if (selected) IosBlue else primaryInk,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                text = fontOpt.subtitle,
                                                fontSize = 9.5.sp,
                                                color = secondaryInk,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                        if (selected) {
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Icon(
                                                imageVector = Icons.Rounded.Check,
                                                contentDescription = null,
                                                tint = IosBlue,
                                                modifier = Modifier.size(14.dp)
                                            )
                                        }
                                    }
                                },
                                onClick = {
                                    fontMenuExpanded = false
                                    onSelectFont(fontOpt.id)
                                }
                            )
                        }
                    }
                }
            }

            HorizontalDivider(thickness = 0.8.dp, color = MaterialTheme.colorScheme.outline)

            // 0b. Dịch thuật ngoại tuyến (ML Kit): Bấm "Dịch" để hiện 3 chế độ chọn nhanh
            var translateExpanded by remember(prefs.translationMode) {
                mutableStateOf(prefs.translationMode.isActive)
            }
            Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 38.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .clickable { translateExpanded = !translateExpanded }
                        .testTag("reader_translate_menu_toggle"),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Translate,
                            contentDescription = "Dịch văn bản",
                            tint = if (prefs.translationMode.isActive) IosBlue else primaryInk,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = "Dịch",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = primaryInk
                        )
                    }

                    NeoBrutalistPressBox(
                        onClick = { translateExpanded = !translateExpanded },
                        isPill = true,
                        shadowOffset = 2.dp,
                        pressDepth = 1.5.dp,
                        borderWidth = 1.5.dp,
                        containerColor = if (prefs.translationMode.isActive) IosBlue else trayBg,
                        borderColor = inkBorder,
                        shadowColor = hardShadow,
                        modifier = Modifier.testTag("reader_translate_mode_pill")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Text(
                                text = prefs.translationMode.shortLabel,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (prefs.translationMode.isActive) Color.White else IosBlue,
                                maxLines = 1
                            )
                            Icon(
                                imageVector = if (translateExpanded) {
                                    Icons.Rounded.KeyboardArrowUp
                                } else {
                                    Icons.Rounded.KeyboardArrowDown
                                },
                                contentDescription = "Mở tùy chọn chế độ dịch",
                                tint = if (prefs.translationMode.isActive) Color.White else IosBlue,
                                modifier = Modifier.size(14.dp)
                            )
                        }
                    }
                }

                AnimatedVisibility(visible = translateExpanded) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        ReaderTranslationMode.entries.forEach { mode ->
                            val isSelected = prefs.translationMode == mode
                            NeoBrutalistPressBox(
                                onClick = { onSelectTranslationMode(mode) },
                                isPill = true,
                                shadowOffset = 2.dp,
                                pressDepth = 1.5.dp,
                                borderWidth = 1.4.dp,
                                containerColor = if (isSelected) IosBlue else trayBg,
                                borderColor = inkBorder,
                                shadowColor = hardShadow,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 38.dp)
                                    .testTag("reader_translate_mode_${mode.storageKey}")
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp, vertical = 7.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = mode.label,
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = if (isSelected) Color.White else primaryInk,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    if (isSelected) {
                                        Icon(
                                            imageVector = Icons.Rounded.Check,
                                            contentDescription = "Đang chọn",
                                            tint = Color.White,
                                            modifier = Modifier.size(14.dp)
                                        )
                                    }
                                }
                            }
                        }

                        val statusCaption = when (translationStatus) {
                            is ReaderTranslationStatus.DetectingLanguage -> "Đang nhận diện ngôn ngữ gốc…"
                            is ReaderTranslationStatus.DownloadingModel ->
                                "Đang tải gói dịch ngoại tuyến (${translationStatus.sourceLanguageName})…"
                            is ReaderTranslationStatus.Translating ->
                                "Đang dịch ${translationStatus.sourceLanguageName} → Tiếng Việt…"
                            is ReaderTranslationStatus.Ready ->
                                "Dịch ngoại tuyến • ${translationStatus.sourceLanguageName} → Tiếng Việt"
                            is ReaderTranslationStatus.AlreadyVietnamese ->
                                "Sách đã là Tiếng Việt"
                            is ReaderTranslationStatus.Error -> translationStatus.message
                            is ReaderTranslationStatus.Idle -> {
                                if (prefs.translationMode.isActive && !detectedSourceLanguageName.isNullOrBlank()) {
                                    "Dịch ngoại tuyến • $detectedSourceLanguageName → Tiếng Việt"
                                } else {
                                    "Tự động nhận diện ngôn ngữ & dịch ngoại tuyến"
                                }
                            }
                        }
                        Text(
                            text = statusCaption,
                            fontSize = 10.sp,
                            lineHeight = 13.sp,
                            color = if (translationStatus is ReaderTranslationStatus.Error) {
                                IosOrange
                            } else {
                                secondaryInk
                            },
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 4.dp)
                        )
                    }
                }
            }

            HorizontalDivider(thickness = 0.8.dp, color = MaterialTheme.colorScheme.outline)

            // 1. Font Size (13..48 sp) with 3D A- / A+ keycaps AND quick slider
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Cỡ chữ (${prefs.fontSizeSp.toInt()}sp)",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = primaryInk
                    )
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        val canDecrease = prefs.fontSizeSp > LibraryManager.MIN_FONT_SIZE_SP
                        val canIncrease = prefs.fontSizeSp < LibraryManager.MAX_FONT_SIZE_SP
                        NeoBrutalistPressBox(
                            onClick = onDecreaseFont,
                            enabled = canDecrease,
                            cornerRadius = 9.dp,
                            shadowOffset = 2.dp,
                            pressDepth = 2.dp,
                            borderWidth = 1.5.dp,
                            containerColor = trayBg,
                            borderColor = inkBorder,
                            shadowColor = hardShadow,
                            modifier = Modifier
                                .width(44.dp)
                                .height(32.dp)
                                .testTag("reader_font_decrease_button")
                        ) {
                            Text(
                                text = "A-",
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = if (canDecrease) primaryInk else secondaryInk.copy(alpha = 0.4f),
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                        NeoBrutalistPressBox(
                            onClick = onIncreaseFont,
                            enabled = canIncrease,
                            cornerRadius = 9.dp,
                            shadowOffset = 2.dp,
                            pressDepth = 2.dp,
                            borderWidth = 1.5.dp,
                            containerColor = trayBg,
                            borderColor = inkBorder,
                            shadowColor = hardShadow,
                            modifier = Modifier
                                .width(44.dp)
                                .height(32.dp)
                                .testTag("reader_font_increase_button")
                        ) {
                            Text(
                                text = "A+",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = if (canIncrease) primaryInk else secondaryInk.copy(alpha = 0.4f),
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                }
                Slider(
                    value = prefs.fontSizeSp,
                    onValueChange = onSetFontSize,
                    valueRange = LibraryManager.MIN_FONT_SIZE_SP..LibraryManager.MAX_FONT_SIZE_SP,
                    colors = SliderDefaults.colors(
                        thumbColor = IosBlue,
                        activeTrackColor = IosBlue,
                        inactiveTrackColor = trayBg
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(26.dp)
                        .testTag("reader_font_slider")
                )
            }

            HorizontalDivider(thickness = 0.8.dp, color = MaterialTheme.colorScheme.outline)

            // 2. Scroll Direction (Cuộn dọc | Lật ngang) + Hiệu ứng lật ngang
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "Kiểu lật trang",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    color = primaryInk
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    ReaderScrollDirection.entries.forEach { dir ->
                        val active = prefs.scrollDirection == dir
                        NeoBrutalistPressBox(
                            onClick = { onSelectScrollDirection(dir) },
                            isPill = true,
                            shadowOffset = 2.5.dp,
                            pressDepth = 1.8.dp,
                            borderWidth = 1.5.dp,
                            containerColor = if (active) IosBlue else trayBg,
                            borderColor = inkBorder,
                            shadowColor = hardShadow,
                            modifier = Modifier
                                .weight(1f)
                                .height(33.dp)
                                .testTag("reader_scroll_${dir.storageKey}")
                        ) {
                            Text(
                                text = dir.label,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (active) Color.White else primaryInk,
                                maxLines = 1
                            )
                        }
                    }
                }

                if (prefs.scrollDirection == ReaderScrollDirection.HORIZONTAL) {
                    Text(
                        text = "Hiệu ứng lật trang",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = secondaryInk,
                        modifier = Modifier.padding(top = 2.dp)
                    )
                    val effectRows = HorizontalPageEffect.entries.chunked(2)
                    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        effectRows.forEach { rowEffects ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                rowEffects.forEach { effect ->
                                    val selected = prefs.horizontalPageEffect == effect
                                    val shortName = when (effect) {
                                        HorizontalPageEffect.PAGE_CURL -> "Lật trang 3D"
                                        HorizontalPageEffect.SLIDE -> "Đẩy ngang"
                                        HorizontalPageEffect.COVER -> "Chồng trang"
                                        HorizontalPageEffect.FLIP_3D -> "Gập trang 3D"
                                        HorizontalPageEffect.FADE -> "Mờ dần"
                                        HorizontalPageEffect.NONE -> "Không hiệu ứng"
                                    }
                                    NeoBrutalistPressBox(
                                        onClick = { onSelectHorizontalPageEffect(effect) },
                                        isPill = true,
                                        shadowOffset = 2.dp,
                                        pressDepth = 1.5.dp,
                                        borderWidth = 1.2.dp,
                                        containerColor = if (selected) IosBlue else trayBg,
                                        borderColor = inkBorder,
                                        shadowColor = hardShadow,
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(30.dp)
                                            .testTag("popover_horizontal_effect_${effect.storageKey}")
                                    ) {
                                        Text(
                                            text = shortName,
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = if (selected) Color.White else primaryInk,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // Thanh trượt Tốc độ lật trang + nút Đặt lại
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 2.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Tốc độ (${String.format(Locale.US, "%.1fx", prefs.pageTurnSpeed)})",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = primaryInk
                            )
                            NeoBrutalistPressBox(
                                onClick = onResetPageTurnSpeed,
                                isPill = true,
                                shadowOffset = 1.5.dp,
                                pressDepth = 1.dp,
                                borderWidth = 1.2.dp,
                                containerColor = trayBg,
                                borderColor = inkBorder,
                                shadowColor = hardShadow,
                                modifier = Modifier.testTag("popover_reset_page_speed_button")
                            ) {
                                Text(
                                    text = "Đặt lại",
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = IosBlue,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                )
                            }
                        }
                        Slider(
                            value = prefs.pageTurnSpeed,
                            onValueChange = onSetPageTurnSpeed,
                            valueRange = LibraryManager.MIN_PAGE_TURN_SPEED..LibraryManager.MAX_PAGE_TURN_SPEED,
                            colors = SliderDefaults.colors(
                                thumbColor = IosBlue,
                                activeTrackColor = IosBlue,
                                inactiveTrackColor = trayBg
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(26.dp)
                                .testTag("popover_page_speed_slider")
                        )
                        Text(
                            text = "Chạm trái 30% lùi • Giữa 40% menu • Phải 30% tiếp",
                            fontSize = 9.5.sp,
                            color = secondaryInk,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            HorizontalDivider(thickness = 0.8.dp, color = MaterialTheme.colorScheme.outline)

            // 3. Page Margin (Lề trang)
            PopoverStepperRow(
                label = "Lề trang",
                valueText = "${prefs.pageMarginDp.toInt()}",
                canDecrease = prefs.pageMarginDp > LibraryManager.MIN_PAGE_MARGIN_DP,
                canIncrease = prefs.pageMarginDp < LibraryManager.MAX_PAGE_MARGIN_DP,
                decreaseTag = "reader_margin_decrease",
                increaseTag = "reader_margin_increase",
                onDecrease = onDecreaseMargin,
                onIncrease = onIncreaseMargin
            )

            // 4. Line Spacing (Giãn dòng)
            PopoverStepperRow(
                label = "Giãn dòng",
                valueText = String.format(Locale.US, "%.1fx", prefs.lineHeightMultiplier),
                canDecrease = prefs.lineHeightMultiplier > LibraryManager.MIN_LINE_HEIGHT_MULT + 0.01f,
                canIncrease = prefs.lineHeightMultiplier < LibraryManager.MAX_LINE_HEIGHT_MULT - 0.01f,
                decreaseTag = "reader_line_decrease",
                increaseTag = "reader_line_increase",
                onDecrease = onDecreaseLineHeight,
                onIncrease = onIncreaseLineHeight
            )

            // 5. Letter Spacing (Giãn chữ)
            PopoverStepperRow(
                label = "Giãn chữ",
                valueText = String.format(Locale.US, "%.2f", prefs.letterSpacingSp),
                canDecrease = prefs.letterSpacingSp > LibraryManager.MIN_LETTER_SPACING_SP + 0.01f,
                canIncrease = prefs.letterSpacingSp < LibraryManager.MAX_LETTER_SPACING_SP - 0.01f,
                decreaseTag = "reader_letter_decrease",
                increaseTag = "reader_letter_increase",
                onDecrease = onDecreaseLetterSpacing,
                onIncrease = onIncreaseLetterSpacing
            )

            HorizontalDivider(thickness = 0.8.dp, color = MaterialTheme.colorScheme.outline)

            // 6. Paper Color (4 square 3D paper cards: Nâu sách cũ, Vàng ngả, Trắng ngà, Nền tối)
            Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                Text(
                    text = "Màu nền giấy",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    color = primaryInk
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    PaperSwatchSquareCard(
                        color = ReaderBrownPaper,
                        label = "Cổ điển",
                        labelInk = ReaderBrownInk,
                        paperThemePreview = ReaderPaperTheme.BOOK_BROWN,
                        selected = prefs.paperTheme == ReaderPaperTheme.BOOK_BROWN,
                        contentDescription = "Giấy cổ điển (Sepia Parchment)",
                        tag = "paper_theme_brown",
                        onClick = { onSelectTheme(ReaderPaperTheme.BOOK_BROWN) },
                        modifier = Modifier.weight(1f)
                    )
                    PaperSwatchSquareCard(
                        color = ReaderCreamPaper,
                        label = "Vàng ấm",
                        labelInk = ReaderCreamInk,
                        paperThemePreview = ReaderPaperTheme.WARM_CREAM,
                        selected = prefs.paperTheme == ReaderPaperTheme.WARM_CREAM,
                        contentDescription = "Giấy vàng ấm (Warm Vintage)",
                        tag = "paper_theme_cream",
                        onClick = { onSelectTheme(ReaderPaperTheme.WARM_CREAM) },
                        modifier = Modifier.weight(1f)
                    )
                    PaperSwatchSquareCard(
                        color = ReaderWhitePaper,
                        label = "Ngà sáng",
                        labelInk = ReaderWhiteInk,
                        paperThemePreview = ReaderPaperTheme.PURE_WHITE,
                        selected = prefs.paperTheme == ReaderPaperTheme.PURE_WHITE,
                        contentDescription = "Giấy ngà sáng (Soft Ivory)",
                        tag = "paper_theme_white",
                        onClick = { onSelectTheme(ReaderPaperTheme.PURE_WHITE) },
                        modifier = Modifier.weight(1f)
                    )
                    PaperSwatchSquareCard(
                        color = ReaderDarkPaper,
                        label = "Tối",
                        labelInk = ReaderDarkInk,
                        paperThemePreview = ReaderPaperTheme.DARK_NIGHT,
                        selected = prefs.paperTheme == ReaderPaperTheme.DARK_NIGHT,
                        contentDescription = "Chế độ nền tối",
                        tag = "paper_theme_dark",
                        onClick = { onSelectTheme(ReaderPaperTheme.DARK_NIGHT) },
                        modifier = Modifier.weight(1f)
                    )
                }

                // Textured archival paper image templates (Giấy cũ, Ngả vàng, Sách tuổi, Dâu tằm, Giấy cổ hoa văn)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    PaperImageSwatchCard(
                        drawableRes = R.drawable.img_paper_old_book,
                        label = "Giấy cũ",
                        selected = prefs.paperTheme == ReaderPaperTheme.OLD_BOOK_PAPER,
                        contentDescription = "Nền sách giấy cũ",
                        tag = "paper_theme_old_book",
                        onClick = { onSelectTheme(ReaderPaperTheme.OLD_BOOK_PAPER) },
                        modifier = Modifier.weight(1f)
                    )
                    PaperImageSwatchCard(
                        drawableRes = R.drawable.img_paper_yellowed_book,
                        label = "Ngả vàng",
                        selected = prefs.paperTheme == ReaderPaperTheme.YELLOWED_BOOK_PAPER,
                        contentDescription = "Nền sách ngả vàng",
                        tag = "paper_theme_yellowed_book",
                        onClick = { onSelectTheme(ReaderPaperTheme.YELLOWED_BOOK_PAPER) },
                        modifier = Modifier.weight(1f)
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    PaperImageSwatchCard(
                        drawableRes = R.drawable.img_paper_aged_book,
                        label = "Sách tuổi",
                        selected = prefs.paperTheme == ReaderPaperTheme.AGED_BOOK_PAPER,
                        contentDescription = "Nền sách tuổi",
                        tag = "paper_theme_aged_book",
                        onClick = { onSelectTheme(ReaderPaperTheme.AGED_BOOK_PAPER) },
                        modifier = Modifier.weight(1f)
                    )
                    PaperImageSwatchCard(
                        drawableRes = R.drawable.img_paper_mulberry_book,
                        label = "Dâu tằm",
                        selected = prefs.paperTheme == ReaderPaperTheme.MULBERRY_BOOK_PAPER,
                        contentDescription = "Nền sách dâu tằm",
                        tag = "paper_theme_mulberry_book",
                        onClick = { onSelectTheme(ReaderPaperTheme.MULBERRY_BOOK_PAPER) },
                        modifier = Modifier.weight(1f)
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    PaperImageSwatchCard(
                        drawableRes = R.drawable.bg_reader_vintage_floral,
                        label = "Giấy cổ hoa văn",
                        selected = prefs.paperTheme == ReaderPaperTheme.VINTAGE_FLORAL,
                        contentDescription = "Nền giấy cổ hoa văn",
                        tag = "paper_theme_vintage_floral",
                        onClick = { onSelectTheme(ReaderPaperTheme.VINTAGE_FLORAL) },
                        modifier = Modifier.weight(1f)
                    )
                    PaperImageSwatchCard(
                        drawableRes = R.drawable.img_paper_antique_parchment,
                        label = "Giấy sách cổ",
                        selected = prefs.paperTheme == ReaderPaperTheme.ANTIQUE_PARCHMENT,
                        contentDescription = "Nền giấy sách cổ",
                        tag = "paper_theme_antique_parchment",
                        onClick = { onSelectTheme(ReaderPaperTheme.ANTIQUE_PARCHMENT) },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
}

@Composable
private fun PopoverStepperRow(
    label: String,
    valueText: String,
    canDecrease: Boolean,
    canIncrease: Boolean,
    decreaseTag: String,
    increaseTag: String,
    onDecrease: () -> Unit,
    onIncrease: () -> Unit
) {
    val primaryInk = MaterialTheme.colorScheme.onSurface
    val secondaryInk = MaterialTheme.colorScheme.onSurfaceVariant
    val trayBg = neoSecondaryPaperColor()
    val inkBorder = neoInkBorderColor()
    val hardShadow = neoHardShadowColor()

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold,
            color = primaryInk
        )

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            NeoBrutalistPressBox(
                onClick = onDecrease,
                enabled = canDecrease,
                cornerRadius = 8.dp,
                shadowOffset = 2.dp,
                pressDepth = 2.dp,
                borderWidth = 1.5.dp,
                containerColor = trayBg,
                borderColor = inkBorder,
                shadowColor = hardShadow,
                modifier = Modifier
                    .size(30.dp)
                    .testTag(decreaseTag)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Remove,
                    contentDescription = "Giảm $label",
                    tint = if (canDecrease) primaryInk else secondaryInk.copy(alpha = 0.4f),
                    modifier = Modifier.size(15.dp)
                )
            }

            Text(
                text = valueText,
                fontSize = 11.5.sp,
                fontWeight = FontWeight.ExtraBold,
                color = primaryInk,
                modifier = Modifier.width(36.dp),
                textAlign = TextAlign.Center,
                maxLines = 1
            )

            NeoBrutalistPressBox(
                onClick = onIncrease,
                enabled = canIncrease,
                cornerRadius = 8.dp,
                shadowOffset = 2.dp,
                pressDepth = 2.dp,
                borderWidth = 1.5.dp,
                containerColor = trayBg,
                borderColor = inkBorder,
                shadowColor = hardShadow,
                modifier = Modifier
                    .size(30.dp)
                    .testTag(increaseTag)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Add,
                    contentDescription = "Tăng $label",
                    tint = if (canIncrease) primaryInk else secondaryInk.copy(alpha = 0.4f),
                    modifier = Modifier.size(15.dp)
                )
            }
        }
    }
}

@Composable
private fun PaperSwatchSquareCard(
    color: Color,
    label: String,
    labelInk: Color,
    selected: Boolean,
    contentDescription: String,
    tag: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    paperThemePreview: ReaderPaperTheme? = null
) {
    NeoBrutalistPressBox(
        onClick = onClick,
        cornerRadius = 9.dp,
        shadowOffset = 2.dp,
        pressDepth = 2.dp,
        borderWidth = if (selected) 2.dp else 1.5.dp,
        containerColor = color,
        borderColor = neoInkBorderColor(),
        shadowColor = neoHardShadowColor(),
        modifier = modifier
            .height(38.dp)
            .testTag(tag)
    ) {
        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.Center
        ) {
            if (paperThemePreview != null && paperThemePreview != ReaderPaperTheme.DARK_NIGHT) {
                ReaderPaperBackgroundLayer(
                    theme = paperThemePreview,
                    modifier = Modifier.fillMaxSize(),
                    showVignette = true
                )
            }
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 3.dp),
                contentAlignment = Alignment.Center
            ) {
                if (selected) {
                    Box(
                        modifier = Modifier
                            .size(20.dp)
                            .clip(CircleShape)
                            .background(IosGreen)
                            .border(1.2.dp, NeoInkLight, CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Check,
                            contentDescription = contentDescription,
                            tint = Color.White,
                            modifier = Modifier.size(13.dp)
                        )
                    }
                } else {
                    Text(
                        text = label,
                        fontSize = 9.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = labelInk,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
private fun PaperImageSwatchCard(
    drawableRes: Int,
    label: String,
    selected: Boolean,
    contentDescription: String,
    tag: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    NeoBrutalistPressBox(
        onClick = onClick,
        cornerRadius = 9.dp,
        shadowOffset = 2.dp,
        pressDepth = 2.dp,
        borderWidth = if (selected) 2.dp else 1.5.dp,
        containerColor = Color(0xFFE5D2AE),
        borderColor = neoInkBorderColor(),
        shadowColor = neoHardShadowColor(),
        modifier = modifier
            .height(48.dp)
            .testTag(tag)
    ) {
        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.Center
        ) {
            Image(
                painter = painterResource(id = drawableRes),
                contentDescription = contentDescription,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        if (drawableRes == R.drawable.img_paper_aged_book) {
                            scaleX = 1.06f
                            scaleY = 1.06f
                        }
                    }
            )
            // Soft bottom-center label pill so the paper texture stays clearly visible
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .background(Color(0xD8FAF3E3))
                    .border(1.dp, Color(0xFF3A2816), RoundedCornerShape(6.dp))
                    .padding(horizontal = 7.dp, vertical = 2.dp),
                contentAlignment = Alignment.Center
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    if (selected) {
                        Box(
                            modifier = Modifier
                                .size(14.dp)
                                .clip(CircleShape)
                                .background(IosGreen)
                                .border(1.dp, NeoInkLight, CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Check,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(9.dp)
                            )
                        }
                    }
                    Text(
                        text = label,
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = Color(0xFF23160A),
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
        }
    }
}

/**
 * 3D Notebook Left-Edge Sliding TOC Drawer (Bảng Mục lục dạng sổ tay mở từ cạnh trái):
 * - Art-paper page with crisp 1.5dp right ink border & 4dp solid offset shadow
 * - Thin ink horizontal dividers between chapters
 * - Active reading chapter highlighted as a raised 3D Amber Gold (#F5B82E) card block
 */
private enum class ReaderNavSheetTab {
    TOC,
    BOOKMARKS,
    NOTES,
    IMAGES
}

private fun formatReaderMetaDate(millis: Long): String {
    if (millis <= 0L) return ""
    return runCatching {
        java.text.SimpleDateFormat("d/M/yyyy", java.util.Locale("vi", "VN"))
            .format(java.util.Date(millis))
    }.getOrDefault("")
}

/**
 * Expanded 4-tab Reader Navigation Sheet matching the clean rounded-sheet aesthetic:
 * - Header: Book title + circular X close button
 * - Floating white pill segmented bar: Mục lục | Dấu trang N | Ghi chú N
 * - Right circular accent button (burgundy #A81E2B when active): Hình ảnh (2-column gallery)
 */
@Composable
private fun ReaderTocNotebookDrawer(
    bookTitle: String,
    chapters: List<LibraryChapterMeta>,
    currentChapterIndex: Int,
    currentChapterTitle: String,
    currentParagraphIndex: Int,
    isCurrentPositionBookmarked: Boolean,
    bookmarks: List<ReaderBookmarkItem>,
    notes: List<ReaderNoteItem>,
    illustrations: List<BookIllustrationItem>,
    isDarkPaper: Boolean,
    onSelectChapter: (Int) -> Unit,
    onJumpToLocation: (chapterIndex: Int, paragraphIndex: Int) -> Unit,
    onToggleCurrentBookmark: () -> Unit,
    onDeleteBookmark: (String) -> Unit,
    onOpenAddNoteAtCurrent: () -> Unit,
    onDeleteNote: (String) -> Unit,
    onPreviewIllustration: (BookIllustrationItem) -> Unit,
    onClose: () -> Unit
) {
    var activeTab by remember { mutableStateOf(ReaderNavSheetTab.TOC) }

    val sheetBg = if (isDarkPaper) Color(0xFF18181B) else Color(0xFFF7F7F8)
    val pillSurface = if (isDarkPaper) Color(0xFF242428) else Color.White
    val activePillBg = if (isDarkPaper) Color(0xFF36363D) else Color(0xFFF0F1F4)
    val cardBg = if (isDarkPaper) Color(0xFF232327) else Color.White
    val galleryTileBg = if (isDarkPaper) Color(0xFF28282E) else Color(0xFFE7E7EA)
    val primaryInk = if (isDarkPaper) Color(0xFFF4F4F5) else Color(0xFF121214)
    val secondaryInk = if (isDarkPaper) Color(0xFFA1A1AA) else Color(0xFF71717A)
    val dividerColor = if (isDarkPaper) Color(0xFF2E2E33) else Color(0xFFE7E7EB)
    val accentBurgundy = Color(0xFFA81E2B)
    val sheetShape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)

    Surface(
        shape = sheetShape,
        color = sheetBg,
        shadowElevation = 14.dp,
        modifier = Modifier
            .widthIn(max = 620.dp)
            .fillMaxSize()
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = {}
            )
            .testTag("reader_4tab_toc_sheet")
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .navigationBarsPadding()
        ) {
            // Top subtle drag handle
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 10.dp, bottom = 6.dp),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .width(38.dp)
                        .height(4.dp)
                        .clip(CircleShape)
                        .background(if (isDarkPaper) Color(0xFF45454C) else Color(0xFFD4D4D8))
                )
            }

            // Header: Book title + Circular X Close button
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 20.dp, end = 16.dp, top = 4.dp, bottom = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = bookTitle.ifBlank { "Mục lục sách" },
                    fontSize = 21.sp,
                    lineHeight = 26.sp,
                    letterSpacing = (-0.4).sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = primaryInk,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Spacer(modifier = Modifier.width(12.dp))
                Surface(
                    onClick = onClose,
                    shape = CircleShape,
                    color = pillSurface,
                    shadowElevation = if (isDarkPaper) 0.dp else 3.dp,
                    border = BorderStroke(0.7.dp, dividerColor),
                    modifier = Modifier
                        .size(38.dp)
                        .testTag("reader_toc_close_button")
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Đóng bảng điều hướng",
                            tint = primaryInk,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }

            // 4-Tab Bar: Floating White Pill [Mục lục | Dấu trang N | Ghi chú N] + Circular Gallery Button
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = pillSurface,
                    shadowElevation = if (isDarkPaper) 0.dp else 4.dp,
                    border = BorderStroke(0.7.dp, dividerColor),
                    modifier = Modifier
                        .weight(1f)
                        .height(44.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 4.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        ReaderNavPillTabItem(
                            label = "Mục lục",
                            count = null,
                            selected = activeTab == ReaderNavSheetTab.TOC,
                            activeBg = activePillBg,
                            primaryInk = primaryInk,
                            secondaryInk = secondaryInk,
                            tag = "reader_toc_tab_chapters",
                            onClick = { activeTab = ReaderNavSheetTab.TOC },
                            modifier = Modifier.weight(0.95f)
                        )
                        ReaderNavPillTabItem(
                            label = "Dấu trang",
                            count = bookmarks.size,
                            selected = activeTab == ReaderNavSheetTab.BOOKMARKS,
                            activeBg = activePillBg,
                            primaryInk = primaryInk,
                            secondaryInk = secondaryInk,
                            tag = "reader_toc_tab_bookmarks",
                            onClick = { activeTab = ReaderNavSheetTab.BOOKMARKS },
                            modifier = Modifier.weight(1.15f)
                        )
                        ReaderNavPillTabItem(
                            label = "Ghi chú",
                            count = notes.size,
                            selected = activeTab == ReaderNavSheetTab.NOTES,
                            activeBg = activePillBg,
                            primaryInk = primaryInk,
                            secondaryInk = secondaryInk,
                            tag = "reader_toc_tab_notes",
                            onClick = { activeTab = ReaderNavSheetTab.NOTES },
                            modifier = Modifier.weight(1.0f)
                        )
                    }
                }

                // 4th Tab: Circular Hình ảnh (Gallery) Icon Button
                val isImagesActive = activeTab == ReaderNavSheetTab.IMAGES
                Surface(
                    onClick = { activeTab = ReaderNavSheetTab.IMAGES },
                    shape = CircleShape,
                    color = if (isImagesActive) accentBurgundy else pillSurface,
                    shadowElevation = if (isDarkPaper) 0.dp else 4.dp,
                    border = if (isImagesActive) null else BorderStroke(0.7.dp, dividerColor),
                    modifier = Modifier
                        .size(44.dp)
                        .testTag("reader_toc_tab_images")
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.PhotoLibrary,
                            contentDescription = "Hình ảnh trong sách (${illustrations.size})",
                            tint = if (isImagesActive) Color.White else primaryInk,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            // Active Tab Content
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            ) {
                when (activeTab) {
                    ReaderNavSheetTab.TOC -> {
                        LazyColumn(
                            modifier = Modifier
                                .fillMaxSize()
                                .testTag("reader_toc_list"),
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            itemsIndexed(
                                items = chapters,
                                key = { _, c -> "toc_${c.index}" }
                            ) { idx, chapter ->
                                val isCurrent = idx == currentChapterIndex
                                Surface(
                                    onClick = { onSelectChapter(idx) },
                                    shape = RoundedCornerShape(14.dp),
                                    color = if (isCurrent) {
                                        accentBurgundy.copy(alpha = if (isDarkPaper) 0.24f else 0.10f)
                                    } else {
                                        Color.Transparent
                                    },
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(modifier = Modifier.fillMaxWidth()) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 12.dp, vertical = 13.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                text = "${idx + 1}.",
                                                fontSize = 12.5.sp,
                                                fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Medium,
                                                color = if (isCurrent) accentBurgundy else secondaryInk,
                                                modifier = Modifier.width(30.dp)
                                            )
                                            Text(
                                                text = chapter.title,
                                                fontSize = 14.sp,
                                                fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Medium,
                                                color = if (isCurrent) accentBurgundy else primaryInk,
                                                maxLines = 2,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.weight(1f)
                                            )
                                            if (isCurrent) {
                                                Spacer(modifier = Modifier.width(8.dp))
                                                Icon(
                                                    imageVector = Icons.Rounded.Check,
                                                    contentDescription = "Chương đang đọc",
                                                    tint = accentBurgundy,
                                                    modifier = Modifier.size(18.dp)
                                                )
                                            }
                                        }
                                        if (!isCurrent && idx < chapters.lastIndex) {
                                            HorizontalDivider(
                                                modifier = Modifier.padding(horizontal = 12.dp),
                                                thickness = 0.7.dp,
                                                color = dividerColor
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    ReaderNavSheetTab.BOOKMARKS -> {
                        LazyColumn(
                            modifier = Modifier
                                .fillMaxSize()
                                .testTag("reader_bookmarks_list"),
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            item(key = "toggle_current_bookmark_btn") {
                                Surface(
                                    onClick = onToggleCurrentBookmark,
                                    shape = RoundedCornerShape(14.dp),
                                    color = if (isCurrentPositionBookmarked) {
                                        accentBurgundy.copy(alpha = 0.12f)
                                    } else {
                                        cardBg
                                    },
                                    border = BorderStroke(
                                        0.9.dp,
                                        if (isCurrentPositionBookmarked) accentBurgundy.copy(alpha = 0.4f) else dividerColor
                                    ),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("reader_add_current_bookmark_button")
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.Center
                                    ) {
                                        Icon(
                                            imageVector = if (isCurrentPositionBookmarked) {
                                                Icons.Rounded.Bookmark
                                            } else {
                                                Icons.Rounded.BookmarkBorder
                                            },
                                            contentDescription = null,
                                            tint = accentBurgundy,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text(
                                            text = if (isCurrentPositionBookmarked) {
                                                "Đã đánh dấu trang hiện tại · Bấm để bỏ"
                                            } else {
                                                "Đánh dấu trang đang đọc (${currentChapterTitle.ifBlank { "Ch.${currentChapterIndex + 1}" }})"
                                            },
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = if (isCurrentPositionBookmarked) accentBurgundy else primaryInk,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }

                            if (bookmarks.isEmpty()) {
                                item(key = "bookmarks_empty") {
                                    ReaderNavEmptyHint(
                                        icon = Icons.Rounded.BookmarkBorder,
                                        title = "Chưa có dấu trang nào",
                                        subtitle = "Bấm nút trên để lưu vị trí đang đọc hoặc nhấn giữ bất kỳ đoạn văn nào trong sách.",
                                        primaryInk = primaryInk,
                                        secondaryInk = secondaryInk
                                    )
                                }
                            } else {
                                itemsIndexed(
                                    items = bookmarks,
                                    key = { _, b -> "bm_${b.id}" }
                                ) { _, bookmark ->
                                    var armedDelete by remember(bookmark.id) { mutableStateOf(false) }
                                    LaunchedEffect(armedDelete) {
                                        if (armedDelete) {
                                            kotlinx.coroutines.delay(3500L)
                                            armedDelete = false
                                        }
                                    }
                                    Surface(
                                        onClick = { onJumpToLocation(bookmark.chapterIndex, bookmark.paragraphIndex) },
                                        shape = RoundedCornerShape(16.dp),
                                        color = cardBg,
                                        border = BorderStroke(0.8.dp, dividerColor),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 14.dp, vertical = 12.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.Bookmark,
                                                contentDescription = null,
                                                tint = accentBurgundy,
                                                modifier = Modifier.size(20.dp)
                                            )
                                            Column(
                                                modifier = Modifier.weight(1f),
                                                verticalArrangement = Arrangement.spacedBy(3.dp)
                                            ) {
                                                Text(
                                                    text = bookmark.chapterTitle,
                                                    fontSize = 13.5.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = primaryInk,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                                if (bookmark.excerpt.isNotBlank()) {
                                                    Text(
                                                        text = bookmark.excerpt,
                                                        fontSize = 12.sp,
                                                        lineHeight = 17.sp,
                                                        color = secondaryInk,
                                                        maxLines = 2,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                }
                                                val dateStr = formatReaderMetaDate(bookmark.createdAtMillis)
                                                if (dateStr.isNotBlank()) {
                                                    Text(
                                                        text = "Đã lưu $dateStr",
                                                        fontSize = 11.sp,
                                                        color = secondaryInk.copy(alpha = 0.8f)
                                                    )
                                                }
                                            }
                                            if (armedDelete) {
                                                Surface(
                                                    onClick = {
                                                        armedDelete = false
                                                        onDeleteBookmark(bookmark.id)
                                                    },
                                                    shape = RoundedCornerShape(999.dp),
                                                    color = accentBurgundy
                                                ) {
                                                    Text(
                                                        text = "Xóa?",
                                                        fontSize = 11.sp,
                                                        fontWeight = FontWeight.Bold,
                                                        color = Color.White,
                                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                                    )
                                                }
                                            } else {
                                                IconButton(onClick = { armedDelete = true }) {
                                                    Icon(
                                                        imageVector = Icons.Rounded.DeleteOutline,
                                                        contentDescription = "Xóa dấu trang",
                                                        tint = accentBurgundy,
                                                        modifier = Modifier.size(19.dp)
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    ReaderNavSheetTab.NOTES -> {
                        LazyColumn(
                            modifier = Modifier
                                .fillMaxSize()
                                .testTag("reader_notes_list"),
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            item(key = "add_note_current_btn") {
                                Surface(
                                    onClick = onOpenAddNoteAtCurrent,
                                    shape = RoundedCornerShape(14.dp),
                                    color = cardBg,
                                    border = BorderStroke(0.9.dp, dividerColor),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("reader_add_current_note_button")
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.Center
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.EditNote,
                                            contentDescription = null,
                                            tint = accentBurgundy,
                                            modifier = Modifier.size(19.dp)
                                        )
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text(
                                            text = "+ Thêm ghi chú tại đoạn đang đọc",
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = primaryInk
                                        )
                                    }
                                }
                            }

                            if (notes.isEmpty()) {
                                item(key = "notes_empty") {
                                    ReaderNavEmptyHint(
                                        icon = Icons.Rounded.EditNote,
                                        title = "Chưa có ghi chú nào",
                                        subtitle = "Nhấn giữ đoạn văn bất kỳ trong trang đọc hoặc bấm nút trên để thêm ghi chú.",
                                        primaryInk = primaryInk,
                                        secondaryInk = secondaryInk
                                    )
                                }
                            } else {
                                itemsIndexed(
                                    items = notes,
                                    key = { _, n -> "note_${n.id}" }
                                ) { _, note ->
                                    var armedDelete by remember(note.id) { mutableStateOf(false) }
                                    LaunchedEffect(armedDelete) {
                                        if (armedDelete) {
                                            kotlinx.coroutines.delay(3500L)
                                            armedDelete = false
                                        }
                                    }
                                    Surface(
                                        onClick = { onJumpToLocation(note.chapterIndex, note.paragraphIndex) },
                                        shape = RoundedCornerShape(16.dp),
                                        color = cardBg,
                                        border = BorderStroke(0.8.dp, dividerColor),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Column(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 14.dp, vertical = 12.dp),
                                            verticalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.SpaceBetween
                                            ) {
                                                Text(
                                                    text = note.chapterTitle,
                                                    fontSize = 12.sp,
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = accentBurgundy,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                    modifier = Modifier.weight(1f)
                                                )
                                                if (armedDelete) {
                                                    Surface(
                                                        onClick = {
                                                            armedDelete = false
                                                            onDeleteNote(note.id)
                                                        },
                                                        shape = RoundedCornerShape(999.dp),
                                                        color = accentBurgundy
                                                    ) {
                                                        Text(
                                                            text = "Xóa?",
                                                            fontSize = 11.sp,
                                                            fontWeight = FontWeight.Bold,
                                                            color = Color.White,
                                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                                        )
                                                    }
                                                } else {
                                                    IconButton(
                                                        onClick = { armedDelete = true },
                                                        modifier = Modifier.size(32.dp)
                                                    ) {
                                                        Icon(
                                                            imageVector = Icons.Rounded.DeleteOutline,
                                                            contentDescription = "Xóa ghi chú",
                                                            tint = accentBurgundy,
                                                            modifier = Modifier.size(18.dp)
                                                        )
                                                    }
                                                }
                                            }
                                            if (note.excerpt.isNotBlank()) {
                                                Row(
                                                    modifier = Modifier.fillMaxWidth(),
                                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                                ) {
                                                    Box(
                                                        modifier = Modifier
                                                            .width(3.dp)
                                                            .height(34.dp)
                                                            .clip(CircleShape)
                                                            .background(accentBurgundy.copy(alpha = 0.5f))
                                                    )
                                                    Text(
                                                        text = note.excerpt,
                                                        fontSize = 12.sp,
                                                        lineHeight = 17.sp,
                                                        color = secondaryInk,
                                                        maxLines = 2,
                                                        overflow = TextOverflow.Ellipsis,
                                                        modifier = Modifier.weight(1f)
                                                    )
                                                }
                                            }
                                            Text(
                                                text = note.noteText,
                                                fontSize = 13.5.sp,
                                                lineHeight = 19.sp,
                                                fontWeight = FontWeight.Medium,
                                                color = primaryInk
                                            )
                                            val dateStr = formatReaderMetaDate(note.createdAtMillis)
                                            if (dateStr.isNotBlank()) {
                                                Text(
                                                    text = dateStr,
                                                    fontSize = 11.sp,
                                                    color = secondaryInk.copy(alpha = 0.8f)
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    ReaderNavSheetTab.IMAGES -> {
                        if (illustrations.isEmpty()) {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(horizontal = 24.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                ReaderNavEmptyHint(
                                    icon = Icons.Rounded.PhotoLibrary,
                                    title = "Sách không có hình minh họa",
                                    subtitle = "Tất cả hình ảnh, biểu đồ và sơ đồ trích xuất từ sách sẽ hiển thị tại đây để bạn xem nhanh hoặc nhảy thẳng tới trang chứa ảnh.",
                                    primaryInk = primaryInk,
                                    secondaryInk = secondaryInk
                                )
                            }
                        } else {
                            LazyVerticalGrid(
                                columns = GridCells.Fixed(2),
                                modifier = Modifier
                                    .fillMaxSize()
                                    .testTag("reader_images_gallery_grid"),
                                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                verticalArrangement = Arrangement.spacedBy(16.dp)
                            ) {
                                gridItemsIndexed(
                                    items = illustrations,
                                    key = { idx, item -> "img_${idx}_${item.absolutePath}" }
                                ) { _, item ->
                                    ReaderBookIllustrationGridCard(
                                        item = item,
                                        tileBg = galleryTileBg,
                                        captionColor = secondaryInk,
                                        onJumpToImage = {
                                            onJumpToLocation(item.chapterIndex, item.paragraphIndex)
                                        },
                                        onZoomImage = { onPreviewIllustration(item) }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ReaderNavPillTabItem(
    label: String,
    count: Int?,
    selected: Boolean,
    activeBg: Color,
    primaryInk: Color,
    secondaryInk: Color,
    tag: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .fillMaxHeight()
            .clip(RoundedCornerShape(999.dp))
            .background(if (selected) activeBg else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(horizontal = 6.dp)
            .testTag(tag),
        contentAlignment = Alignment.Center
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = label,
                fontSize = 12.5.sp,
                fontWeight = if (selected) FontWeight.ExtraBold else FontWeight.Bold,
                color = primaryInk,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis
            )
            if (count != null) {
                Text(
                    text = "$count",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    color = secondaryInk,
                    maxLines = 1,
                    softWrap = false
                )
            }
        }
    }
}

@Composable
private fun ReaderBookIllustrationGridCard(
    item: BookIllustrationItem,
    tileBg: Color,
    captionColor: Color,
    onJumpToImage: () -> Unit,
    onZoomImage: () -> Unit
) {
    val thumbBitmap by produceState<ImageBitmap?>(initialValue = null, key1 = item.absolutePath) {
        value = ReaderImageCache.loadBitmap(item.absolutePath, maxEdgePx = 640)
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onJumpToImage)
            .testTag("reader_gallery_image_card"),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .clip(RoundedCornerShape(14.dp))
                .background(tileBg)
                .padding(10.dp),
            contentAlignment = Alignment.Center
        ) {
            val bmp = thumbBitmap
            if (bmp != null) {
                Image(
                    bitmap = bmp,
                    contentDescription = item.caption.ifBlank { item.chapterTitle },
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxSize()
                        .shadow(elevation = 4.dp, shape = RoundedCornerShape(4.dp))
                        .clip(RoundedCornerShape(4.dp))
                )
            } else {
                Icon(
                    imageVector = Icons.Rounded.PhotoLibrary,
                    contentDescription = null,
                    tint = captionColor.copy(alpha = 0.5f),
                    modifier = Modifier.size(28.dp)
                )
            }

            // Compact corner zoom icon so user can preview full-screen without leaving gallery
            Surface(
                onClick = onZoomImage,
                shape = CircleShape,
                color = Color(0xB818181B),
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .size(30.dp)
                    .testTag("reader_gallery_zoom_button")
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Rounded.ZoomIn,
                        contentDescription = "Phóng to hình ảnh",
                        tint = Color.White,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
        }

        Text(
            text = item.chapterTitle.ifBlank { item.caption },
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            color = captionColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 2.dp)
        )
    }
}

@Composable
private fun ReaderNavEmptyHint(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String,
    primaryInk: Color,
    secondaryInk: Color
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = secondaryInk.copy(alpha = 0.65f),
            modifier = Modifier.size(34.dp)
        )
        Text(
            text = title,
            fontSize = 15.sp,
            fontWeight = FontWeight.Bold,
            color = primaryInk,
            textAlign = TextAlign.Center
        )
        Text(
            text = subtitle,
            fontSize = 12.5.sp,
            lineHeight = 18.sp,
            color = secondaryInk,
            textAlign = TextAlign.Center
        )
    }
}

// -----------------------------------------------------------------------------
// Dynamic Horizontal Pagination (Adapts to screen size, font 13..48sp, margins, line & letter spacing)
// -----------------------------------------------------------------------------

private fun paginateChapterIntoPages(
    paragraphs: List<String>,
    viewportWidthDp: Float,
    viewportHeightDp: Float,
    marginDp: Float,
    fontSizeSp: Float,
    lineHeightMultiplier: Float,
    letterSpacingSp: Float,
    translationMode: ReaderTranslationMode = ReaderTranslationMode.OFF,
    translatedParagraphs: Map<Int, String> = emptyMap()
): List<ReaderPageData> {
    if (paragraphs.isEmpty()) {
        return listOf(ReaderPageData(isFirstPageOfChapter = true, slices = emptyList()))
    }
    val contentWidth = (viewportWidthDp - marginDp * 2f).coerceAtLeast(120f)
    // Reserve ~44dp for bottom page bar & padding
    val usableHeight = (viewportHeightDp - 52f).coerceAtLeast(140f)
    val avgCharWidth = (fontSizeSp * 0.54f + letterSpacingSp).coerceAtLeast(6f)
    val charsPerLine = (contentWidth / avgCharWidth).toInt().coerceAtLeast(6)
    val lineHeightDp = (fontSizeSp * lineHeightMultiplier).coerceAtLeast(16f)
    val paraGapDp = (fontSizeSp * 0.55f).coerceIn(8f, 22f)
    val firstPageHeaderReserveDp = (fontSizeSp * 2.6f + 36f).coerceAtMost(usableHeight * 0.45f)

    // Trong chế độ Dịch song ngữ, ước lượng thêm chiều cao của dòng Tiếng Việt nhỏ hơn ~12% bên dưới
    val viFontSizeSp = (fontSizeSp * 0.88f).coerceAtLeast(12f)
    val viAvgCharWidth = (viFontSizeSp * 0.54f + letterSpacingSp).coerceAtLeast(5.5f)
    val viCharsPerLine = (contentWidth / viAvgCharWidth).toInt().coerceAtLeast(7)
    val viLineHeightDp = (viFontSizeSp * lineHeightMultiplier).coerceAtLeast(14f)

    val pages = mutableListOf<ReaderPageData>()
    var currentSlices = mutableListOf<ReaderPageSlice>()
    var isFirstPage = true
    var usedHeight = firstPageHeaderReserveDp

    fun flushPage() {
        if (currentSlices.isNotEmpty() || isFirstPage) {
            pages.add(ReaderPageData(isFirstPageOfChapter = isFirstPage, slices = currentSlices))
            currentSlices = mutableListOf()
            isFirstPage = false
            usedHeight = 0f
        }
    }

    fun estimateHeightForSlice(origText: String, viText: String?): Float {
        val origLines = ceil(origText.length.toDouble() / charsPerLine).toInt().coerceAtLeast(1)
        val origH = origLines * lineHeightDp
        if (translationMode != ReaderTranslationMode.BILINGUAL) {
            return origH + paraGapDp
        }
        val viH = if (!viText.isNullOrBlank()) {
            val viLines = ceil(viText.length.toDouble() / viCharsPerLine).toInt().coerceAtLeast(1)
            viLines * viLineHeightDp + 10f
        } else {
            // Chừa sẵn một khoảng dự phòng nhỏ gọn khi đoạn chưa dịch xong
            (origLines * viLineHeightDp * 0.85f).coerceAtLeast(viLineHeightDp) + 8f
        }
        return origH + viH + paraGapDp
    }

    for (paraIdx in paragraphs.indices) {
        val rawOriginal = paragraphs[paraIdx].trim()
        if (rawOriginal.isEmpty()) continue

        // Inline EPUB/PDF image block — never split across pages; reserve realistic vertical height
        if (ReaderMediaToken.isImageParagraph(rawOriginal)) {
            val estImageHeight = (usableHeight * 0.50f).coerceIn(180f, 300f) + paraGapDp
            val spaceLeft = usableHeight - usedHeight
            if (estImageHeight > spaceLeft && currentSlices.isNotEmpty()) {
                flushPage()
            }
            currentSlices.add(ReaderPageSlice(paragraphIndex = paraIdx, text = rawOriginal))
            usedHeight += estImageHeight
            continue
        }

        val fullTranslated = translatedParagraphs[paraIdx]?.trim()?.takeIf { it.isNotEmpty() }
        val baseParagraph = if (translationMode == ReaderTranslationMode.REPLACE && fullTranslated != null) {
            fullTranslated
        } else {
            rawOriginal
        }
        val totalBaseLen = baseParagraph.length.coerceAtLeast(1)
        var consumedChars = 0
        var remaining = baseParagraph

        while (remaining.isNotEmpty()) {
            val remStartRatio = consumedChars.toFloat() / totalBaseLen.toFloat()
            val currentViSlice = if (translationMode == ReaderTranslationMode.BILINGUAL && fullTranslated != null) {
                BookTranslationLogic.sliceTranslatedTextProportionally(fullTranslated, remStartRatio, 1f)
            } else {
                fullTranslated
            }
            val estHeight = estimateHeightForSlice(remaining, currentViSlice)
            val spaceLeft = usableHeight - usedHeight

            if (estHeight <= spaceLeft) {
                currentSlices.add(
                    ReaderPageSlice(
                        paragraphIndex = paraIdx,
                        text = remaining,
                        translatedText = currentViSlice
                    )
                )
                usedHeight += estHeight
                remaining = ""
            } else {
                val effectiveLineHeight = if (translationMode == ReaderTranslationMode.BILINGUAL) {
                    lineHeightDp + viLineHeightDp * 0.95f
                } else {
                    lineHeightDp
                }
                val linesThatFit = ((spaceLeft - paraGapDp) / effectiveLineHeight).toInt()
                if (linesThatFit >= 2) {
                    val maxChars = (linesThatFit * charsPerLine).coerceAtLeast(24)
                    if (maxChars >= remaining.length) {
                        currentSlices.add(
                            ReaderPageSlice(
                                paragraphIndex = paraIdx,
                                text = remaining,
                                translatedText = currentViSlice
                            )
                        )
                        usedHeight += estHeight
                        remaining = ""
                    } else {
                        var cut = remaining.lastIndexOf(' ', startIndex = maxChars)
                        if (cut < maxChars / 2) cut = maxChars
                        val head = remaining.substring(0, cut).trim()
                        val endRatio = ((consumedChars + cut).toFloat() / totalBaseLen.toFloat()).coerceIn(remStartRatio, 1f)
                        val headVi = if (translationMode == ReaderTranslationMode.BILINGUAL && fullTranslated != null) {
                            BookTranslationLogic.sliceTranslatedTextProportionally(fullTranslated, remStartRatio, endRatio)
                        } else {
                            fullTranslated
                        }
                        if (head.isNotEmpty()) {
                            currentSlices.add(
                                ReaderPageSlice(
                                    paragraphIndex = paraIdx,
                                    text = head,
                                    translatedText = headVi
                                )
                            )
                        }
                        consumedChars += cut
                        remaining = remaining.substring(cut).trimStart()
                        flushPage()
                    }
                } else {
                    if (currentSlices.isNotEmpty() || isFirstPage) {
                        flushPage()
                    } else {
                        val forceChars = (charsPerLine * 2).coerceAtLeast(20).coerceAtMost(remaining.length)
                        var cut = if (forceChars < remaining.length) {
                            remaining.lastIndexOf(' ', startIndex = forceChars)
                        } else {
                            remaining.length
                        }
                        if (cut <= 0) cut = forceChars
                        val endRatio = ((consumedChars + cut).toFloat() / totalBaseLen.toFloat()).coerceIn(remStartRatio, 1f)
                        val headVi = if (translationMode == ReaderTranslationMode.BILINGUAL && fullTranslated != null) {
                            BookTranslationLogic.sliceTranslatedTextProportionally(fullTranslated, remStartRatio, endRatio)
                        } else {
                            fullTranslated
                        }
                        currentSlices.add(
                            ReaderPageSlice(
                                paragraphIndex = paraIdx,
                                text = remaining.substring(0, cut).trim(),
                                translatedText = headVi
                            )
                        )
                        consumedChars += cut
                        remaining = remaining.substring(cut).trimStart()
                        flushPage()
                    }
                }
            }
        }
    }

    if (currentSlices.isNotEmpty() || pages.isEmpty()) {
        pages.add(ReaderPageData(isFirstPageOfChapter = isFirstPage, slices = currentSlices))
    }
    return pages
}

private fun findPageIndexForParagraph(pages: List<ReaderPageData>, paragraphIndex: Int): Int {
    if (pages.isEmpty()) return 0
    val exact = pages.indexOfFirst { page ->
        page.slices.any { it.paragraphIndex == paragraphIndex }
    }
    if (exact >= 0) return exact
    val nearest = pages.indexOfLast { it.firstParagraphIndex <= paragraphIndex }
    return nearest.coerceAtLeast(0)
}
