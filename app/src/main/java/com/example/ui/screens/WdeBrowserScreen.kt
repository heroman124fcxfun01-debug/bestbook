package com.example.ui.screens

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.view.MotionEvent
import android.view.ViewConfiguration
import android.view.WindowManager
import android.webkit.WebView
import android.widget.FrameLayout
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import com.example.ui.components.LiquidDropletSelectionContainer
import com.example.ui.components.LiquidDropletSlider
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowBackIosNew
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.AutoStories
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.LibraryAdd
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material.icons.rounded.MenuBook
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.delay
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.example.R
import com.example.data.CustomImportedFont
import com.example.data.HorizontalPageEffect
import com.example.data.LibraryBook
import com.example.data.LibraryManager
import com.example.data.ReaderFontWeight
import com.example.data.ReaderPaperTheme
import com.example.data.ReaderPreferences
import com.example.data.ReaderScrollDirection
import com.example.ui.components.AssistiveFloatingButton
import com.example.ui.components.Neo3DDropdownMenu
import com.example.ui.components.NeoBrutalistPressBox
import com.example.ui.components.ReaderPaperBackgroundLayer
import com.example.ui.components.ReaderPaperTextureCache
import com.example.ui.components.ReaderWaterDropletButton
import com.example.ui.components.rememberTwoTapDeleteArmed
import com.example.ui.components.neoHardOffsetShadow
import com.example.ui.components.neoHardShadowColor
import com.example.ui.components.neoInkBorderColor
import com.example.ui.components.neoPaperSurfaceColor
import com.example.ui.components.neoSecondaryPaperColor
import com.example.ui.theme.IosBlue
import com.example.ui.theme.IosGreen
import com.example.ui.theme.IosOrange
import com.example.ui.theme.IosRed
import com.example.ui.theme.NeoInkLight
import com.example.ui.theme.ReaderBrownInk
import com.example.ui.theme.ReaderBrownPaper
import com.example.ui.theme.ReaderCreamInk
import com.example.ui.theme.ReaderCreamPaper
import com.example.ui.theme.ReaderDarkInk
import com.example.ui.theme.ReaderDarkPaper
import com.example.ui.theme.ReaderFontRegistry
import com.example.ui.theme.ReaderWhiteInk
import com.example.ui.theme.ReaderWhitePaper
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.wde.WdeAutoTocItem
import com.example.wde.WdeBrowserTab
import com.example.wde.WdeCustomNextTarget
import com.example.wde.WdeLiveReaderEngine
import com.example.wde.WdeScanCheckpoint
import com.example.wde.WdeScrapePhase
import com.example.wde.WdeScrapedChapterSummary
import com.example.wde.WdeScraperEngine
import com.example.wde.WdeSessionState
import java.util.Locale
import kotlin.math.roundToInt
import kotlinx.coroutines.delay

/**
 * Màn hình Trình duyệt Web gốc (Native Android WebView) cho tính năng WDE:
 * - Thanh trên cùng tối giản: Quay lại | Thanh địa chỉ URL | Tải lại | Chế độ Đọc sách trên web | Quét/Dừng | Đóng.
 * - Chế độ Đọc sách trực tiếp trên trang web: đổi nền giấy (màu trơn & giấy sách cũ/ngả vàng/sách tuổi/dâu tằm/hoa văn),
 *   đổi cỡ chữ và font chữ trực tiếp ngay trên trang web đang đọc online.
 * - Hỗ trợ dừng & hoàn thành tệp EPUB tới chương hiện tại hoặc thoát hoàn toàn chế độ quét ở mọi trạng thái.
 */
