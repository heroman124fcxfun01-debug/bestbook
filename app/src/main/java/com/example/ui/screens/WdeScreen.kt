package com.example.ui.screens

import android.Manifest
import android.content.ClipboardManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.AutoStories
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.FormatListBulleted
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.OpenInBrowser
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PriorityHigh
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Tab
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.ui.components.Ios3DCircleIconButton
import com.example.ui.components.IosFloatingDialog
import com.example.ui.components.IosPrimaryButton
import com.example.ui.components.NeoBrutalistPressBox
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
import com.example.wde.WdeBrowserTab
import com.example.wde.WdePureHtmlJsoupScraper
import com.example.wde.WdePureHtmlPhase
import com.example.wde.WdePureHtmlScrapeState
import com.example.wde.WdeRecentBookRecord
import com.example.wde.WdeScanCheckpoint
import com.example.wde.WdeScrapePhase
import com.example.wde.WdeScraperEngine
import com.example.wde.WdeSessionState
import java.util.Locale

private data class WdeQuickSite(
    val label: String,
    val url: String
)

private val QUICK_NOVEL_SITES = listOf(
    WdeQuickSite("Google", "https://www.google.com"),
    WdeQuickSite("Truyện Full", "https://truyenfull.vision"),
    WdeQuickSite("Mê Truyện Chữ", "https://metruyencv.com"),
    WdeQuickSite("Tàng Thư Viện", "https://truyen.tangthuvien.vn"),
    WdeQuickSite("Sstruyen", "https://sstruyen.vn")
)

