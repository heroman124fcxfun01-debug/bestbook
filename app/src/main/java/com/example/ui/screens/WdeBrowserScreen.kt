package com.example.ui.screens

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.view.MotionEvent
import android.view.ViewConfiguration
import android.webkit.WebView
import android.widget.FrameLayout
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.DrawableRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import com.example.ui.components.LiquidDropletSelectionContainer
import com.example.ui.components.LiquidDropletSlider
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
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
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Language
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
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
import com.example.R
import com.example.data.CustomImportedFont
import com.example.data.LibraryBook
import com.example.data.ReaderPaperTheme
import com.example.data.ReaderPreferences
import com.example.ui.components.AssistiveFloatingButton
import com.example.ui.components.Neo3DDropdownMenu
import com.example.ui.components.NeoBrutalistPressBox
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
import com.example.wde.WdeCustomNextTarget
import com.example.wde.WdeLiveReaderEngine
import com.example.wde.WdeScanCheckpoint
import com.example.wde.WdeScrapePhase
import com.example.wde.WdeAutoTocItem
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
    onSetFontSize: (Float) -> Unit,
    onAdjustFontSize: (Float) -> Unit,
    onSelectPaperTheme: (ReaderPaperTheme) -> Unit,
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

    // Thanh địa chỉ phía trên: tự ẩn gọn khi bật Chế độ Đọc web, có thể bật/tắt lại trong nút Home ảo
    var isTopBarVisible by remember { mutableStateOf(!wdeState.webReaderEnabled) }
    LaunchedEffect(wdeState.webReaderEnabled) {
        isTopBarVisible = !wdeState.webReaderEnabled
    }

    // Toàn bộ icon chức năng WDE được gộp gọn trong menu nút Home ảo (AssistiveTouch)
    var isAssistiveMenuOpen by remember { mutableStateOf(false) }
    var showResultsPopup by remember { mutableStateOf(false) }
    val liveReaderState by WdeLiveReaderEngine.state.collectAsStateWithLifecycle()
    val pureHtmlState by com.example.wde.WdePureHtmlJsoupScraper.state.collectAsStateWithLifecycle()

    // Sync address bar whenever WebView navigates to a new URL
    LaunchedEffect(wdeState.currentUrl) {
        if (wdeState.currentUrl.isNotBlank()) {
            urlDraft = wdeState.currentUrl
        }
    }

    // Live-apply reader paper background, font family & font size onto the active webpage
    LaunchedEffect(
        readerPrefs.paperTheme,
        readerPrefs.fontId,
        readerPrefs.fontSizeSp,
        customFonts,
        wdeState.webReaderEnabled
    ) {
        if (wdeState.webReaderEnabled) {
            WdeScraperEngine.updateWebReaderStyle(context, readerPrefs, customFonts)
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
        showResultsPopup = false
        showLiveAppendPickerDialog = false
        resumeDialogAfterPickNext = null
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

    // Back button closes dialogs/popups/menus first, then navigates WebView history, then exits browser
    BackHandler {
        when {
            exitCheckpointPrompt != null -> {
                exitCheckpointPrompt = null
                exitPromptTriggeredByLiveReader = false
            }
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

    // Container hosting the persistent singleton WebView
    var hostContainer by remember { mutableStateOf<FrameLayout?>(null) }
    DisposableEffect(Unit) {
        onDispose {
            WdeLiveReaderEngine.exitLiveReader()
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

    Box(modifier = Modifier.fillMaxSize()) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(paperBg)
            .statusBarsPadding()
            .navigationBarsPadding()
            .testTag("wde_browser_screen")
    ) {
        // =====================================================================
        // 1. TOP BROWSER BAR (Back | URL Pill | Reload | Close)
        //    Toàn bộ icon công cụ WDE (Quét, Quét tiếp, Lưu, Kết quả, Đọc web...) nằm gọn trong nút Home ảo
        // =====================================================================
        AnimatedVisibility(
            visible = isTopBarVisible,
            enter = expandVertically() + fadeIn(),
            exit = shrinkVertically() + fadeOut()
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(paperBg)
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
                            .height(1.dp)
                            .background(borderCol.copy(alpha = 0.2f))
                    )
                }
            }
        }

        // =====================================================================
        // 2. EMBEDDED NATIVE WEBVIEW + FLOATING OVERLAYS
        // =====================================================================
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
        ) {
            AndroidView(
                factory = { ctx ->
                    WdeCenterTapFrameLayout(ctx).also { frame ->
                        frame.shouldDismissOnTap = shouldDismissControlsOnWebTap
                        frame.onOutsideTap = { currentOnOutsideTap() }
                        hostContainer = frame
                        WdeScraperEngine.attachWebView(ctx, frame)
                    }
                },
                update = { frame ->
                    frame.shouldDismissOnTap = shouldDismissControlsOnWebTap
                    frame.onOutsideTap = { currentOnOutsideTap() }
                    hostContainer = frame
                    WdeScraperEngine.attachWebView(frame.context, frame)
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

            // 2f. Floating Online Web Reader Mode Style Popover (Background, Font Size, Font Family)
            if (showWebReaderPopover) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = 0.14f))
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null
                        ) {
                            showWebReaderPopover = false
                        }
                )
            }

            androidx.compose.animation.AnimatedVisibility(
                visible = showWebReaderPopover,
                enter = fadeIn() + scaleIn(
                    initialScale = 0.92f,
                    transformOrigin = TransformOrigin(0.85f, 0f)
                ),
                exit = fadeOut() + scaleOut(
                    targetScale = 0.92f,
                    transformOrigin = TransformOrigin(0.85f, 0f)
                ),
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = 8.dp, end = 10.dp, start = 16.dp)
            ) {
                WdeWebReaderStylePopover(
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
                        if (!wdeState.webReaderEnabled) {
                            WdeScraperEngine.setWebReaderEnabled(
                                context = context,
                                enabled = true,
                                readerPrefs = readerPrefs.copy(fontId = fontId),
                                customFonts = customFonts
                            )
                        }
                    },
                    onSetFontSize = { size ->
                        onSetFontSize(size)
                        if (!wdeState.webReaderEnabled) {
                            WdeScraperEngine.setWebReaderEnabled(
                                context = context,
                                enabled = true,
                                readerPrefs = readerPrefs.copy(fontSizeSp = size),
                                customFonts = customFonts
                            )
                        }
                    },
                    onAdjustFontSize = { delta ->
                        onAdjustFontSize(delta)
                        if (!wdeState.webReaderEnabled) {
                            WdeScraperEngine.setWebReaderEnabled(
                                context = context,
                                enabled = true,
                                readerPrefs = readerPrefs.copy(
                                    fontSizeSp = (readerPrefs.fontSizeSp + delta).coerceIn(13f, 36f)
                                ),
                                customFonts = customFonts
                            )
                        }
                    },
                    onSelectPaperTheme = { theme ->
                        onSelectPaperTheme(theme)
                        if (!wdeState.webReaderEnabled) {
                            WdeScraperEngine.setWebReaderEnabled(
                                context = context,
                                enabled = true,
                                readerPrefs = readerPrefs.copy(paperTheme = theme),
                                customFonts = customFonts
                            )
                        }
                    },
                    onClose = { showWebReaderPopover = false }
                )
            }

            // =====================================================================
            // 2g. CỬA SỔ NỔI KẾT QUẢ QUÉT (mở khi bấm nút ☰ giọt nước bên trái dưới)
            // =====================================================================
            val isDarkDroplet = if (wdeState.webReaderEnabled) {
                readerPrefs.paperTheme == ReaderPaperTheme.DARK_NIGHT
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
                }
            )

            // =====================================================================
            // 2h. BẢNG ICON KÍNH LỎNG MỞ RA TỪ NÚT HOME ẢO (Gộp gọn toàn bộ công cụ WDE)
            // =====================================================================
            val canContinueScan = !isScanningOrPaused && !isBusyBuilding
            val hasCollectedChapters = wdeState.scrapedChapterCount > 0
            val canSaveNow = hasCollectedChapters && !isScanningOrPaused && !isBusyBuilding
            val readerActive = wdeState.webReaderEnabled
            val liveReaderActive = liveReaderState.isLiveReaderActive
            val scanAccent = if (isScanningOrPaused) IosRed else IosBlue

            if (isAssistiveMenuOpen) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = 0.20f))
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null
                        ) {
                            isAssistiveMenuOpen = false
                        }
                        .testTag("wde_assistive_menu_scrim")
                )
            }

            androidx.compose.animation.AnimatedVisibility(
                visible = isAssistiveMenuOpen,
                enter = fadeIn(tween(180)) + scaleIn(
                    initialScale = 0.84f,
                    animationSpec = spring(
                        dampingRatio = 0.76f,
                        stiffness = Spring.StiffnessMediumLow
                    )
                ),
                exit = fadeOut(tween(140)) + scaleOut(
                    targetScale = 0.86f,
                    animationSpec = tween(140)
                ),
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(horizontal = 24.dp)
            ) {
                val padSurface = if (isDarkDroplet) {
                    Color(0xE81C1C20)
                } else {
                    Color(0xEEFBF9F4)
                }
                val padBorder = if (isDarkDroplet) {
                    Color.White.copy(alpha = 0.22f)
                } else {
                    Color.White.copy(alpha = 0.88f)
                }
                val padOuterStroke = if (isDarkDroplet) {
                    Color.Black.copy(alpha = 0.50f)
                } else {
                    borderCol.copy(alpha = 0.18f)
                }

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 320.dp)
                        .neoHardOffsetShadow(
                            cornerRadius = 28.dp,
                            offsetX = 3.dp,
                            offsetY = 4.dp,
                            shadowColor = if (isDarkDroplet) Color(0x66000000) else shadowCol
                        )
                        .clip(RoundedCornerShape(28.dp))
                        .background(padSurface)
                        .border(1.5.dp, borderCol.copy(alpha = if (isDarkDroplet) 0.55f else 0.72f), RoundedCornerShape(28.dp))
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = {}
                        )
                        .padding(horizontal = 16.dp, vertical = 14.dp)
                        .testTag("wde_assistive_action_pad"),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    // Header: Tiêu đề WDE + Nút dấu X đỏ nổi bật thoát ngay khỏi chế độ WDE
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Công cụ WDE",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = dropletInk.copy(alpha = 0.88f),
                            modifier = Modifier.padding(start = 4.dp)
                        )
                        Box(
                            modifier = Modifier
                                .size(48.dp)
                                .clip(CircleShape)
                                .clickable { requestExitWdeBrowser() }
                                .testTag("wde_assistive_header_exit_button"),
                            contentAlignment = Alignment.Center
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(36.dp)
                                    .clip(CircleShape)
                                    .background(IosRed.copy(alpha = if (isDarkDroplet) 0.24f else 0.14f))
                                    .border(1.2.dp, IosRed.copy(alpha = 0.70f), CircleShape),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = "Thoát chế độ WDE",
                                    tint = IosRed,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    }

                    // Row 1: Quét/Dừng · Quét tiếp · Lưu
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.Top
                    ) {
                        WdeAssistivePadActionItem(
                            icon = if (isScanningOrPaused) Icons.Rounded.Stop else Icons.Rounded.AutoAwesome,
                            label = if (isScanningOrPaused) "Dừng" else "Quét",
                            contentDescription = if (isScanningOrPaused) "Dừng quét" else "Quét truyện",
                            accentColor = scanAccent,
                            isDarkDroplet = isDarkDroplet,
                            dropletInk = dropletInk,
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
                            },
                            modifier = Modifier.weight(1f)
                        )

                        WdeAssistivePadActionItem(
                            icon = Icons.Rounded.LibraryAdd,
                            label = "Quét tiếp",
                            contentDescription = "Quét tiếp vào sách đã có",
                            accentColor = if (canContinueScan) IosOrange else null,
                            enabled = canContinueScan,
                            isDarkDroplet = isDarkDroplet,
                            dropletInk = dropletInk,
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
                            },
                            modifier = Modifier.weight(1f)
                        )

                        WdeAssistivePadActionItem(
                            icon = Icons.Rounded.Save,
                            label = "Lưu",
                            contentDescription = "Lưu sách đã quét",
                            accentColor = if (canSaveNow) IosGreen else null,
                            badgeCount = wdeState.scrapedChapterCount,
                            badgeColor = IosGreen,
                            isDarkDroplet = isDarkDroplet,
                            dropletInk = dropletInk,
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
                            },
                            modifier = Modifier.weight(1f)
                        )
                    }

                    // Row 2: Kết quả · Đọc web · Thanh web
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.Top
                    ) {
                        WdeAssistivePadActionItem(
                            icon = Icons.Rounded.Menu,
                            label = "Kết quả",
                            contentDescription = "Mở cửa sổ kết quả quét",
                            accentColor = if (showResultsPopup) IosBlue else null,
                            badgeCount = wdeState.scrapedChapterCount,
                            badgeColor = IosBlue,
                            isDarkDroplet = isDarkDroplet,
                            dropletInk = dropletInk,
                            testTagName = "wde_results_menu_button",
                            onClick = {
                                focusManager.clearFocus()
                                showWebReaderPopover = false
                                isAssistiveMenuOpen = false
                                showResultsPopup = !showResultsPopup
                            },
                            modifier = Modifier.weight(1f)
                        )

                        WdeAssistivePadActionItem(
                            icon = Icons.Rounded.MenuBook,
                            label = if (readerActive) "Đọc web ✓" else "Đọc web",
                            contentDescription = "Chế độ đọc sách trên web",
                            accentColor = if (readerActive) IosOrange else null,
                            isDarkDroplet = isDarkDroplet,
                            dropletInk = dropletInk,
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
                                    isTopBarVisible = false
                                    showWebReaderPopover = false
                                } else {
                                    showWebReaderPopover = !showWebReaderPopover
                                }
                            },
                            modifier = Modifier.weight(1f)
                        )

                        WdeAssistivePadActionItem(
                            icon = Icons.Rounded.Language,
                            label = if (isTopBarVisible) "Ẩn thanh" else "Thanh web",
                            contentDescription = if (isTopBarVisible) "Ẩn thanh địa chỉ" else "Hiện thanh địa chỉ",
                            accentColor = if (isTopBarVisible) IosBlue else null,
                            isDarkDroplet = isDarkDroplet,
                            dropletInk = dropletInk,
                            testTagName = "wde_toggle_address_bar_button",
                            onClick = {
                                focusManager.clearFocus()
                                isAssistiveMenuOpen = false
                                isTopBarVisible = !isTopBarVisible
                            },
                            modifier = Modifier.weight(1f)
                        )
                    }

                    // Row 3: Đọc sách (Live Reader + OCR) · Quét HTML (Jsoup) · Thoát WDE (X)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.Top
                    ) {
                        WdeAssistivePadActionItem(
                            icon = Icons.Rounded.AutoStories,
                            label = if (liveReaderActive) "Đọc sách ✓" else "Đọc sách",
                            contentDescription = "Đọc sách trực tiếp WebView (Live Reader + Vision OCR)",
                            accentColor = if (liveReaderActive) IosGreen else IosBlue,
                            isDarkDroplet = isDarkDroplet,
                            dropletInk = dropletInk,
                            testTagName = "wde_live_reader_button",
                            onClick = {
                                focusManager.clearFocus()
                                isAssistiveMenuOpen = false
                                showResultsPopup = false
                                showWebReaderPopover = false
                                if (!liveReaderActive) {
                                    WdeScraperEngine.setWebReaderEnabled(
                                        context = context,
                                        enabled = true,
                                        readerPrefs = readerPrefs,
                                        customFonts = customFonts
                                    )
                                    isTopBarVisible = false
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
                            },
                            modifier = Modifier.weight(1f)
                        )

                        WdeAssistivePadActionItem(
                            icon = Icons.Rounded.Code,
                            label = if (pureHtmlState.isBusy) "HTML ${pureHtmlState.progressPercent}%" else "Quét HTML",
                            contentDescription = "Chế độ 3: Quét truyện thuần HTML bằng Jsoup và đóng gói EPUB",
                            accentColor = IosOrange,
                            badgeCount = if (pureHtmlState.isBusy) pureHtmlState.succeededCount else 0,
                            badgeColor = IosOrange,
                            isDarkDroplet = isDarkDroplet,
                            dropletInk = dropletInk,
                            testTagName = "wde_pure_html_shortcut_button",
                            onClick = {
                                focusManager.clearFocus()
                                isAssistiveMenuOpen = false
                                showResultsPopup = false
                                showWebReaderPopover = false
                                pendingBookTitle = wdeState.detectedStory?.bookTitle?.ifBlank { null }
                                    ?: wdeState.pageTitle
                                openScanDialogInPureHtml = true
                                showScanConfigDialog = true
                            },
                            modifier = Modifier.weight(1f)
                        )

                        WdeAssistivePadActionItem(
                            icon = Icons.Rounded.Close,
                            label = "Thoát WDE",
                            contentDescription = "Thoát chế độ WDE",
                            accentColor = IosRed,
                            isDarkDroplet = isDarkDroplet,
                            dropletInk = dropletInk,
                            testTagName = "wde_assistive_exit_button",
                            onClick = { requestExitWdeBrowser() },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }
    }

    // Nút Home ảo AssistiveTouch kính lỏng mờ (CHỈ xuất hiện trong mục WDE — zIndex cao nhất)
    val isDarkAssistive = if (wdeState.webReaderEnabled) {
        readerPrefs.paperTheme == ReaderPaperTheme.DARK_NIGHT ||
            (readerPrefs.paperTheme == ReaderPaperTheme.CUSTOM_IMAGE && readerPrefs.customPaperBgOverlayDark)
    } else {
        isSystemInDarkTheme()
    }
    val isDiscreetLiveListening = liveReaderState.isLiveReaderActive &&
        liveReaderState.isSpeaking &&
        !liveReaderState.areControlsVisible
    if (!liveReaderState.isBlackScreenSaver && !isDiscreetLiveListening) {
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
            isDarkSurface = isDarkAssistive,
            initialVerticalFraction = 0.62f,
            testTagName = "wde_assistive_floating_button"
        )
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

    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
    private var downX = 0f
    private var downY = 0f
    private var downTime = 0L
    private var moved = false
    private var multiTouch = false

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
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

/**
 * Bảng nổi tùy chỉnh Chế độ Đọc Sách trực tiếp trên trang Web:
 * - Bật / Tắt chế độ đọc sách ngay lập tức
 * - Chọn Font chữ (toàn bộ 17 font sách offline + font đã nhập)
 * - Chỉnh Cỡ chữ (A- / A+ và thanh trượt 13–36sp)
 * - Chọn Màu nền giấy (4 màu trơn + 5 nền giấy sách thực tế: Giấy cũ, Ngả vàng, Sách tuổi, Dâu tằm, Giấy cổ hoa văn)
 */
@Composable
private fun WdeWebReaderStylePopover(
    isEnabled: Boolean,
    prefs: ReaderPreferences,
    customFonts: List<CustomImportedFont>,
    onToggleEnabled: (Boolean) -> Unit,
    onSelectFont: (String) -> Unit,
    onSetFontSize: (Float) -> Unit,
    onAdjustFontSize: (Float) -> Unit,
    onSelectPaperTheme: (ReaderPaperTheme) -> Unit,
    onClose: () -> Unit
) {
    val cardBg = neoPaperSurfaceColor()
    val trayBg = neoSecondaryPaperColor()
    val inkBorder = neoInkBorderColor()
    val hardShadow = neoHardShadowColor()
    val primaryInk = MaterialTheme.colorScheme.onSurface
    val secondaryInk = MaterialTheme.colorScheme.onSurfaceVariant

    var fontMenuExpanded by remember { mutableStateOf(false) }
    val allFontOptions = remember(customFonts) { ReaderFontRegistry.allFontOptions(customFonts) }
    val currentFontName = remember(prefs.fontId, customFonts) {
        ReaderFontRegistry.findFontDisplayName(prefs.fontId, customFonts)
    }

    Box(
        modifier = Modifier
            .widthIn(max = 312.dp)
            .fillMaxWidth()
            .padding(end = 3.dp, bottom = 3.dp)
            .neoHardOffsetShadow(
                cornerRadius = 18.dp,
                offsetX = 4.dp,
                offsetY = 4.dp,
                shadowColor = hardShadow
            )
            .clip(RoundedCornerShape(18.dp))
            .background(cardBg)
            .border(1.6.dp, inkBorder, RoundedCornerShape(18.dp))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null
            ) {}
            .testTag("wde_web_reader_popover")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 470.dp)
                .verticalScroll(rememberScrollState())
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Header + Toggle OFF/ON button
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .clip(CircleShape)
                        .background(IosOrange.copy(alpha = 0.2f))
                        .border(1.2.dp, inkBorder, CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.MenuBook,
                        contentDescription = null,
                        tint = primaryInk,
                        modifier = Modifier.size(15.dp)
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Đọc sách trên web",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = primaryInk,
                        maxLines = 1
                    )
                    Text(
                        text = if (isEnabled) "Đang áp dụng nền & chữ trực tiếp" else "Đang tắt",
                        fontSize = 10.sp,
                        color = secondaryInk,
                        maxLines = 1
                    )
                }

                NeoBrutalistPressBox(
                    onClick = { onToggleEnabled(!isEnabled) },
                    isPill = true,
                    shadowOffset = 1.5.dp,
                    pressDepth = 1.5.dp,
                    borderWidth = 1.2.dp,
                    containerColor = if (isEnabled) IosRed else IosGreen,
                    borderColor = inkBorder,
                    shadowColor = hardShadow,
                    modifier = Modifier
                        .height(30.dp)
                        .testTag("wde_web_reader_toggle_button")
                ) {
                    Text(
                        text = if (isEnabled) "Tắt" else "Bật",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = Color.White,
                        modifier = Modifier.padding(horizontal = 11.dp)
                    )
                }

                Box(
                    modifier = Modifier
                        .size(26.dp)
                        .clip(CircleShape)
                        .clickable(onClick = onClose)
                        .testTag("wde_web_reader_popover_close"),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Đóng bảng đọc sách",
                        tint = secondaryInk,
                        modifier = Modifier.size(15.dp)
                    )
                }
            }

            HorizontalDivider(thickness = 0.8.dp, color = MaterialTheme.colorScheme.outline)

            // 1. Font family selector (dropdown with live font preview)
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
                Box {
                    NeoBrutalistPressBox(
                        onClick = { fontMenuExpanded = true },
                        isPill = true,
                        shadowOffset = 2.dp,
                        pressDepth = 1.5.dp,
                        borderWidth = 1.4.dp,
                        containerColor = trayBg,
                        borderColor = inkBorder,
                        shadowColor = hardShadow,
                        modifier = Modifier.testTag("wde_web_reader_font_selector")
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
                                modifier = Modifier.widthIn(max = 135.dp)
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
                        modifier = Modifier.heightIn(max = 300.dp)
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

            // 2. Cỡ chữ đọc web: Tiêu đề bên trái — [ - ] [ số ] [ + ] gọn bên phải
            val clampedSize = prefs.fontSizeSp.coerceIn(13f, 36f)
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
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    NeoBrutalistPressBox(
                        onClick = { onAdjustFontSize(-1f) },
                        enabled = clampedSize > 13f,
                        isCircle = true,
                        shadowOffset = 1.8.dp,
                        pressDepth = 1.5.dp,
                        borderWidth = 1.4.dp,
                        containerColor = trayBg,
                        borderColor = inkBorder,
                        shadowColor = hardShadow,
                        modifier = Modifier
                            .size(32.dp)
                            .testTag("wde_web_reader_font_decrease")
                    ) {
                        Text(
                            text = "−",
                            fontSize = 16.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = if (clampedSize > 13f) primaryInk else secondaryInk.copy(alpha = 0.4f)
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
                            .testTag("wde_web_reader_font_slider"),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "${clampedSize.roundToInt()} sp",
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = primaryInk,
                            maxLines = 1
                        )
                    }
                    NeoBrutalistPressBox(
                        onClick = { onAdjustFontSize(1f) },
                        enabled = clampedSize < 36f,
                        isCircle = true,
                        shadowOffset = 1.8.dp,
                        pressDepth = 1.5.dp,
                        borderWidth = 1.4.dp,
                        containerColor = trayBg,
                        borderColor = inkBorder,
                        shadowColor = hardShadow,
                        modifier = Modifier
                            .size(32.dp)
                            .testTag("wde_web_reader_font_increase")
                    ) {
                        Text(
                            text = "+",
                            fontSize = 16.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = if (clampedSize < 36f) primaryInk else secondaryInk.copy(alpha = 0.4f)
                        )
                    }
                }
            }

            HorizontalDivider(thickness = 0.8.dp, color = MaterialTheme.colorScheme.outline)

            // 3. Paper Background Themes (Solid + Textured Book Papers)
            Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                Text(
                    text = "Màu nền giấy",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    color = primaryInk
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
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    WdePaperColorSwatch(
                        color = Color(0xFFFFFFFF),
                        label = "Trắng",
                        labelInk = Color(0xFF000000),
                        selected = prefs.paperTheme == ReaderPaperTheme.EINK_WHITE,
                        tag = "wde_paper_eink_white",
                        onClick = { onSelectPaperTheme(ReaderPaperTheme.EINK_WHITE) },
                        modifier = Modifier.weight(1f).liquidDropletOption(ReaderPaperTheme.EINK_WHITE)
                    )
                    WdePaperColorSwatch(
                        color = ReaderBrownPaper,
                        label = "Cổ điển",
                        labelInk = ReaderBrownInk,
                        selected = prefs.paperTheme == ReaderPaperTheme.BOOK_BROWN,
                        tag = "wde_paper_brown",
                        onClick = { onSelectPaperTheme(ReaderPaperTheme.BOOK_BROWN) },
                        modifier = Modifier.weight(1f).liquidDropletOption(ReaderPaperTheme.BOOK_BROWN)
                    )
                    WdePaperColorSwatch(
                        color = ReaderCreamPaper,
                        label = "Vàng ấm",
                        labelInk = ReaderCreamInk,
                        selected = prefs.paperTheme == ReaderPaperTheme.WARM_CREAM,
                        tag = "wde_paper_cream",
                        onClick = { onSelectPaperTheme(ReaderPaperTheme.WARM_CREAM) },
                        modifier = Modifier.weight(1f).liquidDropletOption(ReaderPaperTheme.WARM_CREAM)
                    )
                    WdePaperColorSwatch(
                        color = ReaderWhitePaper,
                        label = "Ngà sáng",
                        labelInk = ReaderWhiteInk,
                        selected = prefs.paperTheme == ReaderPaperTheme.PURE_WHITE,
                        tag = "wde_paper_white",
                        onClick = { onSelectPaperTheme(ReaderPaperTheme.PURE_WHITE) },
                        modifier = Modifier.weight(1f).liquidDropletOption(ReaderPaperTheme.PURE_WHITE)
                    )
                    WdePaperColorSwatch(
                        color = ReaderDarkPaper,
                        label = "Tối",
                        labelInk = ReaderDarkInk,
                        selected = prefs.paperTheme == ReaderPaperTheme.DARK_NIGHT,
                        tag = "wde_paper_dark",
                        onClick = { onSelectPaperTheme(ReaderPaperTheme.DARK_NIGHT) },
                        modifier = Modifier.weight(1f).liquidDropletOption(ReaderPaperTheme.DARK_NIGHT)
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    WdePaperImageSwatch(
                        drawableRes = R.drawable.img_paper_old_book,
                        label = "Giấy cũ",
                        selected = prefs.paperTheme == ReaderPaperTheme.OLD_BOOK_PAPER,
                        tag = "wde_paper_old_book",
                        onClick = { onSelectPaperTheme(ReaderPaperTheme.OLD_BOOK_PAPER) },
                        modifier = Modifier.weight(1f).liquidDropletOption(ReaderPaperTheme.OLD_BOOK_PAPER)
                    )
                    WdePaperImageSwatch(
                        drawableRes = R.drawable.img_paper_yellowed_book,
                        label = "Ngả vàng",
                        selected = prefs.paperTheme == ReaderPaperTheme.YELLOWED_BOOK_PAPER,
                        tag = "wde_paper_yellowed_book",
                        onClick = { onSelectPaperTheme(ReaderPaperTheme.YELLOWED_BOOK_PAPER) },
                        modifier = Modifier.weight(1f).liquidDropletOption(ReaderPaperTheme.YELLOWED_BOOK_PAPER)
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    WdePaperImageSwatch(
                        drawableRes = R.drawable.img_paper_aged_book,
                        label = "Sách tuổi",
                        selected = prefs.paperTheme == ReaderPaperTheme.AGED_BOOK_PAPER,
                        tag = "wde_paper_aged_book",
                        imageScale = 1.06f,
                        onClick = { onSelectPaperTheme(ReaderPaperTheme.AGED_BOOK_PAPER) },
                        modifier = Modifier.weight(1f).liquidDropletOption(ReaderPaperTheme.AGED_BOOK_PAPER)
                    )
                    WdePaperImageSwatch(
                        drawableRes = R.drawable.img_paper_mulberry_book,
                        label = "Dâu tằm",
                        selected = prefs.paperTheme == ReaderPaperTheme.MULBERRY_BOOK_PAPER,
                        tag = "wde_paper_mulberry_book",
                        onClick = { onSelectPaperTheme(ReaderPaperTheme.MULBERRY_BOOK_PAPER) },
                        modifier = Modifier.weight(1f).liquidDropletOption(ReaderPaperTheme.MULBERRY_BOOK_PAPER)
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    WdePaperImageSwatch(
                        drawableRes = R.drawable.bg_reader_vintage_floral,
                        label = "Giấy cổ hoa văn",
                        selected = prefs.paperTheme == ReaderPaperTheme.VINTAGE_FLORAL,
                        tag = "wde_paper_vintage_floral",
                        onClick = { onSelectPaperTheme(ReaderPaperTheme.VINTAGE_FLORAL) },
                        modifier = Modifier.weight(1f).liquidDropletOption(ReaderPaperTheme.VINTAGE_FLORAL)
                    )
                    WdePaperImageSwatch(
                        drawableRes = R.drawable.img_paper_antique_parchment,
                        label = "Giấy sách cổ",
                        selected = prefs.paperTheme == ReaderPaperTheme.ANTIQUE_PARCHMENT,
                        tag = "wde_paper_antique_parchment",
                        onClick = { onSelectPaperTheme(ReaderPaperTheme.ANTIQUE_PARCHMENT) },
                        modifier = Modifier.weight(1f).liquidDropletOption(ReaderPaperTheme.ANTIQUE_PARCHMENT)
                    )
                }
                }
                }
            }
        }
    }
}

