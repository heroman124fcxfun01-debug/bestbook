package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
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
import androidx.compose.foundation.interaction.collectIsPressedAsState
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
import androidx.compose.foundation.layout.wrapContentWidth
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
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material.icons.rounded.UnfoldMore
import androidx.compose.material.icons.rounded.Visibility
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
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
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
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.clipRect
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
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.Hyphens
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextIndent
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import android.net.Uri
import com.example.R
import com.example.audio.AmbientSoundTrack
import com.example.audio.TtsWordHighlightTracker
import com.example.audio.vieneu.PronunciationDictionaryManager
import com.example.audio.vieneu.PronunciationScope
import com.example.audio.vieneu.VieNeuModelDownloadState
import com.example.audio.vieneu.VieNeuVoiceMeta
import com.example.audio.vieneu.VieNeuTurboVoiceRepository
import com.example.data.BookIllustrationItem
import com.example.data.BookVoiceCastingConfig
import com.example.data.CustomAmbientTrack
import com.example.data.CustomImportedFont
import com.example.data.HorizontalPageEffect
import com.example.data.LibraryChapterMeta
import com.example.data.ReaderFontWeight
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
import com.example.ui.components.DepthAntiquePaperSwatchBackdrop
import com.example.ui.components.FakeBoldNativeParagraphText
import com.example.ui.components.Ios3DCircleIconButton
import com.example.ui.components.LiquidDropletSelectionContainer
import com.example.ui.components.LiquidDropletSlider
import com.example.ui.components.NativePdfReaderView
import com.example.ui.components.Neo3DDropdownMenu
import com.example.ui.components.NeoBrutalistPressBox
import com.example.ui.components.NeoLiquidGlassDropletPill
import com.example.ui.components.NeoSpringPopupBackdrop
import com.example.ui.components.PronunciationDictionarySheetContent
import com.example.ui.components.ReaderAudioSettingsSheetContent
import com.example.ui.components.ReaderGlassInnerButton
import com.example.ui.components.ReaderInBookSearchOverlay
import com.example.ui.components.ReaderLiquidPageScrubberPill
import com.example.ui.components.ReaderReturnToReadingBeanPill
import com.example.ui.components.ReaderQuickTranslatePopover
import com.example.ui.components.ReaderTranslucentGlassPillContainer
import com.example.ui.components.ReaderWaterDropletButton
import com.example.ui.components.ReaderImageCache
import com.example.ui.components.ReaderImageLightboxDialog
import com.example.ui.components.ReaderInlineImageCard
import com.example.ui.components.ReaderPaperBackgroundLayer
import com.example.ui.components.ReaderPaperTextureCache
import com.example.ui.components.RealBook3DPageTurnContainer
import com.example.ui.components.RealBook3DPageTurnController
import com.example.ui.components.VieNeuVoiceLibraryContent
import com.example.ui.components.neoHardOffsetShadow
import com.example.ui.components.neoHardShadowColor
import com.example.ui.components.neoInkBorderColor
import com.example.ui.components.neoPaperSurfaceColor
import com.example.ui.components.neoSecondaryPaperColor
import com.example.ui.theme.IosBlue
import com.example.ui.theme.IosGreen
import com.example.ui.theme.IosOrange
import com.example.ui.theme.LocalIsDarkTheme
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
import kotlin.math.roundToInt

// ReaderPageSlice & ReaderPageData được định nghĩa chuẩn trong ReaderLinePaginator.kt (PHẦN 2)

// ==================== PHẦN 2: MÀN HÌNH ĐỌC SÁCH (Font chữ, màu nền trơn, chạm lật trang, hiệu ứng, phóng to ảnh) ====================

private data class QuadPosition(
    val chapterIndex: Int,
    val paragraphIndex: Int,
    val charOffset: Int,
    val verticalScrollOffsetPx: Int
)

