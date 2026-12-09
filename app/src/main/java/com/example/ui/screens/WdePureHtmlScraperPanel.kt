package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoStories
import androidx.compose.material.icons.rounded.Cancel
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Search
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
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.LibraryBook
import com.example.ui.components.NeoBrutalistPressBox
import com.example.ui.components.neoHardShadowColor
import com.example.ui.components.neoInkBorderColor
import com.example.ui.components.neoPaperSurfaceColor
import com.example.ui.components.neoSecondaryPaperColor
import com.example.ui.theme.IosBlue
import com.example.ui.theme.IosGreen
import com.example.ui.theme.IosOrange
import com.example.ui.theme.IosRed
import com.example.ui.theme.NeoInkLight
import com.example.wde.WdeAppendTarget
import com.example.wde.WdePureHtmlJsoupScraper
import com.example.wde.WdePureHtmlPhase
import com.example.wde.WdeSessionState

/**
 * Giao diện Jetpack Compose cho Chế độ quét thứ 3 trong WDE:
 * Quét thuần HTML 100% bằng Jsoup trên Dispatchers.IO (không dùng WebView) & đóng gói EPUB bằng ZipOutputStream thuần Java.
 *
 * Gồm đầy đủ:
 * - Ô dán link mục lục truyện (+ nút Dán nhanh từ bộ nhớ tạm & nút Lấy link trang đang mở)
 * - Nút kiểm tra mục lục để xem tổng số chương
 * - Nhập khoảng chương muốn tải (Từ chương X đến Y) + gợi ý chọn nhanh
 * - Nút Bắt đầu / Hủy
 * - Thanh tiến trình tải theo thời gian thực (độ trễ 300ms/chương)
 * - Thẻ báo lưu file `.epub` vào bộ nhớ máy (`Downloads/BookTiflo/`) + mở đọc ngay trong Thư viện
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun WdePureHtmlScraperPanel(
    currentWebUrl: String,
    initialBookTitle: String,
    appendTargetBook: LibraryBook?,
    onBookImported: (bookId: String) -> Unit,
    onOpenBookById: (bookId: String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val htmlState by WdePureHtmlJsoupScraper.state.collectAsStateWithLifecycle()

    val trayBg = neoSecondaryPaperColor()
    val paperBg = neoPaperSurfaceColor()
    val borderCol = neoInkBorderColor()
    val shadowCol = neoHardShadowColor()
    val primaryInk = MaterialTheme.colorScheme.onSurface
    val secondaryInk = MaterialTheme.colorScheme.onSurfaceVariant

    val defaultUrl = remember(currentWebUrl, htmlState.tocUrl) {
        when {
            htmlState.tocUrl.isNotBlank() -> htmlState.tocUrl
            currentWebUrl.startsWith("http") &&
                currentWebUrl != WdeSessionState.DEFAULT_HOME_URL &&
                !currentWebUrl.contains("google.com") -> currentWebUrl
            else -> ""
        }
    }

    var tocUrlInput by remember { mutableStateOf(defaultUrl) }
    var bookTitleInput by remember { mutableStateOf(htmlState.bookTitle.ifBlank { initialBookTitle }) }
    var fromChapterInput by remember { mutableStateOf(htmlState.fromChapter.coerceAtLeast(1).toString()) }
    var toChapterInput by remember { mutableStateOf(htmlState.toChapter.coerceAtLeast(1).toString()) }

    LaunchedEffect(htmlState.bookTitle) {
        if (htmlState.bookTitle.isNotBlank() && bookTitleInput.isBlank()) {
            bookTitleInput = htmlState.bookTitle
        }
    }
    LaunchedEffect(htmlState.discoveredChapterCount) {
        if (htmlState.discoveredChapterCount > 0 && !htmlState.isBusy) {
            val currentTo = toChapterInput.toIntOrNull() ?: 50
            if (currentTo > htmlState.discoveredChapterCount || currentTo <= 0) {
                toChapterInput = htmlState.discoveredChapterCount.toString()
            }
        }
    }

    val isBusy = htmlState.isBusy
    val parsedFrom = (fromChapterInput.toIntOrNull() ?: 1).coerceAtLeast(1)
    val parsedTo = (toChapterInput.toIntOrNull() ?: parsedFrom).coerceAtLeast(parsedFrom)
    val selectedChapterTotal = (parsedTo - parsedFrom + 1).coerceAtLeast(1)

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Nhãn thông tin động cơ thuần Jsoup (100% không WebView)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(IosOrange.copy(alpha = 0.13f))
                .border(1.2.dp, IosOrange.copy(alpha = 0.65f), RoundedCornerShape(12.dp))
                .padding(horizontal = 10.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.Code,
                contentDescription = null,
                tint = IosOrange,
                modifier = Modifier.size(16.dp)
            )
            Text(
                text = "Thuần HTML 100% bằng Jsoup (không WebView) • Chrome UA • trễ 300ms/chương • nén ZipOutputStream EPUB",
                fontSize = 10.5.sp,
                lineHeight = 14.sp,
                fontWeight = FontWeight.Bold,
                color = primaryInk,
                modifier = Modifier.weight(1f)
            )
        }

        // 1. Ô dán link mục lục truyện
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "Link mục lục truyện (hoặc chương đầu)",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = primaryInk
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    // Nút Dán từ clipboard
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(IosBlue.copy(alpha = 0.14f))
                            .border(1.dp, IosBlue.copy(alpha = 0.55f), RoundedCornerShape(50))
                            .clickable(enabled = !isBusy) {
                                val pasted = clipboard.getText()?.text?.trim().orEmpty()
                                if (pasted.isNotBlank()) {
                                    tocUrlInput = pasted
                                }
                            }
                            .padding(horizontal = 8.dp, vertical = 3.dp)
                            .testTag("wde_pure_html_paste_url_button"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.ContentPaste,
                            contentDescription = "Dán link",
                            tint = IosBlue,
                            modifier = Modifier.size(12.dp)
                        )
                        Text(
                            text = "Dán",
                            fontSize = 10.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = IosBlue
                        )
                    }

                    // Nút lấy link trang hiện tại nếu trình duyệt đang mở web
                    if (currentWebUrl.startsWith("http") && currentWebUrl != WdeSessionState.DEFAULT_HOME_URL) {
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .background(IosGreen.copy(alpha = 0.14f))
                                .border(1.dp, IosGreen.copy(alpha = 0.55f), RoundedCornerShape(50))
                                .clickable(enabled = !isBusy) {
                                    tocUrlInput = currentWebUrl
                                }
                                .padding(horizontal = 8.dp, vertical = 3.dp)
                                .testTag("wde_pure_html_use_current_url_button"),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Language,
                                contentDescription = "Lấy link trang đang mở",
                                tint = IosGreen,
                                modifier = Modifier.size(12.dp)
                            )
                            Text(
                                text = "Link đang mở",
                                fontSize = 10.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = IosGreen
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
                    .padding(horizontal = 10.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Link,
                    contentDescription = null,
                    tint = IosBlue,
                    modifier = Modifier.size(17.dp)
                )
                Box(
                    modifier = Modifier.weight(1f),
                    contentAlignment = Alignment.CenterStart
                ) {
                    if (tocUrlInput.isBlank()) {
                        Text(
                            text = "https://truyenfull.../ten-truyen/",
                            fontSize = 12.5.sp,
                            color = secondaryInk.copy(alpha = 0.65f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    BasicTextField(
                        value = tocUrlInput,
                        onValueChange = { if (!isBusy) tocUrlInput = it },
                        enabled = !isBusy,
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                        textStyle = TextStyle(
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = primaryInk
                        ),
                        cursorBrush = SolidColor(IosBlue),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("wde_pure_html_url_input")
                    )
                }

                // Nút dò mục lục nhanh
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(9.dp))
                        .background(if (!isBusy && tocUrlInput.isNotBlank()) IosBlue else borderCol.copy(alpha = 0.18f))
                        .clickable(enabled = !isBusy && tocUrlInput.isNotBlank()) {
                            WdePureHtmlJsoupScraper.inspectTocUrl(tocUrlInput)
                        }
                        .padding(horizontal = 9.dp, vertical = 6.dp)
                        .testTag("wde_pure_html_inspect_toc_button"),
                    contentAlignment = Alignment.Center
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Search,
                            contentDescription = "Kiểm tra mục lục",
                            tint = Color.White,
                            modifier = Modifier.size(13.dp)
                        )
                        Text(
                            text = "Dò mục lục",
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = Color.White,
                            maxLines = 1
                        )
                    }
                }
            }

            if (htmlState.discoveredChapterCount > 0) {
                Text(
                    text = "Đã nhận diện ${htmlState.discoveredChapterCount} chương • ${htmlState.bookTitle.ifBlank { "Sẵn sàng tải" }}",
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.Bold,
                    color = IosGreen,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        // 1b. Tên sách (tùy chọn — chỉ hiện khi tạo mới)
        if (appendTargetBook == null) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(trayBg)
                    .border(1.2.dp, borderCol.copy(alpha = 0.7f), RoundedCornerShape(12.dp))
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.AutoStories,
                    contentDescription = null,
                    tint = IosOrange,
                    modifier = Modifier.size(16.dp)
                )
                Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                    if (bookTitleInput.isBlank()) {
                        Text(
                            text = "Tên sách EPUB (tự lấy từ web nếu để trống)",
                            fontSize = 11.5.sp,
                            color = secondaryInk.copy(alpha = 0.7f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    BasicTextField(
                        value = bookTitleInput,
                        onValueChange = { if (!isBusy) bookTitleInput = it },
                        enabled = !isBusy,
                        singleLine = true,
                        textStyle = TextStyle(
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = primaryInk
                        ),
                        cursorBrush = SolidColor(IosBlue),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("wde_pure_html_title_input")
                    )
                }
            }
        }

        // 2. Khoảng chương muốn tải (Từ chương X đến Y)
        Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "Khoảng chương muốn tải",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = primaryInk
                )
                Text(
                    text = "Tổng $selectedChapterTotal chương",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = IosBlue
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Từ chương X
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(12.dp))
                        .background(trayBg)
                        .border(1.3.dp, borderCol, RoundedCornerShape(12.dp))
                        .padding(horizontal = 10.dp, vertical = 7.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = "Từ chương",
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        color = secondaryInk
                    )
                    BasicTextField(
                        value = fromChapterInput,
                        onValueChange = { raw -> if (!isBusy) fromChapterInput = raw.filter { it.isDigit() }.take(5) },
                        enabled = !isBusy,
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        textStyle = TextStyle(
                            fontSize = 15.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = primaryInk
                        ),
                        cursorBrush = SolidColor(IosBlue),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("wde_pure_html_from_chapter_input")
                    )
                }

                Text(
                    text = "→",
                    fontSize = 16.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = secondaryInk
                )

                // Đến chương Y
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(12.dp))
                        .background(trayBg)
                        .border(1.3.dp, borderCol, RoundedCornerShape(12.dp))
                        .padding(horizontal = 10.dp, vertical = 7.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = "Đến chương",
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        color = secondaryInk
                    )
                    BasicTextField(
                        value = toChapterInput,
                        onValueChange = { raw -> if (!isBusy) toChapterInput = raw.filter { it.isDigit() }.take(5) },
                        enabled = !isBusy,
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        textStyle = TextStyle(
                            fontSize = 15.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = primaryInk
                        ),
                        cursorBrush = SolidColor(IosBlue),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("wde_pure_html_to_chapter_input")
                    )
                }
            }

            // Chọn nhanh khoảng chương
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                val quickPresets = buildList {
                    add("1 – 30" to (1 to 30))
                    add("1 – 50" to (1 to 50))
                    add("1 – 100" to (1 to 100))
                    if (htmlState.discoveredChapterCount > 0) {
                        add("Tất cả (${htmlState.discoveredChapterCount})" to (1 to htmlState.discoveredChapterCount))
                    }
                }
                quickPresets.forEach { (label, range) ->
                    val isSel = parsedFrom == range.first && parsedTo == range.second
                    NeoBrutalistPressBox(
                        onClick = {
                            if (!isBusy) {
                                fromChapterInput = range.first.toString()
                                toChapterInput = range.second.toString()
                            }
                        },
                        isPill = true,
                        shadowOffset = if (isSel) 2.dp else 1.dp,
                        pressDepth = 1.2.dp,
                        borderWidth = if (isSel) 1.5.dp else 1.1.dp,
                        containerColor = if (isSel) IosBlue else trayBg,
                        borderColor = borderCol,
                        shadowColor = shadowCol,
                        modifier = Modifier.height(29.dp)
                    ) {
                        Text(
                            text = label,
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = if (isSel) Color.White else primaryInk,
                            modifier = Modifier.padding(horizontal = 10.dp)
                        )
                    }
                }
            }
        }

        // 3. Thanh tiến trình tải & trạng thái thời gian thực
        AnimatedVisibility(
            visible = isBusy || htmlState.statusMessage.isNotBlank() || !htmlState.errorMessage.isNullOrBlank()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(paperBg)
                    .border(
                        width = 1.4.dp,
                        color = when (htmlState.phase) {
                            WdePureHtmlPhase.COMPLETED -> IosGreen
                            WdePureHtmlPhase.ERROR -> IosRed
                            else -> borderCol
                        },
                        shape = RoundedCornerShape(14.dp)
                    )
                    .padding(11.dp)
                    .testTag("wde_pure_html_progress_card"),
                verticalArrangement = Arrangement.spacedBy(7.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(7.dp)
                ) {
                    when (htmlState.phase) {
                        WdePureHtmlPhase.COMPLETED -> Icon(
                            imageVector = Icons.Rounded.CheckCircle,
                            contentDescription = null,
                            tint = IosGreen,
                            modifier = Modifier.size(18.dp)
                        )
                        WdePureHtmlPhase.ERROR -> Icon(
                            imageVector = Icons.Rounded.ErrorOutline,
                            contentDescription = null,
                            tint = IosRed,
                            modifier = Modifier.size(18.dp)
                        )
                        else -> if (isBusy) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.2.dp,
                                color = IosBlue
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Rounded.Download,
                                contentDescription = null,
                                tint = IosBlue,
                                modifier = Modifier.size(17.dp)
                            )
                        }
                    }

                    Text(
                        text = htmlState.errorMessage?.takeIf { it.isNotBlank() }
                            ?: htmlState.statusMessage.ifBlank { "Sẵn sàng tải truyện thuần HTML" },
                        fontSize = 11.5.sp,
                        lineHeight = 15.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (htmlState.phase == WdePureHtmlPhase.ERROR) IosRed else primaryInk,
                        modifier = Modifier.weight(1f)
                    )

                    if (htmlState.phase == WdePureHtmlPhase.DOWNLOADING && htmlState.totalToDownload > 0) {
                        Text(
                            text = "${(htmlState.progressFraction * 100).toInt()}%",
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = IosBlue
                        )
                    }
                }

                if (isBusy) {
                    if (htmlState.phase == WdePureHtmlPhase.INSPECTING_TOC || htmlState.phase == WdePureHtmlPhase.PACKAGING) {
                        LinearProgressIndicator(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(7.dp)
                                .clip(RoundedCornerShape(50))
                                .testTag("wde_pure_html_progress_bar"),
                            color = if (htmlState.phase == WdePureHtmlPhase.PACKAGING) IosGreen else IosBlue,
                            trackColor = borderCol.copy(alpha = 0.14f),
                            strokeCap = StrokeCap.Round
                        )
                    } else {
                        LinearProgressIndicator(
                            progress = { htmlState.progressFraction },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(7.dp)
                                .clip(RoundedCornerShape(50))
                                .testTag("wde_pure_html_progress_bar"),
                            color = IosBlue,
                            trackColor = borderCol.copy(alpha = 0.14f),
                            strokeCap = StrokeCap.Round
                        )
                    }

                    if (htmlState.phase == WdePureHtmlPhase.DOWNLOADING) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "Đã tải ${htmlState.currentDownloadedCount}/${htmlState.totalToDownload} • Thành công: ${htmlState.succeededCount}",
                                fontSize = 10.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = secondaryInk
                            )
                            if (htmlState.skippedCount > 0) {
                                Text(
                                    text = "Bỏ qua: ${htmlState.skippedCount}",
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = IosOrange
                                )
                            }
                        }
                    }
                }

                if (htmlState.phase == WdePureHtmlPhase.COMPLETED && htmlState.savedDeviceDisplayPath.isNotBlank()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(IosGreen.copy(alpha = 0.13f))
                            .border(1.dp, IosGreen.copy(alpha = 0.45f), RoundedCornerShape(10.dp))
                            .padding(horizontal = 9.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Folder,
                            contentDescription = null,
                            tint = IosGreen,
                            modifier = Modifier.size(15.dp)
                        )
                        Text(
                            text = "Đã lưu máy: ${htmlState.savedDeviceDisplayPath}",
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = primaryInk,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                    }

                    val bookId = htmlState.savedBookId
                    if (!bookId.isNullOrBlank()) {
                        NeoBrutalistPressBox(
                            onClick = { onOpenBookById(bookId) },
                            isPill = true,
                            shadowOffset = 2.dp,
                            pressDepth = 1.5.dp,
                            borderWidth = 1.4.dp,
                            containerColor = IosGreen,
                            borderColor = borderCol,
                            shadowColor = shadowCol,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(42.dp)
                                .testTag("wde_pure_html_open_book_button")
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.AutoStories,
                                    contentDescription = "Đọc ngay",
                                    tint = Color.White,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = "Mở đọc ngay (${htmlState.savedChapterCount} chương)",
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = Color.White
                                )
                            }
                        }
                    }
                }
            }
        }

        // 4. Nút Bắt đầu / Hủy
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (isBusy) {
                NeoBrutalistPressBox(
                    onClick = { WdePureHtmlJsoupScraper.cancelScraping() },
                    isPill = true,
                    shadowOffset = 2.5.dp,
                    pressDepth = 1.8.dp,
                    borderWidth = 1.5.dp,
                    containerColor = IosRed,
                    borderColor = borderCol,
                    shadowColor = shadowCol,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("wde_pure_html_cancel_button")
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Cancel,
                            contentDescription = "Hủy quét HTML",
                            tint = Color.White,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = "Hủy tải HTML",
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = Color.White
                        )
                    }
                }
            } else {
                NeoBrutalistPressBox(
                    onClick = {
                        WdePureHtmlJsoupScraper.startScraping(
                            context = context,
                            rawUrl = tocUrlInput,
                            fromChapter = parsedFrom,
                            toChapter = parsedTo,
                            customBookTitle = bookTitleInput,
                            appendTarget = appendTargetBook?.let {
                                WdeAppendTarget(
                                    bookId = it.id,
                                    bookTitle = it.title,
                                    existingChapterCount = it.chapterCount
                                )
                            },
                            onBookImported = onBookImported
                        )
                    },
                    isPill = true,
                    shadowOffset = 2.5.dp,
                    pressDepth = 1.8.dp,
                    borderWidth = 1.5.dp,
                    containerColor = if (tocUrlInput.isNotBlank()) IosOrange else trayBg,
                    borderColor = borderCol,
                    shadowColor = shadowCol,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("wde_pure_html_start_button")
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Download,
                            contentDescription = "Bắt đầu quét thuần HTML",
                            tint = if (tocUrlInput.isNotBlank()) NeoInkLight else secondaryInk,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = if (appendTargetBook != null) {
                                "Bắt đầu gộp chương $parsedFrom–$parsedTo (Jsoup)"
                            } else {
                                "Bắt đầu tải & đóng gói EPUB"
                            },
                            fontSize = 13.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = if (tocUrlInput.isNotBlank()) NeoInkLight else secondaryInk,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}