@Composable
private fun WdePaperColorSwatch(
    color: Color,
    label: String,
    labelInk: Color,
    selected: Boolean,
    tag: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val inkBorder = neoInkBorderColor()
    Box(
        modifier = modifier
            .height(38.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(color)
            .border(
                width = if (selected) 2.2.dp else 1.2.dp,
                color = if (selected) IosBlue else inkBorder.copy(alpha = 0.65f),
                shape = RoundedCornerShape(10.dp)
            )
            .clickable(onClick = onClick)
            .testTag(tag),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            fontSize = 10.5.sp,
            fontWeight = if (selected) FontWeight.ExtraBold else FontWeight.SemiBold,
            color = labelInk,
            maxLines = 1
        )
    }
}

@Composable
private fun WdePaperImageSwatch(
    @DrawableRes drawableRes: Int,
    label: String,
    selected: Boolean,
    tag: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    imageScale: Float = 1f
) {
    val inkBorder = neoInkBorderColor()
    Box(
        modifier = modifier
            .height(40.dp)
            .clip(RoundedCornerShape(10.dp))
            .border(
                width = if (selected) 2.2.dp else 1.2.dp,
                color = if (selected) IosBlue else inkBorder.copy(alpha = 0.7f),
                shape = RoundedCornerShape(10.dp)
            )
            .clickable(onClick = onClick)
            .testTag(tag),
        contentAlignment = Alignment.Center
    ) {
        Image(
            painter = painterResource(id = drawableRes),
            contentDescription = label,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    scaleX = imageScale
                    scaleY = imageScale
                }
        )
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0x45FFF8EB))
        )
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(3.dp),
            modifier = Modifier.padding(horizontal = 6.dp)
        ) {
            if (selected) {
                Icon(
                    imageVector = Icons.Rounded.Check,
                    contentDescription = null,
                    tint = IosBlue,
                    modifier = Modifier.size(13.dp)
                )
            }
            Text(
                text = label,
                fontSize = 10.5.sp,
                fontWeight = FontWeight.ExtraBold,
                color = Color(0xFF23160A),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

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
private fun WdeAssistivePadActionItem(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    contentDescription: String,
    accentColor: Color?,
    isDarkDroplet: Boolean,
    dropletInk: Color,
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
    val labelTint = if (enabled) dropletInk else dropletInk.copy(alpha = 0.45f)

    Column(
        modifier = modifier.padding(horizontal = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Box(contentAlignment = Alignment.Center) {
            ReaderWaterDropletButton(
                onClick = { if (enabled) onClick() },
                isDarkReaderPaper = isDarkDroplet,
                size = 52.dp,
                accentColor = if (enabled) accentColor else null,
                modifier = Modifier.testTag(testTagName)
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = contentDescription,
                    tint = iconTint,
                    modifier = Modifier.size(21.dp)
                )
            }
            if (badgeCount > 0) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .offset(x = 3.dp, y = (-3).dp)
                        .clip(RoundedCornerShape(50))
                        .background(badgeColor)
                        .border(1.2.dp, Color.White, RoundedCornerShape(50))
                        .padding(horizontal = 5.dp, vertical = 1.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "$badgeCount",
                        fontSize = 9.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = Color.White,
                        maxLines = 1
                    )
                }
            }
        }
        Text(
            text = label,
            fontSize = 11.sp,
            lineHeight = 13.sp,
            fontWeight = FontWeight.Bold,
            color = labelTint,
            maxLines = 1,
            softWrap = true,
            overflow = TextOverflow.Ellipsis,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center
        )
    }
}

