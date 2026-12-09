package com.example.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBackIosNew
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.AutoStories
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.FormatListBulleted
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.LibraryAdd
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.SwipeLeft
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.VerticalAlignBottom
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import com.example.ui.components.LiquidDropletSelectionContainer
import com.example.ui.components.LiquidDropletSlider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.LibraryBook
import com.example.ui.components.LibraryBookCoverThumbnail
import com.example.ui.components.NeoBrutalistPressBox
import com.example.ui.components.neoHardOffsetShadow
import com.example.ui.components.neoHardShadowColor
import com.example.ui.components.neoInkBorderColor
import com.example.ui.components.neoPaperSurfaceColor
import com.example.ui.components.neoSecondaryPaperColor
import com.example.ui.components.rememberTwoTapDeleteArmed
import com.example.ui.theme.IosBlue
import com.example.ui.theme.IosGreen
import com.example.ui.theme.IosOrange
import com.example.ui.theme.IosRed
import com.example.ui.theme.NeoInkLight
import com.example.wde.WdeAppendTarget
import com.example.wde.WdeCollectRangeConfig
import com.example.wde.WdeCollectRangeMode
import com.example.wde.WdeCustomNextTarget
import com.example.wde.WdeDetectedPageType
import com.example.wde.WdeDetectedStory
import com.example.wde.WdeLivePageTurnMode
import com.example.wde.WdeLiveReaderEngine
import com.example.wde.WdePageTurnMode
import com.example.wde.WdeScanCheckpoint
import com.example.wde.WdeScanConfig
import com.example.wde.WdeScanEngineMode
import com.example.wde.WdeScanUnit
import java.util.Locale
import kotlin.math.roundToInt

private val WDE_QUICK_SCAN_COUNTS = listOf(10, 30, 50, 100)
private val WDE_QUICK_NEXT_N_COUNTS = listOf(20, 50, 100, 200)
private val WDE_QUICK_TIMER_MINUTES = listOf(15, 30, 60, 120, 0)

/**
 * Hộp thoại cấu hình quét nổi khối hợp nhất cho nút "Quét" (tạo sách mới) trên thanh công cụ WDE (PHẦN 7):
 * - 2 thẻ chọn chế độ ở trên cùng:
 *   + Chế độ 1: Quét theo trang nguồn (Mục lục siêu tốc) — dò DOM/Mục lục, chọn phạm vi & tải HTML bằng Cookie WebView
 *   + Chế độ 2: Quét lật trang trực tiếp (WebView) — chọn kiểu lật trang, giới hạn chương/trang, tốc độ & Quét siêu tốc
 * - Dùng chung Hẹn giờ chạy ẩn (phút), nút "Quét tại chỗ" & "Chạy ẩn", lưu Checkpoint & luồng Lưu EPUB (PHẦN 4 + PHẦN 1).
 */
@Composable
fun WdeScanConfigDialog(
    initialBookTitle: String,
    detectedStory: WdeDetectedStory?,
    isInspectingSourcePage: Boolean,
    savedNextTarget: WdeCustomNextTarget? = null,
    initialMaxBackgroundMinutes: Int = 30,
    currentWebUrl: String = "",
    initialSelectPureHtml: Boolean = false,
    onStartPickNextButton: (() -> Unit)? = null,
    onClearSavedNextTarget: (() -> Unit)? = null,
    onPureHtmlBookImported: (String) -> Unit = {},
    onOpenBookById: (String) -> Unit = {},
    onDismiss: () -> Unit,
    onStartScan: (config: WdeScanConfig, bookTitle: String) -> Unit
) {
    WdeSpringRaisedDialogFrame(
        onDismissRequest = onDismiss,
        testTag = "wde_scan_config_dialog"
    ) {
        WdeScanConfigPanelContent(
            initialBookTitle = initialBookTitle,
            detectedStory = detectedStory,
            appendTargetBook = null,
            savedNextTarget = savedNextTarget,
            initialMaxBackgroundMinutes = initialMaxBackgroundMinutes,
            currentWebUrl = currentWebUrl,
            initialSelectPureHtml = initialSelectPureHtml,
            onStartPickNextButton = onStartPickNextButton,
            onClearSavedNextTarget = onClearSavedNextTarget,
            onPureHtmlBookImported = onPureHtmlBookImported,
            onOpenBookById = onOpenBookById,
            onBackToBookPicker = null,
            onDismiss = onDismiss,
            onStartScan = onStartScan
        )
    }
}

/**
 * Hộp thoại 2 bước chuyển động lò xo mượt mà cho nút "Quét tiếp" trên thanh công cụ WDE (PHẦN 7):
 * - Bước 1: Chọn sách từ danh sách "Các sách quét từ web gần đây" (PHẦN 1) kèm ảnh bìa, tên sách, số chương hiện có
 * - Bước 2: 3 chế độ quét EPUB (Vuốt ngang / Tìm nút chương / Quét HTML thuần Jsoup) để nối chương mới vào cuối EPUB.
 */
@Composable
fun WdeContinueScanFlowDialog(
    recentWebBooks: List<LibraryBook>,
    otherEpubBooks: List<LibraryBook>,
    detectedStory: WdeDetectedStory?,
    isInspectingSourcePage: Boolean,
    savedNextTarget: WdeCustomNextTarget? = null,
    initialMaxBackgroundMinutes: Int = 30,
    currentWebUrl: String = "",
    onStartPickNextButton: (() -> Unit)? = null,
    onClearSavedNextTarget: (() -> Unit)? = null,
    onPureHtmlBookImported: (String) -> Unit = {},
    onOpenBookById: (String) -> Unit = {},
    onDismiss: () -> Unit,
    onStartAppendScan: (config: WdeScanConfig) -> Unit
) {
    var selectedBook by remember { mutableStateOf<LibraryBook?>(null) }

    WdeSpringRaisedDialogFrame(
        onDismissRequest = onDismiss,
        testTag = "wde_continue_scan_dialog"
    ) {
        AnimatedContent(
            targetState = selectedBook,
            transitionSpec = {
                if (targetState != null) {
                    (slideInHorizontally(
                        animationSpec = spring(
                            dampingRatio = Spring.DampingRatioNoBouncy,
                            stiffness = Spring.StiffnessMediumLow
                        )
                    ) { it / 2 } + fadeIn(tween(180))) togetherWith
                        (slideOutHorizontally(tween(160)) { -it / 3 } + fadeOut(tween(140)))
                } else {
                    (slideInHorizontally(
                        animationSpec = spring(
                            dampingRatio = Spring.DampingRatioNoBouncy,
                            stiffness = Spring.StiffnessMediumLow
                        )
                    ) { -it / 2 } + fadeIn(tween(180))) togetherWith
                        (slideOutHorizontally(tween(160)) { it / 3 } + fadeOut(tween(140)))
                }
            },
            label = "wde_continue_scan_step"
        ) { targetBook ->
            if (targetBook == null) {
                WdeRecentWebBooksPickerStep(
                    recentWebBooks = recentWebBooks,
                    otherEpubBooks = otherEpubBooks,
                    onSelectBook = { book -> selectedBook = book },
                    onDismiss = onDismiss
                )
            } else {
                WdeScanConfigPanelContent(
                    initialBookTitle = targetBook.title,
                    detectedStory = detectedStory,
                    appendTargetBook = targetBook,
                    savedNextTarget = savedNextTarget,
                    initialMaxBackgroundMinutes = initialMaxBackgroundMinutes,
                    currentWebUrl = currentWebUrl,
                    initialSelectPureHtml = false,
                    onStartPickNextButton = onStartPickNextButton,
                    onClearSavedNextTarget = onClearSavedNextTarget,
                    onPureHtmlBookImported = onPureHtmlBookImported,
                    onOpenBookById = onOpenBookById,
                    onBackToBookPicker = { selectedBook = null },
                    onDismiss = onDismiss,
                    onStartScan = { config, _ ->
                        onStartAppendScan(
                            config.copy(
                                appendTarget = WdeAppendTarget(
                                    bookId = targetBook.id,
                                    bookTitle = targetBook.title,
                                    existingChapterCount = targetBook.chapterCount
                                )
                            )
                        )
                    }
                )
            }
        }
    }
}