@OptIn(ExperimentalMaterial3Api::class, kotlinx.coroutines.FlowPreview::class)
@Composable
fun BookReaderScreen(
    readerState: ActiveBookReaderState,
    readerPrefs: ReaderPreferences,
    customFonts: List<CustomImportedFont>,
    audioPlaybackState: BookAudioPlaybackState,
    openAudioInterfaceOnLaunch: Boolean = false,
    onConsumeOpenAudioInterface: () -> Unit = {},
    onBackClick: (chapterIndex: Int, paragraphIndex: Int, charOffset: Int, verticalScrollOffsetPx: Int) -> Unit,
    onSelectChapter: (chapterIndex: Int, startParagraphIndex: Int, continueAudio: Boolean) -> Unit,
    onConsumeAutoContinueAudio: () -> Unit,
    onSaveProgress: (chapterIndex: Int, paragraphIndex: Int, charOffset: Int, verticalScrollOffsetPx: Int) -> Unit,
    onSelectFont: (String) -> Unit,
    onSelectFontWeight: (ReaderFontWeight) -> Unit = {},
    onSetFontSize: (Float) -> Unit,
    onAdjustFontSize: (Float) -> Unit,
    onSelectPaperTheme: (ReaderPaperTheme) -> Unit,
    onImportCustomPaperBgUri: (Uri) -> Unit = {},
    onClearCustomPaperBg: () -> Unit = {},
    onSetCustomPaperBgOverlayAlpha: (Float) -> Unit = {},
    onSetCustomPaperBgOverlayDark: (Boolean) -> Unit = {},
    onSelectScrollDirection: (ReaderScrollDirection) -> Unit,
    onSelectHorizontalPageEffect: (HorizontalPageEffect) -> Unit,
    onSetPageTurnSpeed: (Float) -> Unit = {},
    onResetPageTurnSpeed: () -> Unit = {},
    onAdjustPageMargin: (Float) -> Unit,
    onSetTopMargin: (Float) -> Unit = {},
    onAdjustTopMargin: (Float) -> Unit = {},
    onSetBottomMargin: (Float) -> Unit = {},
    onAdjustBottomMargin: (Float) -> Unit = {},
    onAdjustLineHeight: (Float) -> Unit,
    onSetParagraphSpacing: (Float) -> Unit = {},
    onAdjustParagraphSpacing: (Float) -> Unit = {},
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
    onUpdateVoiceCastingConfig: (BookVoiceCastingConfig, Boolean) -> Unit = { _, _ -> },
    onHideCharacterPicker: () -> Unit,
    onSelectAmbientSound: (AmbientSoundTrack) -> Unit,
    onChangeAmbientVolume: (Float) -> Unit,
    onToggleAmbientEnabled: (Boolean) -> Unit = {},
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
    // Khai báo bộ chọn ảnh nền cố định ở cấp Composable ngoài cùng của PHẦN 2 bằng Android Photo Picker (không cần quyền lưu trữ)
    val customReaderBgPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri: Uri? ->
        if (uri != null) {
            onImportCustomPaperBgUri(uri)
        }
    }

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
                onPageChanged = { pageIdx -> onSaveProgress(pageIdx, 0, 0, 0) },
                onBackClick = { pageIdx -> onBackClick(pageIdx, 0, 0, 0) }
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
                onPageChanged = { pageIdx -> onSaveProgress(pageIdx, 0, 0, 0) },
                onBackClick = { pageIdx -> onBackClick(pageIdx, 0, 0, 0) }
            )
        }
        return
    }

    val context = LocalContext.current
    val listState = rememberLazyListState()
    val coroutineScope = rememberCoroutineScope()
    val activeFontFamily = remember(
        context,
        readerPrefs.fontId,
        readerPrefs.fontSizeSp,
        readerPrefs.fontWeight,
        customFonts
    ) {
        ReaderFontRegistry.resolveFontFamilyForSize(
            context = context,
            fontId = readerPrefs.fontId,
            fontSizeSp = readerPrefs.fontSizeSp,
            weight = readerPrefs.fontWeight,
            customFonts = customFonts
        )
    }

    val notifPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
        onResult = { /* Service continues cleanly regardless */ }
    )

    var isControlsVisible by remember { mutableStateOf(true) }
    var isRightSettingsMenuExpanded by remember { mutableStateOf(false) }
    var showTocSheet by remember { mutableStateOf(false) }
    var showAppearancePopover by remember { mutableStateOf(false) }
    var showTopTranslatePopover by remember { mutableStateOf(false) }
    var showReaderSearchOverlay by remember { mutableStateOf(false) }
    var showAudioBar by remember { mutableStateOf(openAudioInterfaceOnLaunch) }
    var isTtsReadingModeActive by remember { mutableStateOf(openAudioInterfaceOnLaunch) }
    LaunchedEffect(openAudioInterfaceOnLaunch) {
        if (openAudioInterfaceOnLaunch) {
            showAudioBar = true
            isTtsReadingModeActive = true
            isControlsVisible = true
            // Đợi hiệu ứng chuyển từ đĩa than sang giao diện đọc hoàn tất trước khi xóa cờ,
            // tránh kích hoạt recompose lại MainActivity/NavHost ngay giữa khung hình đầu tiên.
            kotlinx.coroutines.delay(320L)
            onConsumeOpenAudioInterface()
        }
    }
    var showAudioSettingsSheet by remember { mutableStateOf(false) }
    var showPronunciationSheet by remember { mutableStateOf(false) }
    var showPillVoicePickerSheet by remember { mutableStateOf(false) }
    var chapterScrubberTotalPages by remember(readerState.chapterLoadNonce) { mutableIntStateOf(1) }
    var chapterScrubberCurrentPage by remember(readerState.chapterLoadNonce) { mutableIntStateOf(0) }
    var chapterScrubberJumpAction by remember(readerState.chapterLoadNonce) {
        mutableStateOf<((Int) -> Unit)?>(null)
    }
    // Khi đang bật nghe sách mà người dùng tự lướt/kéo sang trang khác:
    // KHÔNG tự động giật về chỗ đang đọc, đồng thời hiện popup nhỏ "Về chỗ đọc" phía trên thanh kéo tời trang
    var isUserBrowsingAwayFromAudio by remember(activeBook?.id) { mutableStateOf(false) }
    var isProgrammaticVerticalAudioScroll by remember { mutableStateOf(false) }
    var activeSpokenHorizontalPageIndex by remember(readerState.chapterLoadNonce) { mutableIntStateOf(-1) }
    var currentVisibleHorizontalPageIndex by remember(readerState.chapterLoadNonce) { mutableIntStateOf(0) }
    var jumpToActiveAudioInChapterAction by remember(readerState.chapterLoadNonce) {
        mutableStateOf<(() -> Unit)?>(null)
    }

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

    // Track current visible paragraph + exact char offset cleanly across BOTH Vertical and Horizontal reading modes
    var currentTrackedParagraphIndex by remember(readerState.chapterLoadNonce) {
        mutableIntStateOf(readerState.targetParagraphIndex)
    }
    var currentTrackedCharOffset by remember(readerState.chapterLoadNonce) {
        mutableIntStateOf(readerState.targetCharOffset.coerceAtLeast(0))
    }
    var visibleHorizontalParagraphRange by remember(readerState.chapterLoadNonce) {
        mutableStateOf(readerState.targetParagraphIndex..readerState.targetParagraphIndex)
    }
    // Ghi nhớ ngay lập tức vị trí chữ cuối cùng vừa nghe (phòng trường hợp vừa bấm Tắt nghe rồi bấm Nghe lại ngay)
    var lastSessionAudioStopPos by remember(readerState.book?.id) {
        mutableStateOf<Triple<Int, Int, Int>?>(null)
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
    val speakingWordStart = if (
        isThisBookActiveInService &&
        audioPlaybackState.chapterIndex == readerState.currentChapterIndex
    ) {
        audioPlaybackState.activeWordStartInParagraph
    } else {
        -1
    }
    val speakingWordEnd = if (
        isThisBookActiveInService &&
        audioPlaybackState.chapterIndex == readerState.currentChapterIndex
    ) {
        audioPlaybackState.activeWordEndInParagraph
    } else {
        -1
    }
    val speakingWordIndex = if (
        isThisBookActiveInService &&
        audioPlaybackState.chapterIndex == readerState.currentChapterIndex
    ) {
        audioPlaybackState.activeWordIndex
    } else {
        -1
    }
    val speakingInBreathPause = isThisBookActiveInService &&
        audioPlaybackState.chapterIndex == readerState.currentChapterIndex &&
        audioPlaybackState.isInBreathPause
    val activeSpeakerName = if (isThisBookActiveInService) audioPlaybackState.activeSpeakerName else null
    val activeBodyFontWeight = remember(readerPrefs.fontId, readerPrefs.fontWeight, readerPrefs.fontSizeSp) {
        ReaderFontRegistry.resolveEffectiveBodyFontWeight(
            fontId = readerPrefs.fontId,
            weight = readerPrefs.fontWeight,
            fontSizeSp = readerPrefs.fontSizeSp
        )
    }
    val useFakeBoldForCustomFont = remember(readerPrefs.fontId, readerPrefs.fontWeight, customFonts) {
        ReaderFontRegistry.needsFakeBoldEmulation(readerPrefs.fontId, readerPrefs.fontWeight, customFonts)
    }
    val customFakeBoldTypeface = remember(readerPrefs.fontId, customFonts, useFakeBoldForCustomFont) {
        if (useFakeBoldForCustomFont) {
            ReaderFontRegistry.resolveCustomTypeface(readerPrefs.fontId, customFonts)
        } else {
            null
        }
    }

    LaunchedEffect(
        isThisBookActiveInService,
        audioPlaybackState.chapterIndex,
        audioPlaybackState.paragraphIndex,
        audioPlaybackState.activeWordStartInParagraph
    ) {
        if (isThisBookActiveInService && audioPlaybackState.paragraphIndex >= 0) {
            lastSessionAudioStopPos = Triple(
                audioPlaybackState.chapterIndex,
                audioPlaybackState.paragraphIndex,
                audioPlaybackState.activeWordStartInParagraph.coerceAtLeast(0)
            )
        }
    }

    val latestState by rememberUpdatedState(readerState)
    val latestScrollDir by rememberUpdatedState(readerPrefs.scrollDirection)
    val latestIsPlayingAudio by rememberUpdatedState(isPlayingAudio)
    val latestIsBrowsingAway by rememberUpdatedState(isUserBrowsingAwayFromAudio)
    val latestSpeakingIdx by rememberUpdatedState(speakingParagraphIndex)
    val latestSpeakingWordStart by rememberUpdatedState(speakingWordStart)
    val latestTrackedPara by rememberUpdatedState(currentTrackedParagraphIndex)
    val latestTrackedCharOffset by rememberUpdatedState(currentTrackedCharOffset)

    // Nền "Giấy cổ chiều sâu" 3D / Ảnh nền tùy chỉnh + màu chữ mực đen nâu sâu in nổi #1A140E
    val isDarkReaderPaper = readerPrefs.paperTheme.isDarkPaper ||
        (readerPrefs.paperTheme == ReaderPaperTheme.CUSTOM_IMAGE && readerPrefs.customPaperBgOverlayDark)
    val paperBg = when (readerPrefs.paperTheme) {
        ReaderPaperTheme.CLASSIC_SAMPLE -> ReaderPaperTextureCache.DepthPaperCenter
        ReaderPaperTheme.CUSTOM_IMAGE -> if (readerPrefs.customPaperBgOverlayDark) ReaderDarkPaper else ReaderPaperTextureCache.DepthPaperCenter
        ReaderPaperTheme.BOOK_BROWN -> ReaderBrownPaper
        ReaderPaperTheme.WARM_CREAM -> ReaderCreamPaper
        ReaderPaperTheme.PURE_WHITE -> ReaderWhitePaper
        ReaderPaperTheme.EINK_WHITE -> Color(0xFFFFFFFF)
        ReaderPaperTheme.DARK_NIGHT -> ReaderDarkPaper
        ReaderPaperTheme.VINTAGE_FLORAL -> Color(0xFFDFD2B8)
        ReaderPaperTheme.OLD_BOOK_PAPER -> Color(0xFFE2D3B8)
        ReaderPaperTheme.YELLOWED_BOOK_PAPER -> Color(0xFFECE3CE)
        ReaderPaperTheme.AGED_BOOK_PAPER -> Color(0xFFD9BE8C)
        ReaderPaperTheme.MULBERRY_BOOK_PAPER -> Color(0xFFF2EBDC)
        ReaderPaperTheme.ANTIQUE_PARCHMENT -> Color(0xFFDDC397)
        ReaderPaperTheme.MATCHA_CELADON -> Color(0xFFDFE7DC)
        ReaderPaperTheme.SAKURA_SILK -> Color(0xFFF2E6E2)
        ReaderPaperTheme.MIST_SLATE_BLUE -> Color(0xFFDFE6EC)
        ReaderPaperTheme.MIDNIGHT_INDIGO -> Color(0xFF151C28)
    }
    val inkColor = when {
        readerPrefs.paperTheme == ReaderPaperTheme.MIDNIGHT_INDIGO -> Color(0xFFE6E2D6)
        isDarkReaderPaper -> ReaderDarkInk
        readerPrefs.paperTheme == ReaderPaperTheme.EINK_WHITE -> Color(0xFF000000)
        readerPrefs.paperTheme == ReaderPaperTheme.MATCHA_CELADON -> Color(0xFF19271E)
        readerPrefs.paperTheme == ReaderPaperTheme.SAKURA_SILK -> Color(0xFF2B1C1E)
        readerPrefs.paperTheme == ReaderPaperTheme.MIST_SLATE_BLUE -> Color(0xFF162231)
        else -> ReaderPaperTextureCache.DeepEspressoInk
    }
    val subtleInk = inkColor.copy(alpha = 0.56f)
    val subtleSurface = when (readerPrefs.paperTheme) {
        ReaderPaperTheme.CLASSIC_SAMPLE -> Color(0xFFE4D8C1)
        ReaderPaperTheme.CUSTOM_IMAGE -> if (readerPrefs.customPaperBgOverlayDark) Color(0xFF1F1F23) else Color(0xFFE4D8C1)
        ReaderPaperTheme.BOOK_BROWN -> Color(0xFFE2D5B9)
        ReaderPaperTheme.WARM_CREAM -> Color(0xFFEBE0C8)
        ReaderPaperTheme.PURE_WHITE -> Color(0xFFEDE8DC)
        ReaderPaperTheme.EINK_WHITE -> Color(0xFFF4F4F4)
        ReaderPaperTheme.DARK_NIGHT -> Color(0xFF1F1F23)
        ReaderPaperTheme.VINTAGE_FLORAL -> Color(0xFFD6C7AA)
        ReaderPaperTheme.OLD_BOOK_PAPER -> Color(0xFFD7C5A5)
        ReaderPaperTheme.YELLOWED_BOOK_PAPER -> Color(0xFFE2D7BE)
        ReaderPaperTheme.AGED_BOOK_PAPER -> Color(0xFFCCA974)
        ReaderPaperTheme.MULBERRY_BOOK_PAPER -> Color(0xFFE6DEC9)
        ReaderPaperTheme.ANTIQUE_PARCHMENT -> Color(0xFFD2B587)
        ReaderPaperTheme.MATCHA_CELADON -> Color(0xFFD0DCCB)
        ReaderPaperTheme.SAKURA_SILK -> Color(0xFFE6D6D0)
        ReaderPaperTheme.MIST_SLATE_BLUE -> Color(0xFFCFD9E3)
        ReaderPaperTheme.MIDNIGHT_INDIGO -> Color(0xFF1E2838)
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
        val maxIdx = (latestState.paragraphs.size - 1).coerceAtLeast(0)
        return if (latestScrollDir == ReaderScrollDirection.VERTICAL) {
            (listState.firstVisibleItemIndex - 1).coerceIn(0, maxIdx)
        } else {
            latestTrackedPara.coerceIn(0, maxIdx)
        }
    }

    fun currentVisibleCharOffset(): Int {
        return if (latestScrollDir == ReaderScrollDirection.VERTICAL) {
            0
        } else {
            latestTrackedCharOffset.coerceAtLeast(0)
        }
    }

    fun currentVisibleVerticalScrollPx(): Int {
        return if (latestScrollDir == ReaderScrollDirection.VERTICAL) {
            listState.firstVisibleItemScrollOffset.coerceAtLeast(0)
        } else {
            0
        }
    }

    /**
     * Xác định chính xác (paragraphIndex, charOffset) để tiếp tục nghe:
     * 1. Nếu sách đang tạm dừng trong BookAudioPlaybackService ở chương hiện tại -> đọc tiếp đúng chữ đang dừng.
     * 2. Nếu có vị trí nghe đã lưu từ lần dừng trước (trong phiên hoặc lưu trên đĩa) thuộc trang/đoạn hiện tại
     *    -> khôi phục đúng chữ đó (không nhảy về đầu đoạn!).
     * 3. Ngược lại -> bắt đầu nghe từ đúng chữ đầu trang đang hiển thị trên màn hình.
     */
    fun resolveAudioResumePosition(): Pair<Int, Int> {
        if (speakingParagraphIndex in readerState.paragraphs.indices) {
            return speakingParagraphIndex to speakingWordStart.coerceAtLeast(0)
        }
        val visiblePara = currentVisibleParagraphIndex()
        val savedAudio = lastSessionAudioStopPos
            ?.takeIf { it.first == readerState.currentChapterIndex }
            ?: readerState.book
                ?.takeIf { it.lastAudioChapterIndex == readerState.currentChapterIndex }
                ?.let { Triple(it.lastAudioChapterIndex, it.lastAudioParagraphIndex, it.lastAudioCharOffset) }
        if (savedAudio != null && savedAudio.second in readerState.paragraphs.indices) {
            val savedPara = savedAudio.second
            val savedChar = savedAudio.third.coerceAtLeast(0)
            val isOnSameVisiblePage = if (readerPrefs.scrollDirection == ReaderScrollDirection.VERTICAL) {
                val visibleIndices = listState.layoutInfo.visibleItemsInfo.map { it.index - 1 }
                savedPara == visiblePara || savedPara in visibleIndices
            } else {
                savedPara == visiblePara || savedPara in visibleHorizontalParagraphRange
            }
            if (isOnSameVisiblePage) {
                return savedPara to savedChar
            }
        }
        return visiblePara to currentVisibleCharOffset()
    }

    fun computePositionToSave(): QuadPosition {
        val chap = latestState.currentChapterIndex
        return if (latestIsPlayingAudio && latestSpeakingIdx >= 0 && !latestIsBrowsingAway) {
            QuadPosition(
                chapterIndex = chap,
                paragraphIndex = latestSpeakingIdx,
                charOffset = latestSpeakingWordStart.coerceAtLeast(0),
                verticalScrollOffsetPx = 0
            )
        } else if (latestScrollDir == ReaderScrollDirection.VERTICAL) {
            QuadPosition(
                chapterIndex = chap,
                paragraphIndex = currentVisibleParagraphIndex(),
                charOffset = 0,
                verticalScrollOffsetPx = currentVisibleVerticalScrollPx()
            )
        } else {
            QuadPosition(
                chapterIndex = chap,
                paragraphIndex = currentVisibleParagraphIndex(),
                charOffset = currentVisibleCharOffset(),
                verticalScrollOffsetPx = 0
            )
        }
    }

    fun playFromParagraph(paraIdx: Int, charOffset: Int = 0) {
        val bookId = readerState.book?.id ?: return
        isUserBrowsingAwayFromAudio = false
        requestNotifPermissionIfNeeded()
        BookAudioPlaybackService.playAt(
            context = context,
            bookId = bookId,
            chapterIndex = readerState.currentChapterIndex,
            paragraphIndex = paraIdx.coerceAtLeast(0),
            charOffset = charOffset.coerceAtLeast(0)
        )
    }

    LaunchedEffect(isPlayingAudio) {
        if (isPlayingAudio) {
            isTtsReadingModeActive = true
        } else {
            isUserBrowsingAwayFromAudio = false
        }
    }

    /**
     * Khóa tuyệt đối việc chạm vào chữ làm tự kích hoạt giọng đọc khi chưa bật nút Nghe.
     * Khi trình đọc giọng nói đang bật: chạm vào BẤT KỲ từ nào (đầu, giữa hay cuối đoạn) sẽ lập tức
     * chuyển giọng đọc và vệt sáng từng chữ sang đúng vị trí từ vừa chạm trở đi (không nhảy về đầu đoạn).
     */
    fun hideControlsIfOpen(): Boolean {
        if (isControlsVisible || showAppearancePopover || isRightSettingsMenuExpanded || showTopTranslatePopover || showReaderSearchOverlay) {
            isControlsVisible = false
            showAppearancePopover = false
            isRightSettingsMenuExpanded = false
            showTopTranslatePopover = false
            showReaderSearchOverlay = false
            return true
        }
        return false
    }

    fun handleParagraphTap(paraIdx: Int, charOffsetInParagraph: Int = 0) {
        if (showAppearancePopover || showTopTranslatePopover || showReaderSearchOverlay) {
            showAppearancePopover = false
            showTopTranslatePopover = false
            showReaderSearchOverlay = false
            return
        }
        val ttsExplicitlyEnabled = isTtsReadingModeActive || showAudioBar || isPlayingAudio
        if (ttsExplicitlyEnabled) {
            showAudioBar = true
            isTtsReadingModeActive = true
            playFromParagraph(paraIdx, charOffset = charOffsetInParagraph.coerceAtLeast(0))
        } else {
            if (!hideControlsIfOpen()) {
                isControlsVisible = true
            }
        }
    }

    fun handleParagraphLongPress(paraIdx: Int) {
        showAppearancePopover = false
        paragraphActionTarget = paraIdx
    }

    // Tự động lưu chính xác vị trí đang đọc/nghe khi ẩn ứng dụng (Home / khóa màn hình / chuyển app)
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE || event == Lifecycle.Event.ON_STOP) {
                if (!latestState.isLoadingChapter && latestState.paragraphs.isNotEmpty()) {
                    val pos = computePositionToSave()
                    onSaveProgress(pos.chapterIndex, pos.paragraphIndex, pos.charOffset, pos.verticalScrollOffsetPx)
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // Save reading progress on leaving reader WITHOUT stopping background playback!
    DisposableEffect(Unit) {
        onDispose {
            BookAudioPlaybackService.setAmbientPreview(context, false)
            if (!latestState.isLoadingChapter && latestState.paragraphs.isNotEmpty()) {
                val pos = computePositionToSave()
                onSaveProgress(pos.chapterIndex, pos.paragraphIndex, pos.charOffset, pos.verticalScrollOffsetPx)
            }
        }
    }

    // Chỉ quét danh sách giọng offline Android khi Engine đang chọn là TTS hệ thống (tuyệt đối không gọi khi dùng VieNeu-TTS).
    // KHÔNG tự phát âm thanh nền một mình — âm thanh nền chỉ phát cùng lúc khi giọng đọc sách đang phát!
    LaunchedEffect(showAudioSettingsSheet, readerPrefs.ttsEngineType) {
        if (showAudioSettingsSheet) {
            if (!readerPrefs.ttsEngineType.isVieNeu) {
                BookAudioPlaybackService.refreshDeviceVoices(context)
            }
            BookAudioPlaybackService.setAmbientPreview(context, false)
        }
    }

    // Auto-sync visual reader chapter whenever background service advances to another chapter
    // (KHÔNG tự giật chương khi người dùng đang tự lướt đi xem nơi khác trong lúc nghe)
    LaunchedEffect(
        audioPlaybackState.bookId,
        audioPlaybackState.chapterIndex,
        audioPlaybackState.isPlaying,
        readerState.book?.id,
        isUserBrowsingAwayFromAudio
    ) {
        val openBookId = readerState.book?.id
        if (openBookId != null &&
            audioPlaybackState.bookId == openBookId &&
            audioPlaybackState.isPlaying &&
            !isUserBrowsingAwayFromAudio &&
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

    // Scroll to saved/target paragraph + exact vertical scroll offset whenever a chapter finishes loading (Vertical mode)
    LaunchedEffect(readerState.chapterLoadNonce, readerPrefs.scrollDirection) {
        if (readerState.chapterLoadNonce == 0L || readerState.isLoadingChapter) return@LaunchedEffect
        currentTrackedParagraphIndex = readerState.targetParagraphIndex
        currentTrackedCharOffset = readerState.targetCharOffset.coerceAtLeast(0)
        if (readerPrefs.scrollDirection == ReaderScrollDirection.VERTICAL) {
            val targetItem = (readerState.targetParagraphIndex + 1)
                .coerceIn(0, readerState.paragraphs.size)
            listState.scrollToItem(
                index = targetItem,
                scrollOffset = readerState.targetVerticalScrollOffsetPx.coerceAtLeast(0)
            )
        }
        if (readerState.autoContinueAudioOnChapterReady) {
            onConsumeAutoContinueAudio()
            playFromParagraph(
                paraIdx = readerState.targetParagraphIndex,
                charOffset = readerState.targetCharOffset.coerceAtLeast(0)
            )
        }
    }

    // Phát hiện người dùng tự cuộn tay trong chế độ cuộn dọc khi đang nghe -> dừng tự kéo về chỗ đang đọc
    LaunchedEffect(listState, isPlayingAudio, readerPrefs.scrollDirection) {
        if (readerPrefs.scrollDirection != ReaderScrollDirection.VERTICAL || !isPlayingAudio) return@LaunchedEffect
        snapshotFlow { listState.isScrollInProgress }
            .distinctUntilChanged()
            .collect { scrolling ->
                if (scrolling && !isProgrammaticVerticalAudioScroll) {
                    isUserBrowsingAwayFromAudio = true
                }
            }
    }

    // Smoothly scroll to the active spoken paragraph when background TTS advances (Vertical mode)
    // Tuyệt đối không tự giật về chỗ đang đọc nếu người dùng đã tự lướt đi trang/đoạn khác
    LaunchedEffect(
        speakingParagraphIndex,
        isPlayingAudio,
        readerPrefs.scrollDirection,
        isUserBrowsingAwayFromAudio
    ) {
        if (isPlayingAudio &&
            speakingParagraphIndex >= 0 &&
            speakingParagraphIndex < readerState.paragraphs.size
        ) {
            if (!isUserBrowsingAwayFromAudio) {
                currentTrackedParagraphIndex = speakingParagraphIndex
                if (readerPrefs.scrollDirection == ReaderScrollDirection.VERTICAL) {
                    val targetItemIndex = speakingParagraphIndex + 1
                    val visibleIndices = listState.layoutInfo.visibleItemsInfo.map { it.index }
                    if (targetItemIndex !in visibleIndices) {
                        isProgrammaticVerticalAudioScroll = true
                        try {
                            runCatching { listState.animateScrollToItem(targetItemIndex) }
                        } finally {
                            isProgrammaticVerticalAudioScroll = false
                        }
                    }
                }
            }
        }
    }

    // Debounced auto-save exact scroll progress (paragraph + pixel offset) as the user reads (Vertical mode)
    LaunchedEffect(listState, readerState.currentChapterIndex, readerState.book?.id, readerPrefs.scrollDirection) {
        if (readerPrefs.scrollDirection != ReaderScrollDirection.VERTICAL) return@LaunchedEffect
        snapshotFlow { listState.firstVisibleItemIndex to listState.firstVisibleItemScrollOffset }
            .distinctUntilChanged()
            .debounce(650L)
            .collect { (firstIdx, scrollOffsetPx) ->
                if (!readerState.isLoadingChapter && readerState.paragraphs.isNotEmpty()) {
                    val paraIdx = (firstIdx - 1).coerceIn(0, readerState.paragraphs.lastIndex)
                    currentTrackedParagraphIndex = paraIdx
                    currentTrackedCharOffset = 0
                    onSaveProgress(
                        readerState.currentChapterIndex,
                        paraIdx,
                        0,
                        scrollOffsetPx.coerceAtLeast(0)
                    )
                }
            }
    }

    // Đồng bộ thanh viên thuốc tời nhanh nhiều trang trong 1 chương khi đọc ở chế độ cuộn dọc
    LaunchedEffect(
        listState,
        readerState.paragraphs.size,
        readerState.chapterLoadNonce,
        readerPrefs.scrollDirection
    ) {
        if (readerPrefs.scrollDirection != ReaderScrollDirection.VERTICAL) return@LaunchedEffect
        val totalParas = readerState.paragraphs.size
        val parasPerVirtualPage = 4
        val virtualPages = if (totalParas <= 1) {
            1
        } else {
            ((totalParas + parasPerVirtualPage - 1) / parasPerVirtualPage).coerceAtLeast(1)
        }
        chapterScrubberTotalPages = virtualPages
        jumpToActiveAudioInChapterAction = {
            val spokenIdx = latestSpeakingIdx
            if (spokenIdx in 0 until totalParas) {
                currentTrackedParagraphIndex = spokenIdx
                coroutineScope.launch {
                    isProgrammaticVerticalAudioScroll = true
                    try {
                        runCatching { listState.animateScrollToItem(1 + spokenIdx) }
                    } finally {
                        isProgrammaticVerticalAudioScroll = false
                    }
                }
            }
        }
        chapterScrubberJumpAction = { targetVirtualPage ->
            if (isPlayingAudio) {
                isUserBrowsingAwayFromAudio = true
            }
            val maxVirtualIdx = (virtualPages - 1).coerceAtLeast(0)
            val clampedPage = targetVirtualPage.coerceIn(0, maxVirtualIdx)
            val targetPara = if (clampedPage >= maxVirtualIdx) {
                (totalParas - 1).coerceAtLeast(0)
            } else {
                (clampedPage * parasPerVirtualPage).coerceIn(0, (totalParas - 1).coerceAtLeast(0))
            }
            currentTrackedParagraphIndex = targetPara
            chapterScrubberCurrentPage = clampedPage
            coroutineScope.launch {
                runCatching { listState.scrollToItem(1 + targetPara) }
            }
        }
        snapshotFlow { listState.firstVisibleItemIndex }
            .distinctUntilChanged()
            .collect { firstIdx ->
                val paraIdx = (firstIdx - 1).coerceIn(0, (totalParas - 1).coerceAtLeast(0))
                val vPage = (paraIdx / parasPerVirtualPage).coerceIn(0, (virtualPages - 1).coerceAtLeast(0))
                chapterScrubberCurrentPage = vPage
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
        val pos = computePositionToSave()
        // Keep background audio running smoothly when returning to Library / Main Screen!
        BookAudioPlaybackService.setAmbientPreview(context, false)
        onBackClick(pos.chapterIndex, pos.paragraphIndex, pos.charOffset, pos.verticalScrollOffsetPx)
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
            showReaderSearchOverlay -> showReaderSearchOverlay = false
            showTopTranslatePopover -> showTopTranslatePopover = false
            showAppearancePopover -> showAppearancePopover = false
            isRightSettingsMenuExpanded -> isRightSettingsMenuExpanded = false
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
        // Nền giấy cổ điển (mẫu chuẩn có vân sợi giấy & mờ viền), ảnh nền riêng hoặc màu trơn
        ReaderPaperBackgroundLayer(
            theme = readerPrefs.paperTheme,
            customImagePath = readerPrefs.customPaperBgPath,
            customImageUpdatedAt = readerPrefs.customPaperBgUpdatedAt,
            customOverlayAlpha = readerPrefs.customPaperBgOverlayAlpha,
            customOverlayDark = readerPrefs.customPaperBgOverlayDark,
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
                    val topMarginDp = readerPrefs.topMarginDp.dp
                    val bottomMarginDp = readerPrefs.bottomMarginDp.dp
                    val paragraphGapDp = readerPrefs.paragraphSpacingDp.dp
                    val paragraphFirstLineIndentDp = 24.dp
                    val densityLocal = LocalDensity.current
                    val textMeasurer = rememberTextMeasurer(cacheSize = 256)
                    val swipeThresholdPx = with(densityLocal) { 64.dp.toPx() }
                    val edgeOverscrollThresholdPx = with(densityLocal) { 78.dp.toPx() }
                    val latestIsPlayingForSwipe by rememberUpdatedState(isPlayingAudio)
                    val latestOnSelectChapterSwipe by rememberUpdatedState(onSelectChapter)
                    var lastSwipedChapterNonce by remember { mutableStateOf(-1L) }
                    var pendingLandOnLastPageOfChapter by remember { mutableStateOf(false) }

                    fun triggerSwipeChapterTurn(delta: Int, landOnLastPage: Boolean = false) {
                        if (readerState.isLoadingChapter) return
                        val nonce = readerState.chapterLoadNonce
                        if (lastSwipedChapterNonce == nonce) return
                        val target = readerState.currentChapterIndex + delta
                        if (target in 0 until readerState.toc.size) {
                            lastSwipedChapterNonce = nonce
                            pendingLandOnLastPageOfChapter = landOnLastPage
                            if (latestIsPlayingForSwipe) {
                                // Khi đang nghe mà người dùng lướt sang chương khác -> giữ giọng đọc tiếp tục ở chương đang nghe,
                                // không tự giật về và không ngắt giọng đọc hiện tại
                                isUserBrowsingAwayFromAudio = true
                            }
                            latestOnSelectChapterSwipe(target, 0, false)
                        }
                    }

                    if (readerPrefs.scrollDirection == ReaderScrollDirection.VERTICAL) {
                        // --- VERTICAL SCROLL READING MODE (Hỗ trợ chạm trái/phải lùi & sang trang + cuộn dọc mượt) ---
                        val isListenModeVertical = isPlayingAudio || showAudioBar
                        val verticalViewportWidthPx = with(densityLocal) { maxWidth.toPx().coerceAtLeast(120f) }
                        val verticalViewportHeightPx = with(densityLocal) { maxHeight.toPx().coerceAtLeast(200f) }
                        val verticalMarginPx = with(densityLocal) { pageMarginDp.toPx() }
                        val verticalScrollStepPx = (verticalViewportHeightPx * 0.84f).coerceAtLeast(160f)

                        fun toggleVerticalChrome() {
                            if (!hideControlsIfOpen()) {
                                isControlsVisible = true
                            }
                        }

                        fun turnVerticalPrevPage() {
                            if (hideControlsIfOpen()) {
                                return
                            }
                            if (isPlayingAudio) {
                                isUserBrowsingAwayFromAudio = true
                            }
                            if (listState.canScrollBackward) {
                                coroutineScope.launch {
                                    listState.animateScrollBy(
                                        value = -verticalScrollStepPx,
                                        animationSpec = tween(durationMillis = 260, easing = FastOutSlowInEasing)
                                    )
                                }
                            } else if (readerState.currentChapterIndex > 0) {
                                triggerSwipeChapterTurn(-1)
                            }
                        }

                        fun turnVerticalNextPage() {
                            if (hideControlsIfOpen()) {
                                return
                            }
                            if (isPlayingAudio) {
                                isUserBrowsingAwayFromAudio = true
                            }
                            if (listState.canScrollForward) {
                                coroutineScope.launch {
                                    listState.animateScrollBy(
                                        value = verticalScrollStepPx,
                                        animationSpec = tween(durationMillis = 260, easing = FastOutSlowInEasing)
                                    )
                                }
                            } else if (readerState.currentChapterIndex + 1 < readerState.toc.size) {
                                triggerSwipeChapterTurn(+1)
                            }
                        }

                        val latestVerticalListenMode by rememberUpdatedState(isListenModeVertical)
                        val latestVerticalPrev by rememberUpdatedState(::turnVerticalPrevPage)
                        val latestVerticalNext by rememberUpdatedState(::turnVerticalNextPage)
                        val latestVerticalToggleCenter by rememberUpdatedState(::toggleVerticalChrome)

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
                                .pointerInput(Unit) {
                                    detectTapGestures(
                                        onTap = { offset ->
                                            if (latestVerticalListenMode) {
                                                latestVerticalToggleCenter()
                                            } else {
                                                val w = size.width.coerceAtLeast(1).toFloat()
                                                val fraction = (offset.x / w).coerceIn(0f, 1f)
                                                when {
                                                    fraction < 0.35f -> latestVerticalPrev()
                                                    fraction > 0.65f -> latestVerticalNext()
                                                    else -> latestVerticalToggleCenter()
                                                }
                                            }
                                        }
                                    )
                                }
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
                                                // Cho phép lướt ngang trực tiếp để sang chương trước / chương sau ngay
                                                if (abs(dx) >= swipeThresholdPx && abs(dx) > abs(dy) * 1.35f) {
                                                    triggered = true
                                                    if (dx < 0f) triggerSwipeChapterTurn(+1) else triggerSwipeChapterTurn(-1)
                                                } else if (dy <= -swipeThresholdPx && !listState.canScrollForward && abs(dy) > abs(dx) * 1.2f) {
                                                    // Đã cuộn tới cuối chương: vuốt lên thêm một nhịp sẽ qua chương tiếp theo luôn
                                                    triggered = true
                                                    triggerSwipeChapterTurn(+1)
                                                } else if (dy >= swipeThresholdPx && !listState.canScrollBackward && abs(dy) > abs(dx) * 1.2f) {
                                                    // Đang ở đầu chương: vuốt xuống thêm một nhịp sẽ về chương trước luôn
                                                    triggered = true
                                                    triggerSwipeChapterTurn(-1)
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
                                top = topMarginDp,
                                bottom = bottomMarginDp + (if (showAudioBar) 96.dp else 88.dp)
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
                                    val isCoverHero = readerState.currentChapterIndex == 0 && index == 0
                                    ReaderInlineImageCard(
                                        entry = imageEntry,
                                        inkColor = inkColor,
                                        fontFamily = activeFontFamily,
                                        onOpenZoom = { zoomedImageEntry = it },
                                        maxHeightDp = if (isCoverHero) {
                                            (viewportHeightDp * 0.78f).coerceAtLeast(380f).dp
                                        } else {
                                            440.dp
                                        }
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
                                        fontWeight = activeBodyFontWeight,
                                        lineHeightMultiplier = readerPrefs.lineHeightMultiplier,
                                        lineHeightSp = lineHeightSp,
                                        letterSpacingSp = letterSpacingSp,
                                        fontFamily = activeFontFamily,
                                        inkColor = inkColor,
                                        isParagraphStart = true,
                                        firstLineIndentDp = paragraphFirstLineIndentDp,
                                        useFakeBold = useFakeBoldForCustomFont,
                                        fakeBoldTypeface = customFakeBoldTypeface,
                                        highlighted = isSpeakingThis,
                                        activeSentenceText = if (isSpeakingThis) speakingSentenceText else null,
                                        activeWordStartInParagraph = if (isSpeakingThis) speakingWordStart else -1,
                                        activeWordEndInParagraph = if (isSpeakingThis) speakingWordEnd else -1,
                                        activeWordIndex = if (isSpeakingThis) speakingWordIndex else -1,
                                        isInBreathPause = isSpeakingThis && speakingInBreathPause,
                                        sliceStartCharInParagraph = 0,
                                        isDarkPaper = isDarkReaderPaper,
                                        horizontalMarginPx = verticalMarginPx,
                                        fullViewportWidthPx = verticalViewportWidthPx,
                                        onClickAtCharOffset = { charOff -> handleParagraphTap(index, charOff) },
                                        onLongClick = { handleParagraphLongPress(index) },
                                        onPagedTapZone = { screenFraction, charOff ->
                                            if (latestVerticalListenMode) {
                                                handleParagraphTap(index, charOff)
                                            } else {
                                                when {
                                                    screenFraction < 0.35f -> latestVerticalPrev()
                                                    screenFraction > 0.65f -> latestVerticalNext()
                                                    else -> latestVerticalToggleCenter()
                                                }
                                            }
                                        }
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
                        // --- CHẾ ĐỘ LẬT TRANG SÁCH IN (HorizontalPager + RealBook3DPageTurnContainer + Chạm trái/phải lùi & sang trang) ---
                        val isListenModeActive = isPlayingAudio || showAudioBar
                        val chapterHeaderTitleText = readerState.currentChapterTitle.ifBlank {
                            "Chương ${readerState.currentChapterIndex + 1}"
                        }
                        val runningHeaderHeightDp = 30.dp
                        val runningFooterHeightDp = 26.dp
                        val bottomSafeClearanceDp = if (showAudioBar) 48.dp else 4.dp
                        val pageTopPadDp = topMarginDp
                        val pageBottomPadDp = bottomMarginDp + bottomSafeClearanceDp
                        val maxImageHeightDp = (viewportHeightDp * 0.46f).coerceIn(170f, 340f).dp

                        val fullViewportWidthPx = with(densityLocal) { maxWidth.toPx().coerceAtLeast(120f) }
                        val pageHorizontalMarginPx = with(densityLocal) { pageMarginDp.toPx() }
                        val contentWidthPx = with(densityLocal) {
                            (maxWidth - pageMarginDp * 2).toPx().toInt().coerceAtLeast(120)
                        }
                        // Đo chính xác vùng hiển thị theo từng dòng để chữ luôn dàn đều xuống sát lề dưới trang
                        val availableContentHeightPx = with(densityLocal) {
                            (maxHeight - runningHeaderHeightDp - runningFooterHeightDp - pageTopPadDp - pageBottomPadDp - 2.dp)
                                .toPx()
                                .toInt()
                                .coerceAtLeast(120)
                        }
                        val paragraphGapPx = with(densityLocal) { paragraphGapDp.toPx().toInt().coerceAtLeast(0) }
                        val imageBlockHeightPx = with(densityLocal) { (maxImageHeightDp + 12.dp).toPx().toInt() }
                        val firstLineIndentSp = with(densityLocal) { paragraphFirstLineIndentDp.toSp() }

                        // Chuẩn sách in giấy: căn đều 2 bên tuyệt đối (TextAlign.Justify / INTER_WORD + LineBreak.Paragraph)
                        val bodyStyleWithIndent = remember(
                            activeFontFamily,
                            fontSize,
                            activeBodyFontWeight,
                            lineHeightSp,
                            letterSpacingSp,
                            firstLineIndentSp
                        ) {
                            TextStyle(
                                fontFamily = activeFontFamily,
                                fontSize = fontSize.sp,
                                fontWeight = activeBodyFontWeight,
                                lineHeight = lineHeightSp,
                                letterSpacing = letterSpacingSp,
                                textAlign = TextAlign.Justify,
                                lineBreak = LineBreak.Paragraph,
                                hyphens = Hyphens.None,
                                textIndent = TextIndent(firstLine = firstLineIndentSp),
                                platformStyle = PlatformTextStyle(includeFontPadding = false)
                            )
                        }
                        val bodyStyleNoIndent = remember(
                            activeFontFamily,
                            fontSize,
                            activeBodyFontWeight,
                            lineHeightSp,
                            letterSpacingSp
                        ) {
                            TextStyle(
                                fontFamily = activeFontFamily,
                                fontSize = fontSize.sp,
                                fontWeight = activeBodyFontWeight,
                                lineHeight = lineHeightSp,
                                letterSpacing = letterSpacingSp,
                                textAlign = TextAlign.Justify,
                                lineBreak = LineBreak.Paragraph,
                                hyphens = Hyphens.None,
                                textIndent = TextIndent.None,
                                platformStyle = PlatformTextStyle(includeFontPadding = false)
                            )
                        }
                        val viFontSizeSp = (fontSize * 0.88f).coerceAtLeast(12f)
                        val viLineHeightSp = (viFontSizeSp * readerPrefs.lineHeightMultiplier).sp
                        val viStyleWithIndent = remember(
                            activeFontFamily,
                            viFontSizeSp,
                            activeBodyFontWeight,
                            viLineHeightSp,
                            letterSpacingSp,
                            firstLineIndentSp
                        ) {
                            TextStyle(
                                fontFamily = activeFontFamily,
                                fontSize = viFontSizeSp.sp,
                                fontWeight = activeBodyFontWeight,
                                lineHeight = viLineHeightSp,
                                letterSpacing = letterSpacingSp,
                                textAlign = TextAlign.Justify,
                                lineBreak = LineBreak.Paragraph,
                                hyphens = Hyphens.None,
                                textIndent = TextIndent(firstLine = firstLineIndentSp),
                                platformStyle = PlatformTextStyle(includeFontPadding = false)
                            )
                        }
                        val viStyleNoIndent = remember(
                            activeFontFamily,
                            viFontSizeSp,
                            activeBodyFontWeight,
                            viLineHeightSp,
                            letterSpacingSp
                        ) {
                            TextStyle(
                                fontFamily = activeFontFamily,
                                fontSize = viFontSizeSp.sp,
                                fontWeight = activeBodyFontWeight,
                                lineHeight = viLineHeightSp,
                                letterSpacing = letterSpacingSp,
                                textAlign = TextAlign.Justify,
                                lineBreak = LineBreak.Paragraph,
                                hyphens = Hyphens.None,
                                textIndent = TextIndent.None,
                                platformStyle = PlatformTextStyle(includeFontPadding = false)
                            )
                        }

                        // Đo chính xác chiều cao tiêu đề chương trên Trang 1 bằng TextMeasurer
                        val firstPageHeaderHeightPx = remember(
                            chapterHeaderTitleText,
                            contentWidthPx,
                            fontSize,
                            readerPrefs.letterSpacingSp,
                            activeFontFamily,
                            paragraphGapPx
                        ) {
                            val titleSizeSp = (fontSize + 2.5f).coerceAtMost(40f)
                            val titleStyle = TextStyle(
                                fontFamily = activeFontFamily,
                                fontSize = titleSizeSp.sp,
                                lineHeight = (titleSizeSp * 1.28f).sp,
                                letterSpacing = readerPrefs.letterSpacingSp.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                            val measuredTitle = textMeasurer.measure(
                                text = chapterHeaderTitleText,
                                style = titleStyle,
                                constraints = androidx.compose.ui.unit.Constraints(maxWidth = contentWidthPx)
                            )
                            val extraPadPx = with(densityLocal) { 14.dp.toPx().toInt() }
                            measuredTitle.size.height + extraPadPx + paragraphGapPx
                        }

                        val pages = remember(
                            readerState.paragraphs,
                            readerState.currentChapterIndex,
                            readerState.translatedParagraphs,
                            readerPrefs.translationMode,
                            contentWidthPx,
                            availableContentHeightPx,
                            firstPageHeaderHeightPx,
                            paragraphGapPx,
                            imageBlockHeightPx,
                            bodyStyleWithIndent,
                            bodyStyleNoIndent,
                            viStyleWithIndent,
                            viStyleNoIndent
                        ) {
                            val lineMeasurer = createComposeTextLineMeasurer(
                                textMeasurer = textMeasurer,
                                contentWidthPx = contentWidthPx,
                                bodyStyleWithIndent = bodyStyleWithIndent,
                                bodyStyleNoIndent = bodyStyleNoIndent,
                                viStyleWithIndent = viStyleWithIndent,
                                viStyleNoIndent = viStyleNoIndent
                            )
                            val coverHeroHeightPx = if (readerState.currentChapterIndex == 0) {
                                (availableContentHeightPx * 0.72f).toInt().coerceAtLeast(imageBlockHeightPx)
                            } else {
                                imageBlockHeightPx
                            }
                            val firstParaHash = readerState.paragraphs.firstOrNull()?.hashCode() ?: 0
                            val lastParaHash = readerState.paragraphs.lastOrNull()?.hashCode() ?: 0
                            val paginationCacheKey = buildString(128) {
                                append(activeBook?.id ?: "")
                                append('|').append(readerState.currentChapterIndex)
                                append('|').append(readerState.paragraphs.size)
                                append('|').append(firstParaHash)
                                append('|').append(lastParaHash)
                                append('|').append(readerPrefs.translationMode.name)
                                append('|').append(readerState.translatedParagraphs.size)
                                append('|').append(contentWidthPx)
                                append('|').append(availableContentHeightPx)
                                append('|').append(firstPageHeaderHeightPx)
                                append('|').append(paragraphGapPx)
                                append('|').append(imageBlockHeightPx)
                                append('|').append(coverHeroHeightPx)
                                append('|').append(readerPrefs.fontId)
                                append('|').append(fontSize)
                                append('|').append(activeBodyFontWeight.weight)
                                append('|').append(readerPrefs.lineHeightMultiplier)
                                append('|').append(readerPrefs.letterSpacingSp)
                            }
                            ReaderLinePaginator.paginateCached(
                                cacheKey = paginationCacheKey,
                                paragraphs = readerState.paragraphs,
                                measurer = lineMeasurer,
                                availableHeightPx = availableContentHeightPx,
                                firstPageHeaderHeightPx = firstPageHeaderHeightPx,
                                paragraphGapPx = paragraphGapPx,
                                imageBlockHeightPx = imageBlockHeightPx,
                                bilingualInnerGapPx = with(densityLocal) { 8.dp.toPx().toInt() },
                                translationMode = readerPrefs.translationMode,
                                translatedParagraphs = readerState.translatedParagraphs,
                                firstImageBlockHeightPx = coverHeroHeightPx
                            )
                        }

                        // Neo chính xác đoạn + vị trí ký tự đầu trang đang đọc để không bị trôi trang khi chia lại trang
                        var anchorParagraphIndex by remember(readerState.chapterLoadNonce) {
                            mutableIntStateOf(readerState.targetParagraphIndex)
                        }
                        var anchorCharInParagraph by remember(readerState.chapterLoadNonce) {
                            mutableIntStateOf(readerState.targetCharOffset.coerceAtLeast(0))
                        }
                        val pageCountSafe = pages.size.coerceAtLeast(1)
                        val initialPage = remember(readerState.chapterLoadNonce) {
                            ReaderLinePaginator.findPageIndexForSpokenWord(
                                pages = pages,
                                paragraphIndex = readerState.targetParagraphIndex,
                                wordStartCharInParagraph = readerState.targetCharOffset.coerceAtLeast(0)
                            ).coerceIn(0, pageCountSafe - 1)
                        }

                        // Biến mục tiêu đồng bộ (synchronous) giúp chạm liên tiếp cực nhanh tiến/lùi đúng +1/-1 mỗi cú chạm
                        var targetPageIndex by remember(readerState.chapterLoadNonce) {
                            mutableIntStateOf(initialPage)
                        }
                        var pageTurnJob by remember(readerState.chapterLoadNonce) {
                            mutableStateOf<kotlinx.coroutines.Job?>(null)
                        }
                        var activeProgrammaticTurnToken by remember(readerState.chapterLoadNonce) {
                            mutableLongStateOf(0L)
                        }
                        var nextProgrammaticTurnToken by remember(readerState.chapterLoadNonce) {
                            mutableLongStateOf(0L)
                        }
                        // +1 = tiến sang trang sau (trang mới ra từ mép phải), -1 = lùi trang trước (trang cũ ra từ mép trái)
                        var lastTurnDirection by remember(readerState.chapterLoadNonce) {
                            mutableIntStateOf(1)
                        }
                        val isProgrammaticTurn = activeProgrammaticTurnToken != 0L

                        val pagerState = rememberPagerState(
                            initialPage = initialPage,
                            pageCount = { pageCountSafe }
                        )
                        val safePageIndex = targetPageIndex.coerceIn(0, (pages.size - 1).coerceAtLeast(0))

                        fun updateReadingAnchorFromPage(targetPageIdx: Int) {
                            val page = pages.getOrNull(targetPageIdx)
                            val firstSlice = page?.slices?.firstOrNull()
                            val lastSlice = page?.slices?.lastOrNull()
                            if (firstSlice != null) {
                                anchorParagraphIndex = firstSlice.paragraphIndex
                                anchorCharInParagraph = firstSlice.startCharInParagraph
                                currentTrackedParagraphIndex = firstSlice.paragraphIndex
                                currentTrackedCharOffset = firstSlice.startCharInParagraph
                                visibleHorizontalParagraphRange =
                                    firstSlice.paragraphIndex..(lastSlice?.paragraphIndex ?: firstSlice.paragraphIndex)
                            }
                        }

                        // Khi quay lại từ đĩa than (cùng chương đã có trong RAM), nhảy chính xác tới trang chứa chữ đang đọc
                        LaunchedEffect(readerState.targetParagraphIndex, readerState.targetCharOffset) {
                            if (pages.isEmpty()) return@LaunchedEffect
                            val desiredPage = ReaderLinePaginator.findPageIndexForSpokenWord(
                                pages = pages,
                                paragraphIndex = readerState.targetParagraphIndex,
                                wordStartCharInParagraph = readerState.targetCharOffset.coerceAtLeast(0)
                            ).coerceIn(0, pages.lastIndex)
                            if (desiredPage != targetPageIndex) {
                                targetPageIndex = desiredPage
                                updateReadingAnchorFromPage(desiredPage)
                                runCatching { pagerState.scrollToPage(desiredPage) }
                            }
                        }

                        fun animateToTargetPage(
                            destPage: Int,
                            immediate: Boolean = false,
                            explicitDirection: Int? = null
                        ) {
                            val maxIdx = (pages.size - 1).coerceAtLeast(0)
                            val clamped = destPage.coerceIn(0, maxIdx)
                            lastTurnDirection = explicitDirection ?: if (clamped < pagerState.currentPage) -1 else 1
                            pageTurnJob?.cancel()
                            val turnToken = ++nextProgrammaticTurnToken
                            activeProgrammaticTurnToken = turnToken
                            pageTurnJob = coroutineScope.launch {
                                try {
                                    if (immediate || readerPrefs.horizontalPageEffect == HorizontalPageEffect.NONE) {
                                        pagerState.scrollToPage(clamped)
                                    } else {
                                        val speed = readerPrefs.pageTurnSpeed.coerceIn(
                                            LibraryManager.MIN_PAGE_TURN_SPEED,
                                            LibraryManager.MAX_PAGE_TURN_SPEED
                                        )
                                        val durationMs = (220f / speed).roundToInt().coerceIn(100, 460)
                                        pagerState.animateScrollToPage(
                                            page = clamped,
                                            animationSpec = tween(
                                                durationMillis = durationMs,
                                                easing = FastOutSlowInEasing
                                            )
                                        )
                                    }
                                } finally {
                                    if (activeProgrammaticTurnToken == turnToken) {
                                        activeProgrammaticTurnToken = 0L
                                    }
                                }
                            }
                        }

                        // Đồng bộ ngược từ thao tác vuốt tay ngang về targetPageIndex khi vuốt kết thúc
                        LaunchedEffect(pagerState, readerState.chapterLoadNonce, pages.size) {
                            snapshotFlow { pagerState.isScrollInProgress to pagerState.settledPage }
                                .distinctUntilChanged()
                                .collect { (scrolling, settled) ->
                                    if (scrolling && activeProgrammaticTurnToken == 0L && latestIsPlayingForSwipe) {
                                        isUserBrowsingAwayFromAudio = true
                                    }
                                    if (!scrolling && activeProgrammaticTurnToken == 0L) {
                                        val clamped = settled.coerceIn(0, (pages.size - 1).coerceAtLeast(0))
                                        if (targetPageIndex != clamped) {
                                            if (latestIsPlayingForSwipe) {
                                                isUserBrowsingAwayFromAudio = true
                                            }
                                            targetPageIndex = clamped
                                            updateReadingAnchorFromPage(clamped)
                                        }
                                    }
                                }
                        }

                        val useRealBook3DEngine = readerPrefs.horizontalPageEffect == HorizontalPageEffect.PAGE_CURL
                        val book3DController = remember(readerState.chapterLoadNonce) {
                            RealBook3DPageTurnController()
                        }
                        var isProgrammatic3DAudioTurn by remember(readerState.chapterLoadNonce) {
                            mutableStateOf(false)
                        }

                        // Đồng bộ thanh viên thuốc tời nhanh nhiều trang trong 1 chương (chế độ lật ngang & lật 3D)
                        LaunchedEffect(pages, safePageIndex, readerState.chapterLoadNonce, useRealBook3DEngine) {
                            val total = pages.size.coerceAtLeast(1)
                            chapterScrubberTotalPages = total
                            chapterScrubberCurrentPage = safePageIndex.coerceIn(0, total - 1)
                            currentVisibleHorizontalPageIndex = safePageIndex.coerceIn(0, total - 1)
                            jumpToActiveAudioInChapterAction = {
                                if (pages.isNotEmpty() && latestSpeakingIdx >= 0) {
                                    val spokenPage = ReaderLinePaginator.findPageIndexForSpokenWord(
                                        pages = pages,
                                        paragraphIndex = latestSpeakingIdx,
                                        wordStartCharInParagraph = latestSpeakingWordStart
                                    ).coerceIn(0, pages.lastIndex)
                                    targetPageIndex = spokenPage
                                    updateReadingAnchorFromPage(spokenPage)
                                    if (useRealBook3DEngine) {
                                        coroutineScope.launch {
                                            runCatching { pagerState.scrollToPage(spokenPage) }
                                        }
                                    } else {
                                        animateToTargetPage(spokenPage, immediate = false)
                                    }
                                }
                            }
                            chapterScrubberJumpAction = { destPage ->
                                if (latestIsPlayingForSwipe) {
                                    isUserBrowsingAwayFromAudio = true
                                }
                                val maxIdx = (pages.size - 1).coerceAtLeast(0)
                                val clamped = destPage.coerceIn(0, maxIdx)
                                if (targetPageIndex != clamped) {
                                    targetPageIndex = clamped
                                    updateReadingAnchorFromPage(clamped)
                                    if (useRealBook3DEngine) {
                                        coroutineScope.launch {
                                            runCatching { pagerState.scrollToPage(clamped) }
                                        }
                                    } else {
                                        animateToTargetPage(clamped, immediate = true)
                                    }
                                }
                            }
                        }

                        // Giữ đúng vị trí đoạn/từ đang đọc khi đổi chương, cỡ chữ, lề, giãn dòng hoặc font chữ
                        // Nếu vừa lùi sang chương trước thì tự động mở ngay trang cuối của chương trước
                        LaunchedEffect(readerState.chapterLoadNonce, pages) {
                            if (pages.isEmpty()) return@LaunchedEffect
                            val targetPage = if (pendingLandOnLastPageOfChapter) {
                                pendingLandOnLastPageOfChapter = false
                                pages.lastIndex
                            } else if (isPlayingAudio && speakingParagraphIndex >= 0 && !isUserBrowsingAwayFromAudio) {
                                ReaderLinePaginator.findPageIndexForSpokenWord(
                                    pages = pages,
                                    paragraphIndex = speakingParagraphIndex,
                                    wordStartCharInParagraph = speakingWordStart
                                )
                            } else {
                                ReaderLinePaginator.findPageIndexForSpokenWord(
                                    pages = pages,
                                    paragraphIndex = anchorParagraphIndex,
                                    wordStartCharInParagraph = anchorCharInParagraph
                                )
                            }
                            val clamped = targetPage.coerceIn(0, pages.lastIndex)
                            targetPageIndex = clamped
                            updateReadingAnchorFromPage(clamped)
                            if (pagerState.currentPage != clamped || pagerState.currentPageOffsetFraction != 0f) {
                                val syncToken = ++nextProgrammaticTurnToken
                                activeProgrammaticTurnToken = syncToken
                                try {
                                    pagerState.scrollToPage(clamped)
                                } finally {
                                    if (activeProgrammaticTurnToken == syncToken) {
                                        activeProgrammaticTurnToken = 0L
                                    }
                                }
                            }
                        }

                        // Tự động lật trang mượt mà khi TTS đọc hết từ cuối của trang hiện tại và chuyển sang trang mới
                        // (CHỈ tự lật khi người dùng KHÔNG tự lướt đi nơi khác — tuyệt đối không tự giật về chỗ đang đọc!)
                        var lastAutoSyncedSpokenPage by remember(readerState.chapterLoadNonce, pages.size) {
                            mutableIntStateOf(-1)
                        }
                        LaunchedEffect(
                            speakingParagraphIndex,
                            speakingWordStart,
                            isPlayingAudio,
                            pages,
                            isUserBrowsingAwayFromAudio
                        ) {
                            if (isPlayingAudio && speakingParagraphIndex >= 0 && pages.isNotEmpty()) {
                                val targetPage = ReaderLinePaginator.findPageIndexForSpokenWord(
                                    pages = pages,
                                    paragraphIndex = speakingParagraphIndex,
                                    wordStartCharInParagraph = speakingWordStart
                                ).coerceIn(0, pages.lastIndex)
                                activeSpokenHorizontalPageIndex = targetPage
                                if (isUserBrowsingAwayFromAudio) {
                                    return@LaunchedEffect
                                }
                                anchorParagraphIndex = speakingParagraphIndex
                                anchorCharInParagraph = speakingWordStart.coerceAtLeast(0)
                                currentTrackedParagraphIndex = speakingParagraphIndex
                                currentTrackedCharOffset = speakingWordStart.coerceAtLeast(0)
                                if (targetPage != lastAutoSyncedSpokenPage) {
                                    lastAutoSyncedSpokenPage = targetPage
                                    if (targetPageIndex != targetPage) {
                                        if (useRealBook3DEngine && targetPage == targetPageIndex + 1) {
                                            isProgrammatic3DAudioTurn = true
                                            book3DController.turnNext()
                                        } else {
                                            targetPageIndex = targetPage
                                            animateToTargetPage(targetPage)
                                        }
                                    }
                                }
                            } else if (!isPlayingAudio) {
                                lastAutoSyncedSpokenPage = -1
                                activeSpokenHorizontalPageIndex = -1
                            }
                        }

                        // Lưu chính xác tiến độ đọc (đoạn + ký tự đầu trang) sau khi lật trang
                        LaunchedEffect(pages, readerState.currentChapterIndex) {
                            snapshotFlow { targetPageIndex }
                                .distinctUntilChanged()
                                .debounce(450L)
                                .collect { pageIdx ->
                                    val page = pages.getOrNull(pageIdx)
                                    val firstSlice = page?.slices?.firstOrNull()
                                    val lastSlice = page?.slices?.lastOrNull()
                                    val paraIdx = firstSlice?.paragraphIndex ?: 0
                                    val charOff = firstSlice?.startCharInParagraph ?: 0
                                    currentTrackedParagraphIndex = paraIdx
                                    currentTrackedCharOffset = charOff
                                    visibleHorizontalParagraphRange =
                                        paraIdx..(lastSlice?.paragraphIndex ?: paraIdx)
                                    // Không ghi đè charOffset chính xác của giọng đọc khi TTS đang phát cùng trang
                                    if (!latestIsPlayingAudio || latestIsBrowsingAway) {
                                        onSaveProgress(readerState.currentChapterIndex, paraIdx, charOff, 0)
                                    }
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
                            if (hideControlsIfOpen()) {
                                return
                            }
                            if (latestIsPlayingForSwipe) {
                                isUserBrowsingAwayFromAudio = true
                            }
                            if (useRealBook3DEngine) {
                                book3DController.turnPrev()
                                return
                            }
                            val maxIdx = (pages.size - 1).coerceAtLeast(0)
                            val cur = (if (activeProgrammaticTurnToken == 0L) pagerState.currentPage else targetPageIndex)
                                .coerceIn(0, maxIdx)
                            if (cur > 0) {
                                val nextIdx = cur - 1
                                targetPageIndex = nextIdx
                                updateReadingAnchorFromPage(nextIdx)
                                animateToTargetPage(nextIdx, explicitDirection = -1)
                            } else if (readerState.currentChapterIndex > 0) {
                                triggerSwipeChapterTurn(-1, landOnLastPage = true)
                            }
                        }

                        fun turnToNextPage() {
                            if (hideControlsIfOpen()) {
                                return
                            }
                            if (latestIsPlayingForSwipe) {
                                isUserBrowsingAwayFromAudio = true
                            }
                            if (useRealBook3DEngine) {
                                book3DController.turnNext()
                                return
                            }
                            val maxIdx = (pages.size - 1).coerceAtLeast(0)
                            val cur = (if (activeProgrammaticTurnToken == 0L) pagerState.currentPage else targetPageIndex)
                                .coerceIn(0, maxIdx)
                            if (cur < maxIdx) {
                                val nextIdx = cur + 1
                                targetPageIndex = nextIdx
                                updateReadingAnchorFromPage(nextIdx)
                                animateToTargetPage(nextIdx, explicitDirection = +1)
                            } else if (readerState.currentChapterIndex + 1 < readerState.toc.size) {
                                triggerSwipeChapterTurn(+1, landOnLastPage = false)
                            }
                        }

                        fun toggleCenterChrome() {
                            if (!hideControlsIfOpen()) {
                                isControlsVisible = true
                            }
                        }

                        val latestTurnPrev by rememberUpdatedState(::turnToPreviousPage)
                        val latestTurnNext by rememberUpdatedState(::turnToNextPage)
                        val latestToggleCenter by rememberUpdatedState(::toggleCenterChrome)
                        val latestIsListenMode by rememberUpdatedState(isListenModeActive)
                        val latestChapterIndex by rememberUpdatedState(readerState.currentChapterIndex)
                        val latestTocSize by rememberUpdatedState(readerState.toc.size)
                        val latestLastPageIdx by rememberUpdatedState((pages.size - 1).coerceAtLeast(0))

                        // Cho phép vuốt vượt mép ở trang đầu/trang cuối để tự động chuyển Chương trước / Chương sau
                        val edgeChapterTurnThresholdPx = with(densityLocal) { 44.dp.toPx() }
                        val chapterOverscrollConnection = remember(pagerState, edgeChapterTurnThresholdPx) {
                            object : NestedScrollConnection {
                                var overscrollAccumX = 0f

                                override fun onPostScroll(
                                    consumed: Offset,
                                    available: Offset,
                                    source: NestedScrollSource
                                ): Offset {
                                    if (source == NestedScrollSource.UserInput && abs(available.x) > 0.5f) {
                                        val atFirst = pagerState.currentPage == 0 && pagerState.currentPageOffsetFraction <= 0.01f
                                        val atLast = pagerState.currentPage >= latestLastPageIdx && pagerState.currentPageOffsetFraction >= -0.01f
                                        if ((atFirst && available.x > 0f) || (atLast && available.x < 0f)) {
                                            overscrollAccumX += available.x
                                        } else {
                                            overscrollAccumX = 0f
                                        }
                                    }
                                    return Offset.Zero
                                }

                                override suspend fun onPreFling(available: Velocity): Velocity {
                                    val acc = overscrollAccumX
                                    overscrollAccumX = 0f
                                    if (acc > edgeChapterTurnThresholdPx && latestChapterIndex > 0) {
                                        triggerSwipeChapterTurn(-1, landOnLastPage = true)
                                    } else if (acc < -edgeChapterTurnThresholdPx && latestChapterIndex + 1 < latestTocSize) {
                                        triggerSwipeChapterTurn(+1, landOnLastPage = false)
                                    }
                                    return Velocity.Zero
                                }
                            }
                        }

                        // Composable dùng chung để vẽ nội dung 1 trang giấy cho cả chế độ Lật 3D vật lý và HorizontalPager
                        val renderBookPageContent: @Composable (Int) -> Unit = { pageIdx ->
                            val renderedPage = pages.getOrNull(pageIdx)
                                ?: ReaderPageData(isFirstPageOfChapter = pageIdx == 0, slices = emptyList())
                            Box(modifier = Modifier.fillMaxSize()) {
                                // Mặt giấy riêng cho từng trang để hiệu ứng trượt/lật mượt như sách thật
                                ReaderPaperBackgroundLayer(
                                    theme = readerPrefs.paperTheme,
                                    customImagePath = readerPrefs.customPaperBgPath,
                                    customImageUpdatedAt = readerPrefs.customPaperBgUpdatedAt,
                                    customOverlayAlpha = readerPrefs.customPaperBgOverlayAlpha,
                                    customOverlayDark = readerPrefs.customPaperBgOverlayDark,
                                    modifier = Modifier.fillMaxSize()
                                )
                                Column(modifier = Modifier.fillMaxSize()) {
                                    // 1. Tiêu đề chương nhỏ in nghiêng tinh tế sát mép trên + đường kẻ mảnh
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(runningHeaderHeightDp)
                                            .padding(horizontal = pageMarginDp),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.Bottom
                                    ) {
                                        Text(
                                            text = chapterHeaderTitleText,
                                            fontSize = 11.5.sp,
                                            lineHeight = 14.sp,
                                            fontFamily = activeFontFamily,
                                            fontStyle = FontStyle.Italic,
                                            fontWeight = FontWeight.Normal,
                                            color = inkColor.copy(alpha = 0.56f),
                                            textAlign = TextAlign.Center,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(bottom = 5.dp)
                                        )
                                        HorizontalDivider(
                                            thickness = 0.6.dp,
                                            color = inkColor.copy(alpha = 0.16f)
                                        )
                                    }

                                    // 2. Vùng nội dung chữ được chia kín từng dòng xuống sát lề dưới an toàn
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .weight(1f)
                                            .padding(
                                                start = pageMarginDp,
                                                end = pageMarginDp,
                                                top = pageTopPadDp,
                                                bottom = pageBottomPadDp
                                            ),
                                        verticalArrangement = Arrangement.spacedBy(paragraphGapDp)
                                    ) {
                                        val isCoverPageWithHeroImage = readerState.currentChapterIndex == 0 &&
                                            pageIdx == 0 &&
                                            renderedPage.slices.count { ReaderMediaToken.isImageParagraph(it.text) } == 1
                                        val isPureCoverImageOnly = isCoverPageWithHeroImage && renderedPage.slices.size == 1

                                        if (renderedPage.isFirstPageOfChapter && !isPureCoverImageOnly) {
                                            Text(
                                                text = chapterHeaderTitleText,
                                                fontSize = (fontSize + 2.5f).coerceAtMost(40f).sp,
                                                lineHeight = ((fontSize + 2.5f).coerceAtMost(40f) * 1.28f).sp,
                                                letterSpacing = readerPrefs.letterSpacingSp.sp,
                                                fontFamily = activeFontFamily,
                                                fontWeight = FontWeight.SemiBold,
                                                color = inkColor,
                                                style = TextStyle(
                                                    shadow = null,
                                                    platformStyle = PlatformTextStyle(includeFontPadding = false)
                                                ),
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(bottom = 4.dp)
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
                                                    maxHeightDp = maxImageHeightDp,
                                                    fillAvailableHeight = isCoverPageWithHeroImage,
                                                    modifier = if (isCoverPageWithHeroImage) {
                                                        Modifier
                                                            .fillMaxWidth()
                                                            .weight(1f)
                                                    } else {
                                                        Modifier.fillMaxWidth()
                                                    }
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
                                                    fontWeight = activeBodyFontWeight,
                                                    lineHeightMultiplier = readerPrefs.lineHeightMultiplier,
                                                    lineHeightSp = lineHeightSp,
                                                    letterSpacingSp = letterSpacingSp,
                                                    fontFamily = activeFontFamily,
                                                    inkColor = inkColor,
                                                    isParagraphStart = slice.isParagraphStart,
                                                    firstLineIndentDp = paragraphFirstLineIndentDp,
                                                    useFakeBold = useFakeBoldForCustomFont,
                                                    fakeBoldTypeface = customFakeBoldTypeface,
                                                    highlighted = isSpeakingThis,
                                                    activeSentenceText = if (isSpeakingThis) speakingSentenceText else null,
                                                    activeWordStartInParagraph = if (isSpeakingThis) speakingWordStart else -1,
                                                    activeWordEndInParagraph = if (isSpeakingThis) speakingWordEnd else -1,
                                                    activeWordIndex = if (isSpeakingThis) speakingWordIndex else -1,
                                                    isInBreathPause = isSpeakingThis && speakingInBreathPause,
                                                    sliceStartCharInParagraph = slice.startCharInParagraph,
                                                    isDarkPaper = isDarkReaderPaper,
                                                    horizontalMarginPx = pageHorizontalMarginPx,
                                                    fullViewportWidthPx = fullViewportWidthPx,
                                                    onClickAtCharOffset = { localOffset ->
                                                        handleParagraphTap(
                                                            slice.paragraphIndex,
                                                            slice.startCharInParagraph + localOffset
                                                        )
                                                    },
                                                    onLongClick = { handleParagraphLongPress(slice.paragraphIndex) },
                                                    onPagedTapZone = { screenFraction, localOffset ->
                                                        if (latestIsListenMode) {
                                                            // Chế độ nghe: khóa chạm lật trang — chỉ nhảy giọng đọc tới đúng từ vừa chạm
                                                            handleParagraphTap(
                                                                slice.paragraphIndex,
                                                                slice.startCharInParagraph + localOffset
                                                            )
                                                        } else {
                                                            // Chế độ đọc: chạm 35% bên trái lùi trang/chương | 35% bên phải tiến trang/chương | 30% giữa bật/tắt menu
                                                            when {
                                                                screenFraction < 0.35f -> latestTurnPrev()
                                                                screenFraction > 0.65f -> latestTurnNext()
                                                                else -> latestToggleCenter()
                                                            }
                                                        }
                                                    }
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        Column(modifier = Modifier.fillMaxSize()) {
                            if (useRealBook3DEngine) {
                                // =================================================================
                                // CHẾ ĐỘ LẬT TRANG 3D VẬT LÝ CHÂN THỰC (TransformOrigin mép trái,
                                // kéo thả theo ngón tay ngưỡng 35%, mặt sau tờ giấy > 90°, bóng đổ
                                // nếp gấp & lớp phủ tối đa 25%, chỉ render 3 trang bằng graphicsLayer)
                                // =================================================================
                                RealBook3DPageTurnContainer(
                                    pageCount = pages.size,
                                    currentPageIndex = safePageIndex,
                                    hasPrevChapter = readerState.currentChapterIndex > 0,
                                    hasNextChapter = readerState.currentChapterIndex + 1 < readerState.toc.size,
                                    pageTurnSpeed = readerPrefs.pageTurnSpeed,
                                    paperBackColor = paperBg,
                                    isDarkPaper = isDarkReaderPaper,
                                    enableTapToTurn = !isListenModeActive,
                                    controller = book3DController,
                                    onPageCommitted = { newPage ->
                                        val clamped = newPage.coerceIn(0, (pages.size - 1).coerceAtLeast(0))
                                        if (isProgrammatic3DAudioTurn) {
                                            isProgrammatic3DAudioTurn = false
                                        } else if (latestIsPlayingForSwipe) {
                                            isUserBrowsingAwayFromAudio = true
                                        }
                                        targetPageIndex = clamped
                                        updateReadingAnchorFromPage(clamped)
                                    },
                                    onCrossToPrevChapter = {
                                        triggerSwipeChapterTurn(-1, landOnLastPage = true)
                                    },
                                    onCrossToNextChapter = {
                                        triggerSwipeChapterTurn(+1, landOnLastPage = false)
                                    },
                                    onTapCenter = ::toggleCenterChrome,
                                    chapterKey = "${readerState.currentChapterIndex}_${readerState.chapterLoadNonce}",
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .weight(1f)
                                        .testTag("reader_horizontal_pager"),
                                    chapterBoundaryPlaceholder = { isNextChap ->
                                        Box(
                                            modifier = Modifier.fillMaxSize(),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            ReaderPaperBackgroundLayer(
                                                theme = readerPrefs.paperTheme,
                                                customImagePath = readerPrefs.customPaperBgPath,
                                                customImageUpdatedAt = readerPrefs.customPaperBgUpdatedAt,
                                                customOverlayAlpha = readerPrefs.customPaperBgOverlayAlpha,
                                                customOverlayDark = readerPrefs.customPaperBgOverlayDark,
                                                modifier = Modifier.fillMaxSize()
                                            )
                                            Text(
                                                text = if (isNextChap) "Đang mở chương tiếp theo…" else "Đang quay lại chương trước…",
                                                fontSize = 13.sp,
                                                fontFamily = activeFontFamily,
                                                fontStyle = FontStyle.Italic,
                                                color = inkColor.copy(alpha = 0.52f)
                                            )
                                        }
                                    },
                                    pageContent = renderBookPageContent
                                )
                            } else {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .weight(1f)
                                        .nestedScroll(chapterOverscrollConnection)
                                        .pointerInput(
                                            readerState.chapterLoadNonce,
                                            pages.size,
                                            edgeChapterTurnThresholdPx
                                        ) {
                                            // Bắt trực tiếp vuốt vượt mép ở trang cuối / trang đầu (vượt qua StretchOverscrollEffect của Android 12+)
                                            awaitEachGesture {
                                                val down = awaitFirstDown(
                                                    requireUnconsumed = false,
                                                    pass = PointerEventPass.Final
                                                )
                                                val startPos = down.position
                                                val startedAtFirst = pagerState.currentPage == 0 && !pagerState.canScrollBackward
                                                val startedAtLast = pagerState.currentPage >= latestLastPageIdx && !pagerState.canScrollForward
                                                var triggeredBoundary = false
                                                while (true) {
                                                    val event = awaitPointerEvent(PointerEventPass.Final)
                                                    val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                                    if (!triggeredBoundary && (startedAtFirst || startedAtLast)) {
                                                        val dx = change.position.x - startPos.x
                                                        val dy = change.position.y - startPos.y
                                                        if (abs(dx) >= edgeChapterTurnThresholdPx && abs(dx) > abs(dy) * 1.2f) {
                                                            if (startedAtLast && dx < 0f && latestChapterIndex + 1 < latestTocSize) {
                                                                triggeredBoundary = true
                                                                triggerSwipeChapterTurn(+1, landOnLastPage = false)
                                                            } else if (startedAtFirst && dx > 0f && latestChapterIndex > 0) {
                                                                triggeredBoundary = true
                                                                triggerSwipeChapterTurn(-1, landOnLastPage = true)
                                                            }
                                                        }
                                                    }
                                                    if (!change.pressed) break
                                                }
                                            }
                                        }
                                        .pointerInput(Unit) {
                                            detectTapGestures(
                                                onTap = { offset ->
                                                    if (latestIsListenMode) {
                                                        latestToggleCenter()
                                                    } else {
                                                        val fraction = (offset.x / size.width.coerceAtLeast(1).toFloat()).coerceIn(0f, 1f)
                                                        when {
                                                            fraction < 0.35f -> latestTurnPrev()
                                                            fraction > 0.65f -> latestTurnNext()
                                                            else -> latestToggleCenter()
                                                        }
                                                    }
                                                }
                                            )
                                        }
                                        .testTag("reader_horizontal_pager")
                                ) {
                                    HorizontalPager(
                                        state = pagerState,
                                        userScrollEnabled = true,
                                        beyondViewportPageCount = 1,
                                        modifier = Modifier.fillMaxSize()
                                    ) { pageIdx ->
                                        val activeEffect = readerPrefs.horizontalPageEffect

                                        Box(
                                            modifier = Modifier
                                                .fillMaxSize()
                                                .pointerInput(Unit) {
                                                    detectTapGestures(
                                                        onTap = { offset ->
                                                            if (latestIsListenMode) {
                                                                latestToggleCenter()
                                                            } else {
                                                                val fraction = (offset.x / size.width.coerceAtLeast(1).toFloat()).coerceIn(0f, 1f)
                                                                when {
                                                                    fraction < 0.35f -> latestTurnPrev()
                                                                    fraction > 0.65f -> latestTurnNext()
                                                                    else -> latestToggleCenter()
                                                                }
                                                            }
                                                        }
                                                    )
                                                }
                                                .graphicsLayer {
                                                    val pageOffset = (pagerState.currentPage - pageIdx) + pagerState.currentPageOffsetFraction
                                                    val absOffset = abs(pageOffset)
                                                    val effectiveDir = if (isProgrammaticTurn) {
                                                        lastTurnDirection
                                                    } else {
                                                        when {
                                                            pagerState.currentPage > pagerState.settledPage -> +1
                                                            pagerState.currentPage < pagerState.settledPage -> -1
                                                            pagerState.currentPageOffsetFraction > 0.001f -> +1
                                                            pagerState.currentPageOffsetFraction < -0.001f -> -1
                                                            else -> lastTurnDirection
                                                        }
                                                    }
                                                    val isGoingBackward = effectiveDir < 0

                                                    if (absOffset >= 0.999f) {
                                                        translationX = 0f
                                                        rotationY = 0f
                                                        alpha = if (activeEffect == HorizontalPageEffect.FADE || activeEffect == HorizontalPageEffect.FLIP_3D) 0f else 1f
                                                        return@graphicsLayer
                                                    }

                                                    when (activeEffect) {
                                                        HorizontalPageEffect.NONE,
                                                        HorizontalPageEffect.SLIDE -> {
                                                            // Đẩy ngang tự nhiên
                                                        }
                                                        HorizontalPageEffect.COVER -> {
                                                            val isOutgoing = (!isGoingBackward && pageOffset > 0f) || (isGoingBackward && pageOffset < 0f)
                                                            if (isOutgoing) {
                                                                translationX = size.width * pageOffset
                                                                alpha = (1f - absOffset * 0.18f).coerceIn(0.74f, 1f)
                                                            }
                                                        }
                                                        HorizontalPageEffect.PAGE_CURL -> {
                                                            // Handled above by RealBook3DPageTurnContainer
                                                        }
                                                        HorizontalPageEffect.FLIP_3D -> {
                                                            translationX = size.width * pageOffset
                                                            transformOrigin = TransformOrigin(0.5f, 0.5f)
                                                            rotationY = (-pageOffset * 180f).coerceIn(-180f, 180f)
                                                            cameraDistance = 24f * density
                                                            alpha = if (absOffset <= 0.5f) 1f else 0f
                                                        }
                                                        HorizontalPageEffect.FADE -> {
                                                            translationX = size.width * pageOffset
                                                            alpha = (1f - absOffset).coerceIn(0f, 1f)
                                                        }
                                                    }
                                                }
                                                .drawWithContent {
                                                    val pageOffset = (pagerState.currentPage - pageIdx) + pagerState.currentPageOffsetFraction
                                                    val absOffset = abs(pageOffset)
                                                    val effectiveDir = if (isProgrammaticTurn) {
                                                        lastTurnDirection
                                                    } else {
                                                        when {
                                                            pagerState.currentPage > pagerState.settledPage -> +1
                                                            pagerState.currentPage < pagerState.settledPage -> -1
                                                            pagerState.currentPageOffsetFraction > 0.001f -> +1
                                                            pagerState.currentPageOffsetFraction < -0.001f -> -1
                                                            else -> lastTurnDirection
                                                        }
                                                    }
                                                    val isGoingBackward = effectiveDir < 0
                                                    val isLayeredEffect = activeEffect == HorizontalPageEffect.COVER

                                                    if (isLayeredEffect && isGoingBackward && pageOffset < -0.001f && absOffset < 0.999f) {
                                                        val seamX = (absOffset * size.width).coerceIn(0f, size.width)
                                                        clipRect(left = seamX, top = 0f, right = size.width, bottom = size.height) {
                                                            this@drawWithContent.drawContent()
                                                            val shadowW = 36f.coerceAtMost(size.width * 0.14f)
                                                            val shadowEnd = (seamX + shadowW).coerceAtMost(size.width)
                                                            if (shadowEnd > seamX) {
                                                                drawRect(
                                                                    brush = Brush.horizontalGradient(
                                                                        0f to Color.Black.copy(alpha = 0.24f * (1f - absOffset * 0.35f)),
                                                                        1f to Color.Transparent,
                                                                        startX = seamX,
                                                                        endX = shadowEnd
                                                                    ),
                                                                    topLeft = Offset(seamX, 0f),
                                                                    size = Size(shadowEnd - seamX, size.height)
                                                                )
                                                            }
                                                        }
                                                    } else {
                                                        drawContent()
                                                        if (isLayeredEffect && !isGoingBackward && pageOffset < -0.001f && absOffset < 0.999f) {
                                                            val shadowW = 28f.coerceAtMost(size.width * 0.10f)
                                                            drawRect(
                                                                brush = Brush.horizontalGradient(
                                                                    0f to Color.Black.copy(alpha = 0.16f * absOffset),
                                                                    1f to Color.Transparent,
                                                                    startX = 0f,
                                                                    endX = shadowW
                                                                ),
                                                                topLeft = Offset.Zero,
                                                                size = Size(shadowW, size.height)
                                                            )
                                                        }
                                                    }
                                                }
                                        ) {
                                            renderBookPageContent(pageIdx)
                                        }
                                    }
                                }
                            }

                            // 3. Chân trang số trang in nghiêng gọn gàng căn giữa sát mép dưới (chuẩn ảnh mẫu 1)
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(runningFooterHeightDp)
                                    .background(Color.Transparent)
                                    .padding(horizontal = pageMarginDp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                val hasPrevChap = readerState.currentChapterIndex > 0
                                val hasNextChap = readerState.currentChapterIndex + 1 < readerState.toc.size
                                val onFirstPage = safePageIndex == 0
                                val onLastPage = safePageIndex >= pages.lastIndex

                                if (onFirstPage && hasPrevChap) {
                                    Text(
                                        text = "← Chương trước",
                                        fontSize = 11.sp,
                                        fontFamily = activeFontFamily,
                                        fontStyle = FontStyle.Italic,
                                        fontWeight = FontWeight.Medium,
                                        color = inkColor.copy(alpha = 0.60f),
                                        modifier = Modifier
                                            .clickable {
                                                val keepPlaying = isPlayingAudio
                                                onSelectChapter(readerState.currentChapterIndex - 1, 0, keepPlaying)
                                            }
                                            .padding(horizontal = 4.dp, vertical = 2.dp)
                                            .testTag("reader_paged_prev_chapter")
                                    )
                                } else {
                                    Spacer(modifier = Modifier.width(72.dp))
                                }

                                Text(
                                    text = "${safePageIndex + 1} / ${pages.size.coerceAtLeast(1)}",
                                    fontSize = 12.sp,
                                    lineHeight = 14.sp,
                                    fontFamily = activeFontFamily,
                                    fontStyle = FontStyle.Italic,
                                    fontWeight = FontWeight.Normal,
                                    color = inkColor.copy(alpha = 0.54f),
                                    maxLines = 1,
                                    modifier = Modifier.testTag("reader_page_number_footer")
                                )

                                if (onLastPage && hasNextChap) {
                                    Text(
                                        text = "Chương sau →",
                                        fontSize = 11.sp,
                                        fontFamily = activeFontFamily,
                                        fontStyle = FontStyle.Italic,
                                        fontWeight = FontWeight.Medium,
                                        color = inkColor.copy(alpha = 0.60f),
                                        modifier = Modifier
                                            .clickable {
                                                val keepPlaying = isPlayingAudio
                                                onSelectChapter(readerState.currentChapterIndex + 1, 0, keepPlaying)
                                            }
                                            .padding(horizontal = 4.dp, vertical = 2.dp)
                                            .testTag("reader_paged_next_chapter")
                                    )
                                } else {
                                    Spacer(modifier = Modifier.width(72.dp))
                                }
                            }
                        }
                    }
                }
            }
        }

        // 2. Bố cục điều khiển tối giản 4 nút giọt nước trong suốt tăng lên 1.25x (48.dp):
        // - Cạnh trái: 2 nút dọc (trên: Mục lục, dưới: Quay lại thoát trang)
        // - Cạnh phải: 2 nút dọc (trên: Phát âm thanh, dưới: Cài đặt — bấm vào xổ dọc hàng nút chức năng)
        val sideControlsBottomPadding by animateDpAsState(
            targetValue = if (showAudioBar) 78.dp else 28.dp,
            animationSpec = spring(
                dampingRatio = Spring.DampingRatioNoBouncy,
                stiffness = Spring.StiffnessMediumLow
            ),
            label = "reader_side_controls_bottom_padding"
        )
        val dropletIconTint = if (isDarkReaderPaper) Color(0xFFF5F2EB) else NeoInkLight
        val compactDropletSize = 48.dp

        // 2a. Cột trái 2 nút giọt nước trong suốt (Trên: Mục lục | Dưới: Quay lại thoát trang)
        AnimatedVisibility(
            visible = isControlsVisible || showAppearancePopover,
            enter = slideInHorizontally(
                initialOffsetX = { -it },
                animationSpec = spring(dampingRatio = 0.80f, stiffness = 420f)
            ) + fadeIn(tween(170)),
            exit = slideOutHorizontally(
                targetOffsetX = { -it },
                animationSpec = tween(160)
            ) + fadeOut(tween(140)),
            modifier = Modifier
                .align(Alignment.BottomStart)
                .navigationBarsPadding()
                .padding(start = 10.dp, bottom = sideControlsBottomPadding)
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // ☰ Mục lục (phía trên bên trái)
                ReaderWaterDropletButton(
                    onClick = {
                        showAppearancePopover = false
                        isRightSettingsMenuExpanded = false
                        showTocSheet = true
                    },
                    isDarkReaderPaper = isDarkReaderPaper,
                    size = compactDropletSize,
                    accentColor = if (showTocSheet) IosOrange else null,
                    modifier = Modifier.testTag("reader_toc_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Menu,
                        contentDescription = "Mục lục",
                        tint = if (showTocSheet) IosOrange else dropletIconTint,
                        modifier = Modifier.size(21.dp)
                    )
                }

                // ‹ Quay lại thoát trang (phía dưới bên trái)
                ReaderWaterDropletButton(
                    onClick = ::exitReader,
                    isDarkReaderPaper = isDarkReaderPaper,
                    size = compactDropletSize,
                    modifier = Modifier.testTag("reader_back_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.ArrowBackIosNew,
                        contentDescription = "Quay lại thư viện",
                        tint = dropletIconTint,
                        modifier = Modifier.size(19.dp)
                    )
                }
            }
        }

        // 2b. Cột phải tối giản 2 nút chính (Trên: Phát âm thanh | Dưới: Cài đặt xổ dọc menu nút giọt nước)
        AnimatedVisibility(
            visible = isControlsVisible || showAppearancePopover,
            enter = slideInHorizontally(
                initialOffsetX = { it },
                animationSpec = spring(dampingRatio = 0.80f, stiffness = 420f)
            ) + fadeIn(tween(170)),
            exit = slideOutHorizontally(
                targetOffsetX = { it },
                animationSpec = tween(160)
            ) + fadeOut(tween(140)),
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .navigationBarsPadding()
                .padding(end = 10.dp, bottom = sideControlsBottomPadding)
        ) {
            val audioActive = showAudioBar || isAnyAudioPlaying
            val settingsActive = showAudioSettingsSheet ||
                readerPrefs.isAnyAmbientActive ||
                readerState.voiceCastingConfig.hasAnyCustomAssignment ||
                readerState.characterVoiceAssignments.isNotEmpty()
            val settingsGearRotation by animateFloatAsState(
                targetValue = if (isRightSettingsMenuExpanded) 90f else 0f,
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioMediumBouncy,
                    stiffness = 400f
                ),
                label = "reader_settings_gear_rotation"
            )

            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // 🎧 Phát âm thanh (nằm phía trên nút Cài đặt bên phải)
                ReaderWaterDropletButton(
                    onClick = {
                        showAppearancePopover = false
                        isRightSettingsMenuExpanded = false
                        if (!showAudioBar) {
                            showAudioBar = true
                            isTtsReadingModeActive = true
                            if (!isPlayingAudio) {
                                val (startIdx, startChar) = resolveAudioResumePosition()
                                playFromParagraph(startIdx, charOffset = startChar)
                            }
                        } else {
                            showAudioBar = false
                            if (!isPlayingAudio) {
                                isTtsReadingModeActive = false
                            }
                        }
                    },
                    isDarkReaderPaper = isDarkReaderPaper,
                    size = compactDropletSize,
                    accentColor = if (audioActive) IosBlue else null,
                    modifier = Modifier.testTag("reader_audio_button")
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Headphones,
                            contentDescription = "Nghe đọc sách",
                            tint = if (audioActive) IosBlue else dropletIconTint,
                            modifier = Modifier.size(if (isAnyAudioPlaying) 16.dp else 21.dp)
                        )
                        if (isAnyAudioPlaying) {
                            Spacer(modifier = Modifier.height(2.dp))
                            AnimatedAudioPlayingBars(
                                color = IosBlue,
                                maxHeight = 7.dp,
                                barWidth = 1.8.dp,
                                modifier = Modifier.testTag("reader_audio_running_indicator")
                            )
                        }
                    }
                }

                // Hàng dọc các nút chức năng xổ ra khi bấm vào nút Cài đặt (48.dp)
                AnimatedVisibility(
                    visible = isRightSettingsMenuExpanded,
                    enter = expandVertically(
                        expandFrom = Alignment.Bottom,
                        animationSpec = spring(
                            dampingRatio = 0.78f,
                            stiffness = 420f
                        )
                    ) + fadeIn(tween(160)),
                    exit = shrinkVertically(
                        shrinkTowards = Alignment.Bottom,
                        animationSpec = tween(150)
                    ) + fadeOut(tween(120))
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        // 👁 Tùy chỉnh chữ, nền giấy, lề, dịch và kiểu lật trang
                        ReaderWaterDropletButton(
                            onClick = { showAppearancePopover = !showAppearancePopover },
                            isDarkReaderPaper = isDarkReaderPaper,
                            size = compactDropletSize,
                            accentColor = if (showAppearancePopover) IosBlue else null,
                            modifier = Modifier.testTag("reader_appearance_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Visibility,
                                contentDescription = "Tùy chỉnh hiển thị đọc sách",
                                tint = if (showAppearancePopover) IosBlue else dropletIconTint,
                                modifier = Modifier.size(21.dp)
                            )
                        }

                        // 🗣️ Cài đặt nghe sách (Giọng đọc, Nhân vật, Âm nền)
                        ReaderWaterDropletButton(
                            onClick = {
                                showAppearancePopover = false
                                showTocSheet = false
                                isRightSettingsMenuExpanded = false
                                showAudioSettingsSheet = true
                            },
                            isDarkReaderPaper = isDarkReaderPaper,
                            size = compactDropletSize,
                            accentColor = if (settingsActive) IosOrange else null,
                            modifier = Modifier.testTag("reader_audio_settings_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.RecordVoiceOver,
                                contentDescription = "Cài đặt nghe sách",
                                tint = if (settingsActive) IosOrange else dropletIconTint,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }

                // ⚙️ Nút Cài đặt chính (bấm để xổ / thu gọn hàng dọc các nút chức năng phía trên)
                ReaderWaterDropletButton(
                    onClick = {
                        val nextExpanded = !isRightSettingsMenuExpanded
                        isRightSettingsMenuExpanded = nextExpanded
                        if (!nextExpanded) {
                            showAppearancePopover = false
                        }
                    },
                    isDarkReaderPaper = isDarkReaderPaper,
                    size = compactDropletSize,
                    accentColor = if (isRightSettingsMenuExpanded || showAppearancePopover || settingsActive) {
                        IosOrange
                    } else {
                        null
                    },
                    modifier = Modifier.testTag("reader_settings_expand_button")
                ) {
                    Icon(
                        imageVector = if (isRightSettingsMenuExpanded) Icons.Rounded.Close else Icons.Rounded.Settings,
                        contentDescription = if (isRightSettingsMenuExpanded) "Thu gọn cài đặt" else "Mở cài đặt đọc sách",
                        tint = if (isRightSettingsMenuExpanded || showAppearancePopover || settingsActive) {
                            IosOrange
                        } else {
                            dropletIconTint
                        },
                        modifier = Modifier
                            .size(21.dp)
                            .graphicsLayer { rotationZ = settingsGearRotation }
                    )
                }
            }
        }

        // 2b-center-top. Popup nhỏ "Về chỗ đọc" kèm icon hạt đậu nhỏ phía trên thanh kéo tời trang
        // Hiện khi đang bật nghe sách và người dùng đã lướt sang trang/đoạn khác so với vị trí đang đọc
        val isVerticalSpokenVisible by remember(listState, speakingParagraphIndex, readerPrefs.scrollDirection) {
            derivedStateOf {
                if (readerPrefs.scrollDirection != ReaderScrollDirection.VERTICAL || speakingParagraphIndex < 0) {
                    false
                } else {
                    val targetItem = speakingParagraphIndex + 1
                    listState.layoutInfo.visibleItemsInfo.any { it.index == targetItem }
                }
            }
        }
        val isAwayFromActiveReadingPosition = isPlayingAudio &&
            isUserBrowsingAwayFromAudio &&
            !readerState.isLoadingChapter && (
                audioPlaybackState.chapterIndex != readerState.currentChapterIndex ||
                if (readerPrefs.scrollDirection == ReaderScrollDirection.VERTICAL) {
                    !isVerticalSpokenVisible
                } else {
                    activeSpokenHorizontalPageIndex >= 0 &&
                        currentVisibleHorizontalPageIndex != activeSpokenHorizontalPageIndex
                }
            )
        val isScrubberPillVisible = (isControlsVisible || showAppearancePopover) && !readerState.isLoadingChapter
        val returnToReadingBottomPadding by animateDpAsState(
            targetValue = if (isScrubberPillVisible) {
                sideControlsBottomPadding + compactDropletSize + 4.dp
            } else {
                if (showAudioBar) 82.dp else 30.dp
            },
            animationSpec = spring(
                dampingRatio = Spring.DampingRatioNoBouncy,
                stiffness = Spring.StiffnessMediumLow
            ),
            label = "return_to_reading_bean_bottom_padding"
        )
        AnimatedVisibility(
            visible = isAwayFromActiveReadingPosition,
            enter = fadeIn(tween(170)) + scaleIn(
                initialScale = 0.88f,
                animationSpec = spring(dampingRatio = 0.78f, stiffness = 460f)
            ) + slideInVertically(
                initialOffsetY = { it / 2 },
                animationSpec = spring(dampingRatio = 0.82f, stiffness = 440f)
            ),
            exit = fadeOut(tween(140)) + scaleOut(targetScale = 0.90f, animationSpec = tween(140)),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = returnToReadingBottomPadding)
        ) {
            ReaderReturnToReadingBeanPill(
                isDarkReaderPaper = isDarkReaderPaper,
                accentColor = IosOrange,
                onClick = {
                    isUserBrowsingAwayFromAudio = false
                    if (audioPlaybackState.chapterIndex != readerState.currentChapterIndex) {
                        onSelectChapter(
                            audioPlaybackState.chapterIndex,
                            audioPlaybackState.paragraphIndex.coerceAtLeast(0),
                            false
                        )
                    } else {
                        jumpToActiveAudioInChapterAction?.invoke()
                    }
                }
            )
        }

        // 2b-center. Giữa phía dưới màn hình (ngang hàng & cao đúng bằng icon Cài đặt 48.dp):
        // Thanh viên thuốc tời nhanh nhiều trang trong 1 chương với nút kéo giọt nước lỏng (ấn giữ mới kéo được)
        AnimatedVisibility(
            visible = isScrubberPillVisible,
            enter = slideInVertically(
                initialOffsetY = { it },
                animationSpec = spring(dampingRatio = 0.80f, stiffness = 420f)
            ) + fadeIn(tween(170)),
            exit = slideOutVertically(
                targetOffsetY = { it },
                animationSpec = tween(160)
            ) + fadeOut(tween(140)),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(start = 68.dp, end = 68.dp, bottom = sideControlsBottomPadding)
        ) {
            ReaderLiquidPageScrubberPill(
                currentPage = chapterScrubberCurrentPage,
                totalPages = chapterScrubberTotalPages,
                isDarkReaderPaper = isDarkReaderPaper,
                height = compactDropletSize * (2f / 3f),
                accentColor = IosOrange,
                onScrubToPage = { targetPage ->
                    chapterScrubberJumpAction?.invoke(targetPage)
                },
                onScrubFinished = {
                    val pos = computePositionToSave()
                    onSaveProgress(pos.chapterIndex, pos.paragraphIndex, pos.charOffset, pos.verticalScrollOffsetPx)
                }
            )
        }

        // 2c-top. Góc trên bên trái: Icon Dịch sách (Liquid Glass giọt nước bẹt khi bấm)
        AnimatedVisibility(
            visible = isControlsVisible || showAppearancePopover || showTopTranslatePopover || showReaderSearchOverlay,
            enter = slideInVertically(
                initialOffsetY = { -it },
                animationSpec = spring(dampingRatio = 0.78f, stiffness = 420f)
            ) + fadeIn(tween(160)),
            exit = slideOutVertically(
                targetOffsetY = { -it },
                animationSpec = tween(150)
            ) + fadeOut(tween(130)),
            modifier = Modifier
                .align(Alignment.TopStart)
                .statusBarsPadding()
                .padding(start = 10.dp, top = 10.dp)
        ) {
            val translateHighlighted = readerPrefs.translationMode.isActive || showTopTranslatePopover
            ReaderWaterDropletButton(
                onClick = {
                    val opening = !showTopTranslatePopover
                    showTopTranslatePopover = opening
                    if (opening) {
                        showReaderSearchOverlay = false
                        showAppearancePopover = false
                        isRightSettingsMenuExpanded = false
                    }
                },
                isDarkReaderPaper = isDarkReaderPaper,
                size = compactDropletSize,
                accentColor = if (translateHighlighted) IosBlue else null,
                modifier = Modifier.testTag("reader_top_translate_button")
            ) {
                Icon(
                    imageVector = Icons.Rounded.Translate,
                    contentDescription = "Dịch sách",
                    tint = if (translateHighlighted) IosBlue else dropletIconTint,
                    modifier = Modifier.size(21.dp)
                )
            }
        }

        // 2c-top-right. Góc trên bên phải: Icon Tìm kiếm trong sách + Dấu trang (Bookmark) ngay bên dưới
        AnimatedVisibility(
            visible = isControlsVisible || showAppearancePopover || showTopTranslatePopover || showReaderSearchOverlay,
            enter = slideInVertically(
                initialOffsetY = { -it },
                animationSpec = spring(dampingRatio = 0.78f, stiffness = 420f)
            ) + fadeIn(tween(160)),
            exit = slideOutVertically(
                targetOffsetY = { -it },
                animationSpec = tween(150)
            ) + fadeOut(tween(130)),
            modifier = Modifier
                .align(Alignment.TopEnd)
                .statusBarsPadding()
                .padding(end = 10.dp, top = 10.dp)
        ) {
            val topCurParaIdx = currentVisibleParagraphIndex()
            val topCurParaRaw = readerState.paragraphs.getOrNull(topCurParaIdx).orEmpty()
            val topCurParaExcerpt = if (ReaderMediaToken.isImageParagraph(topCurParaRaw)) {
                "Hình minh họa trong ${readerState.currentChapterTitle.ifBlank { "chương ${readerState.currentChapterIndex + 1}" }}"
            } else {
                topCurParaRaw
            }
            val isTopCurrentBookmarked = readerState.bookmarks.any {
                it.chapterIndex == readerState.currentChapterIndex && it.paragraphIndex == topCurParaIdx
            }

            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ReaderWaterDropletButton(
                    onClick = {
                        val opening = !showReaderSearchOverlay
                        showReaderSearchOverlay = opening
                        if (opening) {
                            showTopTranslatePopover = false
                            showAppearancePopover = false
                            isRightSettingsMenuExpanded = false
                        }
                    },
                    isDarkReaderPaper = isDarkReaderPaper,
                    size = compactDropletSize,
                    accentColor = if (showReaderSearchOverlay) IosBlue else null,
                    modifier = Modifier.testTag("reader_top_search_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Search,
                        contentDescription = "Tìm kiếm trong sách",
                        tint = if (showReaderSearchOverlay) IosBlue else dropletIconTint,
                        modifier = Modifier.size(22.dp)
                    )
                }

                // Nút Dấu trang (Bookmark) đặt ngay bên dưới nút Tìm kiếm
                AnimatedVisibility(
                    visible = !showReaderSearchOverlay,
                    enter = fadeIn(tween(140)),
                    exit = fadeOut(tween(110))
                ) {
                    ReaderWaterDropletButton(
                        onClick = {
                            onToggleBookmark(
                                readerState.currentChapterIndex,
                                readerState.currentChapterTitle.ifBlank { "Chương ${readerState.currentChapterIndex + 1}" },
                                topCurParaIdx,
                                topCurParaExcerpt
                            )
                        },
                        isDarkReaderPaper = isDarkReaderPaper,
                        size = compactDropletSize,
                        accentColor = if (isTopCurrentBookmarked) IosOrange else null,
                        modifier = Modifier.testTag("reader_top_bookmark_button")
                    ) {
                        Icon(
                            imageVector = if (isTopCurrentBookmarked) Icons.Rounded.Bookmark else Icons.Rounded.BookmarkBorder,
                            contentDescription = if (isTopCurrentBookmarked) "Bỏ dấu trang" else "Đánh dấu trang",
                            tint = if (isTopCurrentBookmarked) IosOrange else dropletIconTint,
                            modifier = Modifier.size(21.dp)
                        )
                    }
                }
            }
        }

        // 2c-popover-translate. Bảng chọn nhanh chế độ Dịch mở ngay dưới góc trên trái
        AnimatedVisibility(
            visible = showTopTranslatePopover,
            enter = fadeIn(tween(150)) + slideInVertically(initialOffsetY = { -it / 3 }),
            exit = fadeOut(tween(130)) + slideOutVertically(targetOffsetY = { -it / 3 }),
            modifier = Modifier
                .align(Alignment.TopStart)
                .statusBarsPadding()
                .padding(start = 10.dp, end = 10.dp, top = 66.dp)
        ) {
            ReaderQuickTranslatePopover(
                currentMode = readerPrefs.translationMode,
                translationStatus = readerState.translationStatus,
                detectedSourceLanguageName = readerState.detectedSourceLanguageName,
                isDarkReaderPaper = isDarkReaderPaper,
                onSelectMode = { mode ->
                    onSelectTranslationMode(mode)
                    if (mode == ReaderTranslationMode.OFF) {
                        showTopTranslatePopover = false
                    }
                },
                onRetryTranslation = onRetryTranslation,
                onClose = { showTopTranslatePopover = false }
            )
        }

        // 2c-popover-search. Cửa sổ Tìm kiếm nội dung chương / toàn bộ sách mở ngay dưới góc trên phải
        AnimatedVisibility(
            visible = showReaderSearchOverlay,
            enter = fadeIn(tween(150)) + slideInVertically(initialOffsetY = { -it / 3 }),
            exit = fadeOut(tween(130)) + slideOutVertically(targetOffsetY = { -it / 3 }),
            modifier = Modifier
                .align(Alignment.TopEnd)
                .statusBarsPadding()
                .padding(start = 10.dp, end = 10.dp, top = 66.dp)
        ) {
            ReaderInBookSearchOverlay(
                bookId = readerState.book?.id,
                currentChapterIndex = readerState.currentChapterIndex,
                currentChapterTitle = readerState.currentChapterTitle,
                currentParagraphs = readerState.paragraphs,
                toc = readerState.toc,
                isDarkReaderPaper = isDarkReaderPaper,
                onJumpToMatch = { chapIdx, paraIdx ->
                    showReaderSearchOverlay = false
                    onSelectChapter(chapIdx, paraIdx, isPlayingAudio)
                },
                onClose = { showReaderSearchOverlay = false }
            )
        }

        // 2c. Thông báo viên thuốc gọn nhẹ khi đang tải gói ngôn ngữ dịch ML Kit ngoại tuyến hoặc dịch trang hiện tại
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
            visible = showTranslationStatusPill && !showAppearancePopover && !showTopTranslatePopover && !showReaderSearchOverlay,
            enter = slideInVertically(initialOffsetY = { -it }) + fadeIn(),
            exit = slideOutVertically(targetOffsetY = { -it }) + fadeOut(),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .statusBarsPadding()
                .padding(top = 10.dp, start = 66.dp, end = 66.dp)
        ) {
            ReaderTranslationStatusPill(
                status = readerState.translationStatus,
                isDarkReaderPaper = isDarkReaderPaper,
                onRetry = onRetryTranslation
            )
        }

        // 3. Thanh điều khiển Nghe Sách Mini dạng viên thuốc nổi khối trong suốt (cao gấp 1.5x) ở phía dưới giữa màn hình
        AnimatedVisibility(
            visible = showAudioBar,
            enter = slideInVertically(
                initialOffsetY = { it },
                animationSpec = spring(dampingRatio = 0.80f, stiffness = 400f)
            ) + fadeIn(tween(180)),
            exit = slideOutVertically(
                targetOffsetY = { it },
                animationSpec = tween(170)
            ) + fadeOut(tween(140)),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(horizontal = 10.dp, vertical = 12.dp)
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
                    readerPrefs.ttsEngineType.isVieNeu -> readerPrefs.activeVieNeuVoiceName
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
                        val (startIdx, startChar) = resolveAudioResumePosition()
                        playFromParagraph(startIdx, charOffset = startChar)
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

        // 4. Full-Width Half-Height Slide-Up Bottom Sheet for "+" (rộng toàn màn hình như cài đặt nghe, cao bằng 1/2 để thấy rõ chữ phía sau)
        AnimatedVisibility(
            visible = showAppearancePopover,
            enter = fadeIn(tween(170)),
            exit = fadeOut(tween(140)),
            modifier = Modifier.fillMaxSize()
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0x14000000))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = { showAppearancePopover = false }
                    )
            )
        }
        AnimatedVisibility(
            visible = showAppearancePopover,
            enter = slideInVertically(
                initialOffsetY = { it },
                animationSpec = spring(dampingRatio = 0.84f, stiffness = 380f)
            ) + fadeIn(tween(160)),
            exit = slideOutVertically(
                targetOffsetY = { it },
                animationSpec = tween(170)
            ) + fadeOut(tween(130)),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .fillMaxHeight(0.53f)
                .heightIn(min = 300.dp, max = 475.dp)
        ) {
            val currentDensity = LocalDensity.current
            CompositionLocalProvider(
                LocalDensity provides Density(
                    density = currentDensity.density,
                    fontScale = currentDensity.fontScale.coerceAtMost(1.0f)
                )
            ) {
                IosReaderAppearancePopover(
                    prefs = readerPrefs,
                    customFonts = customFonts,
                    translationStatus = readerState.translationStatus,
                    detectedSourceLanguageName = readerState.detectedSourceLanguageName,
                    onSelectTranslationMode = onSelectTranslationMode,
                    onSelectFont = onSelectFont,
                    onSelectFontWeight = onSelectFontWeight,
                    onSetFontSize = onSetFontSize,
                    onDecreaseFont = { onAdjustFontSize(-1f) },
                    onIncreaseFont = { onAdjustFontSize(1f) },
                    onSelectScrollDirection = onSelectScrollDirection,
                    onSelectHorizontalPageEffect = onSelectHorizontalPageEffect,
                    onSetPageTurnSpeed = onSetPageTurnSpeed,
                    onResetPageTurnSpeed = onResetPageTurnSpeed,
                    onDecreaseMargin = { onAdjustPageMargin(-4f) },
                    onIncreaseMargin = { onAdjustPageMargin(4f) },
                    onSetTopMargin = onSetTopMargin,
                    onDecreaseTopMargin = { onAdjustTopMargin(-LibraryManager.STEP_TOP_MARGIN_DP) },
                    onIncreaseTopMargin = { onAdjustTopMargin(LibraryManager.STEP_TOP_MARGIN_DP) },
                    onSetBottomMargin = onSetBottomMargin,
                    onDecreaseBottomMargin = { onAdjustBottomMargin(-LibraryManager.STEP_BOTTOM_MARGIN_DP) },
                    onIncreaseBottomMargin = { onAdjustBottomMargin(LibraryManager.STEP_BOTTOM_MARGIN_DP) },
                    onDecreaseLineHeight = { onAdjustLineHeight(-0.1f) },
                    onIncreaseLineHeight = { onAdjustLineHeight(0.1f) },
                    onSetParagraphSpacing = onSetParagraphSpacing,
                    onDecreaseParagraphSpacing = { onAdjustParagraphSpacing(-LibraryManager.STEP_PARAGRAPH_SPACING_DP) },
                    onIncreaseParagraphSpacing = { onAdjustParagraphSpacing(LibraryManager.STEP_PARAGRAPH_SPACING_DP) },
                    onDecreaseLetterSpacing = { onAdjustLetterSpacing(-0.25f) },
                    onIncreaseLetterSpacing = { onAdjustLetterSpacing(0.25f) },
                    onSelectTheme = onSelectPaperTheme,
                    onImportCustomPaperBgClick = {
                        customReaderBgPickerLauncher.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                        )
                    },
                    onClearCustomPaperBg = onClearCustomPaperBg,
                    onSetCustomPaperBgOverlayAlpha = onSetCustomPaperBgOverlayAlpha,
                    onSetCustomPaperBgOverlayDark = onSetCustomPaperBgOverlayDark,
                    onClose = { showAppearancePopover = false }
                )
            }
        }

        // 5. Expanded 4-Tab Navigation Sheet (Mục lục · Dấu trang · Ghi chú · Hình ảnh)
        AnimatedVisibility(
            visible = showTocSheet,
            enter = fadeIn(tween(200)),
            exit = fadeOut(tween(160)),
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
            enter = slideInVertically(
                initialOffsetY = { it },
                animationSpec = spring(dampingRatio = 0.82f, stiffness = 360f)
            ) + fadeIn(tween(180)),
            exit = slideOutVertically(
                targetOffsetY = { it },
                animationSpec = tween(190)
            ) + fadeOut(tween(150)),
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
        val audioInk = neoInkBorderColor()
        ModalBottomSheet(
            onDismissRequest = {
                showAudioSettingsSheet = false
                onHideCharacterPicker()
            },
            sheetState = audioSheetState,
            shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
            containerColor = MaterialTheme.colorScheme.background,
            contentColor = MaterialTheme.colorScheme.onSurface,
            scrimColor = Color(0x66000000),
            dragHandle = {
                BottomSheetDefaults.DragHandle(color = audioInk.copy(alpha = 0.45f))
            }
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
                    characterScanProgress = readerState.characterScanProgress,
                    characterScanStatusText = readerState.characterScanStatusText,
                    voiceCastingConfig = readerState.voiceCastingConfig,
                    activePreviewTag = audioPlaybackState.activePreviewTag,
                    onSelectNarratorVoice = onSelectNarratorVoice,
                    onSelectSystemVoice = onSelectSystemVoice,
                    onRefreshDeviceVoices = {
                        if (!readerPrefs.ttsEngineType.isVieNeu) {
                            BookAudioPlaybackService.refreshDeviceVoices(context)
                        }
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
                    onUpdateVoiceCastingConfig = onUpdateVoiceCastingConfig,
                    onSelectAmbientSound = onSelectAmbientSound,
                    onChangeAmbientVolume = onChangeAmbientVolume,
                    onToggleAmbientEnabled = onToggleAmbientEnabled,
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
                            voiceName = VieNeuTurboVoiceRepository.DRAFT_VOICE_KEY,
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

    // 6.5 Cửa sổ trượt từ dưới lên "Sửa cách đọc" (Pronunciation Dictionary — Neo-brutalist Raised Block)
    if (showPronunciationSheet) {
        val pronunciationSheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        val pronInk = neoInkBorderColor()
        ModalBottomSheet(
            onDismissRequest = {
                BookAudioPlaybackService.stopPreview(context)
                showPronunciationSheet = false
            },
            sheetState = pronunciationSheetState,
            shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
            containerColor = MaterialTheme.colorScheme.background,
            contentColor = MaterialTheme.colorScheme.onSurface,
            scrimColor = Color(0x66000000),
            dragHandle = {
                BottomSheetDefaults.DragHandle(
                    color = pronInk.copy(alpha = 0.45f)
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
            properties = DialogProperties(
                usePlatformDefaultWidth = false,
                decorFitsSystemWindows = false
            )
        ) {
            val popupBg = if (isDarkReaderPaper) Color(0xFF1F1F23) else neoPaperSurfaceColor()
            val popupBorder = if (isDarkReaderPaper) NeoInkDark else neoInkBorderColor()
            val popupShadow = if (isDarkReaderPaper) NeoShadowDark else neoHardShadowColor()
            val cardShape = RoundedCornerShape(22.dp)

            NeoSpringPopupBackdrop(
                onDismissRequest = { showPillVoicePickerSheet = false },
                contentAlignment = Alignment.BottomCenter,
                scrimColor = Color(0x66000000),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 20.dp),
                transformOrigin = TransformOrigin(0.5f, 0.92f)
            ) {
                Box(
                    modifier = Modifier
                        .navigationBarsPadding()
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
        Dialog(
            onDismissRequest = { paragraphActionTarget = null },
            properties = DialogProperties(
                usePlatformDefaultWidth = false,
                decorFitsSystemWindows = false
            )
        ) {
            val dlgBg = if (isDarkReaderPaper) Color(0xFF1F1F23) else neoPaperSurfaceColor()
            val dlgBorder = if (isDarkReaderPaper) NeoInkDark else neoInkBorderColor()
            val dlgShadow = if (isDarkReaderPaper) NeoShadowDark else neoHardShadowColor()
            val dlgShape = RoundedCornerShape(20.dp)
            NeoSpringPopupBackdrop(
                onDismissRequest = { paragraphActionTarget = null },
                scrimColor = Color(0x66000000),
                contentPadding = PaddingValues(horizontal = 24.dp, vertical = 24.dp)
            ) {
                Box(
                    modifier = Modifier
                        .widthIn(max = 400.dp)
                        .fillMaxWidth()
                        .padding(end = 4.dp, bottom = 4.dp)
                        .neoHardOffsetShadow(
                            cornerRadius = 20.dp,
                            offsetX = 4.dp,
                            offsetY = 4.dp,
                            shadowColor = dlgShadow
                        )
                        .clip(dlgShape)
                        .background(dlgBg)
                        .border(1.6.dp, dlgBorder, dlgShape)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = {}
                        )
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(
                            text = "Thao tác đoạn văn",
                            fontSize = 16.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = if (isDarkReaderPaper) Color.White else NeoInkLight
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
                            NeoBrutalistPressBox(
                                onClick = {
                                    onToggleBookmark(
                                        readerState.currentChapterIndex,
                                        readerState.currentChapterTitle.ifBlank { "Chương ${readerState.currentChapterIndex + 1}" },
                                        actionParaIdx,
                                        excerpt
                                    )
                                    paragraphActionTarget = null
                                },
                                cornerRadius = 14.dp,
                                shadowOffset = 2.dp,
                                pressDepth = 1.6.dp,
                                borderWidth = 1.4.dp,
                                containerColor = if (isDarkReaderPaper) Color(0xFF2B2B30) else neoSecondaryPaperColor(),
                                borderColor = dlgBorder,
                                shadowColor = dlgShadow,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("reader_para_action_bookmark")
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 11.dp),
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
                                        color = if (isDarkReaderPaper) Color.White else NeoInkLight,
                                        maxLines = 1,
                                        softWrap = true,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f, fill = false)
                                    )
                                }
                            }
                            NeoBrutalistPressBox(
                                onClick = {
                                    paragraphActionTarget = null
                                    pendingNoteTarget = actionParaIdx to excerpt
                                },
                                cornerRadius = 14.dp,
                                shadowOffset = 2.dp,
                                pressDepth = 1.6.dp,
                                borderWidth = 1.4.dp,
                                containerColor = Color(0xFFA81E2B),
                                borderColor = dlgBorder,
                                shadowColor = dlgShadow,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("reader_para_action_note")
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 11.dp),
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
                                        maxLines = 1,
                                        softWrap = true,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f, fill = false)
                                    )
                                }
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
        Dialog(
            onDismissRequest = { pendingNoteTarget = null },
            properties = DialogProperties(
                usePlatformDefaultWidth = false,
                decorFitsSystemWindows = false
            )
        ) {
            val dlgBg = if (isDarkReaderPaper) Color(0xFF1F1F23) else neoPaperSurfaceColor()
            val dlgBorder = if (isDarkReaderPaper) NeoInkDark else neoInkBorderColor()
            val dlgShadow = if (isDarkReaderPaper) NeoShadowDark else neoHardShadowColor()
            val dlgShape = RoundedCornerShape(20.dp)
            NeoSpringPopupBackdrop(
                onDismissRequest = { pendingNoteTarget = null },
                scrimColor = Color(0x66000000),
                contentPadding = PaddingValues(horizontal = 24.dp, vertical = 24.dp)
            ) {
                Box(
                    modifier = Modifier
                        .widthIn(max = 420.dp)
                        .fillMaxWidth()
                        .padding(end = 4.dp, bottom = 4.dp)
                        .neoHardOffsetShadow(
                            cornerRadius = 20.dp,
                            offsetX = 4.dp,
                            offsetY = 4.dp,
                            shadowColor = dlgShadow
                        )
                        .clip(dlgShape)
                        .background(dlgBg)
                        .border(1.6.dp, dlgBorder, dlgShape)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = {}
                        )
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(
                            text = "Thêm ghi chú",
                            fontSize = 17.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = if (isDarkReaderPaper) Color.White else NeoInkLight
                        )
                        if (noteTarget.second.isNotBlank()) {
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = if (isDarkReaderPaper) Color(0xFF28282D) else neoSecondaryPaperColor(),
                                border = BorderStroke(1.dp, dlgBorder.copy(alpha = 0.45f))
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
            fontSize = (fontSize + 2.5f).coerceAtMost(48f).sp,
            lineHeight = ((fontSize + 2.5f).coerceAtMost(48f) * 1.28f).sp,
            letterSpacing = letterSpacingSp.sp,
            fontFamily = fontFamily,
            fontWeight = FontWeight.SemiBold,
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
    fontWeight: FontWeight = FontWeight.Normal,
    lineHeightMultiplier: Float = 1.45f,
    lineHeightSp: androidx.compose.ui.unit.TextUnit,
    letterSpacingSp: androidx.compose.ui.unit.TextUnit,
    fontFamily: FontFamily,
    inkColor: Color,
    isParagraphStart: Boolean = true,
    firstLineIndentDp: Dp = 24.dp,
    useFakeBold: Boolean = false,
    fakeBoldTypeface: android.graphics.Typeface? = null,
    highlighted: Boolean,
    activeSentenceText: String? = null,
    activeWordStartInParagraph: Int = -1,
    activeWordEndInParagraph: Int = -1,
    activeWordIndex: Int = -1,
    isInBreathPause: Boolean = false,
    sliceStartCharInParagraph: Int = 0,
    isDarkPaper: Boolean = false,
    horizontalMarginPx: Float = 0f,
    fullViewportWidthPx: Float = 0f,
    onClickAtCharOffset: (charOffsetInSlice: Int) -> Unit,
    onLongClick: (() -> Unit)? = null,
    onPagedTapZone: ((tapFraction: Float, charOffsetInSlice: Int) -> Unit)? = null
) {
    // Vệt sáng từng chữ sắc nét (tông vàng hổ phách nổi bật trên cả nền sáng và nền tối), không tô đen/xanh cả đoạn
    val wordHighlightBg = if (isDarkPaper) {
        if (isInBreathPause) Color(0x6AF5B82E) else Color(0x78F5B82E)
    } else {
        if (isInBreathPause) Color(0x6CF5B82E) else Color(0x7AF5B82E)
    }
    val fallbackSentenceHighlightBg = IosOrange.copy(alpha = 0.24f)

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

    // Ánh xạ chỉ số từ gốc trên đoạn đang đọc để đồng bộ tuyệt đối 1-1 với bộ tách ngữ nghĩa PHẦN 5
    val cachedTargetWordSpans = remember(highlightTargetText, highlighted, sliceStartCharInParagraph) {
        if (highlighted && sliceStartCharInParagraph == 0 && highlightTargetText.isNotEmpty()) {
            TtsWordHighlightTracker.extractWordSpans(highlightTargetText)
        } else {
            emptyList()
        }
    }

    // Tính dải ký tự cục bộ của từ đang phát (ưu tiên chỉ số từ gốc -> biên ký tự gốc -> fallback câu)
    val resolvedLocalHighlightRange = remember(
        highlightTargetText,
        highlighted,
        cachedTargetWordSpans,
        activeWordIndex,
        activeWordStartInParagraph,
        activeWordEndInParagraph,
        sliceStartCharInParagraph
    ) {
        if (!highlighted || highlightTargetText.isEmpty()) {
            null
        } else {
            val indexedSpan = if (sliceStartCharInParagraph == 0 && activeWordIndex in cachedTargetWordSpans.indices) {
                cachedTargetWordSpans[activeWordIndex]
            } else {
                null
            }
            if (indexedSpan != null &&
                indexedSpan.startInParagraph in 0 until highlightTargetText.length &&
                indexedSpan.endInParagraph > indexedSpan.startInParagraph
            ) {
                val safeStart = indexedSpan.startInParagraph.coerceIn(0, highlightTargetText.length)
                val safeEnd = indexedSpan.endInParagraph.coerceIn(safeStart, highlightTargetText.length)
                if (safeEnd > safeStart) safeStart to safeEnd else null
            } else {
                val localWordStart = activeWordStartInParagraph - sliceStartCharInParagraph
                val localWordEnd = activeWordEndInParagraph - sliceStartCharInParagraph
                if (activeWordStartInParagraph >= 0 &&
                    localWordEnd > localWordStart &&
                    localWordStart < highlightTargetText.length &&
                    localWordEnd > 0
                ) {
                    val safeStart = localWordStart.coerceIn(0, highlightTargetText.length)
                    val safeEnd = localWordEnd.coerceIn(safeStart, highlightTargetText.length)
                    if (safeEnd > safeStart) safeStart to safeEnd else null
                } else {
                    null
                }
            }
        }
    }

    val annotated = remember(
        highlightTargetText,
        highlighted,
        activeSentenceText,
        resolvedLocalHighlightRange,
        wordHighlightBg,
        fallbackSentenceHighlightBg
    ) {
        if (!highlighted || highlightTargetText.isEmpty()) {
            null
        } else if (resolvedLocalHighlightRange != null) {
            buildAnnotatedString {
                append(highlightTargetText)
                addStyle(
                    style = SpanStyle(
                        background = wordHighlightBg,
                        fontWeight = FontWeight.ExtraBold
                    ),
                    start = resolvedLocalHighlightRange.first,
                    end = resolvedLocalHighlightRange.second
                )
            }
        } else if (!activeSentenceText.isNullOrBlank()) {
            val matchRange = findActiveSentenceRange(highlightTargetText, activeSentenceText)
            if (matchRange != null) {
                buildAnnotatedString {
                    append(highlightTargetText)
                    addStyle(
                        style = SpanStyle(
                            background = fallbackSentenceHighlightBg,
                            fontWeight = FontWeight.SemiBold
                        ),
                        start = matchRange.first,
                        end = matchRange.last + 1
                    )
                }
            } else {
                null
            }
        } else {
            null
        }
    }

    val latestOnPagedTapZone by rememberUpdatedState(onPagedTapZone)
    val latestOnClickAtCharOffset by rememberUpdatedState(onClickAtCharOffset)
    val latestOnLongClick by rememberUpdatedState(onLongClick)

    var primaryTextLayout by remember(effectiveSingleText) { mutableStateOf<TextLayoutResult?>(null) }
    var bilingualViTextLayout by remember(translatedText) { mutableStateOf<TextLayoutResult?>(null) }

    fun resolveTapCharOffset(layout: TextLayoutResult?, tapOffset: Offset, targetLen: Int): Int {
        if (layout == null || targetLen <= 0) return 0
        return runCatching {
            layout.getOffsetForPosition(tapOffset).coerceIn(0, targetLen - 1)
        }.getOrDefault(0)
    }

    val density = LocalDensity.current
    val paragraphIndent = remember(isParagraphStart, firstLineIndentDp, density) {
        if (isParagraphStart && firstLineIndentDp > 0.dp) {
            TextIndent(firstLine = with(density) { firstLineIndentDp.toSp() })
        } else {
            TextIndent.None
        }
    }
    val effectiveIndentDp = if (isParagraphStart) firstLineIndentDp else 0.dp

    // Tính nhanh dải tô sáng (dùng chung cho cả FakeBoldNativeParagraphText khi font ngoài chỉ có 1 độ đậm)
    val nativeHighlightSpan = remember(
        highlightTargetText,
        highlighted,
        activeSentenceText,
        resolvedLocalHighlightRange,
        wordHighlightBg,
        fallbackSentenceHighlightBg
    ) {
        if (!highlighted || highlightTargetText.isEmpty()) {
            Triple(-1, -1, Color.Transparent)
        } else if (resolvedLocalHighlightRange != null) {
            Triple(resolvedLocalHighlightRange.first, resolvedLocalHighlightRange.second, wordHighlightBg)
        } else if (!activeSentenceText.isNullOrBlank()) {
            val matchRange = findActiveSentenceRange(highlightTargetText, activeSentenceText)
            if (matchRange != null) Triple(matchRange.first, matchRange.last + 1, fallbackSentenceHighlightBg)
            else Triple(-1, -1, Color.Transparent)
        } else {
            Triple(-1, -1, Color.Transparent)
        }
    }

    // Bỏ bóng đổ "in nổi" (LetterpressInkShadow): nó làm nét chữ dày gấp đôi và nhòe. Chữ vẽ thẳng, sắc nét.
    val letterpressShadow: androidx.compose.ui.graphics.Shadow? = null
    val justifiedParagraphStyle = remember(paragraphIndent, letterpressShadow) {
        TextStyle(
            textAlign = TextAlign.Justify,
            lineBreak = LineBreak.Paragraph,
            hyphens = Hyphens.None,
            textIndent = paragraphIndent,
            shadow = letterpressShadow,
            platformStyle = PlatformTextStyle(includeFontPadding = false)
        )
    }

    if (translationMode == ReaderTranslationMode.BILINGUAL) {
        val viFontSize = (fontSize * 0.88f).coerceAtLeast(12f)
        val viLineHeightSp = (viFontSize * lineHeightMultiplier).sp
        val viInk = inkColor.copy(alpha = 0.86f)
        val hasVietnamese = !translatedText.isNullOrBlank()
        val viAccentColor = if (highlighted) IosBlue.copy(alpha = 0.85f) else IosBlue.copy(alpha = 0.36f)

        val bilingualTapModifier = Modifier.pointerInput(horizontalMarginPx, fullViewportWidthPx) {
            detectTapGestures(
                onTap = { offset ->
                    val charOffset = resolveTapCharOffset(bilingualViTextLayout, offset, translatedText.orEmpty().length)
                    if (latestOnPagedTapZone != null) {
                        val w = if (fullViewportWidthPx > 1f) fullViewportWidthPx else size.width.coerceAtLeast(1).toFloat()
                        val gx = if (fullViewportWidthPx > 1f) horizontalMarginPx + offset.x else offset.x
                        latestOnPagedTapZone?.invoke((gx / w).coerceIn(0f, 1f), charOffset)
                    } else {
                        latestOnClickAtCharOffset(charOffset)
                    }
                },
                onLongPress = { latestOnLongClick?.invoke() }
            )
        }

        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            // Đoạn gốc ngoại ngữ phía trên
            if (useFakeBold && fakeBoldTypeface != null) {
                FakeBoldNativeParagraphText(
                    text = text,
                    typeface = fakeBoldTypeface,
                    fontSizeSp = fontSize,
                    lineHeightMultiplier = lineHeightMultiplier,
                    letterSpacingSp = letterSpacingSp.value,
                    inkColor = inkColor,
                    firstLineIndentDp = effectiveIndentDp,
                    horizontalMarginPx = horizontalMarginPx,
                    fullViewportWidthPx = fullViewportWidthPx,
                    isDarkPaper = isDarkPaper,
                    onTapAtPosition = { fraction, _ ->
                        if (latestOnPagedTapZone != null) {
                            latestOnPagedTapZone?.invoke(fraction, 0)
                        } else {
                            latestOnClickAtCharOffset(0)
                        }
                    },
                    onLongPress = { latestOnLongClick?.invoke() }
                )
            } else {
                Text(
                    text = text,
                    fontSize = fontSize.sp,
                    fontWeight = fontWeight,
                    lineHeight = lineHeightSp,
                    letterSpacing = letterSpacingSp,
                    fontFamily = fontFamily,
                    color = inkColor,
                    style = justifiedParagraphStyle,
                    modifier = Modifier
                        .fillMaxWidth()
                        .pointerInput(horizontalMarginPx, fullViewportWidthPx) {
                            detectTapGestures(
                                onTap = { offset ->
                                    if (latestOnPagedTapZone != null) {
                                        val w = if (fullViewportWidthPx > 1f) fullViewportWidthPx else size.width.coerceAtLeast(1).toFloat()
                                        val gx = if (fullViewportWidthPx > 1f) horizontalMarginPx + offset.x else offset.x
                                        latestOnPagedTapZone?.invoke((gx / w).coerceIn(0f, 1f), 0)
                                    } else {
                                        latestOnClickAtCharOffset(0)
                                    }
                                },
                                onLongPress = { latestOnLongClick?.invoke() }
                            )
                        }
                )
            }

            // Đoạn dịch Tiếng Việt song song ngay bên dưới (chạm đúng từng chữ để đọc tiếp từ từ đó)
            if (hasVietnamese) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 2.dp, vertical = 1.dp),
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
                    if (useFakeBold && fakeBoldTypeface != null) {
                        FakeBoldNativeParagraphText(
                            text = translatedText.orEmpty(),
                            typeface = fakeBoldTypeface,
                            fontSizeSp = viFontSize,
                            lineHeightMultiplier = lineHeightMultiplier,
                            letterSpacingSp = letterSpacingSp.value,
                            inkColor = viInk,
                            firstLineIndentDp = effectiveIndentDp,
                            highlightStart = nativeHighlightSpan.first,
                            highlightEnd = nativeHighlightSpan.second,
                            highlightBgColor = nativeHighlightSpan.third,
                            horizontalMarginPx = horizontalMarginPx,
                            fullViewportWidthPx = fullViewportWidthPx,
                            isDarkPaper = isDarkPaper,
                            onTapAtPosition = { fraction, charOffset ->
                                if (latestOnPagedTapZone != null) {
                                    latestOnPagedTapZone?.invoke(fraction, charOffset)
                                } else {
                                    latestOnClickAtCharOffset(charOffset)
                                }
                            },
                            onLongPress = { latestOnLongClick?.invoke() },
                            modifier = Modifier.weight(1f)
                        )
                    } else if (annotated != null) {
                        Text(
                            text = annotated,
                            fontSize = viFontSize.sp,
                            fontWeight = fontWeight,
                            lineHeight = viLineHeightSp,
                            letterSpacing = letterSpacingSp,
                            fontFamily = fontFamily,
                            color = viInk,
                            style = justifiedParagraphStyle,
                            onTextLayout = { bilingualViTextLayout = it },
                            modifier = Modifier
                                .weight(1f)
                                .then(bilingualTapModifier)
                        )
                    } else {
                        Text(
                            text = translatedText.orEmpty(),
                            fontSize = viFontSize.sp,
                            fontWeight = fontWeight,
                            lineHeight = viLineHeightSp,
                            letterSpacing = letterSpacingSp,
                            fontFamily = fontFamily,
                            color = viInk,
                            style = justifiedParagraphStyle,
                            onTextLayout = { bilingualViTextLayout = it },
                            modifier = Modifier
                                .weight(1f)
                                .then(bilingualTapModifier)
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

    // Font ngoài người dùng tự nhập chỉ có 1 độ đậm -> tự động bật isFakeBoldText = true khi chọn Đậm
    if (useFakeBold && fakeBoldTypeface != null) {
        FakeBoldNativeParagraphText(
            text = effectiveSingleText,
            typeface = fakeBoldTypeface,
            fontSizeSp = fontSize,
            lineHeightMultiplier = lineHeightMultiplier,
            letterSpacingSp = letterSpacingSp.value,
            inkColor = effectiveInk,
            firstLineIndentDp = effectiveIndentDp,
            highlightStart = nativeHighlightSpan.first,
            highlightEnd = nativeHighlightSpan.second,
            highlightBgColor = nativeHighlightSpan.third,
            horizontalMarginPx = horizontalMarginPx,
            fullViewportWidthPx = fullViewportWidthPx,
            isDarkPaper = isDarkPaper,
            onTapAtPosition = { fraction, charOffset ->
                if (latestOnPagedTapZone != null) {
                    latestOnPagedTapZone?.invoke(fraction, charOffset)
                } else {
                    latestOnClickAtCharOffset(charOffset)
                }
            },
            onLongPress = { latestOnLongClick?.invoke() }
        )
        return
    }

    val textTapModifier = Modifier
        .fillMaxWidth()
        .pointerInput(horizontalMarginPx, fullViewportWidthPx) {
            detectTapGestures(
                onTap = { offset ->
                    val charOffset = resolveTapCharOffset(primaryTextLayout, offset, effectiveSingleText.length)
                    if (latestOnPagedTapZone != null) {
                        val w = if (fullViewportWidthPx > 1f) fullViewportWidthPx else size.width.coerceAtLeast(1).toFloat()
                        val gx = if (fullViewportWidthPx > 1f) horizontalMarginPx + offset.x else offset.x
                        latestOnPagedTapZone?.invoke((gx / w).coerceIn(0f, 1f), charOffset)
                    } else {
                        latestOnClickAtCharOffset(charOffset)
                    }
                },
                onLongPress = { latestOnLongClick?.invoke() }
            )
        }

    if (annotated != null) {
        Text(
            text = annotated,
            fontSize = fontSize.sp,
            fontWeight = fontWeight,
            lineHeight = lineHeightSp,
            letterSpacing = letterSpacingSp,
            fontFamily = fontFamily,
            color = effectiveInk,
            style = justifiedParagraphStyle,
            onTextLayout = { primaryTextLayout = it },
            modifier = textTapModifier
        )
    } else {
        Text(
            text = effectiveSingleText,
            fontSize = fontSize.sp,
            fontWeight = fontWeight,
            lineHeight = lineHeightSp,
            letterSpacing = letterSpacingSp,
            fontFamily = fontFamily,
            color = effectiveInk,
            style = justifiedParagraphStyle,
            onTextLayout = { primaryTextLayout = it },
            modifier = textTapModifier
        )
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
 * Thanh điều khiển Nghe Sách Mini dạng viên thuốc nổi khối trong suốt (Raised Translucent 3D Glass Pill),
 * chiều cao gấp ~1.5x bản cũ (`minHeight = 74.dp`) để thao tác thoải mái và nhìn xuyên qua nền giấy sách:
 * - Cụm phát: Lùi (|<) | Phát/Tạm dừng (Giọt nước xanh Cobalt #1D5CD6) | Tiến (>|)
 * - Tốc độ (1.0x), Giọng đọc, Hẹn giờ tự tắt và nút Đóng (X)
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
    val menuCardBg = if (isDarkReaderPaper) Color(0xFF1F1F23) else Color(0xFFFAF7F0)
    val inkColor = if (isDarkReaderPaper) Color(0xFFF5F2EB) else NeoInkLight
    val borderColor = if (isDarkReaderPaper) NeoInkDark else NeoInkLight
    val shadowColor = if (isDarkReaderPaper) NeoShadowDark else NeoShadowLight
    var showSpeedMenu by remember { mutableStateOf(false) }
    var showTimerMenu by remember { mutableStateOf(false) }

    ReaderTranslucentGlassPillContainer(
        isDarkReaderPaper = isDarkReaderPaper,
        cornerRadius = 24.dp,
        modifier = Modifier
            .widthIn(max = 368.dp)
            .height(48.dp)
            .testTag("reader_floating_audio_pill")
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            ReaderGlassInnerButton(
                onClick = onPrevParagraph,
                isDarkReaderPaper = isDarkReaderPaper,
                isCircle = true,
                modifier = Modifier
                    .size(34.dp)
                    .testTag("audio_prev_button")
            ) {
                Icon(
                    imageVector = Icons.Rounded.SkipPrevious,
                    contentDescription = "Lùi đoạn",
                    tint = inkColor,
                    modifier = Modifier.size(17.dp)
                )
            }

            ReaderGlassInnerButton(
                onClick = onTogglePlayPause,
                isDarkReaderPaper = isDarkReaderPaper,
                isCircle = true,
                accentColor = IosBlue,
                filledAccent = true,
                modifier = Modifier
                    .size(38.dp)
                    .testTag("audio_play_pause_button")
            ) {
                Icon(
                    imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                    contentDescription = if (isPlaying) "Tạm dừng" else "Phát",
                    tint = Color.White,
                    modifier = Modifier.size(21.dp)
                )
            }

            ReaderGlassInnerButton(
                onClick = onNextParagraph,
                isDarkReaderPaper = isDarkReaderPaper,
                isCircle = true,
                modifier = Modifier
                    .size(34.dp)
                    .testTag("audio_next_button")
            ) {
                Icon(
                    imageVector = Icons.Rounded.SkipNext,
                    contentDescription = "Tới đoạn",
                    tint = inkColor,
                    modifier = Modifier.size(17.dp)
                )
            }

            Box(
                modifier = Modifier
                    .padding(horizontal = 1.dp)
                    .width(1.dp)
                    .height(20.dp)
                    .background(inkColor.copy(alpha = 0.22f))
            )

            // Speed Pill (xổ lên danh sách chọn số tốc độ bước 0.1)
            Box {
                ReaderGlassInnerButton(
                    onClick = { showSpeedMenu = true },
                    isDarkReaderPaper = isDarkReaderPaper,
                    isCircle = false,
                    accentColor = if (showSpeedMenu) IosOrange else null,
                    modifier = Modifier
                        .height(34.dp)
                        .testTag("audio_speed_button")
                ) {
                    Row(
                        modifier = Modifier.padding(start = 6.dp, end = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(1.dp)
                    ) {
                        Text(
                            text = LibraryManager.formatSpeechRate(speechRate),
                            fontSize = 11.sp,
                            lineHeight = 13.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = inkColor,
                            maxLines = 1,
                            softWrap = false
                        )
                        Icon(
                            imageVector = Icons.Rounded.UnfoldMore,
                            contentDescription = "Chọn tốc độ đọc",
                            tint = inkColor.copy(alpha = 0.72f),
                            modifier = Modifier.size(11.dp)
                        )
                    }
                }

                Neo3DDropdownMenu(
                    expanded = showSpeedMenu,
                    onDismissRequest = { showSpeedMenu = false },
                    containerColor = menuCardBg,
                    borderColor = borderColor,
                    shadowColor = shadowColor,
                    modifier = Modifier
                        .widthIn(min = 128.dp, max = 180.dp)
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

            // Voice Pill (mở cửa sổ chọn giọng đọc)
            ReaderGlassInnerButton(
                onClick = onOpenVoicePicker,
                isDarkReaderPaper = isDarkReaderPaper,
                isCircle = false,
                modifier = Modifier
                    .weight(1f, fill = false)
                    .height(34.dp)
                    .widthIn(min = 44.dp, max = 82.dp)
                    .testTag("audio_voice_button")
            ) {
                Row(
                    modifier = Modifier.padding(start = 6.dp, end = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(1.dp)
                ) {
                    Text(
                        text = voiceLabel,
                        fontSize = 11.sp,
                        lineHeight = 13.sp,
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
                        modifier = Modifier.size(11.dp)
                    )
                }
            }

            // Sleep Timer Translucent Droplet Button
            Box {
                ReaderGlassInnerButton(
                    onClick = { showTimerMenu = true },
                    isDarkReaderPaper = isDarkReaderPaper,
                    isCircle = sleepTimerBadge == null,
                    accentColor = if (sleepTimerActive) IosOrange else null,
                    modifier = Modifier
                        .then(
                            if (sleepTimerBadge == null) Modifier.size(34.dp) else Modifier.height(34.dp)
                        )
                        .testTag("audio_sleep_timer_button")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = if (sleepTimerBadge != null) 6.dp else 0.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Timer,
                            contentDescription = "Hẹn giờ tự tắt nghe sách",
                            tint = if (sleepTimerActive) IosOrange else inkColor,
                            modifier = Modifier.size(15.dp)
                        )
                        if (sleepTimerBadge != null) {
                            Text(
                                text = sleepTimerBadge,
                                fontSize = 10.sp,
                                lineHeight = 12.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = inkColor,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                }

                Neo3DDropdownMenu(
                    expanded = showTimerMenu,
                    onDismissRequest = { showTimerMenu = false },
                    containerColor = menuCardBg,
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

            // Stop & Close Translucent Circle Button (X)
            ReaderGlassInnerButton(
                onClick = onStopAndClose,
                isDarkReaderPaper = isDarkReaderPaper,
                isCircle = true,
                modifier = Modifier
                    .size(34.dp)
                    .testTag("audio_stop_button")
            ) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = "Dừng đọc sách",
                    tint = inkColor,
                    modifier = Modifier.size(16.dp)
                )
            }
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
    val isVieNeu = readerPrefs.ttsEngineType.isVieNeu
    if (isVieNeu) {
        VieNeuVoiceLibraryContent(
            voices = vieNeuVoices,
            selectedVoiceName = readerPrefs.activeVieNeuVoiceName,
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
    val selectedBg = if (isDarkReaderPaper) Color(0xFF1F3354) else Color(0xFFE7F0FF)
    val selectedTitleColor = if (isDarkReaderPaper) Color(0xFF93C5FD) else IosBlue
    val selectedDescColor = if (isDarkReaderPaper) Color(0xFFD5E3FA) else Color(0xFF334155)
    val borderCol = if (isDarkReaderPaper) NeoInkDark else neoInkBorderColor()
    val shadowCol = if (isDarkReaderPaper) NeoShadowDark else neoHardShadowColor()
    val primaryInk = if (isDarkReaderPaper) Color(0xFFF4F1EA) else NeoInkLight
    val secondaryInk = if (isDarkReaderPaper) Color(0xFFA1A1AA) else MaterialTheme.colorScheme.onSurfaceVariant

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 12.dp)
            .testTag("reader_pill_voice_picker_sheet"),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.weight(1f)
            ) {
                Box(
                    modifier = Modifier
                        .size(30.dp)
                        .clip(CircleShape)
                        .background(IosBlue.copy(alpha = 0.16f))
                        .border(1.2.dp, borderCol, CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.RecordVoiceOver,
                        contentDescription = null,
                        tint = IosBlue,
                        modifier = Modifier.size(16.dp)
                    )
                }
                Text(
                    text = "Thư viện giọng",
                    fontSize = 15.sp,
                    lineHeight = 19.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = primaryInk,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .weight(1f)
                        .padding(end = 6.dp)
                )
            }
            NeoBrutalistPressBox(
                onClick = onClose,
                isCircle = true,
                shadowOffset = 1.5.dp,
                pressDepth = 1.dp,
                borderWidth = 1.3.dp,
                containerColor = itemBg,
                borderColor = borderCol,
                shadowColor = shadowCol,
                modifier = Modifier
                    .size(32.dp)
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

        HorizontalDivider(thickness = 0.8.dp, color = borderCol.copy(alpha = 0.22f))

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 380.dp)
                .verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.Start,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            ReaderVoiceProfile.entries.forEach { profile ->
                val selected = profile == readerPrefs.voiceProfile
                NeoBrutalistPressBox(
                    onClick = { onSelectNarratorVoice(profile) },
                    cornerRadius = 18.dp,
                    shadowOffset = if (selected) 2.dp else 1.5.dp,
                    pressDepth = 1.dp,
                    borderWidth = if (selected) 1.6.dp else 1.2.dp,
                    containerColor = if (selected) selectedBg else itemBg,
                    borderColor = if (selected) IosBlue else borderCol,
                    shadowColor = shadowCol,
                    contentAlignment = Alignment.CenterStart,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("pill_voice_option_${profile.storageKey}")
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Text(
                                text = profile.displayName,
                                fontSize = 14.sp,
                                lineHeight = 18.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = if (selected) selectedTitleColor else primaryInk,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = if (profile.isMale) "Giọng Nam • TTS Offline" else "Giọng Nữ • TTS Offline",
                                fontSize = 12.sp,
                                lineHeight = 15.5.sp,
                                color = if (selected) selectedDescColor else secondaryInk,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        if (selected) {
                            Box(
                                modifier = Modifier
                                    .size(24.dp)
                                    .clip(CircleShape)
                                    .background(IosBlue),
                                contentAlignment = Alignment.Center
                            ) {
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
    onSelectFontWeight: (ReaderFontWeight) -> Unit,
    onSetFontSize: (Float) -> Unit,
    onDecreaseFont: () -> Unit,
    onIncreaseFont: () -> Unit,
    onSelectScrollDirection: (ReaderScrollDirection) -> Unit,
    onSelectHorizontalPageEffect: (HorizontalPageEffect) -> Unit,
    onSetPageTurnSpeed: (Float) -> Unit,
    onResetPageTurnSpeed: () -> Unit,
    onDecreaseMargin: () -> Unit,
    onIncreaseMargin: () -> Unit,
    onSetTopMargin: (Float) -> Unit,
    onDecreaseTopMargin: () -> Unit,
    onIncreaseTopMargin: () -> Unit,
    onSetBottomMargin: (Float) -> Unit,
    onDecreaseBottomMargin: () -> Unit,
    onIncreaseBottomMargin: () -> Unit,
    onDecreaseLineHeight: () -> Unit,
    onIncreaseLineHeight: () -> Unit,
    onSetParagraphSpacing: (Float) -> Unit,
    onDecreaseParagraphSpacing: () -> Unit,
    onIncreaseParagraphSpacing: () -> Unit,
    onDecreaseLetterSpacing: () -> Unit,
    onIncreaseLetterSpacing: () -> Unit,
    onSelectTheme: (ReaderPaperTheme) -> Unit,
    onImportCustomPaperBgClick: () -> Unit = {},
    onClearCustomPaperBg: () -> Unit = {},
    onSetCustomPaperBgOverlayAlpha: (Float) -> Unit = {},
    onSetCustomPaperBgOverlayDark: (Boolean) -> Unit = {},
    onClose: () -> Unit = {}
) {
    val sheetShape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)
    val cardBg = neoPaperSurfaceColor()
    val trayBg = neoSecondaryPaperColor()
    val inkBorder = neoInkBorderColor()
    val hardShadow = neoHardShadowColor()
    val primaryInk = MaterialTheme.colorScheme.onSurface
    val secondaryInk = MaterialTheme.colorScheme.onSurfaceVariant

    val density = LocalDensity.current
    val dismissThresholdPx = remember(density) { with(density) { 68.dp.toPx() } }
    val dismissSlideOffPx = remember(density) { with(density) { 520.dp.toPx() } }
    val dragOffsetY = remember { Animatable(0f) }
    val sheetScope = rememberCoroutineScope()
    val contentScrollState = rememberScrollState()
    val latestOnClose by rememberUpdatedState(onClose)

    fun settleOrDismissSheet(flingVelocityY: Float = 0f) {
        val currentOffset = dragOffsetY.value
        val shouldDismiss = currentOffset >= dismissThresholdPx ||
            (currentOffset > 12f && flingVelocityY > 650f)
        sheetScope.launch {
            if (shouldDismiss) {
                dragOffsetY.animateTo(
                    targetValue = dismissSlideOffPx,
                    animationSpec = tween(durationMillis = 165)
                )
                latestOnClose()
            } else {
                dragOffsetY.animateTo(
                    targetValue = 0f,
                    animationSpec = spring(dampingRatio = 0.84f, stiffness = 460f)
                )
            }
        }
    }

    val sheetPullDismissNestedScroll = remember(dismissThresholdPx) {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (source == NestedScrollSource.UserInput && available.y < 0f && dragOffsetY.value > 0f) {
                    val consumedY = maxOf(available.y, -dragOffsetY.value)
                    sheetScope.launch {
                        dragOffsetY.snapTo((dragOffsetY.value + consumedY).coerceAtLeast(0f))
                    }
                    return Offset(0f, consumedY)
                }
                return Offset.Zero
            }

            override fun onPostScroll(
                consumed: Offset,
                available: Offset,
                source: NestedScrollSource
            ): Offset {
                if (source == NestedScrollSource.UserInput && available.y > 0f && contentScrollState.value == 0) {
                    sheetScope.launch {
                        dragOffsetY.snapTo((dragOffsetY.value + available.y).coerceAtLeast(0f))
                    }
                    return Offset(0f, available.y)
                }
                return Offset.Zero
            }

            override suspend fun onPreFling(available: Velocity): Velocity {
                if (dragOffsetY.value > 0f) {
                    settleOrDismissSheet(flingVelocityY = available.y)
                    return available
                }
                return Velocity.Zero
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .graphicsLayer {
                translationY = dragOffsetY.value
            }
            .nestedScroll(sheetPullDismissNestedScroll)
            .clip(sheetShape)
            .background(cardBg)
            .border(1.5.dp, inkBorder, sheetShape)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = {}
            )
            .navigationBarsPadding()
            .testTag("reader_appearance_popover")
    ) {
        // Thanh kéo (Drag handle) + tiêu đề có thể kéo xuống để đóng mượt như Cài đặt nghe sách
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .pointerInput(dismissThresholdPx) {
                    var lastDragDelta = 0f
                    detectVerticalDragGestures(
                        onDragStart = { lastDragDelta = 0f },
                        onVerticalDrag = { _, dragAmount ->
                            lastDragDelta = dragAmount
                            sheetScope.launch {
                                dragOffsetY.snapTo((dragOffsetY.value + dragAmount).coerceAtLeast(0f))
                            }
                        },
                        onDragEnd = {
                            settleOrDismissSheet(flingVelocityY = if (lastDragDelta > 12f) 1100f else 0f)
                        },
                        onDragCancel = {
                            settleOrDismissSheet(0f)
                        }
                    )
                }
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp, bottom = 2.dp),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .width(38.dp)
                        .height(4.dp)
                        .clip(RoundedCornerShape(50))
                        .background(inkBorder.copy(alpha = 0.35f))
                )
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                Text(
                    text = "Cài đặt hiển thị",
                    fontSize = 14.5.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = primaryInk,
                    maxLines = 1,
                    softWrap = true
                )
            }
        }
        HorizontalDivider(thickness = 0.8.dp, color = MaterialTheme.colorScheme.outline)

        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(contentScrollState)
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // 0. Chọn Font chữ (Mở khung danh sách cuộn dọc độc lập mượt mà qua toàn bộ font)
            var fontMenuExpanded by remember { mutableStateOf(false) }
            val allFontOptions = remember(customFonts) { ReaderFontRegistry.allFontOptions(customFonts) }
            val currentFontName = remember(prefs.fontId, customFonts) {
                ReaderFontRegistry.findFontDisplayName(prefs.fontId, customFonts)
            }
            Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Font chữ",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = primaryInk,
                        softWrap = true,
                        modifier = Modifier.weight(1f)
                    )
                    NeoBrutalistPressBox(
                        onClick = { fontMenuExpanded = !fontMenuExpanded },
                        isPill = true,
                        shadowOffset = 2.dp,
                        pressDepth = 1.5.dp,
                        borderWidth = 1.5.dp,
                        containerColor = if (fontMenuExpanded) IosBlue else trayBg,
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
                                color = if (fontMenuExpanded) Color.White else IosBlue,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.widthIn(max = 120.dp)
                            )
                            Icon(
                                imageVector = if (fontMenuExpanded) {
                                    Icons.Rounded.KeyboardArrowUp
                                } else {
                                    Icons.Rounded.KeyboardArrowDown
                                },
                                contentDescription = "Chọn font chữ",
                                tint = if (fontMenuExpanded) Color.White else IosBlue,
                                modifier = Modifier.size(14.dp)
                            )
                        }
                    }
                }

                AnimatedVisibility(visible = fontMenuExpanded) {
                    val fontListScrollLock = remember {
                        object : NestedScrollConnection {
                            override fun onPostScroll(
                                consumed: Offset,
                                available: Offset,
                                source: NestedScrollSource
                            ): Offset = available

                            override suspend fun onPostFling(
                                consumed: Velocity,
                                available: Velocity
                            ): Velocity = available
                        }
                    }
                    val fontTrayShape = RoundedCornerShape(12.dp)
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 216.dp)
                            .clip(fontTrayShape)
                            .background(trayBg)
                            .border(1.2.dp, inkBorder, fontTrayShape)
                            .nestedScroll(fontListScrollLock)
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 216.dp)
                                .verticalScroll(rememberScrollState())
                                .padding(vertical = 4.dp)
                                .testTag("reader_font_scroll_list")
                        ) {
                            LiquidDropletSelectionContainer(
                                selectedKey = prefs.fontId,
                                accentColor = IosBlue,
                                cornerRadius = 10.dp,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                            Column(modifier = Modifier.fillMaxWidth()) {
                            allFontOptions.forEachIndexed { idx, fontOpt ->
                                val selected = prefs.fontId == fontOpt.id
                                val itemFamily = remember(fontOpt.id, customFonts) {
                                    ReaderFontRegistry.resolveFontFamily(fontOpt.id, customFonts)
                                }
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .liquidDropletOption(fontOpt.id)
                                        .clip(RoundedCornerShape(10.dp))
                                        .clickable(
                                            interactionSource = remember { MutableInteractionSource() },
                                            indication = null
                                        ) {
                                            onSelectFont(fontOpt.id)
                                        }
                                        .padding(horizontal = 10.dp, vertical = 8.dp)
                                        .testTag("reader_font_option_${fontOpt.id}"),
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
                                            fontWeight = if (selected) FontWeight.ExtraBold else FontWeight.Medium,
                                            color = primaryInk,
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
                                            contentDescription = "Đang chọn",
                                            tint = IosBlue,
                                            modifier = Modifier.size(15.dp)
                                        )
                                    }
                                }
                                if (idx < allFontOptions.lastIndex) {
                                    HorizontalDivider(
                                        modifier = Modifier.padding(horizontal = 10.dp),
                                        thickness = 0.6.dp,
                                        color = MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)
                                    )
                                }
                            }
                            }
                            }
                        }
                    }
                }
            }

            // 0a. Độ đậm chữ tinh gọn đúng 3 chế độ: Mảnh (300) / Đậm vừa (400) / Đậm (600)
            val currentPreviewFamily = remember(prefs.fontId, customFonts) {
                ReaderFontRegistry.resolveFontFamily(prefs.fontId, customFonts)
            }
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "Độ đậm chữ",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    color = primaryInk
                )
                LiquidDropletSelectionContainer(
                    selectedKey = prefs.fontWeight,
                    accentColor = IosBlue,
                    cornerRadius = 12.dp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(trayBg)
                        .border(1.3.dp, inkBorder, RoundedCornerShape(14.dp))
                        .padding(3.dp)
                ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    ReaderFontWeight.entries.forEach { weightOpt ->
                        val selected = prefs.fontWeight == weightOpt
                        val previewWeight = ReaderFontRegistry.toComposeFontWeight(weightOpt)
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(38.dp)
                                .liquidDropletOption(weightOpt)
                                .clip(RoundedCornerShape(11.dp))
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null
                                ) { onSelectFontWeight(weightOpt) }
                                .testTag("reader_font_weight_${weightOpt.storageKey}"),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(horizontal = 4.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center
                            ) {
                                Text(
                                    text = weightOpt.label,
                                    fontSize = 11.sp,
                                    lineHeight = 12.5.sp,
                                    fontFamily = currentPreviewFamily,
                                    fontWeight = if (selected) FontWeight.ExtraBold else previewWeight,
                                    color = if (selected) primaryInk else secondaryInk,
                                    maxLines = 1,
                                    softWrap = true,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "${weightOpt.numericWeight}",
                                    fontSize = 8.5.sp,
                                    lineHeight = 9.5.sp,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                    color = if (selected) primaryInk.copy(alpha = 0.78f) else secondaryInk,
                                    maxLines = 1
                                )
                            }
                        }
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
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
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
                            color = primaryInk,
                            softWrap = true,
                            modifier = Modifier.weight(1f)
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
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text(
                                        text = mode.label,
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = if (isSelected) Color.White else primaryInk,
                                        maxLines = 1,
                                        softWrap = true,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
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

            // 1. Cỡ chữ (13..48 sp): Tiêu đề bên trái, nút giảm - số - nút tăng gọn bên phải
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Cỡ chữ",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    color = primaryInk,
                    softWrap = true,
                    modifier = Modifier.weight(1f)
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val canDecrease = prefs.fontSizeSp > LibraryManager.MIN_FONT_SIZE_SP
                    val canIncrease = prefs.fontSizeSp < LibraryManager.MAX_FONT_SIZE_SP
                    NeoBrutalistPressBox(
                        onClick = onDecreaseFont,
                        enabled = canDecrease,
                        isCircle = true,
                        shadowOffset = 1.8.dp,
                        pressDepth = 1.5.dp,
                        borderWidth = 1.4.dp,
                        containerColor = trayBg,
                        borderColor = inkBorder,
                        shadowColor = hardShadow,
                        modifier = Modifier
                            .size(32.dp)
                            .testTag("reader_font_decrease_button")
                    ) {
                        Text(
                            text = "−",
                            fontSize = 16.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = if (canDecrease) primaryInk else secondaryInk.copy(alpha = 0.4f),
                            maxLines = 1
                        )
                    }
                    Box(
                        modifier = Modifier
                            .widthIn(min = 52.dp)
                            .height(30.dp)
                            .clip(RoundedCornerShape(50))
                            .background(trayBg)
                            .border(1.2.dp, inkBorder.copy(alpha = 0.72f), RoundedCornerShape(50))
                            .padding(horizontal = 8.dp)
                            .testTag("reader_font_slider"),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "${prefs.fontSizeSp.toInt()} sp",
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = primaryInk,
                            maxLines = 1
                        )
                    }
                    NeoBrutalistPressBox(
                        onClick = onIncreaseFont,
                        enabled = canIncrease,
                        isCircle = true,
                        shadowOffset = 1.8.dp,
                        pressDepth = 1.5.dp,
                        borderWidth = 1.4.dp,
                        containerColor = trayBg,
                        borderColor = inkBorder,
                        shadowColor = hardShadow,
                        modifier = Modifier
                            .size(32.dp)
                            .testTag("reader_font_increase_button")
                    ) {
                        Text(
                            text = "+",
                            fontSize = 16.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = if (canIncrease) primaryInk else secondaryInk.copy(alpha = 0.4f),
                            maxLines = 1
                        )
                    }
                }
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
                LiquidDropletSelectionContainer(
                    selectedKey = prefs.scrollDirection,
                    accentColor = IosBlue,
                    cornerRadius = 50.dp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(50))
                        .background(trayBg)
                        .border(1.3.dp, inkBorder, RoundedCornerShape(50))
                        .padding(3.dp)
                ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    ReaderScrollDirection.entries.forEach { dir ->
                        val active = prefs.scrollDirection == dir
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(32.dp)
                                .liquidDropletOption(dir)
                                .clip(RoundedCornerShape(50))
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null
                                ) { onSelectScrollDirection(dir) }
                                .testTag("reader_scroll_${dir.storageKey}"),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = dir.label,
                                fontSize = 11.sp,
                                fontWeight = if (active) FontWeight.ExtraBold else FontWeight.SemiBold,
                                color = if (active) primaryInk else secondaryInk,
                                maxLines = 1
                            )
                        }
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
                    LiquidDropletSelectionContainer(
                        selectedKey = prefs.horizontalPageEffect,
                        accentColor = IosBlue,
                        cornerRadius = 15.dp,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(trayBg)
                            .border(1.2.dp, inkBorder.copy(alpha = 0.8f), RoundedCornerShape(14.dp))
                            .padding(3.dp)
                    ) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        effectRows.forEach { rowEffects ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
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
                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(30.dp)
                                            .liquidDropletOption(effect)
                                            .clip(RoundedCornerShape(12.dp))
                                            .clickable(
                                                interactionSource = remember { MutableInteractionSource() },
                                                indication = null
                                            ) { onSelectHorizontalPageEffect(effect) }
                                            .testTag("popover_horizontal_effect_${effect.storageKey}"),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = shortName,
                                            fontSize = 10.sp,
                                            fontWeight = if (selected) FontWeight.ExtraBold else FontWeight.SemiBold,
                                            color = if (selected) primaryInk else secondaryInk,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                        }
                    }
                    }

                    // Tốc độ lật trang: Tiêu đề bên trái + nút Đặt lại + cụm [- 1.0x +] bên phải
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 2.dp),
                        verticalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Text(
                                    text = "Tốc độ",
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = primaryInk,
                                    maxLines = 1
                                )
                                NeoBrutalistPressBox(
                                    onClick = onResetPageTurnSpeed,
                                    isPill = true,
                                    shadowOffset = 1.2.dp,
                                    pressDepth = 1.dp,
                                    borderWidth = 1.1.dp,
                                    containerColor = trayBg,
                                    borderColor = inkBorder,
                                    shadowColor = hardShadow,
                                    modifier = Modifier.testTag("popover_reset_page_speed_button")
                                ) {
                                    Text(
                                        text = "Đặt lại",
                                        fontSize = 9.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = IosBlue,
                                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                    )
                                }
                            }
                            LiquidDropletSlider(
                                value = prefs.pageTurnSpeed,
                                onValueChange = onSetPageTurnSpeed,
                                valueRange = LibraryManager.MIN_PAGE_TURN_SPEED..LibraryManager.MAX_PAGE_TURN_SPEED,
                                stepDelta = 0.1f,
                                valueFormatter = { String.format(Locale.US, "%.1fx", it) },
                                accentColor = IosBlue,
                                modifier = Modifier.testTag("popover_page_speed_slider")
                            )
                        }
                        Text(
                            text = "Đọc: chạm 2 mép / vuốt ngang • Nghe: vuốt ngang, chạm chữ để đọc",
                            fontSize = 9.5.sp,
                            color = secondaryInk,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            HorizontalDivider(thickness = 0.8.dp, color = MaterialTheme.colorScheme.outline)

            // 3. Lề trái / phải (Page Margin)
            PopoverStepperRow(
                label = "Lề trái / phải",
                valueText = "${prefs.pageMarginDp.toInt()} dp",
                canDecrease = prefs.pageMarginDp > LibraryManager.MIN_PAGE_MARGIN_DP,
                canIncrease = prefs.pageMarginDp < LibraryManager.MAX_PAGE_MARGIN_DP,
                decreaseTag = "reader_margin_decrease",
                increaseTag = "reader_margin_increase",
                onDecrease = onDecreaseMargin,
                onIncrease = onIncreaseMargin
            )

            // 3b. Lề trên (Top Margin: 8..64dp, bước 4dp, mặc định 20dp)
            PopoverSliderStepperControl(
                label = "Lề trên",
                value = prefs.topMarginDp,
                minValue = LibraryManager.MIN_TOP_MARGIN_DP,
                maxValue = LibraryManager.MAX_TOP_MARGIN_DP,
                step = LibraryManager.STEP_TOP_MARGIN_DP,
                valueText = "${prefs.topMarginDp.toInt()} dp",
                sliderTag = "reader_top_margin_slider",
                decreaseTag = "reader_top_margin_decrease",
                increaseTag = "reader_top_margin_increase",
                onValueChange = onSetTopMargin,
                onDecrease = onDecreaseTopMargin,
                onIncrease = onIncreaseTopMargin
            )

            // 3c. Lề dưới (Bottom Margin: 12..72dp, bước 4dp, mặc định 24dp — luôn cách an toàn phía trên thanh số trang)
            PopoverSliderStepperControl(
                label = "Lề dưới",
                value = prefs.bottomMarginDp,
                minValue = LibraryManager.MIN_BOTTOM_MARGIN_DP,
                maxValue = LibraryManager.MAX_BOTTOM_MARGIN_DP,
                step = LibraryManager.STEP_BOTTOM_MARGIN_DP,
                valueText = "${prefs.bottomMarginDp.toInt()} dp",
                sliderTag = "reader_bottom_margin_slider",
                decreaseTag = "reader_bottom_margin_decrease",
                increaseTag = "reader_bottom_margin_increase",
                onValueChange = onSetBottomMargin,
                onDecrease = onDecreaseBottomMargin,
                onIncrease = onIncreaseBottomMargin
            )

            HorizontalDivider(thickness = 0.8.dp, color = MaterialTheme.colorScheme.outline)

            // 4. Giãn dòng (Line Spacing)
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

            // 4b. Khoảng cách đoạn (Paragraph Spacing: 0..32dp, bước 2dp, mặc định 10dp)
            PopoverSliderStepperControl(
                label = "Khoảng cách đoạn",
                value = prefs.paragraphSpacingDp,
                minValue = LibraryManager.MIN_PARAGRAPH_SPACING_DP,
                maxValue = LibraryManager.MAX_PARAGRAPH_SPACING_DP,
                step = LibraryManager.STEP_PARAGRAPH_SPACING_DP,
                valueText = "${prefs.paragraphSpacingDp.toInt()} dp",
                sliderTag = "reader_paragraph_spacing_slider",
                decreaseTag = "reader_paragraph_spacing_decrease",
                increaseTag = "reader_paragraph_spacing_increase",
                onValueChange = onSetParagraphSpacing,
                onDecrease = onDecreaseParagraphSpacing,
                onIncrease = onIncreaseParagraphSpacing
            )

            // 5. Giãn chữ (Letter Spacing)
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

            // 6. Màu nền đọc sách (Giấy cổ chiều sâu 3D, Import ảnh nền riêng & các màu giấy dịu mắt)
            Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                Text(
                    text = "Màu nền đọc",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    color = primaryInk
                )

                val deepBlackInk = ReaderPaperTextureCache.DeepEspressoInk

                // Nền mặc định "Giấy cổ chiều sâu" vẽ Canvas (radialGradient #F3ECDC -> #DDD0B8 -> #C7B693 + hạt & xơ giấy)
                val isClassicSampleSelected = prefs.paperTheme == ReaderPaperTheme.CLASSIC_SAMPLE
                NeoBrutalistPressBox(
                    onClick = { onSelectTheme(ReaderPaperTheme.CLASSIC_SAMPLE) },
                    cornerRadius = 11.dp,
                    shadowOffset = 2.dp,
                    pressDepth = 1.5.dp,
                    borderWidth = if (isClassicSampleSelected) 2.dp else 1.3.dp,
                    containerColor = ReaderPaperTextureCache.DepthPaperCenter,
                    borderColor = if (isClassicSampleSelected) IosBlue else inkBorder,
                    shadowColor = hardShadow,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(40.dp)
                        .testTag("paper_theme_classic_sample")
                ) {
                    Box(modifier = Modifier.fillMaxSize()) {
                        DepthAntiquePaperSwatchBackdrop(modifier = Modifier.fillMaxSize())
                        Row(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(horizontal = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = "Giấy cổ chiều sâu",
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = deepBlackInk,
                                maxLines = 1,
                                softWrap = true,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            if (isClassicSampleSelected) {
                                Icon(
                                    imageVector = Icons.Rounded.Check,
                                    contentDescription = "Đang chọn Giấy cổ chiều sâu",
                                    tint = IosBlue,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    }
                }

                // Cụm Import ảnh nền + Ảnh thu nhỏ xem trước + Xóa ảnh + Thanh trượt "Độ phủ dịu mắt" (0%..70%, mặc định 25%)
                com.example.ui.components.CustomReaderBackgroundControlPanel(
                    paperTheme = prefs.paperTheme,
                    customImagePath = prefs.customPaperBgPath,
                    customImageUpdatedAt = prefs.customPaperBgUpdatedAt,
                    overlayAlpha = prefs.customPaperBgOverlayAlpha,
                    overlayDark = prefs.customPaperBgOverlayDark,
                    accentColor = IosBlue,
                    trayBg = trayBg,
                    borderCol = inkBorder,
                    hardShadow = hardShadow,
                    primaryInk = primaryInk,
                    secondaryInk = secondaryInk,
                    tagPrefix = "reader",
                    onSelectCustomTheme = { onSelectTheme(ReaderPaperTheme.CUSTOM_IMAGE) },
                    onImportClick = onImportCustomPaperBgClick,
                    onDeleteClick = onClearCustomPaperBg,
                    onOverlayAlphaChange = onSetCustomPaperBgOverlayAlpha,
                    onOverlayDarkChange = onSetCustomPaperBgOverlayDark
                )

                LiquidDropletSelectionContainer(
                    selectedKey = prefs.paperTheme,
                    accentColor = IosBlue,
                    cornerRadius = 10.dp,
                    modifier = Modifier.fillMaxWidth()
                ) {
                Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    PaperSwatchSquareCard(
                        theme = ReaderPaperTheme.EINK_WHITE,
                        color = Color(0xFFFFFFFF),
                        label = "Trắng",
                        labelInk = Color(0xFF000000),
                        selected = prefs.paperTheme == ReaderPaperTheme.EINK_WHITE,
                        contentDescription = "Nền giấy trắng E-Ink",
                        tag = "paper_theme_eink_white",
                        onClick = { onSelectTheme(ReaderPaperTheme.EINK_WHITE) },
                        modifier = Modifier.weight(1f).liquidDropletOption(ReaderPaperTheme.EINK_WHITE)
                    )
                    PaperSwatchSquareCard(
                        theme = ReaderPaperTheme.BOOK_BROWN,
                        color = ReaderBrownPaper,
                        label = "Cổ điển",
                        labelInk = deepBlackInk,
                        selected = prefs.paperTheme == ReaderPaperTheme.BOOK_BROWN,
                        contentDescription = "Nền cổ điển",
                        tag = "paper_theme_brown",
                        onClick = { onSelectTheme(ReaderPaperTheme.BOOK_BROWN) },
                        modifier = Modifier.weight(1f).liquidDropletOption(ReaderPaperTheme.BOOK_BROWN)
                    )
                    PaperSwatchSquareCard(
                        theme = ReaderPaperTheme.WARM_CREAM,
                        color = ReaderCreamPaper,
                        label = "Vàng ấm",
                        labelInk = deepBlackInk,
                        selected = prefs.paperTheme == ReaderPaperTheme.WARM_CREAM,
                        contentDescription = "Nền vàng ấm",
                        tag = "paper_theme_cream",
                        onClick = { onSelectTheme(ReaderPaperTheme.WARM_CREAM) },
                        modifier = Modifier.weight(1f).liquidDropletOption(ReaderPaperTheme.WARM_CREAM)
                    )
                    PaperSwatchSquareCard(
                        theme = ReaderPaperTheme.PURE_WHITE,
                        color = ReaderWhitePaper,
                        label = "Ngà sáng",
                        labelInk = deepBlackInk,
                        selected = prefs.paperTheme == ReaderPaperTheme.PURE_WHITE,
                        contentDescription = "Nền ngà sáng",
                        tag = "paper_theme_white",
                        onClick = { onSelectTheme(ReaderPaperTheme.PURE_WHITE) },
                        modifier = Modifier.weight(1f).liquidDropletOption(ReaderPaperTheme.PURE_WHITE)
                    )
                    PaperSwatchSquareCard(
                        theme = ReaderPaperTheme.DARK_NIGHT,
                        color = ReaderDarkPaper,
                        label = "Tối",
                        labelInk = ReaderDarkInk,
                        selected = prefs.paperTheme == ReaderPaperTheme.DARK_NIGHT,
                        contentDescription = "Chế độ nền tối",
                        tag = "paper_theme_dark",
                        onClick = { onSelectTheme(ReaderPaperTheme.DARK_NIGHT) },
                        modifier = Modifier.weight(1f).liquidDropletOption(ReaderPaperTheme.DARK_NIGHT)
                    )
                }

                // Các mẫu chất liệu giấy thật vẽ Canvas lưu đệm ImageBitmap
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    PaperSwatchSquareCard(
                        theme = ReaderPaperTheme.OLD_BOOK_PAPER,
                        color = Color(0xFFE5D7BD),
                        label = "Giấy cũ",
                        labelInk = deepBlackInk,
                        selected = prefs.paperTheme == ReaderPaperTheme.OLD_BOOK_PAPER,
                        contentDescription = "Nền chất liệu giấy cũ",
                        tag = "paper_theme_old_book",
                        onClick = { onSelectTheme(ReaderPaperTheme.OLD_BOOK_PAPER) },
                        modifier = Modifier.weight(1f).liquidDropletOption(ReaderPaperTheme.OLD_BOOK_PAPER)
                    )
                    PaperSwatchSquareCard(
                        theme = ReaderPaperTheme.YELLOWED_BOOK_PAPER,
                        color = Color(0xFFECE3CE),
                        label = "Ngả vàng",
                        labelInk = deepBlackInk,
                        selected = prefs.paperTheme == ReaderPaperTheme.YELLOWED_BOOK_PAPER,
                        contentDescription = "Nền chất liệu ngả vàng",
                        tag = "paper_theme_yellowed_book",
                        onClick = { onSelectTheme(ReaderPaperTheme.YELLOWED_BOOK_PAPER) },
                        modifier = Modifier.weight(1f).liquidDropletOption(ReaderPaperTheme.YELLOWED_BOOK_PAPER)
                    )
                    PaperSwatchSquareCard(
                        theme = ReaderPaperTheme.AGED_BOOK_PAPER,
                        color = Color(0xFFDDC494),
                        label = "Sách tuổi",
                        labelInk = deepBlackInk,
                        selected = prefs.paperTheme == ReaderPaperTheme.AGED_BOOK_PAPER,
                        contentDescription = "Nền chất liệu sách tuổi",
                        tag = "paper_theme_aged_book",
                        onClick = { onSelectTheme(ReaderPaperTheme.AGED_BOOK_PAPER) },
                        modifier = Modifier.weight(1f).liquidDropletOption(ReaderPaperTheme.AGED_BOOK_PAPER)
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    PaperSwatchSquareCard(
                        theme = ReaderPaperTheme.MULBERRY_BOOK_PAPER,
                        color = Color(0xFFF5F0E4),
                        label = "Dâu tằm",
                        labelInk = deepBlackInk,
                        selected = prefs.paperTheme == ReaderPaperTheme.MULBERRY_BOOK_PAPER,
                        contentDescription = "Nền chất liệu giấy dâu tằm",
                        tag = "paper_theme_mulberry_book",
                        onClick = { onSelectTheme(ReaderPaperTheme.MULBERRY_BOOK_PAPER) },
                        modifier = Modifier.weight(1f).liquidDropletOption(ReaderPaperTheme.MULBERRY_BOOK_PAPER)
                    )
                    PaperSwatchSquareCard(
                        theme = ReaderPaperTheme.VINTAGE_FLORAL,
                        color = Color(0xFFE3D7BF),
                        label = "Kem cổ",
                        labelInk = deepBlackInk,
                        selected = prefs.paperTheme == ReaderPaperTheme.VINTAGE_FLORAL,
                        contentDescription = "Nền chất liệu kem cổ",
                        tag = "paper_theme_vintage_floral",
                        onClick = { onSelectTheme(ReaderPaperTheme.VINTAGE_FLORAL) },
                        modifier = Modifier.weight(1f).liquidDropletOption(ReaderPaperTheme.VINTAGE_FLORAL)
                    )
                    PaperSwatchSquareCard(
                        theme = ReaderPaperTheme.ANTIQUE_PARCHMENT,
                        color = Color(0xFFE0C89E),
                        label = "Sách cổ",
                        labelInk = deepBlackInk,
                        selected = prefs.paperTheme == ReaderPaperTheme.ANTIQUE_PARCHMENT,
                        contentDescription = "Nền chất liệu sách cổ",
                        tag = "paper_theme_antique_parchment",
                        onClick = { onSelectTheme(ReaderPaperTheme.ANTIQUE_PARCHMENT) },
                        modifier = Modifier.weight(1f).liquidDropletOption(ReaderPaperTheme.ANTIQUE_PARCHMENT)
                    )
                }

                // 4 mẫu nền giấy nghệ thuật tuyển chọn mới: Trà ngọc, Lụa đào, Sương lam, Đêm xanh
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    PaperSwatchSquareCard(
                        theme = ReaderPaperTheme.MATCHA_CELADON,
                        color = Color(0xFFDFE7DC),
                        label = "Trà ngọc",
                        labelInk = Color(0xFF19271E),
                        selected = prefs.paperTheme == ReaderPaperTheme.MATCHA_CELADON,
                        contentDescription = "Nền giấy trà xanh ngọc",
                        tag = "paper_theme_matcha_celadon",
                        onClick = { onSelectTheme(ReaderPaperTheme.MATCHA_CELADON) },
                        modifier = Modifier.weight(1f).liquidDropletOption(ReaderPaperTheme.MATCHA_CELADON)
                    )
                    PaperSwatchSquareCard(
                        theme = ReaderPaperTheme.SAKURA_SILK,
                        color = Color(0xFFF2E6E2),
                        label = "Lụa đào",
                        labelInk = Color(0xFF2B1C1E),
                        selected = prefs.paperTheme == ReaderPaperTheme.SAKURA_SILK,
                        contentDescription = "Nền giấy lụa hồng đào",
                        tag = "paper_theme_sakura_silk",
                        onClick = { onSelectTheme(ReaderPaperTheme.SAKURA_SILK) },
                        modifier = Modifier.weight(1f).liquidDropletOption(ReaderPaperTheme.SAKURA_SILK)
                    )
                    PaperSwatchSquareCard(
                        theme = ReaderPaperTheme.MIST_SLATE_BLUE,
                        color = Color(0xFFDFE6EC),
                        label = "Sương lam",
                        labelInk = Color(0xFF162231),
                        selected = prefs.paperTheme == ReaderPaperTheme.MIST_SLATE_BLUE,
                        contentDescription = "Nền giấy sương lam mịn",
                        tag = "paper_theme_mist_slate_blue",
                        onClick = { onSelectTheme(ReaderPaperTheme.MIST_SLATE_BLUE) },
                        modifier = Modifier.weight(1f).liquidDropletOption(ReaderPaperTheme.MIST_SLATE_BLUE)
                    )
                    PaperSwatchSquareCard(
                        theme = ReaderPaperTheme.MIDNIGHT_INDIGO,
                        color = Color(0xFF151C28),
                        label = "Đêm xanh",
                        labelInk = Color(0xFFE6E2D6),
                        selected = prefs.paperTheme == ReaderPaperTheme.MIDNIGHT_INDIGO,
                        contentDescription = "Nền giấy đêm xanh mực",
                        tag = "paper_theme_midnight_indigo",
                        onClick = { onSelectTheme(ReaderPaperTheme.MIDNIGHT_INDIGO) },
                        modifier = Modifier.weight(1f).liquidDropletOption(ReaderPaperTheme.MIDNIGHT_INDIGO)
                    )
                }
                }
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
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold,
            color = primaryInk,
            softWrap = true,
            modifier = Modifier.weight(1f)
        )

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            NeoBrutalistPressBox(
                onClick = onDecrease,
                enabled = canDecrease,
                isCircle = true,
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
                    modifier = Modifier.size(14.dp)
                )
            }

            Box(
                modifier = Modifier
                    .widthIn(min = 50.dp)
                    .height(28.dp)
                    .clip(RoundedCornerShape(50))
                    .background(trayBg)
                    .border(1.2.dp, inkBorder, RoundedCornerShape(50))
                    .padding(horizontal = 8.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = valueText,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = primaryInk,
                    textAlign = TextAlign.Center,
                    maxLines = 1
                )
            }

            NeoBrutalistPressBox(
                onClick = onIncrease,
                enabled = canIncrease,
                isCircle = true,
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
                    modifier = Modifier.size(14.dp)
                )
            }
        }
    }
}

