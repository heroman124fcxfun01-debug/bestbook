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
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.LibraryAdd
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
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
import com.example.ui.theme.IosBlue
import com.example.ui.theme.IosGreen
import com.example.ui.theme.IosOrange
import com.example.ui.theme.NeoInkLight
import com.example.wde.WdeAppendTarget
import com.example.wde.WdePageTurnMode
import com.example.wde.WdeScanConfig
import com.example.wde.WdeScanUnit

private val WDE_QUICK_SCAN_COUNTS = listOf(10, 30, 50, 100)

/**
 * Hộp thoại cấu hình quét nổi khối cho nút "Quét" (tạo sách mới) trên thanh công cụ WDE (PHẦN 7):
 * - Chọn kiểu lật trang: Tự động / Chạm cạnh phải (Đọc sách lật trang) / Bấm Chương sau
 * - Chọn giới hạn quét theo Chương hoặc Trang + ô nhập số lượng + nút chọn nhanh 10 / 30 / 50 / 100
 * - 2 nút bắt đầu: "Quét tại chỗ" và "Chạy ẩn"
 */
@Composable
fun WdeScanConfigDialog(
    initialBookTitle: String,
    hasSavedCustomTarget: Boolean,
    onDismiss: () -> Unit,
    onStartScan: (config: WdeScanConfig, bookTitle: String) -> Unit
) {
    WdeSpringRaisedDialogFrame(
        onDismissRequest = onDismiss,
        testTag = "wde_scan_config_dialog"
    ) {
        WdeScanConfigPanelContent(
            initialBookTitle = initialBookTitle,
            appendTargetBook = null,
            hasSavedCustomTarget = hasSavedCustomTarget,
            onBackToBookPicker = null,
            onDismiss = onDismiss,
            onStartScan = onStartScan
        )
    }
}

/**
 * Hộp thoại 2 bước chuyển động lò xo mượt mà cho nút "Quét tiếp" trên thanh công cụ WDE (PHẦN 7):
 * - Bước 1: Chọn sách từ danh sách "Các sách quét từ web gần đây" (PHẦN 1) kèm ảnh bìa, tên sách, số chương hiện có
 * - Bước 2: Chuyển ngay sang bảng cấu hình quét (Kiểu lật trang + Chương/Trang + Số lượng + Quét tại chỗ / Chạy ẩn)
 *           để tự động nối chương mới vào cuối tệp EPUB của cuốn sách đã chọn.
 */