/**
 * Hộp thoại chọn tệp EPUB đích cho nút "Gom tiếp" bên cạnh "Gom EPUB" trong chế độ Đọc sách (Live Reader OCR).
 */
@Composable
fun WdeLiveReaderAppendBookPickerDialog(
    recentWebBooks: List<LibraryBook>,
    otherEpubBooks: List<LibraryBook>,
    onSelectBook: (LibraryBook) -> Unit,
    onDismiss: () -> Unit
) {
    WdeSpringRaisedDialogFrame(
        onDismissRequest = onDismiss,
        testTag = "wde_live_reader_append_picker_dialog"
    ) {
        WdeRecentWebBooksPickerStep(
            recentWebBooks = recentWebBooks,
            otherEpubBooks = otherEpubBooks,
            headerTitle = "Chọn file EPUB để gom tiếp",
            headerSubtitle = "Chọn sách đã lưu — sau đó bấm Nghe đọc (OCR) để vừa nghe VieNeu vừa lưu tiếp vào sách này",
            onSelectBook = onSelectBook,
            onDismiss = onDismiss
        )
    }
}

/**
 * Hộp thoại nổi khối tự động hiện khi mở lại tab WDE (Web) và phát hiện dữ liệu quét dở
 * trong `wde_scan_checkpoint.json`:
 * - Hiển thị số chương/trang đã thu được, tên sách và đường dẫn đang dừng
 * - 2 nút lựa chọn rõ ràng:
 *   + "Quét tiếp": Nạp lại đúng URL đang dừng và tiếp tục quét nối tiếp
 *   + "Lưu luôn": Mở ngay bảng đặt Tên sách, Tên tác giả, Chọn bìa để đóng gói EPUB & lưu vào Thư viện (PHẦN 1)
 */