@Composable
fun WdeBrowserScreen(
    wdeState: WdeSessionState,
    libraryBooks: List<LibraryBook> = emptyList(),
    readerPrefs: ReaderPreferences,
    customFonts: List<CustomImportedFont>,
    onSelectFont: (String) -> Unit,
    onSelectFontWeight: (ReaderFontWeight) -> Unit = {},
    onSetFontSize: (Float) -> Unit,
    onAdjustFontSize: (Float) -> Unit,
    onSetJustifyText: (Boolean) -> Unit = {},
    onSelectScrollDirection: (ReaderScrollDirection) -> Unit = {},
    onSelectHorizontalPageEffect: (HorizontalPageEffect) -> Unit = {},
    onSetPageTurnSpeed: (Float) -> Unit = {},
    onResetPageTurnSpeed: () -> Unit = {},
    onAdjustPageMargin: (Float) -> Unit = {},
    onAdjustTopMargin: (Float) -> Unit = {},
    onAdjustBottomMargin: (Float) -> Unit = {},
    onAdjustLineHeight: (Float) -> Unit = {},
    onAdjustParagraphSpacing: (Float) -> Unit = {},
    onAdjustLetterSpacing: (Float) -> Unit = {},
    onSelectPaperTheme: (ReaderPaperTheme) -> Unit,
    onImportCustomPaperBg: (Uri) -> Unit = {},
    onClearCustomPaperBg: () -> Unit = {},
    onSetCustomPaperBgOverlayAlpha: (Float) -> Unit = {},
    onSetCustomPaperBgOverlayDark: (Boolean) -> Unit = {},
    onCloseBrowser: () -> Unit,
    onMinimizeToBackground: () -> Unit,
    onOpenCompletedBook: (String) -> Unit,
    onLibraryRefresh: () -> Unit = {}
) {
    val context = LocalContext.current
    val focusManager = LocalFocusManager.current

    val paperBg = neoPaperSurfaceColor()
    val trayBg = neoSecondaryPaperColor()
    val borderCol = neoInkBorderColor()
    val shadowCol = neoHardShadowColor()
    val primaryInk = MaterialTheme.colorScheme.onSurface
    val secondaryInk = MaterialTheme.colorScheme.onSurfaceVariant

    var urlDraft by remember { mutableStateOf(wdeState.currentUrl) }
    var showScanConfigDialog by remember { mutableStateOf(false) }
    var openScanDialogInPureHtml by remember { mutableStateOf(false) }
    var showContinueScanDialog by remember { mutableStateOf(false) }
    var showLiveAppendPickerDialog by remember { mutableStateOf(false) }
    var resumeDialogAfterPickNext by remember { mutableStateOf<String?>(null) }
    var showWebReaderPopover by remember { mutableStateOf(false) }
    var showTabSwitcherDialog by remember { mutableStateOf(false) }
    var pendingBookTitle by remember { mutableStateOf("") }
    var exitCheckpointPrompt by remember { mutableStateOf<WdeScanCheckpoint?>(null) }
    var exitPromptShouldCloseWde by remember { mutableStateOf(false) }
    var exitPromptTriggeredByLiveReader by remember { mutableStateOf(false) }

    // Recent web-scraped EPUB books from Library (PHẦN 1) for "Quét tiếp"
    val recentRecordMap = remember(wdeState.recentBooks) {
        wdeState.recentBooks.associate { it.bookId to it.createdAtMillis }
    }
    val recentWebBooks = remember(libraryBooks, recentRecordMap) {
        libraryBooks
            .filter { !it.isComic && !it.isNativePdf && (it.isWebScraped || it.id in recentRecordMap) }
            .sortedByDescending {
                maxOf(it.lastWebScrapedAtMillis, recentRecordMap[it.id] ?: 0L, it.addedAtMillis)
            }
    }
    val otherEpubBooks = remember(libraryBooks, recentWebBooks) {
        val recentIds = recentWebBooks.mapTo(HashSet()) { it.id }
        libraryBooks
            .filter { !it.isComic && !it.isNativePdf && it.id !in recentIds }
            .sortedByDescending { it.addedAtMillis }
    }

    // Toàn bộ icon chức năng WDE xổ dọc trực tiếp từ nút Home ảo (AssistiveTouch)
    // Khi bấm sáng nút Home ảo -> xổ dọc icon + hạ thanh web; khi ẩn nút Home ảo -> ẩn thanh web
    var isAssistiveMenuOpen by remember { mutableStateOf(false) }
    var showResultsPopup by remember { mutableStateOf(false) }
    val liveReaderState by WdeLiveReaderEngine.state.collectAsStateWithLifecycle()
    val pureHtmlState by com.example.wde.WdePureHtmlJsoupScraper.state.collectAsStateWithLifecycle()
    val isDiscreetLiveListening = liveReaderState.isLiveReaderActive &&
        liveReaderState.isSpeaking &&
        !liveReaderState.areControlsVisible
    val showVirtualHomeButton = !liveReaderState.isBlackScreenSaver && !isDiscreetLiveListening
    val isTopBarVisible = showVirtualHomeButton && isAssistiveMenuOpen

    // Sync address bar whenever WebView navigates to a new URL
    LaunchedEffect(wdeState.currentUrl) {
        if (wdeState.currentUrl.isNotBlank()) {
            urlDraft = wdeState.currentUrl
        }
    }

    // Live-apply ALL independent WDE Web Reader display settings onto the active webpage
    LaunchedEffect(
        readerPrefs,
        customFonts,
        wdeState.webReaderEnabled
    ) {
        if (wdeState.webReaderEnabled) {
            WdeScraperEngine.updateWebReaderStyle(context, readerPrefs, customFonts)
        }
    }

    val wdeCustomPaperBgPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            onImportCustomPaperBg(uri)
        }
    }

    val notifPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { _ -> }

    fun ensureNotificationPermission() {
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

    fun promptSaveLiveCollectedIfAny(closeWdeOnDefer: Boolean): Boolean {
        if (!WdeScraperEngine.hasUnsavedCollectedChapters()) return false
        val checkpoint = WdeScraperEngine.prepareExitCheckpointForPrompt(context)
        if (checkpoint != null && checkpoint.chapterCount > 0) {
            exitPromptShouldCloseWde = closeWdeOnDefer
            exitPromptTriggeredByLiveReader = !closeWdeOnDefer
            exitCheckpointPrompt = checkpoint
            return true
        }
        return false
    }

    fun requestExitWdeBrowser() {
        focusManager.clearFocus()
        isAssistiveMenuOpen = false
        showWebReaderPopover = false
        showTabSwitcherDialog = false
        showResultsPopup = false
        showLiveAppendPickerDialog = false
        resumeDialogAfterPickNext = null
        WdeScraperEngine.captureAndSaveCurrentReadingPosition(context)
        WdeLiveReaderEngine.persistCurrentAudioPositionNow(context)
        WdeLiveReaderEngine.exitLiveReader()
        val checkpoint = WdeScraperEngine.prepareExitCheckpointForPrompt(context)
        if (checkpoint != null && checkpoint.chapterCount > 0) {
            exitPromptShouldCloseWde = true
            exitPromptTriggeredByLiveReader = false
            exitCheckpointPrompt = checkpoint
        } else {
            if (wdeState.isActiveJob) {
                WdeScraperEngine.cancelAndExitScraping(context)
            }
            onCloseBrowser()
        }
    }

    // Tự động lưu vị trí đọc trang web & vị trí chữ đang nghe khi ẩn ứng dụng (Home / khóa màn hình)
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE || event == Lifecycle.Event.ON_STOP) {
                WdeScraperEngine.captureAndSaveCurrentReadingPosition(context)
                WdeLiveReaderEngine.persistCurrentAudioPositionNow(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // Lưu định kỳ vị trí cuộn & neo chữ khi đang đọc trong giao diện đọc sách Web
    LaunchedEffect(wdeState.currentUrl, wdeState.isPageLoading, wdeState.isActiveJob) {
        if (wdeState.isPageLoading || wdeState.isActiveJob) return@LaunchedEffect
        while (true) {
            delay(3_000L)
            WdeScraperEngine.captureAndSaveCurrentReadingPosition(context)
        }
    }

    // Back button closes dialogs/popups/menus first, then navigates WebView history, then exits browser
    BackHandler {
        when {
            exitCheckpointPrompt != null -> {
                exitCheckpointPrompt = null
                exitPromptTriggeredByLiveReader = false
            }
            showTabSwitcherDialog -> showTabSwitcherDialog = false
            showLiveAppendPickerDialog -> showLiveAppendPickerDialog = false
            liveReaderState.isBlackScreenSaver -> WdeLiveReaderEngine.setBlackScreenSaver(false)
            liveReaderState.isPickingNextButton -> {
                WdeLiveReaderEngine.setPickingNextButton(false)
                when (resumeDialogAfterPickNext) {
                    "scan" -> showScanConfigDialog = true
                    "continue_scan" -> showContinueScanDialog = true
                }
                resumeDialogAfterPickNext = null
            }
            wdeState.phase == WdeScrapePhase.READY_TO_SAVE -> WdeScraperEngine.dismissReadyToSaveDialog()
            showContinueScanDialog -> showContinueScanDialog = false
            showScanConfigDialog -> showScanConfigDialog = false
            showResultsPopup -> showResultsPopup = false
            isAssistiveMenuOpen -> isAssistiveMenuOpen = false
            showWebReaderPopover -> showWebReaderPopover = false
            !WdeScraperEngine.goBack(context) -> requestExitWdeBrowser()
        }
    }

    // Container hosting the active tab's live WebView
    var hostContainer by remember { mutableStateOf<FrameLayout?>(null) }
    LaunchedEffect(wdeState.activeTabId, hostContainer) {
        val frame = hostContainer ?: return@LaunchedEffect
        WdeScraperEngine.attachWebView(context, frame)
    }
    LaunchedEffect(Unit) {
        WdeLiveReaderEngine.returnFromHiddenBackgroundListening()
    }
    DisposableEffect(Unit) {
        onDispose {
            WdeScraperEngine.captureAndSaveCurrentReadingPosition(context)
            WdeLiveReaderEngine.persistCurrentAudioPositionNow(context)
            if (!WdeLiveReaderEngine.state.value.isHiddenBackgroundListening) {
                WdeLiveReaderEngine.exitLiveReader()
            }
            hostContainer?.let { WdeScraperEngine.detachWebViewIfHostedBy(it) }
        }
    }

    val isScanningOrPaused = wdeState.phase == WdeScrapePhase.RUNNING ||
        wdeState.phase == WdeScrapePhase.PAUSED_OBSTACLE
    val isBusyBuilding = wdeState.phase == WdeScrapePhase.BUILDING_EPUB

    val shouldDismissControlsOnWebTap = isAssistiveMenuOpen ||
        showWebReaderPopover ||
        showResultsPopup

    val currentOnOutsideTap by rememberUpdatedState(newValue = {
        showWebReaderPopover = false
        isAssistiveMenuOpen = false
        showResultsPopup = false
    })

    val localView = LocalView.current
    val isImmersiveWebReader = wdeState.webReaderEnabled

    // Chế độ Đọc web toàn màn hình tràn viền (ẩn thanh trạng thái đồng hồ/pin & thanh điều hướng đáy,
    // phủ nền giấy tràn cả vùng tai thỏ/camera như giao diện đọc sách trong thư viện sách)
    DisposableEffect(isImmersiveWebReader, localView) {
        val window = context.findHostActivity()?.window
        val controller = if (window != null) {
            WindowCompat.getInsetsController(window, localView)
        } else {
            null
        }
        val previousCutoutMode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P && window != null) {
            window.attributes.layoutInDisplayCutoutMode
        } else {
            0
        }
        if (window != null && controller != null) {
            if (isImmersiveWebReader) {
                WindowCompat.setDecorFitsSystemWindows(window, false)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    window.attributes = window.attributes.apply {
                        layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
                    }
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    window.isNavigationBarContrastEnforced = false
                    window.isStatusBarContrastEnforced = false
                }
                controller.systemBarsBehavior =
                    WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                controller.hide(WindowInsetsCompat.Type.systemBars())
            } else {
                controller.show(WindowInsetsCompat.Type.systemBars())
            }
        }
        onDispose {
            if (window != null && controller != null) {
                controller.show(WindowInsetsCompat.Type.systemBars())
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    window.isNavigationBarContrastEnforced = true
                    window.isStatusBarContrastEnforced = true
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    window.attributes = window.attributes.apply {
                        layoutInDisplayCutoutMode = previousCutoutMode
                    }
                }
            }
        }
    }

    val webReaderFallbackBg = when (readerPrefs.paperTheme) {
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

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(if (isImmersiveWebReader) webReaderFallbackBg else paperBg)
            .testTag("wde_browser_screen")
    ) {
        // Khi bật Đọc web: vẽ trực tiếp nền giấy tràn viền 100% toàn màn hình (không còn thanh trạng thái trên & dải trắng dưới)
        if (isImmersiveWebReader) {
            ReaderPaperBackgroundLayer(
                theme = readerPrefs.paperTheme,
                customImagePath = readerPrefs.customPaperBgPath,
                customImageUpdatedAt = readerPrefs.customPaperBgUpdatedAt,
                customOverlayAlpha = readerPrefs.customPaperBgOverlayAlpha,
                customOverlayDark = readerPrefs.customPaperBgOverlayDark,
                modifier = Modifier.fillMaxSize()
            )
        }

        // =====================================================================
        // 1. EMBEDDED NATIVE WEBVIEW + FLOATING OVERLAYS
        //    (WebView KHÔNG bị thu phóng kích thước khi thanh web trượt ra/vào -> 60–120fps mượt mà!)
        // =====================================================================
        Box(
            modifier = Modifier
                .fillMaxSize()
                .then(
                    if (isImmersiveWebReader) {
                        Modifier
                    } else {
                        Modifier
                            .statusBarsPadding()
                            .navigationBarsPadding()
                    }
                )
        ) {
            AndroidView(
                factory = { ctx ->
                    WdeCenterTapFrameLayout(ctx).also { frame ->
                        frame.shouldDismissOnTap = shouldDismissControlsOnWebTap
                        frame.onOutsideTap = { currentOnOutsideTap() }
                        frame.onUserManualScroll = { WdeLiveReaderEngine.onUserManualWebViewScroll() }
                        frame.onUserManualHorizontalSwipe = { delta ->
                            WdeLiveReaderEngine.onUserManualWebViewHorizontalSwipe(delta)
                        }
                        hostContainer = frame
                        WdeScraperEngine.attachWebView(ctx, frame)
                    }
                },
                update = { frame ->
                    frame.shouldDismissOnTap = shouldDismissControlsOnWebTap
                    frame.onOutsideTap = { currentOnOutsideTap() }
                    frame.onUserManualScroll = { WdeLiveReaderEngine.onUserManualWebViewScroll() }
                    frame.onUserManualHorizontalSwipe = { delta ->
                        WdeLiveReaderEngine.onUserManualWebViewHorizontalSwipe(delta)
                    }
                    if (hostContainer !== frame) {
                        hostContainer = frame
                    }
                },
                modifier = Modifier
                    .fillMaxSize()
                    .testTag("wde_native_webview_container")
            )

            // 2a. Obstacle top hint pill (with immediate Close/Exit button)
            androidx.compose.animation.AnimatedVisibility(
                visible = wdeState.phase == WdeScrapePhase.PAUSED_OBSTACLE,
                enter = slideInVertically { -it } + fadeIn(),
                exit = slideOutVertically { -it } + fadeOut(),
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(horizontal = 12.dp, vertical = 10.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(Color(0xF5FFF4DF))
                        .border(1.4.dp, IosOrange, RoundedCornerShape(14.dp))
                        .padding(start = 12.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.WarningAmber,
                        contentDescription = null,
                        tint = Color(0xFFB45309),
                        modifier = Modifier.size(18.dp)
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (wdeState.scanTargetCount > 0) {
                                "Tạm dừng quét (${wdeState.scrapedChapterCount}/${wdeState.scanTargetCount} ${wdeState.scanUnit.label})"
                            } else {
                                "Tạm dừng quét (đã gom ${wdeState.scrapedChapterCount} ${wdeState.scanUnit.label})"
                            },
                            fontSize = 11.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = NeoInkLight,
                            maxLines = 1
                        )
                        Text(
                            text = wdeState.obstacleReason
                                ?: "Xử lý xong quảng cáo/xác minh rồi bấm Tiếp tục quét, hoặc bấm Dừng & Hoàn thành để lưu tới đây.",
                            fontSize = 10.5.sp,
                            lineHeight = 13.5.sp,
                            color = Color(0xFF4B3619),
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Box(
                        modifier = Modifier
                            .size(30.dp)
                            .clip(CircleShape)
                            .background(Color(0x26B45309))
                            .clickable { WdeScraperEngine.cancelAndExitScraping(context) }
                            .testTag("wde_obstacle_exit_icon_button"),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Thoát chế độ quét",
                            tint = Color(0xFF78350F),
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }

            // 2b. Floating bottom action bar when PAUSED_OBSTACLE: ALWAYS offers Stop & Finish / Exit + Continue
            androidx.compose.animation.AnimatedVisibility(
                visible = wdeState.phase == WdeScrapePhase.PAUSED_OBSTACLE,
                enter = slideInVertically { it } + fadeIn(),
                exit = slideOutVertically { it } + fadeOut(),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(horizontal = 12.dp, vertical = 14.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    val hasChapters = wdeState.scrapedChapterCount > 0
                    NeoBrutalistPressBox(
                        onClick = {
                            if (hasChapters) {
                                if (wdeState.isAppendSession) {
                                    WdeScraperEngine.stopAndBuildEpub(context)
                                } else {
                                    WdeScraperEngine.openSaveDialogForCollectedChapters(context)
                                }
                            } else {
                                WdeScraperEngine.cancelAndExitScraping(context)
                            }
                        },
                        isPill = true,
                        shadowOffset = 3.dp,
                        pressDepth = 2.dp,
                        borderWidth = 1.5.dp,
                        containerColor = IosRed,
                        borderColor = borderCol,
                        shadowColor = shadowCol,
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("wde_obstacle_stop_finish_button")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Icon(
                                imageVector = if (hasChapters) Icons.Rounded.Stop else Icons.Rounded.Close,
                                contentDescription = if (hasChapters) "Dừng và hoàn thành" else "Thoát quét",
                                tint = Color.White,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = if (hasChapters) {
                                    if (wdeState.isAppendSession) {
                                        "Dừng & Gộp (${wdeState.scrapedChapterCount})"
                                    } else {
                                        "Dừng & Lưu (${wdeState.scrapedChapterCount})"
                                    }
                                } else {
                                    "Thoát quét"
                                },
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = Color.White,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    NeoBrutalistPressBox(
                        onClick = { WdeScraperEngine.resumeAfterObstacle(context) },
                        isPill = true,
                        shadowOffset = 3.dp,
                        pressDepth = 2.dp,
                        borderWidth = 1.5.dp,
                        containerColor = IosGreen,
                        borderColor = borderCol,
                        shadowColor = shadowCol,
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("wde_resume_scan_corner_button")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.PlayArrow,
                                contentDescription = "Tiếp tục quét",
                                tint = Color.White,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = "Tiếp tục quét",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = Color.White,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                }
            }

            // 2c. Live Foreground Scraping Pill Bar (when RUNNING or BUILDING_EPUB)
            androidx.compose.animation.AnimatedVisibility(
                visible = wdeState.phase == WdeScrapePhase.RUNNING ||
                    wdeState.phase == WdeScrapePhase.BUILDING_EPUB,
                enter = slideInVertically { it } + fadeIn(),
                exit = slideOutVertically { it } + fadeOut(),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(horizontal = 12.dp, vertical = 14.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .neoHardOffsetShadow(
                            cornerRadius = 999.dp,
                            offsetX = 3.dp,
                            offsetY = 3.dp,
                            shadowColor = shadowCol
                        )
                        .clip(RoundedCornerShape(50))
                        .background(paperBg)
                        .border(1.5.dp, borderCol, RoundedCornerShape(50))
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(7.dp)
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                        color = IosBlue
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        val countdownText = if (wdeState.phase == WdeScrapePhase.RUNNING && wdeState.remainingBackgroundSeconds >= 0L) {
                            val mins = wdeState.remainingBackgroundSeconds / 60L
                            val secs = wdeState.remainingBackgroundSeconds % 60L
                            String.format(Locale.US, " • %dp%02ds", mins, secs)
                        } else {
                            ""
                        }
                        val turboPrefix = if (wdeState.phase == WdeScrapePhase.RUNNING && wdeState.turboModeEnabled) "⚡ " else ""
                        Text(
                            text = when {
                                wdeState.phase == WdeScrapePhase.BUILDING_EPUB -> {
                                    if (wdeState.isAppendSession) {
                                        "Đang gộp vào ${wdeState.appendTargetBookTitle.orEmpty()}…"
                                    } else {
                                        "Đang đóng gói EPUB…"
                                    }
                                }
                                wdeState.collectTotalTarget > 0 ->
                                    "Đang gom: ${wdeState.scrapedChapterCount}/${wdeState.collectTotalTarget} chương$countdownText"
                                wdeState.scanTargetCount > 0 -> {
                                    val prefix = if (wdeState.isAppendSession) "Quét tiếp" else "Đang quét"
                                    "$turboPrefix$prefix: ${wdeState.scrapedChapterCount}/${wdeState.scanTargetCount} ${wdeState.scanUnit.label}$countdownText"
                                }
                                else ->
                                    "${turboPrefix}Đang quét: ${wdeState.scrapedChapterCount} ${wdeState.scanUnit.label}$countdownText"
                            },
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = primaryInk,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = wdeState.lastChapterTitle.ifBlank { wdeState.statusMessage },
                            fontSize = 10.sp,
                            color = secondaryInk,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    if (wdeState.phase == WdeScrapePhase.RUNNING) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .background(IosOrange.copy(alpha = 0.16f))
                                .border(1.dp, IosOrange.copy(alpha = 0.7f), RoundedCornerShape(50))
                                .clickable {
                                    WdeScraperEngine.pauseScanningManually(context)
                                }
                                .padding(horizontal = 8.dp, vertical = 6.dp)
                                .testTag("wde_browser_pause_scan_button")
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Pause,
                                    contentDescription = "Tạm dừng quét",
                                    tint = IosOrange,
                                    modifier = Modifier.size(13.dp)
                                )
                                Text(
                                    text = "Tạm dừng",
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = IosOrange,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }

                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .background(trayBg)
                                .border(1.dp, borderCol.copy(alpha = 0.6f), RoundedCornerShape(50))
                                .clickable {
                                    WdeScraperEngine.switchToBackgroundMode(context)
                                    onMinimizeToBackground()
                                }
                                .padding(horizontal = 8.dp, vertical = 6.dp)
                                .testTag("wde_browser_minimize_button")
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.KeyboardArrowDown,
                                    contentDescription = "Chạy ẩn",
                                    tint = primaryInk,
                                    modifier = Modifier.size(13.dp)
                                )
                                Text(
                                    text = "Ẩn",
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = primaryInk,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }

                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .background(IosRed)
                                .border(1.dp, borderCol, RoundedCornerShape(50))
                                .clickable {
                                    if (wdeState.scrapedChapterCount > 0) {
                                        if (wdeState.isAppendSession) {
                                            WdeScraperEngine.stopAndBuildEpub(context)
                                        } else {
                                            WdeScraperEngine.openSaveDialogForCollectedChapters(context)
                                        }
                                    } else {
                                        WdeScraperEngine.cancelAndExitScraping(context)
                                    }
                                }
                                .padding(horizontal = 9.dp, vertical = 6.dp)
                                .testTag("wde_browser_stop_save_button")
                        ) {
                            Text(
                                text = when {
                                    wdeState.scrapedChapterCount <= 0 -> "Thoát"
                                    wdeState.isAppendSession -> "Gộp ngay"
                                    else -> "Lưu lại"
                                },
                                fontSize = 10.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = Color.White,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                }
            }

            // 2c-bis. Floating Pure HTML Jsoup Progress / Completed Pill (when dialog is closed)
            androidx.compose.animation.AnimatedVisibility(
                visible = !showScanConfigDialog && !showContinueScanDialog &&
                    (pureHtmlState.isBusy ||
                        (pureHtmlState.phase == com.example.wde.WdePureHtmlPhase.COMPLETED &&
                            !pureHtmlState.savedBookId.isNullOrBlank())),
                enter = slideInVertically { it } + fadeIn(),
                exit = slideOutVertically { it } + fadeOut(),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(horizontal = 12.dp, vertical = 14.dp)
            ) {
                val isHtmlDone = pureHtmlState.phase == com.example.wde.WdePureHtmlPhase.COMPLETED
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .neoHardOffsetShadow(
                            cornerRadius = 18.dp,
                            offsetX = 3.dp,
                            offsetY = 3.dp,
                            shadowColor = shadowCol
                        )
                        .clip(RoundedCornerShape(18.dp))
                        .background(paperBg)
                        .border(1.5.dp, if (isHtmlDone) IosGreen else IosOrange, RoundedCornerShape(18.dp))
                        .clickable {
                            openScanDialogInPureHtml = true
                            showScanConfigDialog = true
                        }
                        .padding(horizontal = 12.dp, vertical = 10.dp)
                        .testTag("wde_pure_html_floating_banner"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (pureHtmlState.isBusy) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.2.dp,
                            color = IosOrange
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Rounded.Code,
                            contentDescription = null,
                            tint = IosGreen,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (isHtmlDone) {
                                "Quét HTML xong: ${pureHtmlState.savedBookTitle.ifBlank { pureHtmlState.bookTitle }} (${pureHtmlState.savedChapterCount} ch.)"
                            } else {
                                "Quét HTML (Jsoup): ${pureHtmlState.currentDownloadedCount}/${pureHtmlState.totalToDownload.coerceAtLeast(1)} (${pureHtmlState.progressPercent}%)"
                            },
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = primaryInk,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = if (isHtmlDone) {
                                pureHtmlState.savedDeviceDisplayPath.ifBlank { pureHtmlState.statusMessage }
                            } else {
                                pureHtmlState.currentChapterTitle.ifBlank { pureHtmlState.statusMessage }
                            },
                            fontSize = 10.sp,
                            color = secondaryInk,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    if (isHtmlDone) {
                        NeoBrutalistPressBox(
                            onClick = {
                                val bookId = pureHtmlState.savedBookId
                                com.example.wde.WdePureHtmlJsoupScraper.resetStatus()
                                if (!bookId.isNullOrBlank()) {
                                    onOpenCompletedBook(bookId)
                                }
                            },
                            isPill = true,
                            shadowOffset = 2.dp,
                            pressDepth = 1.5.dp,
                            borderWidth = 1.2.dp,
                            containerColor = IosGreen,
                            borderColor = borderCol,
                            shadowColor = shadowCol,
                            modifier = Modifier.height(32.dp)
                        ) {
                            Text(
                                text = "Đọc ngay",
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = Color.White,
                                modifier = Modifier.padding(horizontal = 10.dp)
                            )
                        }
                        Box(
                            modifier = Modifier
                                .size(28.dp)
                                .clip(CircleShape)
                                .background(trayBg)
                                .border(1.dp, borderCol.copy(alpha = 0.5f), CircleShape)
                                .clickable { com.example.wde.WdePureHtmlJsoupScraper.resetStatus() },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "Đóng",
                                tint = primaryInk,
                                modifier = Modifier.size(14.dp)
                            )
                        }
                    } else {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .background(IosRed)
                                .border(1.dp, borderCol, RoundedCornerShape(50))
                                .clickable { com.example.wde.WdePureHtmlJsoupScraper.cancelScraping() }
                                .padding(horizontal = 9.dp, vertical = 5.dp)
                        ) {
                            Text(
                                text = "Hủy",
                                fontSize = 10.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = Color.White
                            )
                        }
                    }
                }
            }

            // 2d. Completed Overlay Pill inside WebView (with dismiss Close button)
            androidx.compose.animation.AnimatedVisibility(
                visible = wdeState.phase == WdeScrapePhase.COMPLETED && !wdeState.completedBookId.isNullOrBlank(),
                enter = slideInVertically { it } + fadeIn(),
                exit = slideOutVertically { it } + fadeOut(),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(horizontal = 12.dp, vertical = 14.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .neoHardOffsetShadow(
                            cornerRadius = 18.dp,
                            offsetX = 3.dp,
                            offsetY = 3.dp,
                            shadowColor = shadowCol
                        )
                        .clip(RoundedCornerShape(18.dp))
                        .background(paperBg)
                        .border(1.5.dp, IosGreen, RoundedCornerShape(18.dp))
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (wdeState.isAppendCompleted && wdeState.completedAddedChapterCount > 0) {
                                "Đã gộp thêm ${wdeState.completedAddedChapterCount} chương mới vào ${wdeState.completedBookTitle.orEmpty()}"
                            } else {
                                wdeState.statusMessage.ifBlank {
                                    "Đã hoàn thành EPUB (${wdeState.completedChapterCount} chương)"
                                }
                            },
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = primaryInk,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = if (wdeState.isAppendCompleted) {
                                "Tổng ${wdeState.completedChapterCount} chương • Giữ nguyên vị trí đọc"
                            } else {
                                wdeState.completedBookTitle.orEmpty()
                            },
                            fontSize = 10.sp,
                            color = secondaryInk,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    NeoBrutalistPressBox(
                        onClick = {
                            val bookId = wdeState.completedBookId
                            WdeScraperEngine.dismissBannerOrCompleted()
                            if (!bookId.isNullOrBlank()) {
                                onOpenCompletedBook(bookId)
                            }
                        },
                        isPill = true,
                        shadowOffset = 2.dp,
                        pressDepth = 1.5.dp,
                        borderWidth = 1.2.dp,
                        containerColor = IosGreen,
                        borderColor = borderCol,
                        shadowColor = shadowCol,
                        modifier = Modifier
                            .height(36.dp)
                            .testTag("wde_completed_read_now_button")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 11.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.AutoStories,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = "Đọc ngay",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = Color.White
                            )
                        }
                    }
                    Box(
                        modifier = Modifier
                            .size(30.dp)
                            .clip(CircleShape)
                            .clickable { WdeScraperEngine.dismissBannerOrCompleted() }
                            .testTag("wde_completed_close_button"),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Đóng thông báo hoàn thành",
                            tint = secondaryInk,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }

            // 2e. Error Overlay Pill inside WebView (always dismissible)
            androidx.compose.animation.AnimatedVisibility(
                visible = wdeState.phase == WdeScrapePhase.ERROR,
                enter = slideInVertically { it } + fadeIn(),
                exit = slideOutVertically { it } + fadeOut(),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(horizontal = 12.dp, vertical = 14.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .neoHardOffsetShadow(
                            cornerRadius = 18.dp,
                            offsetX = 3.dp,
                            offsetY = 3.dp,
                            shadowColor = shadowCol
                        )
                        .clip(RoundedCornerShape(18.dp))
                        .background(paperBg)
                        .border(1.5.dp, IosRed, RoundedCornerShape(18.dp))
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.ErrorOutline,
                        contentDescription = null,
                        tint = IosRed,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = wdeState.errorMessage ?: "Quá trình quét gặp sự cố.",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = primaryInk,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    NeoBrutalistPressBox(
                        onClick = { WdeScraperEngine.dismissBannerOrCompleted() },
                        isPill = true,
                        shadowOffset = 2.dp,
                        pressDepth = 1.5.dp,
                        borderWidth = 1.2.dp,
                        containerColor = IosRed,
                        borderColor = borderCol,
                        shadowColor = shadowCol,
                        modifier = Modifier
                            .height(34.dp)
                            .testTag("wde_error_exit_button")
                    ) {
                        Text(
                            text = "Thoát",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = Color.White,
                            modifier = Modifier.padding(horizontal = 12.dp)
                        )
                    }
                }
            }

            // 2e-bis. Realtime Chapter Navigation Toast Pill
            androidx.compose.animation.AnimatedVisibility(
                visible = !wdeState.autoNextStatusNotice.isNullOrBlank(),
                enter = slideInVertically { -it } + fadeIn(),
                exit = slideOutVertically { -it } + fadeOut(),
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(horizontal = 16.dp, vertical = 10.dp)
            ) {
                Row(
                    modifier = Modifier
                        .neoHardOffsetShadow(
                            cornerRadius = 999.dp,
                            offsetX = 2.5.dp,
                            offsetY = 2.5.dp,
                            shadowColor = shadowCol
                        )
                        .clip(RoundedCornerShape(50))
                        .background(paperBg)
                        .border(1.5.dp, borderCol, RoundedCornerShape(50))
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                        .testTag("wde_auto_next_notice_pill"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.FastForward,
                        contentDescription = null,
                        tint = IosOrange,
                        modifier = Modifier.size(14.dp)
                    )
                    Text(
                        text = wdeState.autoNextStatusNotice.orEmpty(),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = primaryInk,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            // 2f. Dedicated WDE Web Reader Display Settings Bottom Sheet (100% independent of main Book Reader)
            if (showWebReaderPopover) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = 0.24f))
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null
                        ) {
                            showWebReaderPopover = false
                        }
                )
            }

            fun ensureWdeWebReaderActive(updatedPrefs: ReaderPreferences) {
                if (!wdeState.webReaderEnabled) {
                    WdeScraperEngine.setWebReaderEnabled(
                        context = context,
                        enabled = true,
                        readerPrefs = updatedPrefs,
                        customFonts = customFonts
                    )
                }
            }

            if (showTabSwitcherDialog) {
                WdeBrowserTabSwitcherDialog(
                    tabs = wdeState.tabs,
                    activeTabId = wdeState.activeTabId,
                    onSelectTab = { tabId ->
                        WdeScraperEngine.switchToTab(context, tabId)
                        showTabSwitcherDialog = false
                        isAssistiveMenuOpen = false
                    },
                    onCloseTab = { tabId ->
                        WdeScraperEngine.closeTab(context, tabId)
                    },
                    onCreateNewTab = {
                        WdeScraperEngine.createNewTab(context)
                        showTabSwitcherDialog = false
                        isAssistiveMenuOpen = false
                    },
                    onDismiss = { showTabSwitcherDialog = false }
                )
            }

            androidx.compose.animation.AnimatedVisibility(
                visible = showWebReaderPopover,
                enter = slideInVertically(
                    initialOffsetY = { it },
                    animationSpec = spring(dampingRatio = 0.86f, stiffness = 420f)
                ) + fadeIn(tween(150)),
                exit = slideOutVertically(
                    targetOffsetY = { it },
                    animationSpec = tween(180)
                ) + fadeOut(tween(130)),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .widthIn(max = 560.dp)
                    .fillMaxWidth()
                    .fillMaxHeight(0.76f)
            ) {
                WdeWebReaderDisplaySheet(
                    isEnabled = wdeState.webReaderEnabled,
                    prefs = readerPrefs,
                    customFonts = customFonts,
                    onToggleEnabled = { enable ->
                        WdeScraperEngine.setWebReaderEnabled(
                            context = context,
                            enabled = enable,
                            readerPrefs = readerPrefs,
                            customFonts = customFonts
                        )
                        if (!enable) {
                            showWebReaderPopover = false
                        }
                    },
                    onSelectFont = { fontId ->
                        onSelectFont(fontId)
                        ensureWdeWebReaderActive(readerPrefs.copy(fontId = fontId))
                    },
                    onSelectFontWeight = { weight ->
                        onSelectFontWeight(weight)
                        ensureWdeWebReaderActive(readerPrefs.copy(fontWeight = weight))
                    },
                    onDecreaseFontSize = {
                        onAdjustFontSize(-1f)
                        ensureWdeWebReaderActive(
                            readerPrefs.copy(
                                fontSizeSp = (readerPrefs.fontSizeSp - 1f)
                                    .coerceIn(LibraryManager.MIN_FONT_SIZE_SP, LibraryManager.MAX_FONT_SIZE_SP)
                            )
                        )
                    },
                    onIncreaseFontSize = {
                        onAdjustFontSize(1f)
                        ensureWdeWebReaderActive(
                            readerPrefs.copy(
                                fontSizeSp = (readerPrefs.fontSizeSp + 1f)
                                    .coerceIn(LibraryManager.MIN_FONT_SIZE_SP, LibraryManager.MAX_FONT_SIZE_SP)
                            )
                        )
                    },
                    onSetJustifyText = { enabled ->
                        onSetJustifyText(enabled)
                        ensureWdeWebReaderActive(readerPrefs.copy(justifyText = enabled))
                    },
                    onDecreaseMargin = {
                        onAdjustPageMargin(-4f)
                        ensureWdeWebReaderActive(readerPrefs)
                    },
                    onIncreaseMargin = {
                        onAdjustPageMargin(4f)
                        ensureWdeWebReaderActive(readerPrefs)
                    },
                    onDecreaseTopMargin = {
                        onAdjustTopMargin(-LibraryManager.STEP_TOP_MARGIN_DP)
                        ensureWdeWebReaderActive(readerPrefs)
                    },
                    onIncreaseTopMargin = {
                        onAdjustTopMargin(LibraryManager.STEP_TOP_MARGIN_DP)
                        ensureWdeWebReaderActive(readerPrefs)
                    },
                    onDecreaseBottomMargin = {
                        onAdjustBottomMargin(-LibraryManager.STEP_BOTTOM_MARGIN_DP)
                        ensureWdeWebReaderActive(readerPrefs)
                    },
                    onIncreaseBottomMargin = {
                        onAdjustBottomMargin(LibraryManager.STEP_BOTTOM_MARGIN_DP)
                        ensureWdeWebReaderActive(readerPrefs)
                    },
                    onDecreaseLineHeight = {
                        onAdjustLineHeight(-0.1f)
                        ensureWdeWebReaderActive(readerPrefs)
                    },
                    onIncreaseLineHeight = {
                        onAdjustLineHeight(0.1f)
                        ensureWdeWebReaderActive(readerPrefs)
                    },
                    onDecreaseParagraphSpacing = {
                        onAdjustParagraphSpacing(-LibraryManager.STEP_PARAGRAPH_SPACING_DP)
                        ensureWdeWebReaderActive(readerPrefs)
                    },
                    onIncreaseParagraphSpacing = {
                        onAdjustParagraphSpacing(LibraryManager.STEP_PARAGRAPH_SPACING_DP)
                        ensureWdeWebReaderActive(readerPrefs)
                    },
                    onDecreaseLetterSpacing = {
                        onAdjustLetterSpacing(-0.25f)
                        ensureWdeWebReaderActive(readerPrefs)
                    },
                    onIncreaseLetterSpacing = {
                        onAdjustLetterSpacing(0.25f)
                        ensureWdeWebReaderActive(readerPrefs)
                    },
                    onSelectPaperTheme = { theme ->
                        onSelectPaperTheme(theme)
                        ensureWdeWebReaderActive(readerPrefs.copy(paperTheme = theme))
                    },
                    onImportCustomPaperBgClick = {
                        wdeCustomPaperBgPickerLauncher.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                        )
                    },
                    onClearCustomPaperBg = {
                        onClearCustomPaperBg()
                    },
                    onSetCustomPaperBgOverlayAlpha = { alpha ->
                        onSetCustomPaperBgOverlayAlpha(alpha)
                        ensureWdeWebReaderActive(readerPrefs.copy(customPaperBgOverlayAlpha = alpha))
                    },
                    onSetCustomPaperBgOverlayDark = { dark ->
                        onSetCustomPaperBgOverlayDark(dark)
                        ensureWdeWebReaderActive(readerPrefs.copy(customPaperBgOverlayDark = dark))
                    },
                    onClose = { showWebReaderPopover = false }
                )
            }

            // =====================================================================
            // 2g. CỬA SỔ NỔI KẾT QUẢ QUÉT (mở khi bấm nút ☰ giọt nước bên trái dưới)
            // =====================================================================
            val isDarkDroplet = if (wdeState.webReaderEnabled) {
                readerPrefs.paperTheme.isDarkPaper
            } else {
                isSystemInDarkTheme()
            }
            val dropletInk = if (isDarkDroplet) Color(0xFFF5F2EB) else NeoInkLight
            val hasBottomStatusBanner = wdeState.phase == WdeScrapePhase.PAUSED_OBSTACLE ||
                wdeState.phase == WdeScrapePhase.RUNNING ||
                wdeState.phase == WdeScrapePhase.BUILDING_EPUB ||
                (wdeState.phase == WdeScrapePhase.COMPLETED && !wdeState.completedBookId.isNullOrBlank()) ||
                wdeState.phase == WdeScrapePhase.ERROR
            val floatingBottomPadding by animateDpAsState(
                targetValue = if (hasBottomStatusBanner) 86.dp else 18.dp,
                animationSpec = spring(
                    dampingRatio = 0.82f,
                    stiffness = Spring.StiffnessMediumLow
                ),
                label = "wde_floating_droplet_bottom_padding"
            )

            if (showResultsPopup) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = 0.16f))
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null
                        ) {
                            showResultsPopup = false
                        }
                )
            }

            androidx.compose.animation.AnimatedVisibility(
                visible = showResultsPopup,
                enter = fadeIn(tween(180)) + scaleIn(
                    initialScale = 0.90f,
                    transformOrigin = TransformOrigin(0.12f, 1f),
                    animationSpec = spring(
                        dampingRatio = 0.78f,
                        stiffness = Spring.StiffnessMediumLow
                    )
                ),
                exit = fadeOut(tween(140)) + scaleOut(
                    targetScale = 0.92f,
                    transformOrigin = TransformOrigin(0.12f, 1f),
                    animationSpec = tween(140)
                ),
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(
                        start = 12.dp,
                        end = 12.dp,
                        bottom = floatingBottomPadding + 58.dp
                    )
                    .widthIn(max = 520.dp)
            ) {
                WdeScrapedResultsPopupWindow(
                    chapterCount = wdeState.scrapedChapterCount,
                    chapters = wdeState.scrapedChaptersPreview,
                    autoTocPreview = wdeState.autoTocPreview,
                    isRunning = wdeState.phase == WdeScrapePhase.RUNNING,
                    isBuilding = isBusyBuilding,
                    onSaveClick = {
                        showResultsPopup = false
                        WdeScraperEngine.openSaveDialogForCollectedChapters(context)
                    },
                    onResetClick = { WdeScraperEngine.resetScrapedResults(context) },
                    onClose = { showResultsPopup = false }
                )
            }

            // =====================================================================
            // 2g-bis. LỚP ĐỌC TRỰC TIẾP WEBVIEW (LIVE READER + VISION OCR + PHỤ ĐỀ)
            // =====================================================================
            WdeLiveReaderOverlay(
                liveState = liveReaderState,
                savedNextTarget = wdeState.savedNextTargetForHost,
                isDarkSurface = isDarkDroplet,
                onTogglePlayPause = { WdeLiveReaderEngine.togglePlayPauseSpeaking(context) },
                onStopSpeaking = {
                    WdeLiveReaderEngine.stopSpeaking()
                    if (liveReaderState.isCollectingEpub && WdeScraperEngine.hasUnsavedCollectedChapters()) {
                        promptSaveLiveCollectedIfAny(closeWdeOnDefer = false)
                    }
                },
                onToggleCollectNewEpub = {
                    val turnedOn = WdeLiveReaderEngine.toggleCollectNewEpub(context)
                    if (!turnedOn && WdeScraperEngine.hasUnsavedCollectedChapters()) {
                        promptSaveLiveCollectedIfAny(closeWdeOnDefer = false)
                    }
                },
                onOpenAppendBookPicker = {
                    focusManager.clearFocus()
                    showWebReaderPopover = false
                    showResultsPopup = false
                    isAssistiveMenuOpen = false
                    showLiveAppendPickerDialog = true
                },
                onClearAppendTarget = {
                    val hadUnsaved = WdeScraperEngine.hasUnsavedCollectedChapters()
                    WdeLiveReaderEngine.clearAppendTargetBook()
                    if (hadUnsaved) {
                        promptSaveLiveCollectedIfAny(closeWdeOnDefer = false)
                    }
                },
                onSelectPageTurnMode = { mode -> WdeLiveReaderEngine.setPageTurnMode(mode) },
                onStartPickNextButton = {
                    resumeDialogAfterPickNext = null
                    WdeLiveReaderEngine.setPickingNextButton(true)
                },
                onCancelPickNextButton = {
                    WdeLiveReaderEngine.setPickingNextButton(false)
                    when (resumeDialogAfterPickNext) {
                        "scan" -> showScanConfigDialog = true
                        "continue_scan" -> showContinueScanDialog = true
                    }
                    resumeDialogAfterPickNext = null
                },
                onPickNextButtonCoordinate = { relX, relY ->
                    WdeScraperEngine.inspectPointForNextTarget(context, relX, relY) { target ->
                        WdeScraperEngine.saveCustomNextTarget(context, target)
                        WdeLiveReaderEngine.setPickingNextButton(false)
                        when (resumeDialogAfterPickNext) {
                            "scan" -> showScanConfigDialog = true
                            "continue_scan" -> showContinueScanDialog = true
                        }
                        resumeDialogAfterPickNext = null
                    }
                },
                onClearSavedNextTarget = { WdeScraperEngine.clearCustomNextTarget(context) },
                onOpenStylePopover = {
                    if (!wdeState.webReaderEnabled) {
                        WdeScraperEngine.setWebReaderEnabled(
                            context = context,
                            enabled = true,
                            readerPrefs = readerPrefs,
                            customFonts = customFonts
                        )
                    }
                    showWebReaderPopover = !showWebReaderPopover
                },
                onSetControlsVisible = { visible -> WdeLiveReaderEngine.setControlsVisible(visible) },
                onSetBlackScreenSaver = { enabled -> WdeLiveReaderEngine.setBlackScreenSaver(enabled) },
                onExitLiveReader = {
                    val hadUnsaved = WdeScraperEngine.hasUnsavedCollectedChapters()
                    WdeLiveReaderEngine.exitLiveReader()
                    if (hadUnsaved) {
                        promptSaveLiveCollectedIfAny(closeWdeOnDefer = false)
                    }
                },
                onToggleOcrDialogVisible = { WdeLiveReaderEngine.toggleOcrDialogVisible() },
                onRescanCurrentPageOcr = { WdeLiveReaderEngine.rescanCurrentPageOcr(context) },
                onCancelChapterScan = { WdeLiveReaderEngine.cancelChapterScan() },
                onReturnToListeningPosition = { WdeLiveReaderEngine.returnToCurrentListeningPosition() },
                onHideToAppHome = {
                    WdeScraperEngine.captureAndSaveCurrentReadingPosition(context)
                    WdeLiveReaderEngine.persistCurrentAudioPositionNow(context)
                    WdeLiveReaderEngine.enterHiddenBackgroundListening()
                    onMinimizeToBackground()
                },
                isImmersiveTopEdge = isImmersiveWebReader
            )

            // =====================================================================
            // 2h. LỚP PHỦ CHẠM NGOÀI ĐỂ ĐÓNG MENU DỌC & ẨN THANH WEB
            //     (Nằm dưới thanh địa chỉ nổi nên người dùng vẫn gõ URL / bấm Back trực tiếp được)
            // =====================================================================
            if (isAssistiveMenuOpen) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = 0.14f))
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null
                        ) {
                            focusManager.clearFocus()
                            isAssistiveMenuOpen = false
                        }
                        .testTag("wde_assistive_menu_scrim")
                )
            }
        }

        // =====================================================================
        // 2i. THANH WEB NỔI PHÍA TRÊN (GPU OVERLAY — KHÔNG LÀM CO GIÃN WEBVIEW!)
        //     Khi bấm sáng nút Home ảo -> trượt mượt xuống; khi ẩn -> trượt mượt lên
        // =====================================================================
        AnimatedVisibility(
            visible = isTopBarVisible,
            enter = slideInVertically(
                initialOffsetY = { -it },
                animationSpec = spring(dampingRatio = 0.86f, stiffness = 560f)
            ) + fadeIn(tween(140, easing = FastOutSlowInEasing)),
            exit = slideOutVertically(
                targetOffsetY = { -it },
                animationSpec = tween(125, easing = FastOutLinearInEasing)
            ) + fadeOut(tween(110, easing = FastOutLinearInEasing)),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .graphicsLayer {
                    compositingStrategy = CompositingStrategy.Offscreen
                }
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(paperBg.copy(alpha = 0.97f))
                    .then(
                        if (isImmersiveWebReader) {
                            Modifier.padding(top = 6.dp)
                        } else {
                            Modifier.statusBarsPadding()
                        }
                    )
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 8.dp, end = 8.dp, top = 5.dp, bottom = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    // Back button
                    Box(
                        modifier = Modifier
                            .size(28.dp)
                            .clip(CircleShape)
                            .background(trayBg)
                            .border(1.1.dp, borderCol.copy(alpha = 0.7f), CircleShape)
                            .clickable {
                                if (!WdeScraperEngine.goBack(context)) {
                                    requestExitWdeBrowser()
                                }
                            }
                            .testTag("wde_browser_back_button"),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.ArrowBackIosNew,
                            contentDescription = "Quay lại",
                            tint = primaryInk,
                            modifier = Modifier.size(11.dp)
                        )
                    }

                    // URL Pill Address Bar (wide & easy to tap)
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .height(32.dp)
                            .clip(RoundedCornerShape(50))
                            .background(trayBg)
                            .border(1.1.dp, borderCol.copy(alpha = 0.7f), RoundedCornerShape(50))
                            .padding(horizontal = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        BasicTextField(
                            value = urlDraft,
                            onValueChange = { urlDraft = it },
                            singleLine = true,
                            textStyle = TextStyle(
                                fontSize = 11.sp,
                                color = primaryInk,
                                fontWeight = FontWeight.Medium
                            ),
                            cursorBrush = SolidColor(IosBlue),
                            keyboardOptions = KeyboardOptions(
                                keyboardType = KeyboardType.Uri,
                                imeAction = ImeAction.Go
                            ),
                            keyboardActions = KeyboardActions(
                                onGo = {
                                    focusManager.clearFocus()
                                    isAssistiveMenuOpen = false
                                    WdeScraperEngine.loadUrlOrSearch(context, urlDraft)
                                }
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("wde_browser_url_input")
                        )
                        if (urlDraft.isNotEmpty()) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "Xóa địa chỉ",
                                tint = secondaryInk,
                                modifier = Modifier
                                    .size(12.dp)
                                    .clickable { urlDraft = "" }
                            )
                        }
                    }

                    // Reload button
                    Box(
                        modifier = Modifier
                            .size(28.dp)
                            .clip(CircleShape)
                            .background(trayBg)
                            .border(1.1.dp, borderCol.copy(alpha = 0.7f), CircleShape)
                            .clickable { WdeScraperEngine.reload(context) }
                            .testTag("wde_browser_reload_button"),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = "Tải lại",
                            tint = primaryInk,
                            modifier = Modifier.size(12.dp)
                        )
                    }

                    // Chrome-style Tab Counter Square Button [N]
                    val openTabCount = wdeState.tabs.size.coerceAtLeast(1)
                    Box(
                        modifier = Modifier
                            .size(28.dp)
                            .clip(RoundedCornerShape(7.dp))
                            .background(if (openTabCount > 1) IosBlue.copy(alpha = 0.14f) else trayBg)
                            .border(
                                width = 1.4.dp,
                                color = if (openTabCount > 1) IosBlue else borderCol.copy(alpha = 0.8f),
                                shape = RoundedCornerShape(7.dp)
                            )
                            .clickable {
                                focusManager.clearFocus()
                                showTabSwitcherDialog = true
                            }
                            .testTag("wde_browser_tabs_button"),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = if (openTabCount > 99) "99+" else "$openTabCount",
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = if (openTabCount > 1) IosBlue else primaryInk,
                            maxLines = 1
                        )
                    }

                    // Close / Return to WDE Hub
                    Box(
                        modifier = Modifier
                            .size(26.dp)
                            .clip(CircleShape)
                            .clickable(onClick = ::requestExitWdeBrowser)
                            .testTag("wde_browser_close_button"),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Đóng trình duyệt",
                            tint = secondaryInk,
                            modifier = Modifier.size(13.dp)
                        )
                    }
                }

                // Thin loading progress indicator
                if (wdeState.isPageLoading && wdeState.loadProgress in 1..99) {
                    LinearProgressIndicator(
                        progress = { wdeState.loadProgress / 100f },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(2.5.dp),
                        color = IosBlue,
                        trackColor = Color.Transparent
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(1.2.dp)
                            .background(borderCol.copy(alpha = 0.25f))
                    )
                }
            }
        }

    // Nút Home ảo AssistiveTouch kính lỏng mờ + 1 dọc icon nhỏ xổ trực tiếp từ nút Home ảo
    val isDarkAssistive = if (wdeState.webReaderEnabled) {
        readerPrefs.paperTheme.isDarkPaper ||
            (readerPrefs.paperTheme == ReaderPaperTheme.CUSTOM_IMAGE && readerPrefs.customPaperBgOverlayDark)
    } else {
        isSystemInDarkTheme()
    }
    val assistiveDropletInk = if (isDarkAssistive) Color(0xFFF5F2EB) else NeoInkLight
    val canContinueScan = !isScanningOrPaused && !isBusyBuilding
    val hasCollectedChapters = wdeState.scrapedChapterCount > 0
    val canSaveNow = hasCollectedChapters && !isScanningOrPaused && !isBusyBuilding
    val readerActive = wdeState.webReaderEnabled
    val liveReaderActive = liveReaderState.isLiveReaderActive
    val scanAccent = if (isScanningOrPaused) IosRed else IosBlue

    if (showVirtualHomeButton) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .alpha(if (liveReaderState.isCapturingScreenshot) 0f else 1f)
        ) {
        AssistiveFloatingButton(
            isControlsVisible = isAssistiveMenuOpen,
            onClick = {
                focusManager.clearFocus()
                val nextOpen = !isAssistiveMenuOpen
                isAssistiveMenuOpen = nextOpen
                if (nextOpen) {
                    showWebReaderPopover = false
                    showResultsPopup = false
                }
            },
            onDragStart = {
                if (isAssistiveMenuOpen) {
                    focusManager.clearFocus()
                    isAssistiveMenuOpen = false
                }
            },
            isDarkSurface = isDarkAssistive,
            initialVerticalFraction = 0.68f,
            topMenuClearance = 54.dp,
            testTagName = "wde_assistive_floating_button",
            expandedMenuContent = { isSnappedRight, _, maxMenuHeight ->
                Column(
                    modifier = Modifier
                        .heightIn(max = maxMenuHeight)
                        .verticalScroll(rememberScrollState())
                        .testTag("wde_assistive_action_pad"),
                    horizontalAlignment = if (isSnappedRight) Alignment.End else Alignment.Start,
                    verticalArrangement = Arrangement.spacedBy(7.dp)
                ) {
                    // 1. Quét / Dừng
                    WdeAssistiveVerticalIconItem(
                        icon = if (isScanningOrPaused) Icons.Rounded.Stop else Icons.Rounded.AutoAwesome,
                        label = if (isScanningOrPaused) "Dừng" else "Quét",
                        contentDescription = if (isScanningOrPaused) "Dừng quét" else "Quét truyện",
                        accentColor = scanAccent,
                        isDarkDroplet = isDarkAssistive,
                        dropletInk = assistiveDropletInk,
                        isSnappedRight = isSnappedRight,
                        testTagName = "wde_browser_scan_button",
                        onClick = {
                            focusManager.clearFocus()
                            showWebReaderPopover = false
                            isAssistiveMenuOpen = false
                            if (isScanningOrPaused) {
                                if (wdeState.scrapedChapterCount > 0) {
                                    if (wdeState.isAppendSession) {
                                        WdeScraperEngine.stopAndBuildEpub(context)
                                    } else {
                                        WdeScraperEngine.openSaveDialogForCollectedChapters(context)
                                    }
                                } else {
                                    WdeScraperEngine.cancelAndExitScraping(context)
                                }
                            } else if (!isBusyBuilding) {
                                ensureNotificationPermission()
                                pendingBookTitle = wdeState.detectedStory?.bookTitle?.ifBlank { null }
                                    ?: wdeState.pageTitle
                                WdeScraperEngine.inspectCurrentSourcePage(context)
                                openScanDialogInPureHtml = false
                                showScanConfigDialog = true
                            }
                        }
                    )

                    // 2. Quét tiếp
                    WdeAssistiveVerticalIconItem(
                        icon = Icons.Rounded.LibraryAdd,
                        label = "Quét tiếp",
                        contentDescription = "Quét tiếp vào sách đã có",
                        accentColor = if (canContinueScan) IosOrange else null,
                        enabled = canContinueScan,
                        isDarkDroplet = isDarkAssistive,
                        dropletInk = assistiveDropletInk,
                        isSnappedRight = isSnappedRight,
                        testTagName = "wde_browser_continue_scan_button",
                        onClick = {
                            if (canContinueScan) {
                                focusManager.clearFocus()
                                showWebReaderPopover = false
                                isAssistiveMenuOpen = false
                                ensureNotificationPermission()
                                WdeScraperEngine.inspectCurrentSourcePage(context)
                                showContinueScanDialog = true
                            }
                        }
                    )

                    // 3. Lưu
                    WdeAssistiveVerticalIconItem(
                        icon = Icons.Rounded.Save,
                        label = "Lưu",
                        contentDescription = "Lưu sách đã quét",
                        accentColor = if (canSaveNow) IosGreen else null,
                        badgeCount = wdeState.scrapedChapterCount,
                        badgeColor = IosGreen,
                        isDarkDroplet = isDarkAssistive,
                        dropletInk = assistiveDropletInk,
                        isSnappedRight = isSnappedRight,
                        testTagName = "wde_toolbar_collect_save_button",
                        onClick = {
                            focusManager.clearFocus()
                            showWebReaderPopover = false
                            isAssistiveMenuOpen = false
                            if (canSaveNow) {
                                WdeScraperEngine.openSaveDialogForCollectedChapters(context)
                            } else {
                                showResultsPopup = true
                            }
                        }
                    )

                    // 4. Đọc web — Vừa bật chế độ Đọc web vừa mở đồng thời Cài đặt đọc web luôn
                    WdeAssistiveVerticalIconItem(
                        icon = Icons.Rounded.MenuBook,
                        label = if (readerActive) "Đọc web ✓" else "Đọc web",
                        contentDescription = "Bật chế độ đọc web và mở cài đặt đọc web",
                        accentColor = if (readerActive) IosOrange else IosBlue,
                        isDarkDroplet = isDarkAssistive,
                        dropletInk = assistiveDropletInk,
                        isSnappedRight = isSnappedRight,
                        testTagName = "wde_browser_reader_mode_button",
                        onClick = {
                            focusManager.clearFocus()
                            isAssistiveMenuOpen = false
                            showResultsPopup = false
                            if (!readerActive) {
                                WdeScraperEngine.setWebReaderEnabled(
                                    context = context,
                                    enabled = true,
                                    readerPrefs = readerPrefs,
                                    customFonts = customFonts
                                )
                            }
                            showWebReaderPopover = true
                        }
                    )

                    // 5. Nghe web (đổi tên từ Đọc sách)
                    WdeAssistiveVerticalIconItem(
                        icon = Icons.Rounded.Headphones,
                        label = if (liveReaderActive) "Nghe web ✓" else "Nghe web",
                        contentDescription = "Nghe web trực tiếp WebView (Live Reader + Vision OCR)",
                        accentColor = if (liveReaderActive) IosGreen else IosBlue,
                        isDarkDroplet = isDarkAssistive,
                        dropletInk = assistiveDropletInk,
                        isSnappedRight = isSnappedRight,
                        testTagName = "wde_live_reader_button",
                        onClick = {
                            focusManager.clearFocus()
                            isAssistiveMenuOpen = false
                            showResultsPopup = false
                            showWebReaderPopover = false
                            if (!liveReaderActive) {
                                // Giữ nguyên 1 WebView hiển thị trực tiếp: KHÔNG bật chế độ Đọc web đè lên WebView
                                if (readerActive) {
                                    WdeScraperEngine.setWebReaderEnabled(
                                        context = context,
                                        enabled = false,
                                        readerPrefs = readerPrefs,
                                        customFonts = customFonts
                                    )
                                }
                                WdeLiveReaderEngine.setLiveReaderActive(true)
                            } else if (!liveReaderState.areControlsVisible) {
                                WdeLiveReaderEngine.setControlsVisible(true)
                            } else {
                                val hadUnsaved = WdeScraperEngine.hasUnsavedCollectedChapters()
                                WdeLiveReaderEngine.exitLiveReader()
                                if (hadUnsaved) {
                                    promptSaveLiveCollectedIfAny(closeWdeOnDefer = false)
                                }
                            }
                        }
                    )

                    // 6. Thoát WDE
                    WdeAssistiveVerticalIconItem(
                        icon = Icons.Rounded.Close,
                        label = "Thoát",
                        contentDescription = "Thoát chế độ WDE",
                        accentColor = IosRed,
                        isDarkDroplet = isDarkAssistive,
                        dropletInk = assistiveDropletInk,
                        isSnappedRight = isSnappedRight,
                        testTagName = "wde_assistive_exit_button",
                        onClick = { requestExitWdeBrowser() }
                    )
                }
            }
        )
        }
    }

    // Chế độ "Màn hình đen tiết kiệm pin" (#000000 OLED) phủ toàn màn hình
    WdeBlackBatterySaverOverlay(
        liveState = liveReaderState,
        onTogglePlayPause = { WdeLiveReaderEngine.togglePlayPauseSpeaking(context) },
        onUnlock = { WdeLiveReaderEngine.setBlackScreenSaver(false) }
    )
    }

    // =========================================================================
    // 3. UNIFIED 3-MODE RAISED-BLOCK SCAN CONFIG DIALOG ("Quét" & "Quét HTML")
    // =========================================================================
    if (showScanConfigDialog) {
        WdeScanConfigDialog(
            initialBookTitle = pendingBookTitle,
            detectedStory = wdeState.detectedStory,
            isInspectingSourcePage = wdeState.isInspectingSourcePage,
            savedNextTarget = wdeState.savedNextTargetForHost,
            initialMaxBackgroundMinutes = wdeState.maxBackgroundMinutes,
            currentWebUrl = wdeState.currentUrl,
            initialSelectPureHtml = openScanDialogInPureHtml,
            onStartPickNextButton = {
                resumeDialogAfterPickNext = "scan"
                showScanConfigDialog = false
                WdeLiveReaderEngine.setPickingNextButton(true)
            },
            onClearSavedNextTarget = { WdeScraperEngine.clearCustomNextTarget(context) },
            onPureHtmlBookImported = {
                onLibraryRefresh()
            },
            onOpenBookById = { bookId ->
                showScanConfigDialog = false
                openScanDialogInPureHtml = false
                onLibraryRefresh()
                onOpenCompletedBook(bookId)
            },
            onDismiss = {
                showScanConfigDialog = false
                openScanDialogInPureHtml = false
            },
            onStartScan = { config, bookTitle ->
                showScanConfigDialog = false
                openScanDialogInPureHtml = false
                ensureNotificationPermission()
                WdeScraperEngine.startConfiguredScrapingSession(
                    context = context,
                    config = config,
                    customBookTitle = bookTitle
                )
                if (config.runInBackground) {
                    onMinimizeToBackground()
                }
            }
        )
    }

    // =========================================================================
    // 3b. UNIFIED 3-MODE CONTINUE-SCAN FLOW DIALOG ("Quét tiếp": Pick Book -> Mode 1/2/3 -> Append EPUB)
    // =========================================================================
    if (showContinueScanDialog) {
        WdeContinueScanFlowDialog(
            recentWebBooks = recentWebBooks,
            otherEpubBooks = otherEpubBooks,
            detectedStory = wdeState.detectedStory,
            isInspectingSourcePage = wdeState.isInspectingSourcePage,
            savedNextTarget = wdeState.savedNextTargetForHost,
            initialMaxBackgroundMinutes = wdeState.maxBackgroundMinutes,
            currentWebUrl = wdeState.currentUrl,
            onStartPickNextButton = {
                resumeDialogAfterPickNext = "continue_scan"
                showContinueScanDialog = false
                WdeLiveReaderEngine.setPickingNextButton(true)
            },
            onClearSavedNextTarget = { WdeScraperEngine.clearCustomNextTarget(context) },
            onPureHtmlBookImported = {
                onLibraryRefresh()
            },
            onOpenBookById = { bookId ->
                showContinueScanDialog = false
                onLibraryRefresh()
                onOpenCompletedBook(bookId)
            },
            onDismiss = { showContinueScanDialog = false },
            onStartAppendScan = { config ->
                showContinueScanDialog = false
                ensureNotificationPermission()
                WdeScraperEngine.startConfiguredScrapingSession(
                    context = context,
                    config = config
                )
                if (config.runInBackground) {
                    onMinimizeToBackground()
                }
            }
        )
    }

    // =========================================================================
    // 3c. LIVE READER "GOM TIẾP" BOOK PICKER DIALOG (Chọn file EPUB để lưu tiếp khi nghe đọc OCR)
    // =========================================================================
    if (showLiveAppendPickerDialog) {
        WdeLiveReaderAppendBookPickerDialog(
            recentWebBooks = recentWebBooks,
            otherEpubBooks = otherEpubBooks,
            onSelectBook = { book ->
                showLiveAppendPickerDialog = false
                WdeLiveReaderEngine.selectAppendTargetBook(
                    context = context,
                    bookId = book.id,
                    bookTitle = book.title,
                    existingChapterCount = book.chapterCount
                )
            },
            onDismiss = { showLiveAppendPickerDialog = false }
        )
    }

    // =========================================================================
    // 4. SAVE BOOK DIALOG (Tên sách, Tác giả, Thể loại & Bìa Web / 5 Mẫu PHẦN 1 / Ảnh máy)
    // =========================================================================
    if (wdeState.phase == WdeScrapePhase.READY_TO_SAVE && wdeState.scrapedChapterCount > 0) {
        val detected = wdeState.detectedStory
        WdeSaveBookDialog(
            initialTitle = wdeState.bookTitle.ifBlank { detected?.bookTitle.orEmpty() },
            initialAuthor = wdeState.bookAuthor.ifBlank { detected?.author.orEmpty() },
            initialGenre = wdeState.bookGenre.ifBlank { detected?.genre.orEmpty() },
            initialCoverUrl = wdeState.bookCoverUrl.ifBlank { detected?.coverUrl.orEmpty() },
            chapterCount = wdeState.scrapedChapterCount,
            autoTocPreview = wdeState.autoTocPreview,
            onDismiss = { WdeScraperEngine.dismissReadyToSaveDialog() },
            onConfirmSave = { title, author, genre, coverChoice, webCoverBytes, customCoverUri ->
                WdeScraperEngine.saveCollectedBookToLibrary(
                    context = context,
                    title = title,
                    author = author,
                    genre = genre,
                    coverChoice = coverChoice,
                    webCoverBytes = webCoverBytes,
                    customCoverUri = customCoverUri
                )
            }
        )
    }

    // =========================================================================
    // 5. EXIT / LIVE READER CHECKPOINT PROMPT ("Tiếp tục" / "Lưu" / "Để sau")
    // =========================================================================
    val exitCheckpoint = exitCheckpointPrompt
    if (exitCheckpoint != null) {
        WdeCheckpointRecoveryDialog(
            checkpoint = exitCheckpoint,
            onResumeScan = {
                val fromLiveReader = exitPromptTriggeredByLiveReader
                exitCheckpointPrompt = null
                exitPromptTriggeredByLiveReader = false
                if (fromLiveReader) {
                    WdeLiveReaderEngine.setLiveReaderActive(true)
                    WdeLiveReaderEngine.startSpeaking(context)
                } else {
                    ensureNotificationPermission()
                    WdeScraperEngine.resumeFromCheckpoint(context)
                    if (exitCheckpoint.config.runInBackground) {
                        onMinimizeToBackground()
                    }
                }
            },
            onSaveNow = {
                exitCheckpointPrompt = null
                exitPromptTriggeredByLiveReader = false
                WdeScraperEngine.openSaveDialogFromCheckpoint(context)
            },
            onDeferForLater = {
                val shouldClose = exitPromptShouldCloseWde
                exitCheckpointPrompt = null
                exitPromptTriggeredByLiveReader = false
                if (shouldClose) {
                    onCloseBrowser()
                }
            },
            onDiscardCheckpoint = {
                val shouldClose = exitPromptShouldCloseWde
                exitCheckpointPrompt = null
                exitPromptTriggeredByLiveReader = false
                WdeScraperEngine.discardPendingCheckpoint(context)
                if (shouldClose) {
                    onCloseBrowser()
                }
            },
            onDismiss = {
                exitCheckpointPrompt = null
                exitPromptTriggeredByLiveReader = false
            }
        )
    }
}