@Composable
private fun PopoverSliderStepperControl(
    label: String,
    value: Float,
    minValue: Float,
    maxValue: Float,
    step: Float,
    valueText: String,
    sliderTag: String,
    decreaseTag: String,
    increaseTag: String,
    onValueChange: (Float) -> Unit,
    onDecrease: () -> Unit,
    onIncrease: () -> Unit
) {
    val primaryInk = MaterialTheme.colorScheme.onSurface
    val secondaryInk = MaterialTheme.colorScheme.onSurfaceVariant
    val trayBg = neoSecondaryPaperColor()
    val inkBorder = neoInkBorderColor()
    val hardShadow = neoHardShadowColor()
    val canDecrease = value > minValue + 0.01f
    val canIncrease = value < maxValue - 0.01f

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = label,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                color = primaryInk,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                NeoBrutalistPressBox(
                    onClick = onDecrease,
                    enabled = canDecrease,
                    isCircle = true,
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
                        modifier = Modifier.size(14.dp)
                    )
                }

                Box(
                    modifier = Modifier
                        .widthIn(min = 50.dp)
                        .height(28.dp)
                        .clip(RoundedCornerShape(50))
                        .background(trayBg)
                        .border(1.2.dp, inkBorder, RoundedCornerShape(50))
                        .padding(horizontal = 8.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = valueText,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = primaryInk,
                        textAlign = TextAlign.Center,
                        maxLines = 1
                    )
                }

                NeoBrutalistPressBox(
                    onClick = onIncrease,
                    enabled = canIncrease,
                    isCircle = true,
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
                        modifier = Modifier.size(14.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun PaperSwatchSquareCard(
    theme: ReaderPaperTheme,
    color: Color,
    label: String,
    labelInk: Color,
    selected: Boolean,
    contentDescription: String,
    tag: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val swatchShape = RoundedCornerShape(9.dp)
    Box(
        modifier = modifier
            .height(38.dp)
            .clip(swatchShape)
            .background(color)
            .border(
                width = if (selected) 1.6.dp else 1.2.dp,
                color = if (selected) IosBlue.copy(alpha = 0.72f) else neoInkBorderColor().copy(alpha = 0.65f),
                shape = swatchShape
            )
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick
            )
            .testTag(tag),
        contentAlignment = Alignment.Center
    ) {
        com.example.ui.components.PaperThemeTextureBackdrop(
            theme = theme,
            isSwatch = true,
            modifier = Modifier.fillMaxSize()
        )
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

    val sheetBg = MaterialTheme.colorScheme.background
    val cardBg = neoPaperSurfaceColor()
    val trayBg = neoSecondaryPaperColor()
    val inkBorder = neoInkBorderColor()
    val hardShadow = neoHardShadowColor()
    val primaryInk = MaterialTheme.colorScheme.onSurface
    val secondaryInk = MaterialTheme.colorScheme.onSurfaceVariant
    val dividerColor = inkBorder.copy(alpha = 0.16f)
    val accentBurgundy = Color(0xFFA81E2B)
    val sheetShape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)

    Box(
        modifier = Modifier
            .widthIn(max = 620.dp)
            .fillMaxSize()
            .clip(sheetShape)
            .background(sheetBg)
            .border(width = 1.8.dp, color = inkBorder, shape = sheetShape)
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
            // Top Neo-brutalist drag handle
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 10.dp, bottom = 6.dp),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .width(42.dp)
                        .height(4.5.dp)
                        .clip(CircleShape)
                        .background(inkBorder.copy(alpha = 0.42f))
                )
            }

            // Header: Book title + Circular Neo-brutalist X Close button
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 18.dp, end = 16.dp, top = 4.dp, bottom = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = bookTitle.ifBlank { "Mục lục sách" },
                    fontSize = 20.sp,
                    lineHeight = 25.sp,
                    letterSpacing = (-0.4).sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = primaryInk,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Spacer(modifier = Modifier.width(12.dp))
                Ios3DCircleIconButton(
                    onClick = onClose,
                    size = 36.dp,
                    modifier = Modifier.testTag("reader_toc_close_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Đóng bảng điều hướng",
                        tint = primaryInk,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            // 4-Tab Bar: Neo-brutalist Raised Pill [Mục lục | Dấu trang N | Ghi chú N] + Circular Gallery Button
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                val pillShape = RoundedCornerShape(999.dp)
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .padding(end = 3.dp, bottom = 3.dp)
                        .height(44.dp)
                        .neoHardOffsetShadow(
                            cornerRadius = 999.dp,
                            offsetX = 3.dp,
                            offsetY = 3.dp,
                            shadowColor = hardShadow
                        )
                        .clip(pillShape)
                        .background(trayBg)
                        .border(1.5.dp, inkBorder, pillShape)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 4.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        ReaderNavPillTabItem(
                            label = "Mục lục",
                            count = null,
                            selected = activeTab == ReaderNavSheetTab.TOC,
                            inkBorder = inkBorder,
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
                            inkBorder = inkBorder,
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
                            inkBorder = inkBorder,
                            primaryInk = primaryInk,
                            secondaryInk = secondaryInk,
                            tag = "reader_toc_tab_notes",
                            onClick = { activeTab = ReaderNavSheetTab.NOTES },
                            modifier = Modifier.weight(1.0f)
                        )
                    }
                }

                // 4th Tab: Circular Neo-brutalist Hình ảnh (Gallery) Icon Button
                val isImagesActive = activeTab == ReaderNavSheetTab.IMAGES
                Ios3DCircleIconButton(
                    onClick = { activeTab = ReaderNavSheetTab.IMAGES },
                    size = 42.dp,
                    highlighted = isImagesActive,
                    highlightBg = IosOrange,
                    modifier = Modifier.testTag("reader_toc_tab_images")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.PhotoLibrary,
                        contentDescription = "Hình ảnh trong sách (${illustrations.size})",
                        tint = if (isImagesActive) NeoInkLight else primaryInk,
                        modifier = Modifier.size(19.dp)
                    )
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
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            itemsIndexed(
                                items = chapters,
                                key = { _, c -> "toc_${c.index}" }
                            ) { idx, chapter ->
                                val isCurrent = idx == currentChapterIndex
                                val itemShape = RoundedCornerShape(13.dp)
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(end = 2.5.dp, bottom = 2.5.dp)
                                        .neoHardOffsetShadow(
                                            cornerRadius = 13.dp,
                                            offsetX = 2.5.dp,
                                            offsetY = 2.5.dp,
                                            shadowColor = hardShadow
                                        )
                                        .clip(itemShape)
                                        .background(if (isCurrent) IosOrange else cardBg)
                                        .border(1.5.dp, inkBorder, itemShape)
                                        .clickable { onSelectChapter(idx) }
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 12.dp, vertical = 12.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = "${idx + 1}.",
                                            fontSize = 12.5.sp,
                                            fontWeight = FontWeight.ExtraBold,
                                            color = if (isCurrent) NeoInkLight else secondaryInk,
                                            modifier = Modifier.widthIn(min = 28.dp).padding(end = 6.dp)
                                        )
                                        Text(
                                            text = chapter.title,
                                            fontSize = 14.sp,
                                            fontWeight = if (isCurrent) FontWeight.ExtraBold else FontWeight.SemiBold,
                                            color = if (isCurrent) NeoInkLight else primaryInk,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f)
                                        )
                                        if (isCurrent) {
                                            Spacer(modifier = Modifier.width(8.dp))
                                            Icon(
                                                imageVector = Icons.Rounded.Check,
                                                contentDescription = "Chương đang đọc",
                                                tint = NeoInkLight,
                                                modifier = Modifier.size(18.dp)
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
                                NeoBrutalistPressBox(
                                    onClick = onToggleCurrentBookmark,
                                    isPill = false,
                                    cornerRadius = 14.dp,
                                    shadowOffset = 3.dp,
                                    pressDepth = 2.dp,
                                    borderWidth = 1.5.dp,
                                    containerColor = if (isCurrentPositionBookmarked) IosOrange else cardBg,
                                    borderColor = inkBorder,
                                    shadowColor = hardShadow,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("reader_add_current_bookmark_button")
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 14.dp, vertical = 12.dp),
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
                                            tint = if (isCurrentPositionBookmarked) NeoInkLight else accentBurgundy,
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
                                            fontWeight = FontWeight.ExtraBold,
                                            color = if (isCurrentPositionBookmarked) NeoInkLight else primaryInk,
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
                                    val bmShape = RoundedCornerShape(14.dp)
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(end = 3.dp, bottom = 3.dp)
                                            .neoHardOffsetShadow(
                                                cornerRadius = 14.dp,
                                                offsetX = 3.dp,
                                                offsetY = 3.dp,
                                                shadowColor = hardShadow
                                            )
                                            .clip(bmShape)
                                            .background(cardBg)
                                            .border(1.5.dp, inkBorder, bmShape)
                                            .clickable { onJumpToLocation(bookmark.chapterIndex, bookmark.paragraphIndex) }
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
                                                    color = accentBurgundy,
                                                    border = BorderStroke(1.2.dp, inkBorder)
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
                                NeoBrutalistPressBox(
                                    onClick = onOpenAddNoteAtCurrent,
                                    isPill = false,
                                    cornerRadius = 14.dp,
                                    shadowOffset = 3.dp,
                                    pressDepth = 2.dp,
                                    borderWidth = 1.5.dp,
                                    containerColor = cardBg,
                                    borderColor = inkBorder,
                                    shadowColor = hardShadow,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("reader_add_current_note_button")
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 14.dp, vertical = 12.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.Center
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.EditNote,
                                            contentDescription = null,
                                            tint = IosBlue,
                                            modifier = Modifier.size(19.dp)
                                        )
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text(
                                            text = "+ Thêm ghi chú tại đoạn đang đọc",
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.ExtraBold,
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
                                    val noteShape = RoundedCornerShape(14.dp)
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(end = 3.dp, bottom = 3.dp)
                                            .neoHardOffsetShadow(
                                                cornerRadius = 14.dp,
                                                offsetX = 3.dp,
                                                offsetY = 3.dp,
                                                shadowColor = hardShadow
                                            )
                                            .clip(noteShape)
                                            .background(cardBg)
                                            .border(1.5.dp, inkBorder, noteShape)
                                            .clickable { onJumpToLocation(note.chapterIndex, note.paragraphIndex) }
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
                                                    fontWeight = FontWeight.Bold,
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
                                                        color = accentBurgundy,
                                                        border = BorderStroke(1.2.dp, inkBorder)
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
                                                            .background(IosOrange)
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
                                                fontWeight = FontWeight.SemiBold,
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
                                        tileBg = cardBg,
                                        inkBorder = inkBorder,
                                        hardShadow = hardShadow,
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
    inkBorder: Color,
    primaryInk: Color,
    secondaryInk: Color,
    tag: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val pillShape = RoundedCornerShape(999.dp)
    val tabInteraction = remember { MutableInteractionSource() }
    val isDarkTheme = LocalIsDarkTheme.current
    val tabPressed by tabInteraction.collectIsPressedAsState()
    val tabScaleX by animateFloatAsState(
        targetValue = if (tabPressed) 1.10f else 1f,
        animationSpec = spring(dampingRatio = 0.42f, stiffness = 460f),
        label = "reader_nav_tab_scale_x_$tag"
    )
    val tabScaleY by animateFloatAsState(
        targetValue = if (tabPressed) 0.88f else 1f,
        animationSpec = spring(dampingRatio = 0.42f, stiffness = 460f),
        label = "reader_nav_tab_scale_y_$tag"
    )
    val selectedTabInk = if (isDarkTheme) Color.White else NeoInkLight
    Box(
        modifier = modifier
            .fillMaxHeight()
            .graphicsLayer {
                scaleX = tabScaleX
                scaleY = tabScaleY
            }
            .clip(pillShape)
            .clickable(
                interactionSource = tabInteraction,
                indication = null,
                onClick = onClick
            )
            .testTag(tag),
        contentAlignment = Alignment.Center
    ) {
        if (selected) {
            NeoLiquidGlassDropletPill(
                borderColor = inkBorder,
                shadowOffset = 0.dp,
                borderWidth = 1.1.dp,
                stretchX = tabScaleX,
                squishY = tabScaleY,
                modifier = Modifier.fillMaxSize()
            )
        }
        Row(
            modifier = Modifier.padding(horizontal = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = label,
                fontSize = 12.sp,
                fontWeight = if (selected) FontWeight.ExtraBold else FontWeight.Bold,
                color = if (selected) selectedTabInk else primaryInk,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis
            )
            if (count != null) {
                Text(
                    text = "$count",
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (selected) selectedTabInk.copy(alpha = 0.8f) else secondaryInk,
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
    inkBorder: Color,
    hardShadow: Color,
    captionColor: Color,
    onJumpToImage: () -> Unit,
    onZoomImage: () -> Unit
) {
    val thumbBitmap by produceState<ImageBitmap?>(initialValue = null, key1 = item.absolutePath) {
        value = ReaderImageCache.loadBitmap(item.absolutePath, maxEdgePx = 640)
    }
    val tileShape = RoundedCornerShape(14.dp)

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
                .padding(end = 3.dp, bottom = 3.dp)
                .aspectRatio(1f)
                .neoHardOffsetShadow(
                    cornerRadius = 14.dp,
                    offsetX = 3.dp,
                    offsetY = 3.dp,
                    shadowColor = hardShadow
                )
                .clip(tileShape)
                .background(tileBg)
                .border(1.5.dp, inkBorder, tileShape)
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
                        .clip(RoundedCornerShape(6.dp))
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
                color = NeoInkLight,
                border = BorderStroke(1.2.dp, Color.White),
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
            fontWeight = FontWeight.SemiBold,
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

// Chia trang chính xác từng dòng & đồng bộ từ đang đọc được xử lý trong ReaderLinePaginator.kt (PHẦN 2)