/**
 * Tab 4: WDE (Web Download EPUB) — Trình duyệt Web & Tự động Quét truyện thành EPUB.
 * Giữ phong cách tối giản kiểu iPhone (nút bo tròn viên thuốc, cỡ chữ nhỏ gọn, trực quan).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun WdeScreen(
    wdeState: WdeSessionState,
    onOpenBrowserClick: () -> Unit,
    onOpenUrlInBrowser: (String) -> Unit,
    onSwitchTabAndOpen: (String) -> Unit = {},
    onCreateNewTabAndOpen: () -> Unit = {},
    onCloseTab: (String) -> Unit = {},
    onPureHtmlBookImported: (String) -> Unit = {},
    onStopAndSaveClick: () -> Unit,
    onCancelAndExitClick: () -> Unit,
    onOpenScrapedBook: (String) -> Unit,
    onSaveRecentBook: (WdeRecentBookRecord) -> Unit = {},
    onDeleteRecentBook: (WdeRecentBookRecord) -> Unit = {},
    onDismissCompleted: () -> Unit,
    onResumeCheckpoint: () -> Unit = {},
    onSaveCheckpointNow: () -> Unit = {},
    onDiscardCheckpoint: () -> Unit = {}
) {
    val context = LocalContext.current
    val focusManager = LocalFocusManager.current
    val paperBg = neoPaperSurfaceColor()
    val trayBg = neoSecondaryPaperColor()
    val borderCol = neoInkBorderColor()
    val shadowCol = neoHardShadowColor()
    val primaryInk = MaterialTheme.colorScheme.onSurface
    val secondaryInk = MaterialTheme.colorScheme.onSurfaceVariant

    var quickUrlInput by remember { mutableStateOf("") }
    var showCommunityInfoDialog by remember { mutableStateOf(false) }
    val pureHtmlState by WdePureHtmlJsoupScraper.state.collectAsStateWithLifecycle()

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

    fun readClipboardLink(): String {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        return cm?.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString()?.trim().orEmpty()
    }

    fun startAutoHtmlScanFromLink(rawLink: String) {
        val trimmed = rawLink.trim()
        if (trimmed.isEmpty()) {
            Toast.makeText(context, "Vui lòng dán link truyện cần quét HTML.", Toast.LENGTH_SHORT).show()
            return
        }
        focusManager.clearFocus()
        ensureNotificationPermission()
        quickUrlInput = ""
        WdePureHtmlJsoupScraper.startAutoFullHtmlScraping(
            context = context,
            rawUrl = trimmed
        )
    }

    // Kiểm tra điểm dừng wde_scan_checkpoint.json mỗi khi người dùng mở lại tab WDE
    LaunchedEffect(Unit) {
        WdeScraperEngine.ensureInitialized(context)
        WdeScraperEngine.refreshPendingCheckpoint(context)
    }
    val pendingCheckpoint = wdeState.pendingCheckpoint?.takeIf {
        it.chapterCount > 0 && !wdeState.isActiveJob && wdeState.phase == WdeScrapePhase.IDLE
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .testTag("wde_screen"),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 600.dp)
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 108.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Header
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = "Cộng đồng",
                    fontSize = 22.sp,
                    lineHeight = 26.sp,
                    letterSpacing = (-0.4).sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = MaterialTheme.colorScheme.onBackground,
                    maxLines = 1,
                    softWrap = false,
                    modifier = Modifier.testTag("wde_header_title")
                )
                Spacer(modifier = Modifier.width(6.dp))
                Ios3DCircleIconButton(
                    onClick = { showCommunityInfoDialog = true },
                    size = 28.dp,
                    highlighted = showCommunityInfoDialog,
                    highlightBg = IosOrange,
                    modifier = Modifier.testTag("wde_community_info_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.PriorityHigh,
                        contentDescription = "Hướng dẫn Cộng đồng & Quy trình tự động",
                        tint = if (showCommunityInfoDialog) NeoInkLight else MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.size(15.dp)
                    )
                }
            }

            if (showCommunityInfoDialog) {
                IosFloatingDialog(onDismissRequest = { showCommunityInfoDialog = false }) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState())
                            .padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = "Cộng đồng",
                            fontSize = 16.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = primaryInk
                        )
                        Text(
                            text = "Trình duyệt Web & Tự động Quét truyện thành EPUB",
                            fontSize = 12.sp,
                            lineHeight = 17.sp,
                            color = secondaryInk
                        )
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(trayBg)
                                .border(1.2.dp, borderCol.copy(alpha = 0.65f), RoundedCornerShape(14.dp))
                                .padding(horizontal = 12.dp, vertical = 10.dp)
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(
                                    text = "Quy trình tự động",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = primaryInk
                                )
                                WdeCompactGuideRow(
                                    badge = "1",
                                    text = "Mở trang Mục lục hoặc trang đọc chương — tự động nhận diện tên truyện, tác giả, bìa & danh sách chương."
                                )
                                WdeCompactGuideRow(
                                    badge = "2",
                                    text = "Bấm Gom & Lưu để chọn khoảng chương (Tất cả / Từ X đến Y / 50–100 chương tiếp), gom nguyên bản nhanh không qua CleanBook."
                                )
                                WdeCompactGuideRow(
                                    badge = "3",
                                    text = "Bật chế độ Đọc và dùng nút nổi AssistiveTouch để bật/tắt gọn thanh công cụ (tránh xung đột Auto Click); bấm Quét / Quét tiếp và lưu thẳng vào Thư viện."
                                )
                            }
                        }
                        IosPrimaryButton(
                            text = "Đã hiểu",
                            onClick = { showCommunityInfoDialog = false },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }

            // Active Session Status Card (Running / Obstacle Paused / Building / Completed / Error)
            if (wdeState.phase != WdeScrapePhase.IDLE) {
                WdeActiveSessionCard(
                    state = wdeState,
                    onOpenBrowser = onOpenBrowserClick,
                    onStopAndSave = onStopAndSaveClick,
                    onCancelAndExit = onCancelAndExitClick,
                    onOpenBook = onOpenScrapedBook,
                    onDismiss = onDismissCompleted
                )
            } else if (pendingCheckpoint != null) {
                WdePendingCheckpointBannerCard(
                    checkpoint = pendingCheckpoint,
                    onResumeScan = onResumeCheckpoint,
                    onSaveNow = onSaveCheckpointNow,
                    onDiscardCheckpoint = onDiscardCheckpoint
                )
            }

            // Primary Hero Card: "Duyệt web" pill button + Quick URL bar
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(end = 3.dp, bottom = 3.dp)
                    .neoHardOffsetShadow(
                        cornerRadius = 18.dp,
                        offsetX = 3.dp,
                        offsetY = 3.dp,
                        shadowColor = shadowCol
                    )
                    .clip(RoundedCornerShape(18.dp))
                    .background(paperBg)
                    .border(1.5.dp, borderCol, RoundedCornerShape(18.dp))
                    .padding(14.dp)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(CircleShape)
                                .background(IosBlue.copy(alpha = 0.14f))
                                .border(1.3.dp, borderCol, CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Public,
                                contentDescription = null,
                                tint = IosBlue,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(
                                text = "Trình duyệt Web gốc",
                                fontSize = 14.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = primaryInk,
                                maxLines = 1
                            )
                            Text(
                                text = "Tự nhận diện truyện & danh sách chương, gom nguyên bản nhanh và chọn bìa lưu vào Thư viện.",
                                fontSize = 11.sp,
                                lineHeight = 14.5.sp,
                                color = secondaryInk
                            )
                        }
                    }

                    // Prominent iPhone-style Pill CTA: "Duyệt web"
                    NeoBrutalistPressBox(
                        onClick = onOpenBrowserClick,
                        isPill = true,
                        shadowOffset = 3.dp,
                        pressDepth = 2.dp,
                        borderWidth = 1.5.dp,
                        containerColor = IosBlue,
                        borderColor = borderCol,
                        shadowColor = shadowCol,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("wde_browse_web_button")
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.OpenInBrowser,
                                contentDescription = "Duyệt web",
                                tint = Color.White,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = if (wdeState.isActiveJob) "Mở lại trình duyệt đang quét" else "Duyệt web",
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = Color.White,
                                maxLines = 1
                            )
                        }
                    }

                    // Quick Auto Pure-HTML Scan pill input (tự động quét HTML bằng Jsoup, KHÔNG mở trình duyệt)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(44.dp)
                            .clip(RoundedCornerShape(50))
                            .background(trayBg)
                            .border(
                                width = 1.2.dp,
                                color = if (pureHtmlState.isBusy) IosGreen else borderCol.copy(alpha = 0.65f),
                                shape = RoundedCornerShape(50)
                            )
                            .padding(start = 12.dp, end = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Code,
                            contentDescription = "Quét HTML tự động",
                            tint = IosGreen,
                            modifier = Modifier.size(16.dp)
                        )
                        Box(
                            modifier = Modifier.weight(1f),
                            contentAlignment = Alignment.CenterStart
                        ) {
                            if (quickUrlInput.isEmpty()) {
                                Text(
                                    text = "Dán link truyện để tự quét HTML…",
                                    fontSize = 11.5.sp,
                                    color = secondaryInk.copy(alpha = 0.72f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            BasicTextField(
                                value = quickUrlInput,
                                onValueChange = { incoming ->
                                    val prevLen = quickUrlInput.length
                                    quickUrlInput = incoming
                                    val trimmed = incoming.trim()
                                    val looksLikePastedUrl = (trimmed.length - prevLen) >= 12 &&
                                        (trimmed.startsWith("http://", ignoreCase = true) ||
                                            trimmed.startsWith("https://", ignoreCase = true)) &&
                                        !trimmed.contains(' ')
                                    if (looksLikePastedUrl && !pureHtmlState.isBusy) {
                                        startAutoHtmlScanFromLink(trimmed)
                                    }
                                },
                                singleLine = true,
                                textStyle = TextStyle(
                                    fontSize = 12.sp,
                                    color = primaryInk,
                                    fontWeight = FontWeight.Medium
                                ),
                                cursorBrush = SolidColor(IosGreen),
                                keyboardOptions = KeyboardOptions(
                                    keyboardType = KeyboardType.Uri,
                                    imeAction = ImeAction.Go
                                ),
                                keyboardActions = KeyboardActions(
                                    onGo = {
                                        startAutoHtmlScanFromLink(quickUrlInput)
                                    }
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("wde_quick_url_input")
                            )
                        }
                        // Nút Dán nhanh từ bộ nhớ tạm & tự quét HTML ngay
                        Box(
                            modifier = Modifier
                                .size(30.dp)
                                .clip(CircleShape)
                                .background(paperBg)
                                .border(1.dp, borderCol.copy(alpha = 0.5f), CircleShape)
                                .clickable {
                                    val pasted = readClipboardLink()
                                    if (pasted.isNotBlank()) {
                                        startAutoHtmlScanFromLink(pasted)
                                    } else {
                                        Toast.makeText(
                                            context,
                                            "Bộ nhớ tạm chưa có link truyện.",
                                            Toast.LENGTH_SHORT
                                        ).show()
                                    }
                                }
                                .testTag("wde_quick_paste_button"),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.ContentPaste,
                                contentDescription = "Dán link và quét HTML",
                                tint = primaryInk,
                                modifier = Modifier.size(14.dp)
                            )
                        }
                        NeoBrutalistPressBox(
                            onClick = {
                                val target = quickUrlInput.trim().ifBlank { readClipboardLink() }
                                startAutoHtmlScanFromLink(target)
                            },
                            isPill = true,
                            shadowOffset = 1.5.dp,
                            pressDepth = 1.5.dp,
                            borderWidth = 1.2.dp,
                            containerColor = IosGreen,
                            borderColor = borderCol,
                            shadowColor = shadowCol,
                            modifier = Modifier
                                .height(32.dp)
                                .testTag("wde_quick_go_button")
                        ) {
                            Text(
                                text = "Quét",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = Color.White,
                                modifier = Modifier.padding(horizontal = 12.dp)
                            )
                        }
                    }

                    // Tiến trình Quét HTML tự động (hiển thị trực tiếp từ lúc bắt đầu đến khi đóng gói xong)
                    if (pureHtmlState.phase != WdePureHtmlPhase.IDLE) {
                        WdePureHtmlProgressCard(
                            state = pureHtmlState,
                            onCancel = { WdePureHtmlJsoupScraper.cancelScraping() },
                            onRetry = {
                                if (pureHtmlState.tocUrl.isNotBlank()) {
                                    startAutoHtmlScanFromLink(pureHtmlState.tocUrl)
                                }
                            },
                            onOpenBook = { bookId ->
                                WdePureHtmlJsoupScraper.resetStatus()
                                onOpenScrapedBook(bookId)
                            },
                            onDismiss = { WdePureHtmlJsoupScraper.resetStatus() }
                        )
                    }

                    // Thanh các Tab đang mở kiểu Chrome (giữ nguyên trang sách đang đọc dở ở từng tab riêng)
                    if (wdeState.tabs.isNotEmpty()) {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Tab,
                                        contentDescription = null,
                                        tint = IosBlue,
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Text(
                                        text = "Tab đang mở (${wdeState.tabs.size})",
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = primaryInk
                                    )
                                }
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    if (wdeState.tabs.size > 5) {
                                        Box(
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(50))
                                                .background(IosRed.copy(alpha = 0.14f))
                                                .border(1.dp, IosRed.copy(alpha = 0.55f), RoundedCornerShape(50))
                                                .padding(horizontal = 7.dp, vertical = 3.dp)
                                                .testTag("wde_hub_too_many_tabs_badge")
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
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(50))
                                            .background(IosBlue.copy(alpha = 0.14f))
                                            .border(1.dp, IosBlue.copy(alpha = 0.55f), RoundedCornerShape(50))
                                            .clickable(onClick = onCreateNewTabAndOpen)
                                            .padding(horizontal = 9.dp, vertical = 4.dp)
                                            .testTag("wde_hub_new_tab_button")
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(3.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.Add,
                                                contentDescription = "Mở tab mới",
                                                tint = IosBlue,
                                                modifier = Modifier.size(12.dp)
                                            )
                                            Text(
                                                text = "Tab mới",
                                                fontSize = 10.sp,
                                                fontWeight = FontWeight.ExtraBold,
                                                color = IosBlue,
                                                maxLines = 1,
                                                softWrap = false
                                            )
                                        }
                                    }
                                }
                            }

                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                wdeState.tabs.forEach { tab ->
                                    val isCurrent = tab.id == wdeState.activeTabId
                                    Row(
                                        modifier = Modifier
                                            .widthIn(max = 172.dp)
                                            .clip(RoundedCornerShape(12.dp))
                                            .background(if (isCurrent) IosBlue.copy(alpha = 0.14f) else trayBg)
                                            .border(
                                                width = if (isCurrent) 1.3.dp else 1.dp,
                                                color = if (isCurrent) IosBlue else borderCol.copy(alpha = 0.45f),
                                                shape = RoundedCornerShape(12.dp)
                                            )
                                            .clickable { onSwitchTabAndOpen(tab.id) }
                                            .padding(start = 9.dp, end = 6.dp, top = 5.dp, bottom = 5.dp)
                                            .testTag("wde_hub_tab_${tab.id}"),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                                    ) {
                                        Text(
                                            text = tab.title.ifBlank { "Tab mới" },
                                            fontSize = 10.5.sp,
                                            fontWeight = if (isCurrent) FontWeight.ExtraBold else FontWeight.SemiBold,
                                            color = if (isCurrent) IosBlue else primaryInk,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f, fill = false)
                                        )
                                        if (wdeState.tabs.size > 1) {
                                            Box(
                                                modifier = Modifier
                                                    .size(18.dp)
                                                    .clip(CircleShape)
                                                    .clickable { onCloseTab(tab.id) }
                                                    .testTag("wde_hub_close_tab_${tab.id}"),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Rounded.Close,
                                                    contentDescription = "Đóng tab",
                                                    tint = secondaryInk,
                                                    modifier = Modifier.size(11.dp)
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // Quick site shortcut pills (mỗi web mở ở 1 tab riêng kiểu Chrome)
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        QUICK_NOVEL_SITES.forEach { site ->
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(50))
                                    .background(trayBg)
                                    .border(1.dp, borderCol.copy(alpha = 0.45f), RoundedCornerShape(50))
                                    .clickable { onOpenUrlInBrowser(site.url) }
                                    .padding(horizontal = 10.dp, vertical = 6.dp)
                            ) {
                                Text(
                                    text = site.label,
                                    fontSize = 10.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = primaryInk,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }
            }

            // Mục "Gần đây" của chế độ quét HTML
            WdeHtmlRecentSection(onBookSaved = onPureHtmlBookImported, onOpenBook = onOpenScrapedBook)

            // Recent Scraped EPUBs Section
            if (wdeState.recentBooks.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Truyện đã quét gần đây (${wdeState.recentBooks.size})",
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = primaryInk
                    )
                    wdeState.recentBooks.forEach { rec ->
                        WdeRecentBookRow(
                            record = rec,
                            onReadClick = { onOpenScrapedBook(rec.bookId) },
                            onSaveClick = { onSaveRecentBook(rec) },
                            onDeleteClick = { onDeleteRecentBook(rec) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun WdePendingCheckpointBannerCard(
    checkpoint: WdeScanCheckpoint,
    onResumeScan: () -> Unit,
    onSaveNow: () -> Unit,
    onDiscardCheckpoint: () -> Unit
) {
    val paperBg = neoPaperSurfaceColor()
    val borderCol = neoInkBorderColor()
    val shadowCol = neoHardShadowColor()
    val primaryInk = MaterialTheme.colorScheme.onSurface
    val secondaryInk = MaterialTheme.colorScheme.onSurfaceVariant
    val unitLabel = checkpoint.config.unit.label

    Box(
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
            .border(1.5.dp, IosOrange, RoundedCornerShape(16.dp))
            .padding(12.dp)
            .testTag("wde_checkpoint_banner_card")
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(30.dp)
                        .clip(CircleShape)
                        .background(IosOrange.copy(alpha = 0.2f))
                        .border(1.2.dp, borderCol, CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.History,
                        contentDescription = null,
                        tint = NeoInkLight,
                        modifier = Modifier.size(16.dp)
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Điểm dừng chưa lưu (${checkpoint.chapterCount} $unitLabel)",
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = primaryInk,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = checkpoint.bookTitle.ifBlank { checkpoint.resumeUrl },
                        fontSize = 11.sp,
                        color = secondaryInk,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .clip(CircleShape)
                        .clickable(onClick = onDiscardCheckpoint)
                        .testTag("wde_checkpoint_banner_discard_button"),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.DeleteOutline,
                        contentDescription = "Xóa bản tạm",
                        tint = secondaryInk,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
            if (checkpoint.autoTocEntries.isNotEmpty()) {
                var tocExpanded by remember(checkpoint.savedAtMillis) { mutableStateOf(false) }
                val visibleToc = remember(checkpoint.autoTocEntries, tocExpanded) {
                    if (tocExpanded) checkpoint.autoTocEntries.take(20) else checkpoint.autoTocEntries.take(3)
                }
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(neoSecondaryPaperColor())
                        .border(1.dp, borderCol.copy(alpha = 0.45f), RoundedCornerShape(12.dp))
                        .padding(horizontal = 10.dp, vertical = 8.dp)
                        .testTag("wde_checkpoint_banner_toc_box"),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { tocExpanded = !tocExpanded },
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.FormatListBulleted,
                            contentDescription = "Mục lục bản tạm",
                            tint = IosBlue,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = "Mục lục tự động (${checkpoint.autoTocEntries.size} mục)",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = primaryInk,
                            modifier = Modifier.weight(1f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (checkpoint.autoTocEntries.size > 3) {
                            Text(
                                text = if (tocExpanded) "Thu gọn" else "Xem thêm",
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                color = IosBlue
                            )
                        }
                    }
                    visibleToc.forEach { entry ->
                        val dotCol = when (entry.kind) {
                            "part" -> IosOrange
                            "heading" -> IosGreen
                            else -> IosBlue
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(5.dp)
                                    .clip(CircleShape)
                                    .background(dotCol)
                            )
                            Text(
                                text = entry.title,
                                fontSize = 10.5.sp,
                                fontWeight = if (entry.kind == "part") FontWeight.ExtraBold else FontWeight.Medium,
                                color = primaryInk,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                NeoBrutalistPressBox(
                    onClick = onResumeScan,
                    isPill = true,
                    shadowOffset = 2.dp,
                    pressDepth = 1.5.dp,
                    borderWidth = 1.3.dp,
                    containerColor = IosBlue,
                    borderColor = borderCol,
                    shadowColor = shadowCol,
                    modifier = Modifier
                        .weight(1f)
                        .height(38.dp)
                        .testTag("wde_checkpoint_banner_resume_button")
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.PlayArrow,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(15.dp)
                        )
                        Text(
                            text = "Quét tiếp",
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = Color.White
                        )
                    }
                }
                NeoBrutalistPressBox(
                    onClick = onSaveNow,
                    isPill = true,
                    shadowOffset = 2.dp,
                    pressDepth = 1.5.dp,
                    borderWidth = 1.3.dp,
                    containerColor = IosGreen,
                    borderColor = borderCol,
                    shadowColor = shadowCol,
                    modifier = Modifier
                        .weight(1f)
                        .height(38.dp)
                        .testTag("wde_checkpoint_banner_save_button")
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Save,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = "Lưu luôn",
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = Color.White
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun WdeActiveSessionCard(
    state: WdeSessionState,
    onOpenBrowser: () -> Unit,
    onStopAndSave: () -> Unit,
    onCancelAndExit: () -> Unit,
    onOpenBook: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val borderCol = neoInkBorderColor()
    val shadowCol = neoHardShadowColor()
    val paperBg = neoPaperSurfaceColor()
    val primaryInk = MaterialTheme.colorScheme.onSurface
    val secondaryInk = MaterialTheme.colorScheme.onSurfaceVariant

    val accentColor = when (state.phase) {
        WdeScrapePhase.RUNNING -> IosBlue
        WdeScrapePhase.PAUSED_OBSTACLE -> IosOrange
        WdeScrapePhase.READY_TO_SAVE -> IosGreen
        WdeScrapePhase.BUILDING_EPUB -> IosBlue
        WdeScrapePhase.COMPLETED -> IosGreen
        WdeScrapePhase.ERROR -> IosRed
        WdeScrapePhase.IDLE -> IosBlue
    }

    Box(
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
            .border(1.5.dp, accentColor, RoundedCornerShape(16.dp))
            .padding(12.dp)
            .testTag("wde_active_session_card")
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                when (state.phase) {
                    WdeScrapePhase.RUNNING, WdeScrapePhase.BUILDING_EPUB -> {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.2.dp,
                            color = accentColor
                        )
                    }

                    WdeScrapePhase.PAUSED_OBSTACLE -> {
                        Icon(
                            imageVector = Icons.Rounded.WarningAmber,
                            contentDescription = null,
                            tint = accentColor,
                            modifier = Modifier.size(20.dp)
                        )
                    }

                    WdeScrapePhase.READY_TO_SAVE, WdeScrapePhase.COMPLETED -> {
                        Icon(
                            imageVector = Icons.Rounded.CheckCircle,
                            contentDescription = null,
                            tint = accentColor,
                            modifier = Modifier.size(20.dp)
                        )
                    }

                    else -> {
                        Icon(
                            imageVector = Icons.Rounded.AutoAwesome,
                            contentDescription = null,
                            tint = accentColor,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }

                Column(modifier = Modifier.weight(1f)) {
                    val countdownBadge = if (state.phase == WdeScrapePhase.RUNNING && state.remainingBackgroundSeconds >= 0L) {
                        val mins = state.remainingBackgroundSeconds / 60L
                        val secs = state.remainingBackgroundSeconds % 60L
                        String.format(Locale.US, " • Còn %dp %02ds", mins, secs)
                    } else {
                        ""
                    }
                    val heading = when (state.phase) {
                        WdeScrapePhase.RUNNING -> if (state.collectTotalTarget > 0) {
                            "Đang gom (${state.scrapedChapterCount}/${state.collectTotalTarget} chương)$countdownBadge"
                        } else {
                            val turboTag = if (state.turboModeEnabled) "⚡ " else ""
                            "${turboTag}Đang quét (${state.scrapedChapterCount} ${state.scanUnit.label})$countdownBadge"
                        }
                        WdeScrapePhase.PAUSED_OBSTACLE -> "Tạm dừng — Cần xử lý thủ công"
                        WdeScrapePhase.READY_TO_SAVE -> "Đã gom xong (${state.scrapedChapterCount} chương)"
                        WdeScrapePhase.BUILDING_EPUB -> "Đang đóng gói EPUB…"
                        WdeScrapePhase.COMPLETED -> "Lưu xong: ${state.completedBookTitle.orEmpty()}"
                        WdeScrapePhase.ERROR -> "Lỗi quét truyện"
                        WdeScrapePhase.IDLE -> ""
                    }
                    Text(
                        text = heading,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = primaryInk,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    val detail = when (state.phase) {
                        WdeScrapePhase.PAUSED_OBSTACLE -> state.obstacleReason ?: state.statusMessage
                        WdeScrapePhase.ERROR -> state.errorMessage ?: "Đã xảy ra lỗi."
                        else -> state.statusMessage.ifBlank { state.bookTitle }
                    }
                    Text(
                        text = detail,
                        fontSize = 11.sp,
                        lineHeight = 14.sp,
                        color = secondaryInk,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                if (state.phase == WdeScrapePhase.COMPLETED ||
                    state.phase == WdeScrapePhase.ERROR ||
                    state.phase == WdeScrapePhase.PAUSED_OBSTACLE
                ) {
                    Box(
                        modifier = Modifier
                            .size(28.dp)
                            .clip(CircleShape)
                            .clickable {
                                if (state.phase == WdeScrapePhase.PAUSED_OBSTACLE) {
                                    onCancelAndExit()
                                } else {
                                    onDismiss()
                                }
                            }
                            .testTag("wde_card_close_button"),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = if (state.phase == WdeScrapePhase.PAUSED_OBSTACLE) "Thoát chế độ quét" else "Đóng thông báo",
                            tint = secondaryInk,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                when (state.phase) {
                    WdeScrapePhase.RUNNING -> {
                        NeoBrutalistPressBox(
                            onClick = onOpenBrowser,
                            isPill = true,
                            shadowOffset = 2.dp,
                            pressDepth = 1.5.dp,
                            borderWidth = 1.2.dp,
                            containerColor = IosBlue,
                            borderColor = borderCol,
                            shadowColor = shadowCol,
                            modifier = Modifier
                                .weight(1f)
                                .height(38.dp)
                        ) {
                            Text(
                                text = "Xem trình duyệt",
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color.White,
                                maxLines = 1
                            )
                        }
                        NeoBrutalistPressBox(
                            onClick = {
                                if (state.scrapedChapterCount > 0) onStopAndSave() else onCancelAndExit()
                            },
                            isPill = true,
                            shadowOffset = 2.dp,
                            pressDepth = 1.5.dp,
                            borderWidth = 1.2.dp,
                            containerColor = IosRed,
                            borderColor = borderCol,
                            shadowColor = shadowCol,
                            modifier = Modifier
                                .weight(1f)
                                .height(38.dp)
                                .testTag("wde_card_running_stop_finish")
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Stop,
                                    contentDescription = null,
                                    tint = Color.White,
                                    modifier = Modifier.size(14.dp)
                                )
                                Text(
                                    text = if (state.scrapedChapterCount > 0) "Dừng & Hoàn thành" else "Thoát quét",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }

                    WdeScrapePhase.PAUSED_OBSTACLE -> {
                        NeoBrutalistPressBox(
                            onClick = onOpenBrowser,
                            isPill = true,
                            shadowOffset = 2.dp,
                            pressDepth = 1.5.dp,
                            borderWidth = 1.3.dp,
                            containerColor = IosOrange,
                            borderColor = borderCol,
                            shadowColor = shadowCol,
                            modifier = Modifier
                                .weight(1f)
                                .height(40.dp)
                                .testTag("wde_card_obstacle_continue")
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.PlayArrow,
                                    contentDescription = null,
                                    tint = NeoInkLight,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = "Tiếp tục",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = NeoInkLight,
                                    maxLines = 1
                                )
                            }
                        }
                        NeoBrutalistPressBox(
                            onClick = {
                                if (state.scrapedChapterCount > 0) onStopAndSave() else onCancelAndExit()
                            },
                            isPill = true,
                            shadowOffset = 2.dp,
                            pressDepth = 1.5.dp,
                            borderWidth = 1.2.dp,
                            containerColor = IosRed,
                            borderColor = borderCol,
                            shadowColor = shadowCol,
                            modifier = Modifier
                                .weight(1f)
                                .height(40.dp)
                                .testTag("wde_card_obstacle_stop_finish")
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    imageVector = if (state.scrapedChapterCount > 0) Icons.Rounded.Stop else Icons.Rounded.Close,
                                    contentDescription = null,
                                    tint = Color.White,
                                    modifier = Modifier.size(14.dp)
                                )
                                Text(
                                    text = if (state.scrapedChapterCount > 0) {
                                        "Hoàn thành (${state.scrapedChapterCount})"
                                    } else {
                                        "Thoát quét"
                                    },
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = Color.White,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }

                    WdeScrapePhase.READY_TO_SAVE -> {
                        NeoBrutalistPressBox(
                            onClick = onOpenBrowser,
                            isPill = true,
                            shadowOffset = 2.dp,
                            pressDepth = 1.5.dp,
                            borderWidth = 1.3.dp,
                            containerColor = IosGreen,
                            borderColor = borderCol,
                            shadowColor = shadowCol,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(40.dp)
                                .testTag("wde_ready_to_save_open_dialog_button")
                        ) {
                            Text(
                                text = "Đặt tên, chọn bìa & Lưu (${state.scrapedChapterCount} chương)",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = Color.White,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    WdeScrapePhase.COMPLETED -> {
                        val bookId = state.completedBookId
                        if (!bookId.isNullOrBlank()) {
                            NeoBrutalistPressBox(
                                onClick = { onOpenBook(bookId) },
                                isPill = true,
                                shadowOffset = 2.dp,
                                pressDepth = 1.5.dp,
                                borderWidth = 1.3.dp,
                                containerColor = IosGreen,
                                borderColor = borderCol,
                                shadowColor = shadowCol,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(40.dp)
                                    .testTag("wde_completed_open_book_button")
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.AutoStories,
                                        contentDescription = null,
                                        tint = Color.White,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Text(
                                        text = "Mở đọc ngay (${state.completedChapterCount} chương)",
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = Color.White
                                    )
                                }
                            }
                        }
                    }

                    else -> Unit
                }
            }
        }
    }
}

@Composable
private fun WdeCompactGuideRow(badge: String, text: String) {
    val borderCol = neoInkBorderColor()
    val trayBg = neoSecondaryPaperColor()
    val secondaryInk = MaterialTheme.colorScheme.onSurfaceVariant

    Row(
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Box(
            modifier = Modifier
                .size(19.dp)
                .clip(CircleShape)
                .background(trayBg)
                .border(1.dp, borderCol.copy(alpha = 0.6f), CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = badge,
                fontSize = 10.sp,
                fontWeight = FontWeight.ExtraBold,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
        Text(
            text = text,
            fontSize = 11.sp,
            lineHeight = 14.5.sp,
            color = secondaryInk,
            modifier = Modifier.weight(1f)
        )
    }
}

@Composable
private fun WdeRecentBookRow(
    record: WdeRecentBookRecord,
    onReadClick: () -> Unit,
    onSaveClick: () -> Unit,
    onDeleteClick: () -> Unit
) {
    val paperBg = neoPaperSurfaceColor()
    val borderCol = neoInkBorderColor()
    val shadowCol = neoHardShadowColor()
    val primaryInk = MaterialTheme.colorScheme.onSurface
    val secondaryInk = MaterialTheme.colorScheme.onSurfaceVariant

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(paperBg)
            .border(1.2.dp, borderCol.copy(alpha = 0.7f), RoundedCornerShape(14.dp))
            .clickable(onClick = onReadClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(9.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(IosGreen.copy(alpha = 0.14f))
                    .border(1.dp, borderCol.copy(alpha = 0.5f), CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.AutoStories,
                    contentDescription = null,
                    tint = IosGreen,
                    modifier = Modifier.size(16.dp)
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = record.title,
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.Bold,
                    color = primaryInk,
                    maxLines = 2,
                    softWrap = true,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${record.chapterCount} chương • ${record.sourceHost}",
                    fontSize = 10.5.sp,
                    color = secondaryInk,
                    maxLines = 1,
                    softWrap = true,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            NeoBrutalistPressBox(
                onClick = onReadClick,
                isPill = true,
                shadowOffset = 1.5.dp,
                pressDepth = 1.5.dp,
                borderWidth = 1.2.dp,
                containerColor = IosBlue,
                borderColor = borderCol,
                shadowColor = shadowCol,
                modifier = Modifier
                    .weight(1f)
                    .height(34.dp)
                    .testTag("wde_recent_read_${record.bookId}")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.AutoStories,
                        contentDescription = "Đọc truyện",
                        tint = Color.White,
                        modifier = Modifier.size(13.dp)
                    )
                    Text(
                        text = "Đọc",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = Color.White,
                        maxLines = 1,
                        softWrap = true,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                }
            }

            NeoBrutalistPressBox(
                onClick = onSaveClick,
                isPill = true,
                shadowOffset = 1.5.dp,
                pressDepth = 1.5.dp,
                borderWidth = 1.2.dp,
                containerColor = IosGreen,
                borderColor = borderCol,
                shadowColor = shadowCol,
                modifier = Modifier
                    .weight(1f)
                    .height(34.dp)
                    .testTag("wde_recent_save_${record.bookId}")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Save,
                        contentDescription = "Lưu tệp EPUB",
                        tint = Color.White,
                        modifier = Modifier.size(13.dp)
                    )
                    Text(
                        text = "Lưu",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = Color.White,
                        maxLines = 1,
                        softWrap = true,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                }
            }

            NeoBrutalistPressBox(
                onClick = onDeleteClick,
                isPill = true,
                shadowOffset = 1.5.dp,
                pressDepth = 1.5.dp,
                borderWidth = 1.2.dp,
                containerColor = IosRed,
                borderColor = borderCol,
                shadowColor = shadowCol,
                modifier = Modifier
                    .weight(1f)
                    .height(34.dp)
                    .testTag("wde_recent_delete_${record.bookId}")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.DeleteOutline,
                        contentDescription = "Xoá bản tạm",
                        tint = Color.White,
                        modifier = Modifier.size(14.dp)
                    )
                    Text(
                        text = "Xoá",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.ExtraBold,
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

@Composable
private fun WdePureHtmlProgressCard(
    state: WdePureHtmlScrapeState,
    onCancel: () -> Unit,
    onRetry: () -> Unit,
    onOpenBook: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val paperBg = neoPaperSurfaceColor()
    val trayBg = neoSecondaryPaperColor()
    val borderCol = neoInkBorderColor()
    val shadowCol = neoHardShadowColor()
    val primaryInk = MaterialTheme.colorScheme.onSurface
    val secondaryInk = MaterialTheme.colorScheme.onSurfaceVariant

    val accent = when (state.phase) {
        WdePureHtmlPhase.COMPLETED -> IosGreen
        WdePureHtmlPhase.ERROR -> IosRed
        WdePureHtmlPhase.CANCELLED -> IosOrange
        else -> IosGreen
    }

    val headerTitle = when (state.phase) {
        WdePureHtmlPhase.INSPECTING_TOC -> "Đang phân tích mục lục HTML…"
        WdePureHtmlPhase.DOWNLOADING -> state.bookTitle.ifBlank { "Đang quét truyện HTML…" }
        WdePureHtmlPhase.PACKAGING -> "Đang đóng gói EPUB…"
        WdePureHtmlPhase.COMPLETED -> "Quét HTML hoàn tất!"
        WdePureHtmlPhase.CANCELLED -> "Đã dừng quét HTML"
        WdePureHtmlPhase.ERROR -> "Không thể quét HTML"
        WdePureHtmlPhase.IDLE -> ""
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(trayBg)
            .border(1.3.dp, accent.copy(alpha = 0.75f), RoundedCornerShape(14.dp))
            .padding(12.dp)
            .testTag("wde_hub_pure_html_progress_card")
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                when (state.phase) {
                    WdePureHtmlPhase.INSPECTING_TOC,
                    WdePureHtmlPhase.DOWNLOADING,
                    WdePureHtmlPhase.PACKAGING -> {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = accent
                        )
                    }
                    WdePureHtmlPhase.COMPLETED -> {
                        Icon(
                            imageVector = Icons.Rounded.CheckCircle,
                            contentDescription = null,
                            tint = IosGreen,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    WdePureHtmlPhase.ERROR -> {
                        Icon(
                            imageVector = Icons.Rounded.ErrorOutline,
                            contentDescription = null,
                            tint = IosRed,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    else -> {
                        Icon(
                            imageVector = Icons.Rounded.WarningAmber,
                            contentDescription = null,
                            tint = IosOrange,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = headerTitle,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = primaryInk,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    val subtitle = when (state.phase) {
                        WdePureHtmlPhase.DOWNLOADING -> {
                            val countText = if (state.totalToDownload > 0) {
                                "${state.currentDownloadedCount}/${state.totalToDownload} chương (${state.progressPercent}%)"
                            } else {
                                "Đã tải ${state.currentDownloadedCount} chương"
                            }
                            if (state.currentChapterTitle.isNotBlank()) {
                                "$countText • ${state.currentChapterTitle}"
                            } else {
                                countText
                            }
                        }
                        WdePureHtmlPhase.COMPLETED -> {
                            "${state.bookTitle} • ${state.statusMessage}"
                        }
                        WdePureHtmlPhase.ERROR -> state.errorMessage.orEmpty()
                        else -> state.statusMessage
                    }
                    if (subtitle.isNotBlank()) {
                        Text(
                            text = subtitle,
                            fontSize = 10.5.sp,
                            lineHeight = 14.sp,
                            color = if (state.phase == WdePureHtmlPhase.ERROR) IosRed else secondaryInk,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                if (!state.isBusy) {
                    Box(
                        modifier = Modifier
                            .size(26.dp)
                            .clip(CircleShape)
                            .clickable(onClick = onDismiss)
                            .testTag("wde_hub_pure_html_dismiss_button"),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Đóng thông báo",
                            tint = secondaryInk,
                            modifier = Modifier.size(14.dp)
                        )
                    }
                }
            }

            // Thanh tiến trình trực quan khi đang phân tích / tải / đóng gói
            if (state.isBusy) {
                if (state.phase == WdePureHtmlPhase.DOWNLOADING && state.totalToDownload > 0) {
                    LinearProgressIndicator(
                        progress = { state.progressFraction },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(RoundedCornerShape(50)),
                        color = IosGreen,
                        trackColor = paperBg
                    )
                } else if (state.phase == WdePureHtmlPhase.PACKAGING) {
                    LinearProgressIndicator(
                        progress = { 0.96f },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(RoundedCornerShape(50)),
                        color = IosGreen,
                        trackColor = paperBg
                    )
                } else {
                    LinearProgressIndicator(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(RoundedCornerShape(50)),
                        color = IosGreen,
                        trackColor = paperBg
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = if (state.phase == WdePureHtmlPhase.DOWNLOADING) {
                            "Thành công: ${state.succeededCount} • Bỏ qua: ${state.skippedCount}"
                        } else {
                            state.statusMessage
                        },
                        fontSize = 10.sp,
                        color = secondaryInk,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    NeoBrutalistPressBox(
                        onClick = onCancel,
                        isPill = true,
                        shadowOffset = 1.5.dp,
                        pressDepth = 1.5.dp,
                        borderWidth = 1.1.dp,
                        containerColor = IosRed,
                        borderColor = borderCol,
                        shadowColor = shadowCol,
                        modifier = Modifier
                            .height(28.dp)
                            .testTag("wde_hub_pure_html_cancel_button")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Stop,
                                contentDescription = "Hủy quét",
                                tint = Color.White,
                                modifier = Modifier.size(12.dp)
                            )
                            Text(
                                text = "Hủy quét",
                                fontSize = 10.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = Color.White
                            )
                        }
                    }
                }
            }

            // Nút hành động khi hoàn tất hoặc lỗi
            if (state.phase == WdePureHtmlPhase.COMPLETED && !state.savedBookId.isNullOrBlank()) {
                NeoBrutalistPressBox(
                    onClick = { onOpenBook(state.savedBookId) },
                    isPill = true,
                    shadowOffset = 2.dp,
                    pressDepth = 1.5.dp,
                    borderWidth = 1.2.dp,
                    containerColor = IosGreen,
                    borderColor = borderCol,
                    shadowColor = shadowCol,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(36.dp)
                        .testTag("wde_hub_pure_html_open_book_button")
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.AutoStories,
                            contentDescription = "Mở đọc ngay",
                            tint = Color.White,
                            modifier = Modifier.size(15.dp)
                        )
                        Text(
                            text = "Mở đọc ngay",
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = Color.White
                        )
                    }
                }
            } else if ((state.phase == WdePureHtmlPhase.ERROR || state.phase == WdePureHtmlPhase.CANCELLED) &&
                state.tocUrl.isNotBlank()
            ) {
                NeoBrutalistPressBox(
                    onClick = onRetry,
                    isPill = true,
                    shadowOffset = 1.5.dp,
                    pressDepth = 1.5.dp,
                    borderWidth = 1.2.dp,
                    containerColor = paperBg,
                    borderColor = borderCol,
                    shadowColor = shadowCol,
                    modifier = Modifier
                        .height(32.dp)
                        .testTag("wde_hub_pure_html_retry_button")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = "Quét lại",
                            tint = primaryInk,
                            modifier = Modifier.size(13.dp)
                        )
                        Text(
                            text = "Quét lại",
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = primaryInk
                        )
                    }
                }
            }
        }
    }
}