/**
 * Khung chứa WebView chỉ nhận diện chạm nhẹ 1 lần ở vùng đọc khi các nút/menu đang mở
 * để tự động ẩn menu gọn gàng mà không cản trở cuộn, bấm link hay xung đột Auto Click.
 * (Đã gỡ bỏ hoàn toàn cử chỉ chạm 2 lần / Double Tap.)
 */
private class WdeCenterTapFrameLayout(context: Context) : FrameLayout(context) {
    var shouldDismissOnTap: Boolean = false
    var onOutsideTap: (() -> Unit)? = null
    var onUserManualScroll: (() -> Unit)? = null
    var onUserManualHorizontalSwipe: ((deltaDirection: Int) -> Unit)? = null

    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
    private var downX = 0f
    private var downY = 0f
    private var downTime = 0L
    private var moved = false
    private var multiTouch = false
    private var gestureDownX = 0f
    private var gestureDownY = 0f
    private var reportedGestureForTouch = false

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        // Theo dõi thao tác tay người dùng kéo dọc (Roll) hoặc vuốt ngang (Swipe) để nhường tay khi đang nghe
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                gestureDownX = ev.x
                gestureDownY = ev.y
                reportedGestureForTouch = false
            }
            MotionEvent.ACTION_MOVE -> {
                if (!reportedGestureForTouch) {
                    val dx = ev.x - gestureDownX
                    val dy = ev.y - gestureDownY
                    if (kotlin.math.abs(dx) > touchSlop && kotlin.math.abs(dx) > kotlin.math.abs(dy)) {
                        reportedGestureForTouch = true
                        // Vuốt phải -> trái (dx < 0) tương ứng sang trang kế (+1); trái -> phải (dx > 0) lùi trang (-1)
                        onUserManualHorizontalSwipe?.invoke(if (dx < 0f) 1 else -1)
                    } else if (kotlin.math.abs(dy) > touchSlop) {
                        reportedGestureForTouch = true
                        onUserManualScroll?.invoke()
                    }
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                reportedGestureForTouch = false
            }
        }

        if (shouldDismissOnTap) {
            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = ev.x
                    downY = ev.y
                    downTime = ev.eventTime
                    moved = false
                    multiTouch = false
                }
                MotionEvent.ACTION_POINTER_DOWN -> {
                    multiTouch = true
                }
                MotionEvent.ACTION_MOVE -> {
                    if (!moved && (kotlin.math.abs(ev.x - downX) > touchSlop || kotlin.math.abs(ev.y - downY) > touchSlop)) {
                        moved = true
                    }
                }
                MotionEvent.ACTION_UP -> {
                    val elapsed = ev.eventTime - downTime
                    val isQuickTap = !moved && !multiTouch && elapsed in 0L..350L
                    if (isQuickTap) {
                        val childWebView = (0 until childCount)
                            .map { getChildAt(it) }
                            .filterIsInstance<WebView>()
                            .firstOrNull()
                        val hitType = childWebView?.hitTestResult?.type
                            ?: WebView.HitTestResult.UNKNOWN_TYPE
                        val tappedInteractive = hitType == WebView.HitTestResult.SRC_ANCHOR_TYPE ||
                            hitType == WebView.HitTestResult.SRC_IMAGE_ANCHOR_TYPE ||
                            hitType == WebView.HitTestResult.EDIT_TEXT_TYPE
                        if (!tappedInteractive) {
                            post { onOutsideTap?.invoke() }
                        }
                    }
                }
            }
        }
        return super.dispatchTouchEvent(ev)
    }
}