@Composable
fun WdeContinueScanFlowDialog(
    recentWebBooks: List<LibraryBook>,
    otherEpubBooks: List<LibraryBook>,
    hasSavedCustomTarget: Boolean,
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
                    appendTargetBook = targetBook,
                    hasSavedCustomTarget = hasSavedCustomTarget,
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

    Dialog(
        onDismissRequest = onDismissRequest,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 520.dp)
                .padding(horizontal = 16.dp, vertical = 18.dp)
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

@Composable
private fun WdeRecentWebBooksPickerStep(
    recentWebBooks: List<LibraryBook>,
    otherEpubBooks: List<LibraryBook>,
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
                    text = "Quét tiếp sách gần đây",
                    fontSize = 15.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = primaryInk,
                    maxLines = 1
                )
                Text(
                    text = "Chọn truyện để nối thêm chương mới vào cuối tệp EPUB",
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

@Composable
private fun WdeScanConfigPanelContent(
    initialBookTitle: String,
    appendTargetBook: LibraryBook?,
    hasSavedCustomTarget: Boolean,
    onBackToBookPicker: (() -> Unit)?,
    onDismiss: () -> Unit,
    onStartScan: (config: WdeScanConfig, bookTitle: String) -> Unit
) {
    val trayBg = neoSecondaryPaperColor()
    val borderCol = neoInkBorderColor()
    val shadowCol = neoHardShadowColor()
    val primaryInk = MaterialTheme.colorScheme.onSurface
    val secondaryInk = MaterialTheme.colorScheme.onSurfaceVariant

    var selectedTurnMode by remember { mutableStateOf(WdePageTurnMode.AUTO) }
    var selectedUnit by remember { mutableStateOf(WdeScanUnit.CHAPTERS) }
    var countInput by remember { mutableStateOf("50") }

    val parsedCount = (countInput.toIntOrNull() ?: 50).coerceIn(1, 2000)

    fun launchWithBackground(runInBackground: Boolean) {
        val cfg = WdeScanConfig(
            turnMode = selectedTurnMode,
            unit = selectedUnit,
            targetCount = parsedCount,
            runInBackground = runInBackground,
            appendTarget = appendTargetBook?.let {
                WdeAppendTarget(
                    bookId = it.id,
                    bookTitle = it.title,
                    existingChapterCount = it.chapterCount
                )
            }
        )
        onStartScan(cfg, initialBookTitle)
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(max = 650.dp)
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
                    text = if (appendTargetBook != null) "Quét tiếp & Gộp chương" else "Cấu hình quét trực tiếp",
                    fontSize = 15.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = primaryInk,
                    maxLines = 1
                )
                Text(
                    text = if (appendTargetBook != null) {
                        "Nối vào cuối: ${appendTargetBook.title}"
                    } else {
                        initialBookTitle.ifBlank { "Quét từ trang WebView đang mở" }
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
                        text = "Hiện có ${appendTargetBook.chapterCount} chương • Sẽ tự gộp nối tiếp từ chương ${appendTargetBook.chapterCount + 1}",
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = secondaryInk,
                        maxLines = 2
                    )
                }
            }
        }

        HorizontalDivider(thickness = 1.dp, color = borderCol.copy(alpha = 0.2f))

        // 2. Kiểu lật trang (3 options)
        Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Kiểu lật trang",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = primaryInk
                )
                if (hasSavedCustomTarget && selectedTurnMode != WdePageTurnMode.TAP_RIGHT_EDGE) {
                    Text(
                        text = "• Đã có điểm đỏ",
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color(0xFFC62828)
                    )
                }
            }

            WdeTurnModeCard(
                icon = Icons.Rounded.AutoAwesome,
                mode = WdePageTurnMode.AUTO,
                selected = selectedTurnMode == WdePageTurnMode.AUTO,
                onClick = { selectedTurnMode = WdePageTurnMode.AUTO },
                testTag = "wde_turn_mode_auto"
            )
            WdeTurnModeCard(
                icon = Icons.Rounded.TouchApp,
                mode = WdePageTurnMode.TAP_RIGHT_EDGE,
                selected = selectedTurnMode == WdePageTurnMode.TAP_RIGHT_EDGE,
                onClick = {
                    selectedTurnMode = WdePageTurnMode.TAP_RIGHT_EDGE
                    selectedUnit = WdeScanUnit.PAGES
                },
                testTag = "wde_turn_mode_right_edge"
            )
            WdeTurnModeCard(
                icon = Icons.Rounded.FastForward,
                mode = WdePageTurnMode.CLICK_NEXT_CHAPTER,
                selected = selectedTurnMode == WdePageTurnMode.CLICK_NEXT_CHAPTER,
                onClick = {
                    selectedTurnMode = WdePageTurnMode.CLICK_NEXT_CHAPTER
                    selectedUnit = WdeScanUnit.CHAPTERS
                },
                testTag = "wde_turn_mode_next_chapter"
            )
        }

        HorizontalDivider(thickness = 1.dp, color = borderCol.copy(alpha = 0.2f))

        // 3. Giới hạn quét (Đơn vị Chương / Trang + Ô nhập số lượng + Nút chọn nhanh 10 / 30 / 50 / 100)
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Giới hạn quét",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = primaryInk
                )

                // Segmented Unit Toggle: Chương | Trang
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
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
                                modifier = Modifier.padding(horizontal = 12.dp)
                            )
                        }
                    }
                }
            }

            // Numeric count input field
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
                    onValueChange = { raw ->
                        countInput = raw.filter { it.isDigit() }.take(4)
                    },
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
                    color = secondaryInk
                )
            }

            // Quick-select count pills: 10, 30, 50, 100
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

        // Info hint
        Text(
            text = if (appendTargetBook != null) {
                "Quét nguyên văn bản gốc (không qua CleanBook). Khi đủ $parsedCount ${selectedUnit.label} sẽ tự động nối vào cuối sách & giữ nguyên vị trí đọc."
            } else {
                "Quét nguyên văn bản gốc (không qua CleanBook). Khi đủ $parsedCount ${selectedUnit.label} sẽ mở bảng đặt tên, chọn bìa & lưu EPUB."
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
                        softWrap = false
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
                        softWrap = false
                    )
                }
            }
        }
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
