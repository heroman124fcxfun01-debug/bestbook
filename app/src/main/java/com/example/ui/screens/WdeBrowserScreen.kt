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
import androidx.compose.material.icons.rounded.ArrowBackIosNew
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.AutoStories
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.LibraryAdd
import androidx.compose.material.icons.rounded.MenuBook
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.VisibilityOff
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
import com.example.ui.components.Neo3DDropdownMenu
import com.example.ui.components.NeoBrutalistPressBox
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
import com.example.wde.WdeCustomNextTarget
import com.example.wde.WdeScrapePhase
import com.example.wde.WdeScrapedChapterSummary
import com.example.wde.WdeScraperEngine
import com.example.wde.WdeSessionState
import kotlin.math.roundToInt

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
    onOpenCompletedBook: (String) -> Unit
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
    var showContinueScanDialog by remember { mutableStateOf(false) }
    var showWebReaderPopover by remember { mutableStateOf(false) }
    var showCollectRangeDialog by remember { mutableStateOf(false) }
    var pendingBookTitle by remember { mutableStateOf("") }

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

    // Chế độ Đọc trên web: mặc định ẩn thanh địa chỉ & thanh quét, chạm giữa màn hình để bật/tắt lại
    var showReaderChromeBars by remember { mutableStateOf(!wdeState.webReaderEnabled) }
    LaunchedEffect(wdeState.webReaderEnabled) {
        showReaderChromeBars = !wdeState.webReaderEnabled
    }
    val showBrowserChrome = !wdeState.webReaderEnabled || showReaderChromeBars

    // Compact bottom scraped results table state
    var resultsTrayExpanded by remember { mutableStateOf(false) }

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

    // Back button closes dialogs/popover/restores chrome first, then navigates WebView history, then exits browser
    BackHandler {
        when {
            wdeState.phase == WdeScrapePhase.READY_TO_SAVE -> WdeScraperEngine.dismissReadyToSaveDialog()
            showContinueScanDialog -> showContinueScanDialog = false
            showScanConfigDialog -> showScanConfigDialog = false
            showCollectRangeDialog -> showCollectRangeDialog = false
            showWebReaderPopover -> showWebReaderPopover = false
            wdeState.webReaderEnabled && !showReaderChromeBars -> showReaderChromeBars = true
            !WdeScraperEngine.goBack(context) -> onCloseBrowser()
        }
    }

    // Container hosting the persistent singleton WebView
    var hostContainer by remember { mutableStateOf<FrameLayout?>(null) }
    DisposableEffect(Unit) {
        onDispose {
            hostContainer?.let { WdeScraperEngine.detachWebViewIfHostedBy(it) }
        }
    }

    val isScanningOrPaused = wdeState.phase == WdeScrapePhase.RUNNING ||
        wdeState.phase == WdeScrapePhase.PAUSED_OBSTACLE
    val isBusyBuilding = wdeState.phase == WdeScrapePhase.BUILDING_EPUB

    val currentOnCenterTap by rememberUpdatedState(newValue = {
        if (wdeState.webReaderEnabled) {
            if (showReaderChromeBars) {
                showWebReaderPopover = false
                showReaderChromeBars = false
            } else {
                showReaderChromeBars = true
            }
        }
    })

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(paperBg)
            .statusBarsPadding()
            .navigationBarsPadding()
            .testTag("wde_browser_screen")
    ) {
        // =====================================================================
        // 1. TOP BROWSER BAR (Back | URL Pill | Reload | Đọc | Close)
        //    Tự ẩn gọn khi bật Chế độ Đọc trên web; chạm giữa màn hình để hiện lại
        // =====================================================================
        AnimatedVisibility(
            visible = showBrowserChrome,
            enter = expandVertically() + fadeIn(),
            exit = shrinkVertically() + fadeOut()
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(paperBg)
                        .padding(start = 8.dp, end = 8.dp, top = 7.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    // Back button
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(trayBg)
                            .border(1.2.dp, borderCol.copy(alpha = 0.7f), CircleShape)
                            .clickable {
                                if (!WdeScraperEngine.goBack(context)) {
                                    onCloseBrowser()
                                }
                            }
                            .testTag("wde_browser_back_button"),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.ArrowBackIosNew,
                            contentDescription = "Quay lại",
                            tint = primaryInk,
                            modifier = Modifier.size(14.dp)
                        )
                    }

                    // URL Pill Address Bar (wide & easy to tap)
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .height(36.dp)
                            .clip(RoundedCornerShape(50))
                            .background(trayBg)
                            .border(1.2.dp, borderCol.copy(alpha = 0.7f), RoundedCornerShape(50))
                            .padding(horizontal = 11.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        BasicTextField(
                            value = urlDraft,
                            onValueChange = { urlDraft = it },
                            singleLine = true,
                            textStyle = TextStyle(
                                fontSize = 11.5.sp,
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
                                    .size(14.dp)
                                    .clickable { urlDraft = "" }
                            )
                        }
                    }

                    // Reload button
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(trayBg)
                            .border(1.2.dp, borderCol.copy(alpha = 0.7f), CircleShape)
                            .clickable { WdeScraperEngine.reload(context) }
                            .testTag("wde_browser_reload_button"),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = "Tải lại",
                            tint = primaryInk,
                            modifier = Modifier.size(15.dp)
                        )
                    }

                    // Online Web Reader Mode Button (bật chế độ đọc -> ẩn toàn bộ thanh địa chỉ & quét)
                    val readerActive = wdeState.webReaderEnabled
                    NeoBrutalistPressBox(
                        onClick = {
                            focusManager.clearFocus()
                            if (!readerActive) {
                                WdeScraperEngine.setWebReaderEnabled(
                                    context = context,
                                    enabled = true,
                                    readerPrefs = readerPrefs,
                                    customFonts = customFonts
                                )
                                showWebReaderPopover = false
                                showReaderChromeBars = false
                            } else {
                                showWebReaderPopover = !showWebReaderPopover
                            }
                        },
                        isPill = true,
                        shadowOffset = 2.dp,
                        pressDepth = 1.5.dp,
                        borderWidth = 1.3.dp,
                        containerColor = if (readerActive) IosOrange else trayBg,
                        borderColor = borderCol,
                        shadowColor = shadowCol,
                        modifier = Modifier
                            .height(34.dp)
                            .testTag("wde_browser_reader_mode_button")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 9.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.MenuBook,
                                contentDescription = "Chế độ đọc sách trên web",
                                tint = if (readerActive) NeoInkLight else primaryInk,
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = "Đọc",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = if (readerActive) NeoInkLight else primaryInk,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }

                    // Close / Return to WDE Hub
                    Box(
                        modifier = Modifier
                            .size(30.dp)
                            .clip(CircleShape)
                            .clickable(onClick = onCloseBrowser)
                            .testTag("wde_browser_close_button"),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Đóng trình duyệt",
                            tint = secondaryInk,
                            modifier = Modifier.size(16.dp)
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
                        frame.readerModeActive = wdeState.webReaderEnabled
                        frame.onCenterTap = { currentOnCenterTap() }
                        hostContainer = frame
                        WdeScraperEngine.attachWebView(ctx, frame)
                    }
                },
                update = { frame ->
                    frame.readerModeActive = wdeState.webReaderEnabled
                    frame.onCenterTap = { currentOnCenterTap() }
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
                                    "Đang gom: ${wdeState.scrapedChapterCount}/${wdeState.collectTotalTarget} chương"
                                wdeState.scanTargetCount > 0 -> {
                                    val prefix = if (wdeState.isAppendSession) "Quét tiếp" else "Đang quét"
                                    "$prefix: ${wdeState.scrapedChapterCount}/${wdeState.scanTargetCount} ${wdeState.scanUnit.label}"
                                }
                                else ->
                                    "Đang quét: ${wdeState.scrapedChapterCount} ${wdeState.scanUnit.label}"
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
                                .background(trayBg)
                                .border(1.dp, borderCol.copy(alpha = 0.6f), RoundedCornerShape(50))
                                .clickable {
                                    WdeScraperEngine.switchToBackgroundMode(context)
                                    onMinimizeToBackground()
                                }
                                .padding(horizontal = 9.dp, vertical = 6.dp)
                                .testTag("wde_browser_minimize_button")
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.VisibilityOff,
                                    contentDescription = "Chạy ẩn",
                                    tint = primaryInk,
                                    modifier = Modifier.size(13.dp)
                                )
                                Text(
                                    text = "Chạy ẩn",
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = primaryInk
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

            // 2e-ter. Floating Realtime Story Detection Bar ("Phát hiện: [Tên truyện] • [Số chương]" + "Gom & Lưu")
            val detected = wdeState.detectedStory
            androidx.compose.animation.AnimatedVisibility(
                visible = showBrowserChrome &&
                    detected != null &&
                    detected.isDetected &&
                    wdeState.phase == WdeScrapePhase.IDLE &&
                    !showWebReaderPopover,
                enter = slideInVertically { it } + fadeIn(),
                exit = slideOutVertically { it } + fadeOut(),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(horizontal = 10.dp, vertical = 10.dp)
            ) {
                val story = detected ?: return@AnimatedVisibility
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(end = 3.dp, bottom = 3.dp)
                        .neoHardOffsetShadow(
                            cornerRadius = 16.dp,
                            offsetX = 3.dp,
                            offsetY = 3.dp,
                            shadowColor = shadowCol
                        )
                        .clip(RoundedCornerShape(16.dp))
                        .background(paperBg)
                        .border(1.6.dp, borderCol, RoundedCornerShape(16.dp))
                        .padding(horizontal = 10.dp, vertical = 8.dp)
                        .testTag("wde_realtime_detected_bar"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(28.dp)
                            .clip(CircleShape)
                            .background(IosGreen.copy(alpha = 0.16f))
                            .border(1.3.dp, borderCol, CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.AutoStories,
                            contentDescription = null,
                            tint = IosGreen,
                            modifier = Modifier.size(15.dp)
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Phát hiện: ${story.bookTitle} • ${story.summaryBadgeText}",
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = primaryInk,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (story.author.isNotBlank()) {
                            Text(
                                text = "Tác giả: ${story.author}",
                                fontSize = 10.sp,
                                color = secondaryInk,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    NeoBrutalistPressBox(
                        onClick = {
                            focusManager.clearFocus()
                            showWebReaderPopover = false
                            showCollectRangeDialog = true
                        },
                        isPill = true,
                        shadowOffset = 2.dp,
                        pressDepth = 1.5.dp,
                        borderWidth = 1.4.dp,
                        containerColor = IosGreen,
                        borderColor = borderCol,
                        shadowColor = shadowCol,
                        modifier = Modifier
                            .height(34.dp)
                            .testTag("wde_detected_collect_save_button")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Download,
                                contentDescription = "Gom và Lưu",
                                tint = Color.White,
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = "Gom & Lưu",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = Color.White,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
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
        }

        // =====================================================================
        // 2f-bis. NEO-BRUTALIST BOTTOM CHAPTER & SCAN TOOLBAR
        //         (Chuyển nút "Quét" và "Quét tiếp" xuống vị trí thay thế nút "Tự sang chương")
        //         Tự ẩn khi đang ở Chế độ Đọc trên web; chạm giữa màn hình để hiện lại
        // =====================================================================
        AnimatedVisibility(
            visible = showBrowserChrome,
            enter = expandVertically() + fadeIn(),
            exit = shrinkVertically() + fadeOut()
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                WdeBrowserChapterToolbar(
                    isScanningOrPaused = isScanningOrPaused,
                    isAppendSession = wdeState.isAppendSession,
                    scrapedChapterCount = wdeState.scrapedChapterCount,
                    isBusyBuilding = isBusyBuilding,
                    onPrevChapter = { WdeScraperEngine.goToPrevChapter(context) },
                    onNextChapter = { WdeScraperEngine.goToNextChapter(context) },
                    onScanClick = {
                        focusManager.clearFocus()
                        showWebReaderPopover = false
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
                            WdeScraperEngine.inspectCurrentBookTitle(context) { detectedTitle ->
                                pendingBookTitle = detectedTitle
                                showScanConfigDialog = true
                            }
                        }
                    },
                    onContinueScanClick = {
                        focusManager.clearFocus()
                        showWebReaderPopover = false
                        ensureNotificationPermission()
                        showContinueScanDialog = true
                    },
                    onCollectOrSaveClick = {
                        focusManager.clearFocus()
                        showWebReaderPopover = false
                        if (wdeState.scrapedChapterCount > 0 && !isScanningOrPaused) {
                            WdeScraperEngine.openSaveDialogForCollectedChapters(context)
                        } else {
                            WdeScraperEngine.triggerManualRealtimeDetection()
                            showCollectRangeDialog = true
                        }
                    }
                )

                // =====================================================================
                // 2g. COMPACT BOTTOM SCRAPED RESULTS PANEL (Shows scraped chapters + Save / Reset to 0)
                // =====================================================================
                val showResultsPanel = wdeState.scrapedChaptersPreview.isNotEmpty() ||
                    wdeState.phase == WdeScrapePhase.RUNNING ||
                    wdeState.phase == WdeScrapePhase.PAUSED_OBSTACLE ||
                    wdeState.phase == WdeScrapePhase.BUILDING_EPUB
                if (showResultsPanel) {
                    WdeScrapedResultsBottomTray(
                        chapterCount = wdeState.scrapedChapterCount,
                        chapters = wdeState.scrapedChaptersPreview,
                        isRunning = wdeState.phase == WdeScrapePhase.RUNNING,
                        isBuilding = wdeState.phase == WdeScrapePhase.BUILDING_EPUB,
                        savedTargetLabel = null,
                        expanded = resultsTrayExpanded,
                        onToggleExpanded = { resultsTrayExpanded = !resultsTrayExpanded },
                        onSaveClick = { WdeScraperEngine.openSaveDialogForCollectedChapters(context) },
                        onResetClick = { WdeScraperEngine.resetScrapedResults(context) }
                    )
                }
            }
        }
    }

    // =========================================================================
    // 3. RAISED-BLOCK SCAN CONFIG DIALOG ("Quét": Turn Mode + Count/Unit + Tại chỗ / Chạy ẩn)
    // =========================================================================
    if (showScanConfigDialog) {
        WdeScanConfigDialog(
            initialBookTitle = pendingBookTitle,
            hasSavedCustomTarget = false,
            onDismiss = { showScanConfigDialog = false },
            onStartScan = { config, bookTitle ->
                showScanConfigDialog = false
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
    // 3b. RAISED-BLOCK CONTINUE-SCAN FLOW DIALOG ("Quét tiếp": Pick Recent Book -> Config -> Append EPUB)
    // =========================================================================
    if (showContinueScanDialog) {
        WdeContinueScanFlowDialog(
            recentWebBooks = recentWebBooks,
            otherEpubBooks = otherEpubBooks,
            hasSavedCustomTarget = false,
            onDismiss = { showContinueScanDialog = false },
            onStartAppendScan = { config ->
                showContinueScanDialog = false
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
    // 4. FAST COLLECT RANGE PICKER DIALOG (Tất cả / Từ X đến Y / 50 / 100 chương tiếp)
    // =========================================================================
    if (showCollectRangeDialog) {
        WdeCollectRangeDialog(
            detectedStory = wdeState.detectedStory,
            fallbackTitle = wdeState.bookTitle.ifBlank { wdeState.pageTitle },
            onDismiss = { showCollectRangeDialog = false },
            onStartCollect = { rangeConfig ->
                showCollectRangeDialog = false
                ensureNotificationPermission()
                WdeScraperEngine.startFastBatchCollect(
                    context = context,
                    rangeConfig = rangeConfig
                )
            }
        )
    }

    // =========================================================================
    // 5. SAVE BOOK DIALOG (Tên sách, Tác giả, Thể loại & Bìa Web / 5 Mẫu PHẦN 1 / Ảnh máy)
    // =========================================================================
    if (wdeState.phase == WdeScrapePhase.READY_TO_SAVE && wdeState.scrapedChapterCount > 0) {
        val detected = wdeState.detectedStory
        WdeSaveBookDialog(
            initialTitle = wdeState.bookTitle.ifBlank { detected?.bookTitle.orEmpty() },
            initialAuthor = wdeState.bookAuthor.ifBlank { detected?.author.orEmpty() },
            initialGenre = wdeState.bookGenre.ifBlank { detected?.genre.orEmpty() },
            initialCoverUrl = wdeState.bookCoverUrl.ifBlank { detected?.coverUrl.orEmpty() },
            chapterCount = wdeState.scrapedChapterCount,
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
}

/**
 * Thanh công cụ nổi khối dưới trình duyệt WDE:
 * - Chương trước (<) / Chương sau (>)
 * - Hai nút chính "Quét" (hoặc "Dừng" khi đang quét) & "Quét tiếp" đặt gọn ngay khu vực trung tâm
 * - Nút "Gom" / "Lưu" nhanh
 */
@Composable
private fun WdeBrowserChapterToolbar(
    isScanningOrPaused: Boolean,
    isAppendSession: Boolean,
    scrapedChapterCount: Int,
    isBusyBuilding: Boolean,
    onPrevChapter: () -> Unit,
    onNextChapter: () -> Unit,
    onScanClick: () -> Unit,
    onContinueScanClick: () -> Unit,
    onCollectOrSaveClick: () -> Unit
) {
    val paperBg = neoPaperSurfaceColor()
    val trayBg = neoSecondaryPaperColor()
    val borderCol = neoInkBorderColor()
    val shadowCol = neoHardShadowColor()
    val primaryInk = MaterialTheme.colorScheme.onSurface
    val secondaryInk = MaterialTheme.colorScheme.onSurfaceVariant
    val isBusy = isScanningOrPaused || isBusyBuilding
    val hasCollectedChapters = scrapedChapterCount > 0

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(paperBg)
            .border(width = 1.dp, color = borderCol.copy(alpha = 0.3f))
            .padding(horizontal = 8.dp, vertical = 6.dp)
            .testTag("wde_browser_chapter_toolbar"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        // Chương trước
        NeoBrutalistPressBox(
            onClick = onPrevChapter,
            enabled = !isBusy,
            cornerRadius = 11.dp,
            shadowOffset = 2.dp,
            pressDepth = 1.5.dp,
            borderWidth = 1.3.dp,
            containerColor = trayBg,
            borderColor = borderCol,
            shadowColor = shadowCol,
            modifier = Modifier
                .height(36.dp)
                .width(36.dp)
                .testTag("wde_toolbar_prev_chapter")
        ) {
            Icon(
                imageVector = Icons.Rounded.ChevronLeft,
                contentDescription = "Chương trước",
                tint = primaryInk,
                modifier = Modifier.size(20.dp)
            )
        }

        // Chương sau
        NeoBrutalistPressBox(
            onClick = onNextChapter,
            enabled = !isBusy,
            cornerRadius = 11.dp,
            shadowOffset = 2.dp,
            pressDepth = 1.5.dp,
            borderWidth = 1.3.dp,
            containerColor = trayBg,
            borderColor = borderCol,
            shadowColor = shadowCol,
            modifier = Modifier
                .height(36.dp)
                .width(36.dp)
                .testTag("wde_toolbar_next_chapter")
        ) {
            Icon(
                imageVector = Icons.Rounded.ChevronRight,
                contentDescription = "Chương sau",
                tint = primaryInk,
                modifier = Modifier.size(20.dp)
            )
        }

        // Nút Quét (hoặc Dừng / Dừng & Gộp khi đang quét)
        NeoBrutalistPressBox(
            onClick = onScanClick,
            enabled = !isBusyBuilding,
            isPill = true,
            shadowOffset = 2.dp,
            pressDepth = 1.5.dp,
            borderWidth = 1.3.dp,
            containerColor = if (isScanningOrPaused) IosRed else IosBlue,
            borderColor = borderCol,
            shadowColor = shadowCol,
            modifier = Modifier
                .weight(1f)
                .height(36.dp)
                .testTag("wde_browser_scan_button")
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Icon(
                    imageVector = if (isScanningOrPaused) Icons.Rounded.Stop else Icons.Rounded.AutoAwesome,
                    contentDescription = if (isScanningOrPaused) "Dừng quét" else "Quét mới",
                    tint = Color.White,
                    modifier = Modifier.size(13.5.dp)
                )
                Text(
                    text = if (isScanningOrPaused) {
                        if (isAppendSession && hasCollectedChapters) "Dừng & Gộp"
                        else "Dừng"
                    } else {
                        "Quét"
                    },
                    fontSize = 11.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = Color.White,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        // Nút Quét tiếp (gộp chương mới vào sách đã có)
        NeoBrutalistPressBox(
            onClick = onContinueScanClick,
            enabled = !isBusy,
            isPill = true,
            shadowOffset = 2.dp,
            pressDepth = 1.5.dp,
            borderWidth = 1.3.dp,
            containerColor = if (isBusy) trayBg else IosOrange,
            borderColor = borderCol,
            shadowColor = shadowCol,
            modifier = Modifier
                .weight(1.15f)
                .height(36.dp)
                .testTag("wde_browser_continue_scan_button")
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.LibraryAdd,
                    contentDescription = "Quét tiếp vào sách đã có",
                    tint = if (isBusy) secondaryInk else NeoInkLight,
                    modifier = Modifier.size(13.5.dp)
                )
                Text(
                    text = "Quét tiếp",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = if (isBusy) secondaryInk else NeoInkLight,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        // Gom & Lưu quick button
        NeoBrutalistPressBox(
            onClick = onCollectOrSaveClick,
            enabled = !isBusy,
            isPill = true,
            shadowOffset = 2.dp,
            pressDepth = 1.5.dp,
            borderWidth = 1.3.dp,
            containerColor = if (hasCollectedChapters) IosGreen else IosBlue,
            borderColor = borderCol,
            shadowColor = shadowCol,
            modifier = Modifier
                .height(36.dp)
                .testTag("wde_toolbar_collect_save_button")
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Icon(
                    imageVector = if (hasCollectedChapters) Icons.Rounded.Save else Icons.Rounded.Download,
                    contentDescription = if (hasCollectedChapters) "Lưu sách" else "Gom và Lưu",
                    tint = Color.White,
                    modifier = Modifier.size(13.5.dp)
                )
                Text(
                    text = if (hasCollectedChapters) "Lưu" else "Gom",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = Color.White,
                    maxLines = 1,
                    softWrap = false
                )
            }
        }
    }
}

/**
 * Khung chứa WebView giúp nhận diện chạm nhẹ ở vùng giữa màn hình khi đang bật Chế độ Đọc trên web
 * (để ẩn/hiện thanh địa chỉ và thanh công cụ) mà không cản trở thao tác cuộn hay bấm link.
 */
private class WdeCenterTapFrameLayout(context: Context) : FrameLayout(context) {
    var readerModeActive: Boolean = false
    var onCenterTap: (() -> Unit)? = null

    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
    private var downX = 0f
    private var downY = 0f
    private var downTime = 0L
    private var moved = false
    private var multiTouch = false

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        if (readerModeActive) {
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
                    val w = width.coerceAtLeast(1)
                    val h = height.coerceAtLeast(1)
                    val relX = downX / w.toFloat()
                    val relY = downY / h.toFloat()
                    val isCenterTap = !moved && !multiTouch && elapsed in 0L..350L &&
                        relX in 0.22f..0.78f && relY in 0.20f..0.80f
                    if (isCenterTap) {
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
                            post { onCenterTap?.invoke() }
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

            // 2. Font size (A- / A+ keycaps + quick slider 13..36sp)
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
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
                        color = primaryInk
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        NeoBrutalistPressBox(
                            onClick = { onAdjustFontSize(-1f) },
                            enabled = clampedSize > 13f,
                            cornerRadius = 8.dp,
                            shadowOffset = 2.dp,
                            pressDepth = 1.5.dp,
                            borderWidth = 1.4.dp,
                            containerColor = trayBg,
                            borderColor = inkBorder,
                            shadowColor = hardShadow,
                            modifier = Modifier
                                .size(width = 36.dp, height = 30.dp)
                                .testTag("wde_web_reader_font_decrease")
                        ) {
                            Text(
                                text = "A-",
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = if (clampedSize > 13f) primaryInk else secondaryInk.copy(alpha = 0.4f)
                            )
                        }
                        Text(
                            text = "${clampedSize.roundToInt()}sp",
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = IosBlue,
                            modifier = Modifier.widthIn(min = 36.dp)
                        )
                        NeoBrutalistPressBox(
                            onClick = { onAdjustFontSize(1f) },
                            enabled = clampedSize < 36f,
                            cornerRadius = 8.dp,
                            shadowOffset = 2.dp,
                            pressDepth = 1.5.dp,
                            borderWidth = 1.4.dp,
                            containerColor = trayBg,
                            borderColor = inkBorder,
                            shadowColor = hardShadow,
                            modifier = Modifier
                                .size(width = 36.dp, height = 30.dp)
                                .testTag("wde_web_reader_font_increase")
                        ) {
                            Text(
                                text = "A+",
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = if (clampedSize < 36f) primaryInk else secondaryInk.copy(alpha = 0.4f)
                            )
                        }
                    }
                }
                Slider(
                    value = clampedSize,
                    onValueChange = { onSetFontSize(it.roundToInt().toFloat()) },
                    valueRange = 13f..36f,
                    colors = SliderDefaults.colors(
                        thumbColor = IosBlue,
                        activeTrackColor = IosBlue,
                        inactiveTrackColor = inkBorder.copy(alpha = 0.2f)
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(28.dp)
                        .testTag("wde_web_reader_font_slider")
                )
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

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    WdePaperColorSwatch(
                        color = ReaderBrownPaper,
                        label = "Cổ điển",
                        labelInk = ReaderBrownInk,
                        selected = prefs.paperTheme == ReaderPaperTheme.BOOK_BROWN,
                        tag = "wde_paper_brown",
                        onClick = { onSelectPaperTheme(ReaderPaperTheme.BOOK_BROWN) },
                        modifier = Modifier.weight(1f)
                    )
                    WdePaperColorSwatch(
                        color = ReaderCreamPaper,
                        label = "Vàng ấm",
                        labelInk = ReaderCreamInk,
                        selected = prefs.paperTheme == ReaderPaperTheme.WARM_CREAM,
                        tag = "wde_paper_cream",
                        onClick = { onSelectPaperTheme(ReaderPaperTheme.WARM_CREAM) },
                        modifier = Modifier.weight(1f)
                    )
                    WdePaperColorSwatch(
                        color = ReaderWhitePaper,
                        label = "Ngà sáng",
                        labelInk = ReaderWhiteInk,
                        selected = prefs.paperTheme == ReaderPaperTheme.PURE_WHITE,
                        tag = "wde_paper_white",
                        onClick = { onSelectPaperTheme(ReaderPaperTheme.PURE_WHITE) },
                        modifier = Modifier.weight(1f)
                    )
                    WdePaperColorSwatch(
                        color = ReaderDarkPaper,
                        label = "Tối",
                        labelInk = ReaderDarkInk,
                        selected = prefs.paperTheme == ReaderPaperTheme.DARK_NIGHT,
                        tag = "wde_paper_dark",
                        onClick = { onSelectPaperTheme(ReaderPaperTheme.DARK_NIGHT) },
                        modifier = Modifier.weight(1f)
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
                        modifier = Modifier.weight(1f)
                    )
                    WdePaperImageSwatch(
                        drawableRes = R.drawable.img_paper_yellowed_book,
                        label = "Ngả vàng",
                        selected = prefs.paperTheme == ReaderPaperTheme.YELLOWED_BOOK_PAPER,
                        tag = "wde_paper_yellowed_book",
                        onClick = { onSelectPaperTheme(ReaderPaperTheme.YELLOWED_BOOK_PAPER) },
                        modifier = Modifier.weight(1f)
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
                        modifier = Modifier.weight(1f)
                    )
                    WdePaperImageSwatch(
                        drawableRes = R.drawable.img_paper_mulberry_book,
                        label = "Dâu tằm",
                        selected = prefs.paperTheme == ReaderPaperTheme.MULBERRY_BOOK_PAPER,
                        tag = "wde_paper_mulberry_book",
                        onClick = { onSelectPaperTheme(ReaderPaperTheme.MULBERRY_BOOK_PAPER) },
                        modifier = Modifier.weight(1f)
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
                        modifier = Modifier.weight(1f)
                    )
                    WdePaperImageSwatch(
                        drawableRes = R.drawable.img_paper_antique_parchment,
                        label = "Giấy sách cổ",
                        selected = prefs.paperTheme == ReaderPaperTheme.ANTIQUE_PARCHMENT,
                        tag = "wde_paper_antique_parchment",
                        onClick = { onSelectPaperTheme(ReaderPaperTheme.ANTIQUE_PARCHMENT) },
                        modifier = Modifier.weight(1f)
                    )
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
 * Bảng nhỏ hiển thị kết quả các chương/nội dung đã quét bên dưới màn hình WDE
 * kèm hai nút thao tác rõ ràng: "Lưu lại" (đóng gói EPUB vào Thư viện) và "Reset 0" (đặt lại về 0).
 */
@Composable
private fun WdeScrapedResultsBottomTray(
    chapterCount: Int,
    chapters: List<WdeScrapedChapterSummary>,
    isRunning: Boolean,
    isBuilding: Boolean,
    savedTargetLabel: String?,
    expanded: Boolean,
    onToggleExpanded: () -> Unit,
    onSaveClick: () -> Unit,
    onResetClick: () -> Unit
) {
    val cardBg = neoPaperSurfaceColor()
    val trayBg = neoSecondaryPaperColor()
    val borderCol = neoInkBorderColor()
    val shadowCol = neoHardShadowColor()
    val primaryInk = MaterialTheme.colorScheme.onSurface
    val secondaryInk = MaterialTheme.colorScheme.onSurfaceVariant

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(cardBg)
            .border(1.4.dp, borderCol)
            .padding(horizontal = 10.dp, vertical = 7.dp)
            .testTag("wde_scraped_results_bottom_tray"),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        // Header row: Count + Expand/Collapse + Save + Reset to 0
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(onClick = onToggleExpanded)
                    .padding(vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Icon(
                    imageVector = if (expanded) Icons.Rounded.ExpandMore else Icons.Rounded.ExpandLess,
                    contentDescription = if (expanded) "Thu gọn bảng kết quả" else "Mở rộng bảng kết quả",
                    tint = primaryInk,
                    modifier = Modifier.size(16.dp)
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Kết quả quét ($chapterCount chương)",
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = primaryInk,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (!savedTargetLabel.isNullOrBlank()) {
                        Text(
                            text = "Điểm sang trang: $savedTargetLabel",
                            fontSize = 9.5.sp,
                            color = Color(0xFFC62828),
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            // Button: Lưu lại
            NeoBrutalistPressBox(
                onClick = onSaveClick,
                enabled = chapterCount > 0 && !isBuilding,
                isPill = true,
                shadowOffset = 2.dp,
                pressDepth = 1.5.dp,
                borderWidth = 1.2.dp,
                containerColor = if (chapterCount > 0 && !isBuilding) IosGreen else trayBg,
                borderColor = borderCol,
                shadowColor = shadowCol,
                modifier = Modifier
                    .height(32.dp)
                    .testTag("wde_results_save_button")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Save,
                        contentDescription = "Lưu lại kết quả đã quét",
                        tint = if (chapterCount > 0 && !isBuilding) Color.White else secondaryInk,
                        modifier = Modifier.size(13.dp)
                    )
                    Text(
                        text = "Lưu lại",
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = if (chapterCount > 0 && !isBuilding) Color.White else secondaryInk,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }

            // Button: Reset về 0 (xác nhận 2 lần bấm)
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
                shadowOffset = 2.dp,
                pressDepth = 1.5.dp,
                borderWidth = 1.2.dp,
                containerColor = if (isResetArmed) IosRed else trayBg,
                borderColor = if (isResetArmed) borderCol else IosRed,
                shadowColor = shadowCol,
                modifier = Modifier
                    .height(32.dp)
                    .testTag("wde_results_reset_button")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.RestartAlt,
                        contentDescription = if (isResetArmed) "Bấm lần nữa để xác nhận xóa về 0" else "Đặt lại về 0",
                        tint = if (isResetArmed) Color.White else IosRed,
                        modifier = Modifier.size(13.dp)
                    )
                    Text(
                        text = if (isResetArmed) "Bấm lại về 0" else "Về 0",
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = if (isResetArmed) Color.White else IosRed,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
        }

        // Scrollable mini-list of scraped chapter titles & snippets
        if (chapters.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(trayBg)
                    .border(1.dp, borderCol.copy(alpha = 0.35f), RoundedCornerShape(10.dp))
                    .padding(horizontal = 10.dp, vertical = 8.dp)
            ) {
                Text(
                    text = if (isRunning) "Đang quét nội dung chương đầu tiên…" else "Chưa có chương nào được quét (0 chương).",
                    fontSize = 11.sp,
                    color = secondaryInk,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        } else {
            val displayList = remember(chapters) { chapters.asReversed() }
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = if (expanded) 185.dp else 74.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(trayBg)
                    .border(1.dp, borderCol.copy(alpha = 0.4f), RoundedCornerShape(10.dp))
                    .padding(horizontal = 8.dp, vertical = 4.dp)
                    .testTag("wde_results_chapter_list"),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                items(items = displayList, key = { it.index }) { item ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(7.dp))
                            .background(cardBg)
                            .border(0.8.dp, borderCol.copy(alpha = 0.25f), RoundedCornerShape(7.dp))
                            .padding(horizontal = 8.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = "#${item.index + 1}",
                            fontSize = 10.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = IosBlue
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = item.title,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = primaryInk,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (item.previewSnippet.isNotBlank()) {
                                Text(
                                    text = item.previewSnippet,
                                    fontSize = 9.5.sp,
                                    color = secondaryInk,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        Text(
                            text = "${item.paragraphCount} đoạn",
                            fontSize = 9.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = secondaryInk
                        )
                    }
                }
            }
        }
    }
}