// (WdeWebReaderStylePopover moved to dedicated WdeWebReaderDisplaySheet.kt)

/**
 * Cửa sổ nổi hiển thị kết quả các chương/nội dung đã quét trong WDE
 * (xổ ra khi bấm nút tròn ☰ giọt nước bên trái dưới cùng), kèm nút "Lưu lại", "Về 0" và đóng.
 */
@Composable
private fun WdeScrapedResultsPopupWindow(
    chapterCount: Int,
    chapters: List<WdeScrapedChapterSummary>,
    autoTocPreview: List<WdeAutoTocItem> = emptyList(),
    isRunning: Boolean,
    isBuilding: Boolean,
    onSaveClick: () -> Unit,
    onResetClick: () -> Unit,
    onClose: () -> Unit
) {
    val cardBg = neoPaperSurfaceColor()
    val trayBg = neoSecondaryPaperColor()
    val borderCol = neoInkBorderColor()
    val shadowCol = neoHardShadowColor()
    val primaryInk = MaterialTheme.colorScheme.onSurface
    val secondaryInk = MaterialTheme.colorScheme.onSurfaceVariant
    var showAutoTocTab by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .neoHardOffsetShadow(
                cornerRadius = 18.dp,
                offsetX = 4.dp,
                offsetY = 4.dp,
                shadowColor = shadowCol
            )
            .clip(RoundedCornerShape(18.dp))
            .background(cardBg)
            .border(1.8.dp, borderCol, RoundedCornerShape(18.dp))
            .padding(horizontal = 12.dp, vertical = 11.dp)
            .testTag("wde_scraped_results_popup"),
        verticalArrangement = Arrangement.spacedBy(9.dp)
    ) {
        // Header: Title + Close button
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.MenuBook,
                contentDescription = null,
                tint = IosBlue,
                modifier = Modifier.size(18.dp)
            )
            Text(
                text = "Kết quả quét ($chapterCount chương)",
                fontSize = 13.5.sp,
                fontWeight = FontWeight.ExtraBold,
                color = primaryInk,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Box(
                modifier = Modifier
                    .size(32.dp)
                    .clip(CircleShape)
                    .background(trayBg)
                    .border(1.2.dp, borderCol.copy(alpha = 0.7f), CircleShape)
                    .clickable(onClick = onClose)
                    .testTag("wde_results_popup_close_button"),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = "Đóng cửa sổ kết quả quét",
                    tint = primaryInk,
                    modifier = Modifier.size(16.dp)
                )
            }
        }

        // Bộ chuyển nhanh giữa danh sách trang/chương đã quét & Mục lục tự động
        if (chapters.isNotEmpty() && autoTocPreview.isNotEmpty()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(50))
                        .background(if (!showAutoTocTab) IosBlue else trayBg)
                        .border(1.1.dp, borderCol, RoundedCornerShape(50))
                        .clickable { showAutoTocTab = false }
                        .padding(vertical = 5.dp)
                        .testTag("wde_results_tab_scraped"),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "Đã quét ($chapterCount)",
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = if (!showAutoTocTab) Color.White else primaryInk,
                        maxLines = 1
                    )
                }
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(50))
                        .background(if (showAutoTocTab) IosBlue else trayBg)
                        .border(1.1.dp, borderCol, RoundedCornerShape(50))
                        .clickable { showAutoTocTab = true }
                        .padding(vertical = 5.dp)
                        .testTag("wde_results_tab_auto_toc"),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "Mục lục tự động (${autoTocPreview.size})",
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = if (showAutoTocTab) Color.White else primaryInk,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        // Scrollable list of scraped chapter titles OR auto-detected Table of Contents
        if (chapters.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(trayBg)
                    .border(1.dp, borderCol.copy(alpha = 0.35f), RoundedCornerShape(12.dp))
                    .padding(horizontal = 12.dp, vertical = 14.dp)
            ) {
                Text(
                    text = if (isRunning) "Đang quét nội dung chương đầu tiên…" else "Chưa có chương nào được quét (0 chương).",
                    fontSize = 12.sp,
                    color = secondaryInk,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        } else if (showAutoTocTab && autoTocPreview.isNotEmpty()) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 260.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(trayBg)
                    .border(1.dp, borderCol.copy(alpha = 0.4f), RoundedCornerShape(12.dp))
                    .padding(horizontal = 8.dp, vertical = 6.dp)
                    .testTag("wde_results_auto_toc_list"),
                verticalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                items(items = autoTocPreview, key = { it.index }) { tocItem ->
                    val kindColor = when (tocItem.kind) {
                        "part" -> IosOrange
                        "heading" -> IosGreen
                        else -> IosBlue
                    }
                    val kindLabel = when (tocItem.kind) {
                        "part" -> "Phần"
                        "heading" -> "Mục lớn"
                        else -> "Chương"
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(cardBg)
                            .border(0.9.dp, borderCol.copy(alpha = 0.28f), RoundedCornerShape(8.dp))
                            .padding(horizontal = 9.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(7.dp)
                    ) {
                        Text(
                            text = "#${tocItem.index + 1}",
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = kindColor
                        )
                        Text(
                            text = tocItem.title,
                            fontSize = 11.5.sp,
                            fontWeight = if (tocItem.kind == "part") FontWeight.ExtraBold else FontWeight.Bold,
                            color = primaryInk,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .background(kindColor.copy(alpha = 0.14f))
                                .padding(horizontal = 6.dp, vertical = 2.dp)
                        ) {
                            Text(
                                text = kindLabel,
                                fontSize = 9.sp,
                                fontWeight = FontWeight.Bold,
                                color = kindColor,
                                maxLines = 1
                            )
                        }
                    }
                }
            }
        } else {
            val displayList = remember(chapters) { chapters.asReversed() }
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 260.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(trayBg)
                    .border(1.dp, borderCol.copy(alpha = 0.4f), RoundedCornerShape(12.dp))
                    .padding(horizontal = 8.dp, vertical = 6.dp)
                    .testTag("wde_results_chapter_list"),
                verticalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                items(items = displayList, key = { it.index }) { item ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(cardBg)
                            .border(0.9.dp, borderCol.copy(alpha = 0.28f), RoundedCornerShape(8.dp))
                            .padding(horizontal = 9.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(7.dp)
                    ) {
                        Text(
                            text = "#${item.index + 1}",
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = IosBlue
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = item.title,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = primaryInk,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (item.previewSnippet.isNotBlank()) {
                                Text(
                                    text = item.previewSnippet,
                                    fontSize = 10.sp,
                                    color = secondaryInk,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        Text(
                            text = "${item.paragraphCount} đoạn",
                            fontSize = 10.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = secondaryInk
                        )
                    }
                }
            }
        }

        // Action row: Lưu lại + Về 0 (xác nhận 2 lần bấm)
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            NeoBrutalistPressBox(
                onClick = onSaveClick,
                enabled = chapterCount > 0 && !isBuilding,
                isPill = true,
                shadowOffset = 2.5.dp,
                pressDepth = 1.5.dp,
                borderWidth = 1.3.dp,
                containerColor = if (chapterCount > 0 && !isBuilding) IosGreen else trayBg,
                borderColor = borderCol,
                shadowColor = shadowCol,
                modifier = Modifier
                    .weight(1f)
                    .height(40.dp)
                    .testTag("wde_results_save_button")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Save,
                        contentDescription = "Lưu lại kết quả đã quét",
                        tint = if (chapterCount > 0 && !isBuilding) Color.White else secondaryInk,
                        modifier = Modifier.size(15.dp)
                    )
                    Text(
                        text = "Lưu lại",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = if (chapterCount > 0 && !isBuilding) Color.White else secondaryInk,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }

            val resetArmedState = rememberTwoTapDeleteArmed(key = chapterCount)
            val isResetArmed = resetArmedState.value
            NeoBrutalistPressBox(
                onClick = {
                    if (isResetArmed) {
                        resetArmedState.value = false
                        onResetClick()
                    } else {
                        resetArmedState.value = true
                    }
                },
                enabled = !isBuilding,
                isPill = true,
                shadowOffset = 2.5.dp,
                pressDepth = 1.5.dp,
                borderWidth = 1.3.dp,
                containerColor = if (isResetArmed) IosRed else trayBg,
                borderColor = if (isResetArmed) borderCol else IosRed,
                shadowColor = shadowCol,
                modifier = Modifier
                    .height(40.dp)
                    .testTag("wde_results_reset_button")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.RestartAlt,
                        contentDescription = if (isResetArmed) "Bấm lần nữa để xác nhận xóa về 0" else "Đặt lại về 0",
                        tint = if (isResetArmed) Color.White else IosRed,
                        modifier = Modifier.size(15.dp)
                    )
                    Text(
                        text = if (isResetArmed) "Bấm lại về 0" else "Về 0",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = if (isResetArmed) Color.White else IosRed,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
        }
    }
}