@Composable
fun WdeCheckpointRecoveryDialog(
    checkpoint: WdeScanCheckpoint,
    onResumeScan: () -> Unit,
    onSaveNow: () -> Unit,
    onDeferForLater: (() -> Unit)? = null,
    onDiscardCheckpoint: () -> Unit,
    onDismiss: () -> Unit
) {
    val trayBg = neoSecondaryPaperColor()
    val borderCol = neoInkBorderColor()
    val shadowCol = neoHardShadowColor()
    val primaryInk = MaterialTheme.colorScheme.onSurface
    val secondaryInk = MaterialTheme.colorScheme.onSurfaceVariant
    val unitLabel = checkpoint.config.unit.label
    val (discardArmed, triggerDiscardArm) = rememberTwoTapDeleteArmed()

    WdeSpringRaisedDialogFrame(
        onDismissRequest = onDismiss,
        testTag = "wde_checkpoint_recovery_dialog"
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .background(IosOrange.copy(alpha = 0.22f))
                        .border(1.5.dp, borderCol, CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.History,
                        contentDescription = null,
                        tint = NeoInkLight,
                        modifier = Modifier.size(20.dp)
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Phát hiện phiên quét dở",
                        fontSize = 15.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = primaryInk,
                        maxLines = 1
                    )
                    Text(
                        text = "Đã lưu điểm dừng tự động chưa đóng gói",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = secondaryInk,
                        maxLines = 1
                    )
                }
                Box(
                    modifier = Modifier
                        .size(30.dp)
                        .clip(CircleShape)
                        .background(trayBg)
                        .border(1.1.dp, borderCol.copy(alpha = 0.6f), CircleShape)
                        .clickable(onClick = onDismiss)
                        .testTag("wde_checkpoint_close_button"),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Đóng",
                        tint = primaryInk,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }

            HorizontalDivider(thickness = 1.dp, color = borderCol.copy(alpha = 0.2f))

            // Checkpoint Summary Raised Card
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(trayBg)
                    .border(1.4.dp, borderCol, RoundedCornerShape(14.dp))
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = checkpoint.bookTitle.ifBlank { "Truyện Web đang quét" },
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = primaryInk,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(IosGreen)
                            .border(1.2.dp, borderCol, RoundedCornerShape(50))
                            .padding(horizontal = 9.dp, vertical = 3.dp)
                    ) {
                        Text(
                            text = "${checkpoint.chapterCount} $unitLabel",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = Color.White,
                            maxLines = 1
                        )
                    }
                }

                if (checkpoint.lastChapterTitle.isNotBlank()) {
                    Text(
                        text = "Điểm dừng: ${checkpoint.lastChapterTitle}",
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = primaryInk,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (checkpoint.resumeUrl.isNotBlank()) {
                    Text(
                        text = checkpoint.resumeUrl,
                        fontSize = 10.sp,
                        color = secondaryInk,
                        softWrap = true,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (checkpoint.stopReason.isNotBlank()) {
                    Text(
                        text = checkpoint.stopReason,
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = IosBlue,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                // Mục lục tự động đã có sẵn trong bản lưu tạm
                if (checkpoint.autoTocEntries.isNotEmpty()) {
                    var tocExpanded by remember(checkpoint.savedAtMillis) { mutableStateOf(false) }
                    val displayEntries = remember(checkpoint.autoTocEntries, tocExpanded) {
                        if (tocExpanded) checkpoint.autoTocEntries.take(24) else checkpoint.autoTocEntries.take(3)
                    }
                    HorizontalDivider(thickness = 0.8.dp, color = borderCol.copy(alpha = 0.2f))
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("wde_checkpoint_auto_toc_section"),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { tocExpanded = !tocExpanded }
                                .testTag("wde_checkpoint_auto_toc_toggle"),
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
                                text = "Mục lục bản tạm (${checkpoint.autoTocEntries.size} mục)",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = primaryInk,
                                modifier = Modifier.weight(1f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (checkpoint.autoTocEntries.size > 3) {
                                Text(
                                    text = if (tocExpanded) "Thu gọn" else "Xem tất cả",
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = IosBlue
                                )
                            }
                        }
                        displayEntries.forEach { entry ->
                            val dotColor = when (entry.kind) {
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
                                        .background(dotColor)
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
                        if (!tocExpanded && checkpoint.autoTocEntries.size > 3) {
                            Text(
                                text = "+ ${checkpoint.autoTocEntries.size - 3} mục khác đã nhận diện sẵn",
                                fontSize = 9.5.sp,
                                color = secondaryInk,
                                modifier = Modifier.clickable { tocExpanded = true }
                            )
                        }
                    }
                }
            }

            Text(
                text = if (onDeferForLater != null) {
                    "Bạn muốn quét tiếp, lưu ${checkpoint.chapterCount} $unitLabel thành EPUB ngay, hay để sau và thoát WDE?"
                } else {
                    "Bạn muốn nạp lại đúng vị trí dừng để quét nối tiếp, hay đóng gói ${checkpoint.chapterCount} $unitLabel hiện có thành EPUB và lưu vào Thư viện ngay?"
                },
                fontSize = 11.5.sp,
                lineHeight = 16.sp,
                color = secondaryInk
            )

            // Primary action buttons: "Quét tiếp", "Lưu" & optional "Để sau"
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(if (onDeferForLater != null) 7.dp else 10.dp)
            ) {
                NeoBrutalistPressBox(
                    onClick = onResumeScan,
                    isPill = true,
                    shadowOffset = 2.5.dp,
                    pressDepth = 1.8.dp,
                    borderWidth = 1.5.dp,
                    containerColor = IosBlue,
                    borderColor = borderCol,
                    shadowColor = shadowCol,
                    modifier = Modifier
                        .weight(if (onDeferForLater != null) 1.12f else 1f)
                        .height(48.dp)
                        .testTag("wde_checkpoint_resume_button")
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        modifier = Modifier.padding(horizontal = 6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.PlayArrow,
                            contentDescription = "Quét tiếp",
                            tint = Color.White,
                            modifier = Modifier.size(if (onDeferForLater != null) 15.dp else 17.dp)
                        )
                        Text(
                            text = "Quét tiếp",
                            fontSize = if (onDeferForLater != null) 11.5.sp else 13.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = Color.White,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                NeoBrutalistPressBox(
                    onClick = onSaveNow,
                    isPill = true,
                    shadowOffset = 2.5.dp,
                    pressDepth = 1.8.dp,
                    borderWidth = 1.5.dp,
                    containerColor = IosGreen,
                    borderColor = borderCol,
                    shadowColor = shadowCol,
                    modifier = Modifier
                        .weight(if (onDeferForLater != null) 0.84f else 1f)
                        .height(48.dp)
                        .testTag("wde_checkpoint_save_now_button")
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        modifier = Modifier.padding(horizontal = 6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Save,
                            contentDescription = "Lưu",
                            tint = Color.White,
                            modifier = Modifier.size(if (onDeferForLater != null) 15.dp else 16.dp)
                        )
                        Text(
                            text = if (onDeferForLater != null) "Lưu" else "Lưu luôn",
                            fontSize = if (onDeferForLater != null) 11.5.sp else 13.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = Color.White,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                if (onDeferForLater != null) {
                    NeoBrutalistPressBox(
                        onClick = onDeferForLater,
                        isPill = true,
                        shadowOffset = 2.5.dp,
                        pressDepth = 1.8.dp,
                        borderWidth = 1.5.dp,
                        containerColor = trayBg,
                        borderColor = borderCol,
                        shadowColor = shadowCol,
                        modifier = Modifier
                            .weight(1.04f)
                            .height(48.dp)
                            .testTag("wde_checkpoint_defer_button")
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            modifier = Modifier.padding(horizontal = 6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Schedule,
                                contentDescription = "Để sau",
                                tint = primaryInk,
                                modifier = Modifier.size(15.dp)
                            )
                            Text(
                                text = "Để sau",
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = primaryInk,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }

            // Subtle secondary two-tap discard link
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.Center
            ) {
                Text(
                    text = if (discardArmed) "Chạm lần nữa để xóa bản tạm này" else "Bỏ qua & xóa bản tạm",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (discardArmed) IosRed else secondaryInk,
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .clickable {
                            if (discardArmed) {
                                triggerDiscardArm(false)
                                onDiscardCheckpoint()
                            } else {
                                triggerDiscardArm(true)
                            }
                        }
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                        .testTag("wde_checkpoint_discard_button")
                )
            }
        }
    }
}

@Composable
private fun WdeSpringRaisedDialogFrame(
    onDismissRequest: () -> Unit,
    testTag: String,
    content: @Composable () -> Unit
) {
    val paperBg = neoPaperSurfaceColor()
    val borderCol = neoInkBorderColor()
    val shadowCol = neoHardShadowColor()

    var entered by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { entered = true }

    val scale by animateFloatAsState(
        targetValue = if (entered) 1f else 0.90f,
        animationSpec = spring(dampingRatio = 0.78f, stiffness = 420f),
        label = "wde_dialog_spring_scale"
    )
    val alpha by animateFloatAsState(
        targetValue = if (entered) 1f else 0f,
        animationSpec = tween(durationMillis = 160),
        label = "wde_dialog_spring_alpha"
    )

    val currentDensity = LocalDensity.current
    val clampedDensity = remember(currentDensity) {
        Density(
            density = currentDensity.density,
            fontScale = currentDensity.fontScale.coerceAtMost(1.05f)
        )
    }

    Dialog(
        onDismissRequest = onDismissRequest,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false
        )
    ) {
        CompositionLocalProvider(LocalDensity provides clampedDensity) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = onDismissRequest
                    )
                    .padding(horizontal = 16.dp, vertical = 18.dp),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .widthIn(max = 520.dp)
                        .fillMaxWidth()
                        .graphicsLayer {
                            scaleX = scale
                            scaleY = scale
                            this.alpha = alpha
                        }
                        .padding(end = 4.dp, bottom = 4.dp)
                        .neoHardOffsetShadow(
                            cornerRadius = 22.dp,
                            offsetX = 4.dp,
                            offsetY = 4.dp,
                            shadowColor = shadowCol
                        )
                        .clip(RoundedCornerShape(22.dp))
                        .background(paperBg)
                        .border(1.8.dp, borderCol, RoundedCornerShape(22.dp))
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null
                        ) {}
                        .testTag(testTag)
                ) {
                    content()
                }
            }
        }
    }
}

@Composable
private fun WdeRecentWebBooksPickerStep(
    recentWebBooks: List<LibraryBook>,
    otherEpubBooks: List<LibraryBook>,
    headerTitle: String = "Quét tiếp sách gần đây",
    headerSubtitle: String = "Chọn truyện để nối thêm chương mới vào cuối tệp EPUB",
    onSelectBook: (LibraryBook) -> Unit,
    onDismiss: () -> Unit
) {
    val trayBg = neoSecondaryPaperColor()
    val borderCol = neoInkBorderColor()
    val shadowCol = neoHardShadowColor()
    val primaryInk = MaterialTheme.colorScheme.onSurface
    val secondaryInk = MaterialTheme.colorScheme.onSurfaceVariant

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(max = 600.dp)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Header
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .background(IosOrange.copy(alpha = 0.22f))
                    .border(1.4.dp, borderCol, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.LibraryAdd,
                    contentDescription = null,
                    tint = NeoInkLight,
                    modifier = Modifier.size(18.dp)
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = headerTitle,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = primaryInk,
                    maxLines = 1
                )
                Text(
                    text = headerSubtitle,
                    fontSize = 11.sp,
                    color = secondaryInk,
                    maxLines = 2
                )
            }
            Box(
                modifier = Modifier
                    .size(30.dp)
                    .clip(CircleShape)
                    .background(trayBg)
                    .border(1.1.dp, borderCol.copy(alpha = 0.6f), CircleShape)
                    .clickable(onClick = onDismiss)
                    .testTag("wde_continue_picker_close_button"),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = "Đóng",
                    tint = primaryInk,
                    modifier = Modifier.size(16.dp)
                )
            }
        }

        HorizontalDivider(thickness = 1.dp, color = borderCol.copy(alpha = 0.2f))

        if (recentWebBooks.isEmpty() && otherEpubBooks.isEmpty()) {
            // Empty state
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(trayBg)
                    .border(1.3.dp, borderCol.copy(alpha = 0.65f), RoundedCornerShape(16.dp))
                    .padding(horizontal = 16.dp, vertical = 22.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.History,
                    contentDescription = null,
                    tint = secondaryInk,
                    modifier = Modifier.size(28.dp)
                )
                Text(
                    text = "Chưa có sách quét từ web nào",
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = primaryInk
                )
                Text(
                    text = "Hãy bấm nút \"Quét\" để lưu phần đầu tiên của truyện vào Thư viện. Sau đó bạn có thể dùng \"Quét tiếp\" để nối thêm chương mới.",
                    fontSize = 11.5.sp,
                    lineHeight = 16.sp,
                    color = secondaryInk
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
                    .heightIn(max = 390.dp)
                    .testTag("wde_recent_web_books_list"),
                verticalArrangement = Arrangement.spacedBy(9.dp)
            ) {
                if (recentWebBooks.isNotEmpty()) {
                    item(key = "header_recent_web") {
                        Text(
                            text = "Các sách quét từ web gần đây (${recentWebBooks.size})",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = IosBlue,
                            modifier = Modifier.padding(bottom = 2.dp)
                        )
                    }
                    items(items = recentWebBooks, key = { "web_${it.id}" }) { book ->
                        WdeRecentBookPickerRow(
                            book = book,
                            isRecentWeb = true,
                            onClick = { onSelectBook(book) }
                        )
                    }
                }

                if (otherEpubBooks.isNotEmpty()) {
                    item(key = "header_other_epub") {
                        Text(
                            text = if (recentWebBooks.isEmpty()) {
                                "Sách EPUB trong Thư viện (${otherEpubBooks.size})"
                            } else {
                                "Sách EPUB khác trong Thư viện (${otherEpubBooks.size})"
                            },
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = secondaryInk,
                            modifier = Modifier.padding(top = if (recentWebBooks.isNotEmpty()) 6.dp else 0.dp, bottom = 2.dp)
                        )
                    }
                    items(items = otherEpubBooks, key = { "other_${it.id}" }) { book ->
                        WdeRecentBookPickerRow(
                            book = book,
                            isRecentWeb = false,
                            onClick = { onSelectBook(book) }
                        )
                    }
                }
            }
        }

        // Bottom cancel button
        NeoBrutalistPressBox(
            onClick = onDismiss,
            isPill = true,
            shadowOffset = 2.dp,
            pressDepth = 1.5.dp,
            borderWidth = 1.4.dp,
            containerColor = trayBg,
            borderColor = borderCol,
            shadowColor = shadowCol,
            modifier = Modifier
                .fillMaxWidth()
                .height(42.dp)
                .testTag("wde_continue_picker_cancel_button")
        ) {
            Text(
                text = "Đóng",
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                color = primaryInk
            )
        }
    }
}