@Composable
private fun WdeAssistiveVerticalIconItem(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    contentDescription: String,
    accentColor: Color?,
    isDarkDroplet: Boolean,
    dropletInk: Color,
    isSnappedRight: Boolean,
    testTagName: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    badgeCount: Int = 0,
    badgeColor: Color = IosGreen
) {
    val iconTint = when {
        !enabled -> dropletInk.copy(alpha = 0.40f)
        accentColor != null -> accentColor
        else -> dropletInk
    }
    val pillBg = if (isDarkDroplet) Color(0xEB1C1F28) else Color(0xF5FBF8F1)
    val pillBorder = if (isDarkDroplet) {
        Color.White.copy(alpha = 0.30f)
    } else {
        NeoInkLight.copy(alpha = 0.72f)
    }
    val pillTextTint = if (enabled) dropletInk else dropletInk.copy(alpha = 0.45f)
    val orbBorderColor = when {
        enabled && accentColor != null -> accentColor.copy(alpha = 0.90f)
        isDarkDroplet -> Color(0xCCE2E8F0)
        else -> Color(0xDE1C1917)
    }
    val orbBrush = remember(isDarkDroplet) {
        if (isDarkDroplet) {
            Brush.verticalGradient(
                colors = listOf(Color(0xDD2A303E), Color(0xE8161922))
            )
        } else {
            Brush.verticalGradient(
                colors = listOf(Color(0xF5FFFFFF), Color(0xEBF3ECDF))
            )
        }
    }

    val labelPill: @Composable () -> Unit = {
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(50))
                .background(pillBg)
                .border(1.1.dp, pillBorder, RoundedCornerShape(50))
                .clickable(enabled = enabled, onClick = onClick)
                .padding(horizontal = 9.dp, vertical = 4.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = label,
                fontSize = 10.5.sp,
                lineHeight = 12.sp,
                fontWeight = FontWeight.ExtraBold,
                color = pillTextTint,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis
            )
        }
    }

    val iconOrb: @Composable () -> Unit = {
        // Icon giọt nước nhỏ gọn tối ưu GPU (không vẽ 9 lớp gradient/shadow nặng mỗi lần xổ menu)
        Box(
            modifier = Modifier.width(46.dp),
            contentAlignment = Alignment.Center
        ) {
            Box(
                modifier = Modifier
                    .size(42.dp)
                    .clip(CircleShape)
                    .background(orbBrush)
                    .border(1.4.dp, orbBorderColor, CircleShape)
                    .clickable(enabled = enabled, onClick = onClick)
                    .testTag(testTagName),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = contentDescription,
                    tint = iconTint,
                    modifier = Modifier.size(19.dp)
                )
            }
            if (badgeCount > 0) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .offset(x = 1.dp, y = (-2).dp)
                        .clip(RoundedCornerShape(50))
                        .background(badgeColor)
                        .border(1.1.dp, Color.White, RoundedCornerShape(50))
                        .padding(horizontal = 4.dp, vertical = 0.5.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "$badgeCount",
                        fontSize = 8.5.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = Color.White,
                        maxLines = 1
                    )
                }
            }
        }
    }

    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(7.dp)
    ) {
        if (isSnappedRight) {
            labelPill()
            iconOrb()
        } else {
            iconOrb()
            labelPill()
        }
    }
}