@Composable
private fun WdeRecentBookPickerRow(
    book: LibraryBook,
    isRecentWeb: Boolean,
    onClick: () -> Unit
) {
    val trayBg = neoSecondaryPaperColor()
    val borderCol = neoInkBorderColor()
    val shadowCol = neoHardShadowColor()
    val primaryInk = MaterialTheme.colorScheme.onSurface
    val secondaryInk = MaterialTheme.colorScheme.onSurfaceVariant

    NeoBrutalistPressBox(
        onClick = onClick,
        cornerRadius = 14.dp,
        shadowOffset = 2.5.dp,
        pressDepth = 1.8.dp,
        borderWidth = 1.4.dp,
        containerColor = trayBg,
        borderColor = borderCol,
        shadowColor = shadowCol,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("wde_recent_book_item_${book.id}")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            LibraryBookCoverThumbnail(
                title = book.title,
                coverPath = book.coverPath,
                width = 44.dp,
                height = 62.dp,
                cornerRadius = 8.dp
            )

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = book.title,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = primaryInk,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(if (isRecentWeb) IosOrange.copy(alpha = 0.24f) else IosBlue.copy(alpha = 0.14f))
                            .border(
                                1.dp,
                                borderCol.copy(alpha = 0.65f),
                                RoundedCornerShape(50)
                            )
                            .padding(horizontal = 8.dp, vertical = 2.dp)
                    ) {
                        Text(
                            text = "Hiện có ${book.chapterCount} chương",
                            fontSize = 10.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = primaryInk,
                            maxLines = 1
                        )
                    }
                    if (book.author.isNotBlank()) {
                        Text(
                            text = book.author,
                            fontSize = 10.sp,
                            color = secondaryInk,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                    }
                }
            }

            Icon(
                imageVector = Icons.Rounded.ChevronRight,
                contentDescription = "Chọn sách này để quét tiếp",
                tint = primaryInk,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun WdeScanConfigPanelContent(
    initialBookTitle: String,
    detectedStory: WdeDetectedStory?,
    appendTargetBook: LibraryBook?,
    savedNextTarget: WdeCustomNextTarget?,
    initialMaxBackgroundMinutes: Int = 30,
    currentWebUrl: String = "",
    initialSelectPureHtml: Boolean = false,
    onStartPickNextButton: (() -> Unit)? = null,
    onClearSavedNextTarget: (() -> Unit)? = null,
    onPureHtmlBookImported: (String) -> Unit = {},
    onOpenBookById: (String) -> Unit = {},
    onBackToBookPicker: (() -> Unit)?,
    onDismiss: () -> Unit,
    onStartScan: (config: WdeScanConfig, bookTitle: String) -> Unit
) {
    val trayBg = neoSecondaryPaperColor()
    val borderCol = neoInkBorderColor()
    val shadowCol = neoHardShadowColor()
    val primaryInk = MaterialTheme.colorScheme.onSurface
    val secondaryInk = MaterialTheme.colorScheme.onSurfaceVariant

    // 3 chế độ quét EPUB trong WDE:
    // 1. Vuốt ngang (WebView — dùng chung Đọc sách)
    // 2. Tìm nút chương (WebView — dùng chung Đọc sách)
    // 3. Quét HTML (Thuần Jsoup 100%, không WebView + đóng gói EPUB bằng ZipOutputStream)
    var selectedLiveMode by remember { mutableStateOf(WdeLiveReaderEngine.state.value.pageTurnMode) }
    var isPureHtmlMode by remember(initialSelectPureHtml) { mutableStateOf(initialSelectPureHtml) }
    var selectedUnit by remember {
        mutableStateOf(
            if (selectedLiveMode == WdeLivePageTurnMode.HORIZONTAL_SWIPE) WdeScanUnit.PAGES
            else WdeScanUnit.CHAPTERS
        )
    }
    var countInput by remember { mutableStateOf("50") }
    var maxBgMinutesInput by remember(initialMaxBackgroundMinutes) {
        mutableStateOf(if (initialMaxBackgroundMinutes > 0) initialMaxBackgroundMinutes.toString() else "")
    }

    val parsedCount = (countInput.toIntOrNull() ?: 50).coerceIn(1, 2000)
    val parsedMaxBgMinutes = (maxBgMinutesInput.toIntOrNull() ?: 0).coerceIn(0, 720)
    val effectiveBookTitle = detectedStory?.bookTitle?.ifBlank { null }
        ?: initialBookTitle.ifBlank { "Truyện Web đang mở" }

    fun launchWithBackground(runInBackground: Boolean) {
        // Đồng bộ chế độ sang trang sang Live Reader để 2 tính năng luôn đồng nhất
        WdeLiveReaderEngine.setPageTurnMode(selectedLiveMode)
        val mappedTurnMode = if (selectedLiveMode == WdeLivePageTurnMode.HORIZONTAL_SWIPE) {
            WdePageTurnMode.TAP_RIGHT_EDGE
        } else {
            WdePageTurnMode.CLICK_NEXT_CHAPTER
        }
        val cfg = WdeScanConfig(
            engineMode = WdeScanEngineMode.WEBVIEW_DIRECT_TURN,
            turnMode = mappedTurnMode,
            unit = selectedUnit,
            targetCount = parsedCount,
            runInBackground = runInBackground,
            appendTarget = appendTargetBook?.let {
                WdeAppendTarget(
                    bookId = it.id,
                    bookTitle = it.title,
                    existingChapterCount = it.chapterCount
                )
            },
            maxBackgroundMinutes = parsedMaxBgMinutes,
            minPageDelayMs = WdeLiveReaderEngine.PAGE_SETTLE_DELAY_MS,
            turboModeEnabled = false
        )
        onStartScan(cfg, effectiveBookTitle)
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(max = 660.dp)
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // 1. Header
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (onBackToBookPicker != null) {
                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .clip(CircleShape)
                        .background(trayBg)
                        .border(1.2.dp, borderCol, CircleShape)
                        .clickable(onClick = onBackToBookPicker)
                        .testTag("wde_scan_config_back_to_books"),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.ArrowBackIosNew,
                        contentDescription = "Chọn sách khác",
                        tint = primaryInk,
                        modifier = Modifier.size(14.dp)
                    )
                }
            } else {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(IosBlue.copy(alpha = 0.16f))
                        .border(1.4.dp, borderCol, CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.AutoAwesome,
                        contentDescription = null,
                        tint = IosBlue,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = if (appendTargetBook != null) "Quét tiếp & Gộp chương" else "Cấu hình quét truyện",
                    fontSize = 15.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = primaryInk,
                    maxLines = 1
                )
                Text(
                    text = if (appendTargetBook != null) {
                        "Nối vào cuối: ${appendTargetBook.title}"
                    } else {
                        effectiveBookTitle
                    },
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = secondaryInk,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Box(
                modifier = Modifier
                    .size(30.dp)
                    .clip(CircleShape)
                    .background(trayBg)
                    .border(1.1.dp, borderCol.copy(alpha = 0.6f), CircleShape)
                    .clickable(onClick = onDismiss)
                    .testTag("wde_scan_config_close_button"),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = "Đóng",
                    tint = primaryInk,
                    modifier = Modifier.size(16.dp)
                )
            }
        }

        // Target book summary pill when in "Quét tiếp" mode
        if (appendTargetBook != null) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(IosOrange.copy(alpha = 0.16f))
                    .border(1.3.dp, borderCol, RoundedCornerShape(14.dp))
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                LibraryBookCoverThumbnail(
                    title = appendTargetBook.title,
                    coverPath = appendTargetBook.coverPath,
                    width = 34.dp,
                    height = 48.dp,
                    cornerRadius = 6.dp
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = appendTargetBook.title,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = primaryInk,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "Hiện có ${appendTargetBook.chapterCount} chương • Tự gộp nối tiếp vào cuối sách",
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = secondaryInk,
                        maxLines = 2
                    )
                }
            }
        }

        HorizontalDivider(thickness = 1.dp, color = borderCol.copy(alpha = 0.2f))

        // 2. BA CHẾ ĐỘ QUÉT EPUB (1. VUỐT NGANG | 2. TÌM NÚT CHƯƠNG | 3. QUÉT HTML THUẦN JSOUP)
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = "3 chế độ quét tạo tệp EPUB",
                fontSize = 12.sp,
                fontWeight = FontWeight.ExtraBold,
                color = primaryInk
            )
            val activeModeKey = when {
                isPureHtmlMode -> "pure_html"
                selectedLiveMode == WdeLivePageTurnMode.HORIZONTAL_SWIPE -> "swipe"
                else -> "next_btn"
            }
            val activeAccent = when (activeModeKey) {
                "pure_html" -> IosOrange
                "next_btn" -> IosGreen
                else -> IosBlue
            }
            LiquidDropletSelectionContainer(
                selectedKey = activeModeKey,
                accentColor = activeAccent,
                cornerRadius = 14.dp
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    val swipeSelected = activeModeKey == "swipe"
                    NeoBrutalistPressBox(
                        onClick = {
                            isPureHtmlMode = false
                            selectedLiveMode = WdeLivePageTurnMode.HORIZONTAL_SWIPE
                            selectedUnit = WdeScanUnit.PAGES
                        },
                        cornerRadius = 14.dp,
                        shadowOffset = if (swipeSelected) 3.dp else 1.5.dp,
                        pressDepth = 1.5.dp,
                        borderWidth = if (swipeSelected) 1.8.dp else 1.2.dp,
                        containerColor = if (swipeSelected) IosBlue.copy(alpha = 0.14f) else trayBg,
                        borderColor = if (swipeSelected) IosBlue else borderCol,
                        shadowColor = shadowCol,
                        modifier = Modifier
                            .weight(1f)
                            .liquidDropletOption("swipe")
                            .testTag("wde_turn_mode_right_edge")
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 8.dp, vertical = 9.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(26.dp)
                                    .clip(CircleShape)
                                    .background(if (swipeSelected) IosBlue else borderCol.copy(alpha = 0.08f))
                                    .border(1.2.dp, borderCol, CircleShape),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = if (swipeSelected) Icons.Rounded.Check else Icons.Rounded.SwipeLeft,
                                    contentDescription = null,
                                    tint = if (swipeSelected) Color.White else primaryInk,
                                    modifier = Modifier.size(14.dp)
                                )
                            }
                            Text(
                                text = "Vuốt ngang",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = primaryInk,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "ArrowRight & OCR mượt",
                                fontSize = 9.sp,
                                lineHeight = 12.sp,
                                color = secondaryInk,
                                maxLines = 2
                            )
                        }
                    }

                    val scrollSelected = activeModeKey == "next_btn"
                    NeoBrutalistPressBox(
                        onClick = {
                            isPureHtmlMode = false
                            selectedLiveMode = WdeLivePageTurnMode.VERTICAL_SCROLL_NEXT
                            selectedUnit = WdeScanUnit.CHAPTERS
                        },
                        cornerRadius = 14.dp,
                        shadowOffset = if (scrollSelected) 3.dp else 1.5.dp,
                        pressDepth = 1.5.dp,
                        borderWidth = if (scrollSelected) 1.8.dp else 1.2.dp,
                        containerColor = if (scrollSelected) IosGreen.copy(alpha = 0.14f) else trayBg,
                        borderColor = if (scrollSelected) IosGreen else borderCol,
                        shadowColor = shadowCol,
                        modifier = Modifier
                            .weight(1f)
                            .liquidDropletOption("next_btn")
                            .testTag("wde_turn_mode_next_chapter")
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 8.dp, vertical = 9.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(26.dp)
                                    .clip(CircleShape)
                                    .background(if (scrollSelected) IosGreen else borderCol.copy(alpha = 0.08f))
                                    .border(1.2.dp, borderCol, CircleShape),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = if (scrollSelected) Icons.Rounded.Check else Icons.Rounded.VerticalAlignBottom,
                                    contentDescription = null,
                                    tint = if (scrollSelected) Color.White else primaryInk,
                                    modifier = Modifier.size(14.dp)
                                )
                            }
                            Text(
                                text = "Nút chương",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = primaryInk,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "Cuộn đáy & bấm chuyển",
                                fontSize = 9.sp,
                                lineHeight = 12.sp,
                                color = secondaryInk,
                                maxLines = 2
                            )
                        }
                    }

                    val htmlSelected = activeModeKey == "pure_html"
                    NeoBrutalistPressBox(
                        onClick = { isPureHtmlMode = true },
                        cornerRadius = 14.dp,
                        shadowOffset = if (htmlSelected) 3.dp else 1.5.dp,
                        pressDepth = 1.5.dp,
                        borderWidth = if (htmlSelected) 1.8.dp else 1.2.dp,
                        containerColor = if (htmlSelected) IosOrange.copy(alpha = 0.16f) else trayBg,
                        borderColor = if (htmlSelected) IosOrange else borderCol,
                        shadowColor = shadowCol,
                        modifier = Modifier
                            .weight(1f)
                            .liquidDropletOption("pure_html")
                            .testTag("wde_turn_mode_pure_html")
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 8.dp, vertical = 9.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(26.dp)
                                    .clip(CircleShape)
                                    .background(if (htmlSelected) IosOrange else borderCol.copy(alpha = 0.08f))
                                    .border(1.2.dp, borderCol, CircleShape),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = if (htmlSelected) Icons.Rounded.Check else Icons.Rounded.Code,
                                    contentDescription = null,
                                    tint = if (htmlSelected) NeoInkLight else primaryInk,
                                    modifier = Modifier.size(14.dp)
                                )
                            }
                            Text(
                                text = "Quét HTML",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = primaryInk,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "Thuần Jsoup • Không WebView",
                                fontSize = 9.sp,
                                lineHeight = 12.sp,
                                color = secondaryInk,
                                maxLines = 2
                            )
                        }
                    }
                }
            }

            // Khi chọn "Tìm nút chương": cho phép khóa nút chuyển chương thủ công ngay từ bảng Quét
            if (!isPureHtmlMode && selectedLiveMode == WdeLivePageTurnMode.VERTICAL_SCROLL_NEXT && onStartPickNextButton != null) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(trayBg)
                        .border(1.2.dp, borderCol.copy(alpha = 0.55f), RoundedCornerShape(12.dp))
                        .padding(horizontal = 9.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(IosBlue.copy(alpha = 0.16f))
                            .border(1.dp, IosBlue.copy(alpha = 0.5f), RoundedCornerShape(10.dp))
                            .clickable(onClick = onStartPickNextButton)
                            .padding(horizontal = 9.dp, vertical = 5.dp)
                            .testTag("wde_scan_pick_next_chapter_button"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.MyLocation,
                            contentDescription = "Chọn nút chuyển chương",
                            tint = IosBlue,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = "Chọn nút chuyển chương",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = IosBlue,
                            maxLines = 1
                        )
                    }
                    if (savedNextTarget != null) {
                        Text(
                            text = "Đã khóa: ${savedNextTarget.displayLabel}",
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = IosGreen,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        if (onClearSavedNextTarget != null) {
                            Box(
                                modifier = Modifier
                                    .size(22.dp)
                                    .clip(CircleShape)
                                    .background(IosRed.copy(alpha = 0.16f))
                                    .clickable(onClick = onClearSavedNextTarget),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = "Bỏ khóa nút",
                                    tint = IosRed,
                                    modifier = Modifier.size(12.dp)
                                )
                            }
                        }
                    } else {
                        Text(
                            text = "Tự tìm ở cuối trang",
                            fontSize = 10.5.sp,
                            color = secondaryInk,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }

        HorizontalDivider(thickness = 1.dp, color = borderCol.copy(alpha = 0.2f))

        if (isPureHtmlMode) {
            WdePureHtmlScraperPanel(
                currentWebUrl = currentWebUrl,
                initialBookTitle = effectiveBookTitle,
                appendTargetBook = appendTargetBook,
                onBookImported = onPureHtmlBookImported,
                onOpenBookById = onOpenBookById
            )
        } else {
        // 3. GIỚI HẠN QUÉT (Đơn vị Trang / Chương + Ô nhập + Chọn nhanh 10 / 30 / 50 / 100)
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Giới hạn quét",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = primaryInk,
                    softWrap = true,
                    modifier = Modifier.weight(1f)
                )

                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    WdeScanUnit.entries.forEach { unit ->
                        val isSel = selectedUnit == unit
                        NeoBrutalistPressBox(
                            onClick = { selectedUnit = unit },
                            isPill = true,
                            shadowOffset = if (isSel) 2.dp else 1.dp,
                            pressDepth = 1.5.dp,
                            borderWidth = 1.3.dp,
                            containerColor = if (isSel) IosOrange else trayBg,
                            borderColor = borderCol,
                            shadowColor = shadowCol,
                            modifier = Modifier
                                .height(30.dp)
                                .testTag("wde_scan_unit_${unit.name.lowercase()}")
                        ) {
                            Text(
                                text = unit.titleLabel,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = if (isSel) NeoInkLight else primaryInk,
                                maxLines = 1,
                                softWrap = true,
                                modifier = Modifier.padding(horizontal = 11.dp)
                            )
                        }
                    }
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(13.dp))
                    .background(trayBg)
                    .border(1.4.dp, borderCol, RoundedCornerShape(13.dp))
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.AutoStories,
                    contentDescription = null,
                    tint = IosBlue,
                    modifier = Modifier.size(16.dp)
                )
                BasicTextField(
                    value = countInput,
                    onValueChange = { raw -> countInput = raw.filter { it.isDigit() }.take(4) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    textStyle = TextStyle(
                        fontSize = 15.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = primaryInk
                    ),
                    cursorBrush = SolidColor(IosBlue),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("wde_scan_count_input")
                )
                Text(
                    text = "${selectedUnit.label} muốn quét",
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.Bold,
                    color = secondaryInk,
                    maxLines = 1,
                    softWrap = true,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(7.dp)
            ) {
                WDE_QUICK_SCAN_COUNTS.forEach { preset ->
                    val isSel = parsedCount == preset && countInput == preset.toString()
                    NeoBrutalistPressBox(
                        onClick = { countInput = preset.toString() },
                        cornerRadius = 11.dp,
                        shadowOffset = if (isSel) 2.5.dp else 1.5.dp,
                        pressDepth = 1.5.dp,
                        borderWidth = if (isSel) 1.5.dp else 1.2.dp,
                        containerColor = if (isSel) IosBlue else trayBg,
                        borderColor = borderCol,
                        shadowColor = shadowCol,
                        modifier = Modifier
                            .weight(1f)
                            .height(36.dp)
                            .testTag("wde_scan_preset_$preset")
                    ) {
                        Text(
                            text = "$preset",
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = if (isSel) Color.White else primaryInk
                        )
                    }
                }
            }
        }

        HorizontalDivider(thickness = 1.dp, color = borderCol.copy(alpha = 0.2f))

        // 4. DÙNG CHUNG CẢ 2 CHẾ ĐỘ: THỜI GIAN CHẠY ẨN TỐI ĐA (PHÚT)
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Thời gian chạy ẩn tối đa (phút)",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = primaryInk,
                    softWrap = true,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    text = if (parsedMaxBgMinutes > 0) "$parsedMaxBgMinutes phút" else "Không giới hạn",
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = IosBlue,
                    maxLines = 1,
                    softWrap = true
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(13.dp))
                    .background(trayBg)
                    .border(1.4.dp, borderCol, RoundedCornerShape(13.dp))
                    .padding(horizontal = 12.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Timer,
                    contentDescription = null,
                    tint = IosOrange,
                    modifier = Modifier.size(16.dp)
                )
                Box(
                    modifier = Modifier.weight(1f),
                    contentAlignment = Alignment.CenterStart
                ) {
                    if (maxBgMinutesInput.isEmpty()) {
                        Text(
                            text = "Không giới hạn (để trống hoặc 0)",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = secondaryInk.copy(alpha = 0.72f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    BasicTextField(
                        value = maxBgMinutesInput,
                        onValueChange = { raw -> maxBgMinutesInput = raw.filter { it.isDigit() }.take(3) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        textStyle = TextStyle(
                            fontSize = 14.5.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = primaryInk
                        ),
                        cursorBrush = SolidColor(IosBlue),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("wde_bg_timer_minutes_input")
                    )
                }
                Text(
                    text = "phút",
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.Bold,
                    color = secondaryInk
                )
            }

            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                WDE_QUICK_TIMER_MINUTES.forEach { presetMin ->
                    val isSel = parsedMaxBgMinutes == presetMin
                    val chipLabel = if (presetMin == 0) "Không giới hạn" else "$presetMin phút"
                    NeoBrutalistPressBox(
                        onClick = {
                            maxBgMinutesInput = if (presetMin == 0) "" else presetMin.toString()
                        },
                        isPill = true,
                        shadowOffset = if (isSel) 2.dp else 1.2.dp,
                        pressDepth = 1.5.dp,
                        borderWidth = if (isSel) 1.5.dp else 1.1.dp,
                        containerColor = if (isSel) IosOrange else trayBg,
                        borderColor = borderCol,
                        shadowColor = shadowCol,
                        modifier = Modifier
                            .height(31.dp)
                            .testTag("wde_bg_timer_preset_$presetMin")
                    ) {
                        Text(
                            text = chipLabel,
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = if (isSel) NeoInkLight else primaryInk,
                            modifier = Modifier.padding(horizontal = 10.dp)
                        )
                    }
                }
            }
        }

        // Info hint
        Text(
            text = if (appendTargetBook != null) {
                "Quét nguyên bản (không qua CleanBook), tự lưu điểm dừng sau mỗi 3 chương & tự gộp nối tiếp vào cuối sách đã chọn."
            } else {
                "Quét nguyên bản (không qua CleanBook), hỗ trợ chạy ngầm kể cả khi vuốt tắt app, tự lưu điểm dừng sau mỗi 3 chương và mở bảng đặt tên/chọn bìa lưu EPUB."
            },
            fontSize = 10.5.sp,
            lineHeight = 14.5.sp,
            color = secondaryInk
        )

        // 4. Two Start Action Buttons: "Quét tại chỗ" & "Chạy ẩn"
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 2.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            NeoBrutalistPressBox(
                onClick = { launchWithBackground(runInBackground = false) },
                isPill = true,
                shadowOffset = 2.5.dp,
                pressDepth = 1.8.dp,
                borderWidth = 1.5.dp,
                containerColor = if (appendTargetBook != null) IosOrange else IosGreen,
                borderColor = borderCol,
                shadowColor = shadowCol,
                modifier = Modifier
                    .weight(1f)
                    .height(46.dp)
                    .testTag("wde_scan_start_foreground_button")
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    modifier = Modifier.padding(horizontal = 8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.PlayArrow,
                        contentDescription = null,
                        tint = if (appendTargetBook != null) NeoInkLight else Color.White,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = "Quét tại chỗ",
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = if (appendTargetBook != null) NeoInkLight else Color.White,
                        maxLines = 1,
                        softWrap = true,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                }
            }

            NeoBrutalistPressBox(
                onClick = { launchWithBackground(runInBackground = true) },
                isPill = true,
                shadowOffset = 2.5.dp,
                pressDepth = 1.8.dp,
                borderWidth = 1.5.dp,
                containerColor = IosBlue,
                borderColor = borderCol,
                shadowColor = shadowCol,
                modifier = Modifier
                    .weight(1f)
                    .height(46.dp)
                    .testTag("wde_scan_start_background_button")
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    modifier = Modifier.padding(horizontal = 8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.VisibilityOff,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(15.dp)
                    )
                    Text(
                        text = "Chạy ẩn",
                        fontSize = 12.5.sp,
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
        } // end else (!isPureHtmlMode)
    }
}

@Composable
private fun WdeTurnModeCard(
    icon: ImageVector,
    mode: WdePageTurnMode,
    selected: Boolean,
    onClick: () -> Unit,
    testTag: String
) {
    val trayBg = neoSecondaryPaperColor()
    val borderCol = neoInkBorderColor()
    val shadowCol = neoHardShadowColor()
    val primaryInk = MaterialTheme.colorScheme.onSurface
    val secondaryInk = MaterialTheme.colorScheme.onSurfaceVariant

    NeoBrutalistPressBox(
        onClick = onClick,
        cornerRadius = 13.dp,
        shadowOffset = if (selected) 2.5.dp else 1.5.dp,
        pressDepth = 1.5.dp,
        borderWidth = if (selected) 1.6.dp else 1.2.dp,
        containerColor = if (selected) IosBlue.copy(alpha = 0.14f) else trayBg,
        borderColor = if (selected) IosBlue else borderCol,
        shadowColor = shadowCol,
        modifier = Modifier
            .fillMaxWidth()
            .testTag(testTag)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 11.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(9.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(28.dp)
                    .clip(CircleShape)
                    .background(if (selected) IosBlue else borderCol.copy(alpha = 0.08f))
                    .border(1.2.dp, if (selected) borderCol else borderCol.copy(alpha = 0.4f), CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = if (selected) Icons.Rounded.Check else icon,
                    contentDescription = null,
                    tint = if (selected) Color.White else primaryInk,
                    modifier = Modifier.size(15.dp)
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = mode.label,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = primaryInk,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = mode.subtitle,
                    fontSize = 10.sp,
                    color = secondaryInk,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun WdeEngineModeSelectorCard(
    icon: ImageVector,
    mode: WdeScanEngineMode,
    accentColor: Color,
    selected: Boolean,
    onClick: () -> Unit,
    testTag: String,
    modifier: Modifier = Modifier
) {
    val trayBg = neoSecondaryPaperColor()
    val borderCol = neoInkBorderColor()
    val shadowCol = neoHardShadowColor()
    val primaryInk = MaterialTheme.colorScheme.onSurface
    val secondaryInk = MaterialTheme.colorScheme.onSurfaceVariant

    NeoBrutalistPressBox(
        onClick = onClick,
        cornerRadius = 14.dp,
        shadowOffset = if (selected) 3.dp else 1.5.dp,
        pressDepth = 1.5.dp,
        borderWidth = if (selected) 1.8.dp else 1.2.dp,
        containerColor = if (selected) accentColor.copy(alpha = 0.15f) else trayBg,
        borderColor = if (selected) accentColor else borderCol,
        shadowColor = shadowCol,
        modifier = modifier.testTag(testTag)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 9.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(26.dp)
                        .clip(CircleShape)
                        .background(if (selected) accentColor else borderCol.copy(alpha = 0.08f))
                        .border(1.2.dp, borderCol, CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (selected) Icons.Rounded.Check else icon,
                        contentDescription = null,
                        tint = if (selected) Color.White else primaryInk,
                        modifier = Modifier.size(14.dp)
                    )
                }
                Spacer(modifier = Modifier.weight(1f))
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(if (selected) accentColor else borderCol.copy(alpha = 0.1f))
                        .border(1.dp, borderCol.copy(alpha = 0.55f), RoundedCornerShape(50))
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                ) {
                    Text(
                        text = mode.badge,
                        fontSize = 9.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = if (selected) Color.White else primaryInk,
                        maxLines = 1,
                        softWrap = true,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Text(
                text = mode.title,
                fontSize = 11.5.sp,
                fontWeight = FontWeight.ExtraBold,
                color = primaryInk,
                softWrap = true,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = mode.subtitle,
                fontSize = 9.5.sp,
                lineHeight = 12.5.sp,
                color = secondaryInk,
                softWrap = true,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun WdeRangeOptionCard(
    title: String,
    subtitle: String,
    selected: Boolean,
    onClick: () -> Unit,
    testTag: String
) {
    val trayBg = neoSecondaryPaperColor()
    val borderCol = neoInkBorderColor()
    val shadowCol = neoHardShadowColor()
    val primaryInk = MaterialTheme.colorScheme.onSurface
    val secondaryInk = MaterialTheme.colorScheme.onSurfaceVariant

    NeoBrutalistPressBox(
        onClick = onClick,
        cornerRadius = 13.dp,
        shadowOffset = if (selected) 2.5.dp else 1.5.dp,
        pressDepth = 1.5.dp,
        borderWidth = if (selected) 1.6.dp else 1.2.dp,
        containerColor = if (selected) IosGreen.copy(alpha = 0.14f) else trayBg,
        borderColor = if (selected) IosGreen else borderCol,
        shadowColor = shadowCol,
        modifier = Modifier
            .fillMaxWidth()
            .testTag(testTag)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 11.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(9.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(22.dp)
                    .clip(CircleShape)
                    .background(if (selected) IosGreen else Color.Transparent)
                    .border(1.4.dp, borderCol, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                if (selected) {
                    Icon(
                        imageVector = Icons.Rounded.Check,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(13.dp)
                    )
                }
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = primaryInk,
                    softWrap = true,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = subtitle,
                    fontSize = 10.sp,
                    color = secondaryInk,
                    softWrap = true,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun WdeCompactNumericBox(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    testTag: String,
    modifier: Modifier = Modifier
) {
    val trayBg = neoSecondaryPaperColor()
    val borderCol = neoInkBorderColor()
    val primaryInk = MaterialTheme.colorScheme.onSurface
    val secondaryInk = MaterialTheme.colorScheme.onSurfaceVariant

    Column(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(trayBg)
            .border(1.3.dp, borderCol, RoundedCornerShape(12.dp))
            .padding(horizontal = 10.dp, vertical = 7.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Text(
            text = label,
            fontSize = 9.5.sp,
            fontWeight = FontWeight.Bold,
            color = secondaryInk,
            maxLines = 1
        )
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            textStyle = TextStyle(
                fontSize = 14.5.sp,
                fontWeight = FontWeight.ExtraBold,
                color = primaryInk
            ),
            cursorBrush = SolidColor(IosBlue),
            modifier = Modifier
                .fillMaxWidth()
                .testTag(testTag)
        )
    }
}