private tailrec fun Context.findHostActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findHostActivity()
    else -> null
}

@Composable
private fun WdeBrowserTabSwitcherDialog(
    tabs: List<WdeBrowserTab>,
    activeTabId: String,
    onSelectTab: (String) -> Unit,
    onCloseTab: (String) -> Unit,
    onCreateNewTab: () -> Unit,
    onDismiss: () -> Unit
) {
    val paperBg = neoPaperSurfaceColor()
    val trayBg = neoSecondaryPaperColor()
    val borderCol = neoInkBorderColor()
    val shadowCol = neoHardShadowColor()
    val primaryInk = MaterialTheme.colorScheme.onSurface
    val secondaryInk = MaterialTheme.colorScheme.onSurfaceVariant

    Dialog(onDismissRequest = onDismiss) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 420.dp)
                .padding(end = 3.dp, bottom = 3.dp)
                .neoHardOffsetShadow(
                    cornerRadius = 20.dp,
                    offsetX = 3.dp,
                    offsetY = 3.dp,
                    shadowColor = shadowCol
                )
                .clip(RoundedCornerShape(20.dp))
                .background(paperBg)
                .border(1.5.dp, borderCol, RoundedCornerShape(20.dp))
                .padding(14.dp)
                .testTag("wde_tab_switcher_dialog")
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Tab đang mở (${tabs.size.coerceAtLeast(1)})",
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = primaryInk,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .weight(1f, fill = false)
                            .padding(end = 6.dp)
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        if (tabs.size > 5) {
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(50))
                                    .background(IosRed.copy(alpha = 0.14f))
                                    .border(1.dp, IosRed.copy(alpha = 0.55f), RoundedCornerShape(50))
                                    .padding(horizontal = 7.dp, vertical = 3.dp)
                                    .testTag("wde_tab_switcher_too_many_tabs_badge")
                            ) {
                                Text(
                                    text = "Xóa bớt tab",
                                    fontSize = 9.5.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = IosRed,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }

                        NeoBrutalistPressBox(
                            onClick = onCreateNewTab,
                            isPill = true,
                            shadowOffset = 1.5.dp,
                            pressDepth = 1.5.dp,
                            borderWidth = 1.2.dp,
                            containerColor = IosBlue,
                            borderColor = borderCol,
                            shadowColor = shadowCol,
                            modifier = Modifier
                                .height(30.dp)
                                .testTag("wde_tab_switcher_new_tab")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 9.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Add,
                                    contentDescription = "Tạo tab mới",
                                    tint = Color.White,
                                    modifier = Modifier.size(13.dp)
                                )
                                Text(
                                    text = "Tab mới",
                                    fontSize = 10.5.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = Color.White,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }

                        Box(
                            modifier = Modifier
                                .size(28.dp)
                                .clip(CircleShape)
                                .background(trayBg)
                                .border(1.dp, borderCol.copy(alpha = 0.55f), CircleShape)
                                .clickable(onClick = onDismiss)
                                .testTag("wde_tab_switcher_close_dialog"),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "Đóng danh sách tab",
                                tint = secondaryInk,
                                modifier = Modifier.size(14.dp)
                            )
                        }
                    }
                }

                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 360.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(tabs, key = { it.id }) { tab ->
                        val isActive = tab.id == activeTabId
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(if (isActive) IosBlue.copy(alpha = 0.13f) else trayBg)
                                .border(
                                    width = if (isActive) 1.5.dp else 1.dp,
                                    color = if (isActive) IosBlue else borderCol.copy(alpha = 0.5f),
                                    shape = RoundedCornerShape(14.dp)
                                )
                                .clickable { onSelectTab(tab.id) }
                                .padding(horizontal = 12.dp, vertical = 10.dp)
                                .testTag("wde_tab_switcher_item_${tab.id}"),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(
                                        text = tab.title.ifBlank { "Tab mới" },
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = if (isActive) IosBlue else primaryInk,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f, fill = false)
                                    )
                                    if (isActive) {
                                        Box(
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(50))
                                                .background(IosBlue)
                                                .padding(horizontal = 6.dp, vertical = 1.dp)
                                        ) {
                                            Text(
                                                text = "Đang đọc",
                                                fontSize = 8.5.sp,
                                                fontWeight = FontWeight.ExtraBold,
                                                color = Color.White
                                            )
                                        }
                                    }
                                }
                                Text(
                                    text = tab.url,
                                    fontSize = 10.sp,
                                    color = secondaryInk,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }

                            Box(
                                modifier = Modifier
                                    .size(28.dp)
                                    .clip(CircleShape)
                                    .background(paperBg)
                                    .border(1.dp, borderCol.copy(alpha = 0.45f), CircleShape)
                                    .clickable { onCloseTab(tab.id) }
                                    .testTag("wde_tab_switcher_close_${tab.id}"),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = "Đóng tab này",
                                    tint = secondaryInk,
                                    modifier = Modifier.size(13.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
