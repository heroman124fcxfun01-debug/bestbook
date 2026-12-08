package com.example.ui.screens

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CollectionsBookmark
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.FormatListBulleted
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.LibraryAddCheck
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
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
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.ui.components.BookCoverGenerator
import com.example.ui.components.BookCoverTemplate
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
import com.example.wde.WdeAutoTocItem
import com.example.wde.WdeCollectRangeConfig
import com.example.wde.WdeCollectRangeMode
import com.example.wde.WdeCoverChoice
import com.example.wde.WdeDetectedPageType
import com.example.wde.WdeDetectedStory
import com.example.wde.WdeScraperEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private val WDE_QUICK_GENRES = listOf(
    "Tiên Hiệp",
    "Huyền Huyễn",
    "Đô Thị",
    "Ngôn Tình",
    "Kiếm Hiệp",
    "Khoa Huyễn",
    "Lịch Sử",
    "Văn Học"
)

/**
 * Hộp thoại nổi khối chọn phạm vi gom chương nhanh từ trang truyện (KHÔNG qua CleanBook):
 * - Tất cả chương
 * - Từ chương X đến Y
 * - 50 chương tiếp
 * - 100 chương tiếp
 */
@Composable
fun WdeCollectRangeDialog(
    detectedStory: WdeDetectedStory?,
    fallbackTitle: String,
    onDismiss: () -> Unit,
    onStartCollect: (WdeCollectRangeConfig) -> Unit
) {
    val paperBg = neoPaperSurfaceColor()
    val trayBg = neoSecondaryPaperColor()
    val borderCol = neoInkBorderColor()
    val shadowCol = neoHardShadowColor()
    val primaryInk = MaterialTheme.colorScheme.onSurface
    val secondaryInk = MaterialTheme.colorScheme.onSurfaceVariant

    val totalKnownChapters = detectedStory?.chapters?.size ?: 0
    val displayTitle = detectedStory?.bookTitle?.ifBlank { null }
        ?: fallbackTitle.ifBlank { "Truyện đang mở" }

    var selectedMode by remember {
        mutableStateOf(
            if (totalKnownChapters in 1..120) WdeCollectRangeMode.ALL
            else WdeCollectRangeMode.NEXT_50
        )
    }
    var fromChapterText by remember { mutableStateOf("1") }
    var toChapterText by remember {
        mutableStateOf(
            if (totalKnownChapters > 0) totalKnownChapters.coerceAtMost(100).toString() else "50"
        )
    }

    val currentDensity = LocalDensity.current
    val clampedDensity = remember(currentDensity) {
        Density(
            density = currentDensity.density,
            fontScale = currentDensity.fontScale.coerceAtMost(1.05f)
        )
    }

    Dialog(
        onDismissRequest = onDismiss,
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
                        onClick = onDismiss
                    )
                    .padding(horizontal = 16.dp, vertical = 18.dp),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .widthIn(max = 520.dp)
                        .fillMaxWidth()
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
                        .testTag("wde_collect_range_dialog")
                ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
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
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(IosBlue.copy(alpha = 0.16f))
                            .border(1.4.dp, borderCol, CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Download,
                            contentDescription = null,
                            tint = IosBlue,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Gom chương nhanh",
                            fontSize = 15.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = primaryInk,
                            maxLines = 1
                        )
                        Text(
                            text = displayTitle,
                            fontSize = 11.5.sp,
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
                            .testTag("wde_collect_range_close_button"),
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

                // Story Detection Summary Badge
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(trayBg)
                        .border(1.2.dp, borderCol.copy(alpha = 0.7f), RoundedCornerShape(12.dp))
                        .padding(horizontal = 11.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.CollectionsBookmark,
                        contentDescription = null,
                        tint = IosGreen,
                        modifier = Modifier.size(16.dp)
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = when {
                                totalKnownChapters > 0 -> "Đã nhận diện mục lục: $totalKnownChapters chương"
                                detectedStory?.pageType == WdeDetectedPageType.CHAPTER ->
                                    "Đang ở trang đọc chương • Sẽ tự lần theo Chương sau"
                                else -> "Gom trực tiếp từ trang hiện tại"
                            },
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = primaryInk,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "Gom nguyên văn bản gốc (giữ Cookie WebView • không qua CleanBook)",
                            fontSize = 10.sp,
                            color = secondaryInk,
                            maxLines = 2
                        )
                    }
                }

                // 4 Range Mode Option Blocks
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    WdeRangeModeOptionRow(
                        title = if (totalKnownChapters > 0) "Tất cả chương ($totalKnownChapters chương)" else "Tất cả chương liên tiếp",
                        subtitle = "Gom toàn bộ danh sách chương tìm thấy",
                        selected = selectedMode == WdeCollectRangeMode.ALL,
                        onClick = { selectedMode = WdeCollectRangeMode.ALL },
                        testTag = "wde_range_mode_all"
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        WdeRangeModeCompactChip(
                            title = "50 chương tiếp",
                            selected = selectedMode == WdeCollectRangeMode.NEXT_50,
                            onClick = { selectedMode = WdeCollectRangeMode.NEXT_50 },
                            modifier = Modifier.weight(1f),
                            testTag = "wde_range_mode_next_50"
                        )
                        WdeRangeModeCompactChip(
                            title = "100 chương tiếp",
                            selected = selectedMode == WdeCollectRangeMode.NEXT_100,
                            onClick = { selectedMode = WdeCollectRangeMode.NEXT_100 },
                            modifier = Modifier.weight(1f),
                            testTag = "wde_range_mode_next_100"
                        )
                    }

                    WdeRangeModeOptionRow(
                        title = "Từ chương X đến Y",
                        subtitle = if (totalKnownChapters > 0) "Chọn khoảng cụ thể trong $totalKnownChapters chương" else "Nhập số chương bắt đầu và kết thúc",
                        selected = selectedMode == WdeCollectRangeMode.CUSTOM_RANGE,
                        onClick = { selectedMode = WdeCollectRangeMode.CUSTOM_RANGE },
                        testTag = "wde_range_mode_custom"
                    )

                    if (selectedMode == WdeCollectRangeMode.CUSTOM_RANGE) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 2.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            WdeNumericRangeField(
                                label = "Từ chương",
                                value = fromChapterText,
                                onValueChange = { input ->
                                    fromChapterText = input.filter { it.isDigit() }.take(5)
                                },
                                modifier = Modifier.weight(1f),
                                testTag = "wde_range_from_input"
                            )
                            Text(
                                text = "→",
                                fontSize = 15.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = primaryInk,
                                modifier = Modifier.padding(top = 14.dp)
                            )
                            WdeNumericRangeField(
                                label = "Đến chương",
                                value = toChapterText,
                                onValueChange = { input ->
                                    toChapterText = input.filter { it.isDigit() }.take(5)
                                },
                                modifier = Modifier.weight(1f),
                                testTag = "wde_range_to_input"
                            )
                        }
                    }
                }

                // Bottom Action Buttons
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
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
                            .weight(0.9f)
                            .height(44.dp)
                            .testTag("wde_collect_range_cancel_button")
                    ) {
                        Text(
                            text = "Hủy",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            color = primaryInk
                        )
                    }

                    NeoBrutalistPressBox(
                        onClick = {
                            val fromVal = (fromChapterText.toIntOrNull() ?: 1).coerceAtLeast(1)
                            val rawTo = (toChapterText.toIntOrNull() ?: (fromVal + 49)).coerceAtLeast(fromVal)
                            val clampedTo = if (totalKnownChapters > 0) {
                                rawTo.coerceAtMost(totalKnownChapters).coerceAtLeast(fromVal.coerceAtMost(totalKnownChapters))
                            } else {
                                rawTo
                            }
                            onStartCollect(
                                WdeCollectRangeConfig(
                                    mode = selectedMode,
                                    fromChapter = fromVal,
                                    toChapter = clampedTo
                                )
                            )
                        },
                        isPill = true,
                        shadowOffset = 2.5.dp,
                        pressDepth = 1.5.dp,
                        borderWidth = 1.5.dp,
                        containerColor = IosBlue,
                        borderColor = borderCol,
                        shadowColor = shadowCol,
                        modifier = Modifier
                            .weight(1.35f)
                            .height(44.dp)
                            .testTag("wde_collect_range_start_button")
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.padding(horizontal = 8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.AutoAwesome,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = "Bắt đầu gom",
                                fontSize = 13.sp,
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
            }
        }
    }
}

/**
 * Hộp thoại Lưu Sách nổi khối sau khi gom xong chương:
 * - Chỉnh sửa Tên sách, Tên tác giả (tự điền từ web), Thể loại
 * - Xem trước ảnh bìa trực tiếp:
 *   + Ảnh bìa gốc từ web (`og:image`)
 *   + 5 mẫu bìa vẽ sẵn của PHẦN 1 (`BookCoverGenerator`) cập nhật theo thời gian thực khi gõ
 *   + Chọn ảnh từ thư viện máy qua Android Photo Picker (không cần cấp quyền bộ nhớ)
 * - Bấm "Lưu vào thư viện" -> đóng gói EPUB chuẩn (PHẦN 4) và lưu thẳng vào Thư viện (PHẦN 1)
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun WdeSaveBookDialog(
    initialTitle: String,
    initialAuthor: String,
    initialGenre: String,
    initialCoverUrl: String,
    chapterCount: Int,
    autoTocPreview: List<WdeAutoTocItem> = emptyList(),
    onDismiss: () -> Unit,
    onConfirmSave: (
        title: String,
        author: String,
        genre: String,
        coverChoice: WdeCoverChoice,
        webCoverBytes: ByteArray?,
        customCoverUri: Uri?
    ) -> Unit
) {
    val context = LocalContext.current
    val paperBg = neoPaperSurfaceColor()
    val trayBg = neoSecondaryPaperColor()
    val borderCol = neoInkBorderColor()
    val shadowCol = neoHardShadowColor()
    val primaryInk = MaterialTheme.colorScheme.onSurface
    val secondaryInk = MaterialTheme.colorScheme.onSurfaceVariant

    var titleText by remember(initialTitle) { mutableStateOf(initialTitle) }
    var authorText by remember(initialAuthor) { mutableStateOf(initialAuthor) }
    var genreText by remember(initialGenre) { mutableStateOf(initialGenre) }

    var webCoverBytes by remember(initialCoverUrl) { mutableStateOf<ByteArray?>(null) }
    var webCoverBitmap by remember(initialCoverUrl) { mutableStateOf<Bitmap?>(null) }
    var isLoadingWebCover by remember(initialCoverUrl) { mutableStateOf(initialCoverUrl.isNotBlank()) }

    var selectedGalleryUri by remember { mutableStateOf<Uri?>(null) }
    var galleryBitmap by remember { mutableStateOf<Bitmap?>(null) }

    var coverChoice by remember(initialCoverUrl) {
        mutableStateOf<WdeCoverChoice>(
            if (initialCoverUrl.isNotBlank()) WdeCoverChoice.WebOriginal
            else WdeCoverChoice.BuiltInTemplate(BookCoverTemplate.CLASSIC_PAPER)
        )
    }

    // Download web cover preview bytes sharing WebView's cookies & User-Agent
    LaunchedEffect(initialCoverUrl) {
        if (initialCoverUrl.isBlank()) {
            isLoadingWebCover = false
            return@LaunchedEffect
        }
        isLoadingWebCover = true
        val bytes = WdeScraperEngine.fetchWebCoverBytes(initialCoverUrl)
        val decoded = if (bytes != null) {
            withContext(Dispatchers.Default) {
                runCatching { BitmapFactory.decodeByteArray(bytes, 0, bytes.size) }.getOrNull()
            }
        } else {
            null
        }
        webCoverBytes = bytes
        webCoverBitmap = decoded
        isLoadingWebCover = false
        if (decoded == null && coverChoice is WdeCoverChoice.WebOriginal) {
            coverChoice = WdeCoverChoice.BuiltInTemplate(BookCoverTemplate.CLASSIC_PAPER)
        }
    }

    // Zero-permission Android Photo Picker for device gallery cover image
    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            selectedGalleryUri = uri
            coverChoice = WdeCoverChoice.DeviceGallery
        }
    }

    // Decode gallery preview bitmap when user picks a photo
    LaunchedEffect(selectedGalleryUri) {
        val uri = selectedGalleryUri ?: return@LaunchedEffect
        galleryBitmap = withContext(Dispatchers.IO) {
            runCatching {
                context.contentResolver.openInputStream(uri)?.use { stream ->
                    val opts = BitmapFactory.Options().apply { inSampleSize = 2 }
                    BitmapFactory.decodeStream(stream, null, opts)
                }
            }.getOrNull()
        }
    }

    // Live-rendered Canvas cover preview from PHẦN 1 BookCoverGenerator (hỗ trợ cả mẫu giữ ảnh gốc 3D/khung)
    val activeTemplate = (coverChoice as? WdeCoverChoice.BuiltInTemplate)?.template
        ?: BookCoverTemplate.CLASSIC_PAPER
    val activeBaseBitmap = galleryBitmap ?: webCoverBitmap
    var liveTemplateBitmap by remember { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(activeTemplate, titleText, authorText, genreText, activeBaseBitmap) {
        liveTemplateBitmap = withContext(Dispatchers.Default) {
            BookCoverGenerator.renderCoverBitmap(
                template = activeTemplate,
                title = titleText.ifBlank { "Tựa truyện mới" },
                author = authorText.ifBlank { "Sưu tầm Web" },
                genre = genreText,
                widthPx = 280,
                heightPx = 408,
                baseCoverBitmap = if (activeTemplate.preservesBaseCover) activeBaseBitmap else null
            )
        }
    }

    val previewBitmap: Bitmap? = when (coverChoice) {
        WdeCoverChoice.WebOriginal -> webCoverBitmap ?: liveTemplateBitmap
        is WdeCoverChoice.BuiltInTemplate -> liveTemplateBitmap
        WdeCoverChoice.DeviceGallery -> galleryBitmap ?: liveTemplateBitmap
    }

    val currentDensity = LocalDensity.current
    val clampedDensity = remember(currentDensity) {
        Density(
            density = currentDensity.density,
            fontScale = currentDensity.fontScale.coerceAtMost(1.05f)
        )
    }

    Dialog(
        onDismissRequest = onDismiss,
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
                        onClick = onDismiss
                    )
                    .padding(horizontal = 16.dp, vertical = 18.dp),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .widthIn(max = 520.dp)
                        .fillMaxWidth()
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
                        .testTag("wde_save_book_dialog")
                ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 650.dp)
                    .verticalScroll(rememberScrollState())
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
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(IosGreen.copy(alpha = 0.16f))
                            .border(1.4.dp, borderCol, CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.LibraryAddCheck,
                            contentDescription = null,
                            tint = IosGreen,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Lưu truyện vào Thư viện",
                            fontSize = 15.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = primaryInk,
                            maxLines = 1
                        )
                        Text(
                            text = "Đã gom $chapterCount chương gốc • Đóng gói EPUB chuẩn",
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
                            .testTag("wde_save_book_close_button"),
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

                // Cover Preview + Source Selector Row
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    // Live Cover Preview Block
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(0.28f)
                            .widthIn(min = 74.dp, max = 98.dp)
                            .aspectRatio(0.69f)
                            .neoHardOffsetShadow(
                                cornerRadius = 12.dp,
                                offsetX = 3.dp,
                                offsetY = 3.dp,
                                shadowColor = shadowCol
                            )
                            .clip(RoundedCornerShape(12.dp))
                            .background(trayBg)
                            .border(1.6.dp, borderCol, RoundedCornerShape(12.dp))
                            .testTag("wde_save_cover_preview"),
                        contentAlignment = Alignment.Center
                    ) {
                        if (coverChoice is WdeCoverChoice.WebOriginal && isLoadingWebCover) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(22.dp),
                                strokeWidth = 2.2.dp,
                                color = IosBlue
                            )
                        } else if (previewBitmap != null) {
                            Image(
                                bitmap = previewBitmap.asImageBitmap(),
                                contentDescription = "Xem trước ảnh bìa sách",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                        }

                        // Small source label tag at bottom of cover preview
                        val badgeLabel = when (coverChoice) {
                            WdeCoverChoice.WebOriginal -> "Bìa web"
                            is WdeCoverChoice.BuiltInTemplate -> activeTemplate.shortLabel
                            WdeCoverChoice.DeviceGallery -> "Thư viện ảnh"
                        }
                        Box(
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .padding(bottom = 5.dp)
                                .clip(RoundedCornerShape(50))
                                .background(Color.Black.copy(alpha = 0.72f))
                                .padding(horizontal = 7.dp, vertical = 2.dp)
                        ) {
                            Text(
                                text = badgeLabel,
                                fontSize = 9.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color.White,
                                maxLines = 1
                            )
                        }
                    }

                    // Cover Source Controls (Web Original, Photo Picker, 5 Templates)
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(7.dp)
                    ) {
                        Text(
                            text = "Chọn ảnh bìa",
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = primaryInk
                        )

                        // Row of 2 special source pills: Ảnh bìa web + Chọn từ máy
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            val hasWebCover = webCoverBitmap != null || isLoadingWebCover
                            val webSelected = coverChoice is WdeCoverChoice.WebOriginal
                            NeoBrutalistPressBox(
                                onClick = {
                                    if (hasWebCover) coverChoice = WdeCoverChoice.WebOriginal
                                },
                                enabled = hasWebCover,
                                cornerRadius = 10.dp,
                                shadowOffset = 2.dp,
                                pressDepth = 1.5.dp,
                                borderWidth = 1.3.dp,
                                containerColor = if (webSelected) IosBlue else trayBg,
                                borderColor = borderCol,
                                shadowColor = shadowCol,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(34.dp)
                                    .testTag("wde_cover_source_web")
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                    modifier = Modifier.padding(horizontal = 6.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Public,
                                        contentDescription = null,
                                        tint = if (webSelected) Color.White else if (hasWebCover) primaryInk else secondaryInk.copy(alpha = 0.45f),
                                        modifier = Modifier.size(13.dp)
                                    )
                                    Text(
                                        text = if (hasWebCover) "Bìa web" else "Không có",
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = if (webSelected) Color.White else if (hasWebCover) primaryInk else secondaryInk.copy(alpha = 0.45f),
                                        maxLines = 1,
                                        softWrap = true,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f, fill = false)
                                    )
                                }
                            }

                            val gallerySelected = coverChoice is WdeCoverChoice.DeviceGallery
                            NeoBrutalistPressBox(
                                onClick = {
                                    photoPickerLauncher.launch(
                                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                    )
                                },
                                cornerRadius = 10.dp,
                                shadowOffset = 2.dp,
                                pressDepth = 1.5.dp,
                                borderWidth = 1.3.dp,
                                containerColor = if (gallerySelected) IosOrange else trayBg,
                                borderColor = borderCol,
                                shadowColor = shadowCol,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(34.dp)
                                    .testTag("wde_cover_source_gallery")
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                    modifier = Modifier.padding(horizontal = 6.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Image,
                                        contentDescription = null,
                                        tint = if (gallerySelected) NeoInkLight else primaryInk,
                                        modifier = Modifier.size(13.dp)
                                    )
                                    Text(
                                        text = "Ảnh máy",
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = if (gallerySelected) NeoInkLight else primaryInk,
                                        maxLines = 1,
                                        softWrap = true,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f, fill = false)
                                    )
                                }
                            }
                        }

                        // Mẫu giữ nguyên ảnh bìa cũ (3D, nổi 3D, poster, hoàng kim, triển lãm...) khi đã có ảnh web hoặc ảnh máy
                        if (activeBaseBitmap != null) {
                            val photoTemplates = remember {
                                BookCoverTemplate.entries.filter { it.preservesBaseCover }
                            }
                            Text(
                                text = "Mẫu giữ nguyên ảnh bìa (3D & khung):",
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                color = IosBlue
                            )
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(5.dp),
                                verticalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                photoTemplates.forEach { tpl ->
                                    val isSel = (coverChoice as? WdeCoverChoice.BuiltInTemplate)?.template == tpl
                                    Row(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(50))
                                            .background(if (isSel) IosBlue else trayBg)
                                            .border(
                                                width = if (isSel) 1.5.dp else 1.1.dp,
                                                color = borderCol,
                                                shape = RoundedCornerShape(50)
                                            )
                                            .clickable {
                                                coverChoice = WdeCoverChoice.BuiltInTemplate(tpl)
                                            }
                                            .padding(horizontal = 7.dp, vertical = 5.dp)
                                            .testTag("wde_cover_template_${tpl.id}"),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(11.dp)
                                                .clip(CircleShape)
                                                .background(Color(tpl.swatchHex))
                                                .border(1.dp, Color(tpl.accentHex), CircleShape)
                                        )
                                        Text(
                                            text = tpl.shortLabel,
                                            fontSize = 9.5.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = if (isSel) Color.White else primaryInk,
                                            maxLines = 1
                                        )
                                    }
                                }
                            }
                        }

                        // 5 Built-in BookCoverTemplate Chips (PHẦN 1 shared generator)
                        Text(
                            text = "5 mẫu bìa vẽ mới:",
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            color = secondaryInk
                        )

                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                            verticalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            BookCoverTemplate.entries.filterNot { it.preservesBaseCover }.forEach { tpl ->
                                val isSel = (coverChoice as? WdeCoverChoice.BuiltInTemplate)?.template == tpl
                                Row(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(50))
                                        .background(if (isSel) IosBlue else trayBg)
                                        .border(
                                            width = if (isSel) 1.5.dp else 1.1.dp,
                                            color = borderCol,
                                            shape = RoundedCornerShape(50)
                                        )
                                        .clickable {
                                            coverChoice = WdeCoverChoice.BuiltInTemplate(tpl)
                                        }
                                        .padding(horizontal = 7.dp, vertical = 5.dp)
                                        .testTag("wde_cover_template_${tpl.id}"),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(11.dp)
                                            .clip(CircleShape)
                                            .background(Color(tpl.swatchHex))
                                            .border(1.dp, Color(tpl.accentHex), CircleShape)
                                    )
                                    Text(
                                        text = tpl.shortLabel,
                                        fontSize = 9.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = if (isSel) Color.White else primaryInk,
                                        maxLines = 1
                                    )
                                }
                            }
                        }
                    }
                }

                // Xem trước Mục lục tự động (phát hiện Chương, Phần & chữ to mục đề đầu)
                if (autoTocPreview.isNotEmpty()) {
                    var tocExpanded by remember { mutableStateOf(false) }
                    val visibleItems = remember(autoTocPreview, tocExpanded) {
                        if (tocExpanded) autoTocPreview.take(30) else autoTocPreview.take(4)
                    }
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(trayBg)
                            .border(1.3.dp, borderCol.copy(alpha = 0.7f), RoundedCornerShape(14.dp))
                            .padding(horizontal = 11.dp, vertical = 9.dp)
                            .testTag("wde_save_auto_toc_card"),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { tocExpanded = !tocExpanded }
                                .testTag("wde_save_auto_toc_toggle"),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.FormatListBulleted,
                                contentDescription = "Mục lục tự động",
                                tint = IosBlue,
                                modifier = Modifier.size(15.dp)
                            )
                            Text(
                                text = "Mục lục tự động (${autoTocPreview.size} mục)",
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = primaryInk,
                                modifier = Modifier.weight(1f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (autoTocPreview.size > 4) {
                                Icon(
                                    imageVector = if (tocExpanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                                    contentDescription = if (tocExpanded) "Thu gọn mục lục" else "Mở rộng mục lục",
                                    tint = secondaryInk,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                        visibleItems.forEach { item ->
                            val badgeColor = when (item.kind) {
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
                                        .size(6.dp)
                                        .clip(CircleShape)
                                        .background(badgeColor)
                                )
                                Text(
                                    text = item.title,
                                    fontSize = 10.5.sp,
                                    fontWeight = if (item.kind == "part") FontWeight.ExtraBold else FontWeight.SemiBold,
                                    color = primaryInk,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                        if (!tocExpanded && autoTocPreview.size > 4) {
                            Text(
                                text = "+ ${autoTocPreview.size - 4} mục khác (chạm để xem thêm)",
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                color = IosBlue,
                                modifier = Modifier.clickable { tocExpanded = true }
                            )
                        }
                    }
                }

                HorizontalDivider(thickness = 1.dp, color = borderCol.copy(alpha = 0.2f))

                // Editable Metadata Inputs (Tên sách, Tác giả, Thể loại)
                WdeLabeledTextField(
                    label = "Tên sách",
                    value = titleText,
                    placeholder = "Nhập tên truyện…",
                    onValueChange = { titleText = it },
                    testTag = "wde_save_book_title_input"
                )

                WdeLabeledTextField(
                    label = "Tên tác giả",
                    value = authorText,
                    placeholder = "Nhập tên tác giả…",
                    onValueChange = { authorText = it },
                    testTag = "wde_save_book_author_input"
                )

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    WdeLabeledTextField(
                        label = "Thể loại",
                        value = genreText,
                        placeholder = "VD: Tiên Hiệp, Huyền Huyễn, Đô Thị…",
                        onValueChange = { genreText = it },
                        testTag = "wde_save_book_genre_input"
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                        verticalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        WDE_QUICK_GENRES.forEach { g ->
                            val isSelected = genreText.equals(g, ignoreCase = true)
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(50))
                                    .background(if (isSelected) IosOrange else trayBg)
                                    .border(1.dp, borderCol.copy(alpha = if (isSelected) 1f else 0.55f), RoundedCornerShape(50))
                                    .clickable { genreText = g }
                                    .padding(horizontal = 8.dp, vertical = 4.dp)
                            ) {
                                Text(
                                    text = g,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (isSelected) NeoInkLight else primaryInk,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }

                // Bottom Save Actions
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 2.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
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
                            .weight(0.85f)
                            .height(46.dp)
                            .testTag("wde_save_book_later_button")
                    ) {
                        Text(
                            text = "Để sau",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            color = primaryInk
                        )
                    }

                    NeoBrutalistPressBox(
                        onClick = {
                            val effectiveChoice = when (coverChoice) {
                                WdeCoverChoice.WebOriginal -> if (webCoverBytes != null) {
                                    WdeCoverChoice.WebOriginal
                                } else {
                                    WdeCoverChoice.BuiltInTemplate(BookCoverTemplate.CLASSIC_PAPER)
                                }
                                WdeCoverChoice.DeviceGallery -> if (selectedGalleryUri != null) {
                                    WdeCoverChoice.DeviceGallery
                                } else {
                                    WdeCoverChoice.BuiltInTemplate(BookCoverTemplate.CLASSIC_PAPER)
                                }
                                is WdeCoverChoice.BuiltInTemplate -> coverChoice
                            }
                            onConfirmSave(
                                titleText.trim().ifBlank { initialTitle.ifBlank { "Truyện Web EPUB" } },
                                authorText.trim().ifBlank { initialAuthor.ifBlank { "Sưu tầm Web" } },
                                genreText.trim(),
                                effectiveChoice,
                                webCoverBytes,
                                selectedGalleryUri
                            )
                        },
                        isPill = true,
                        shadowOffset = 3.dp,
                        pressDepth = 2.dp,
                        borderWidth = 1.5.dp,
                        containerColor = IosGreen,
                        borderColor = borderCol,
                        shadowColor = shadowCol,
                        modifier = Modifier
                            .weight(1.45f)
                            .height(46.dp)
                            .testTag("wde_save_book_confirm_button")
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.padding(horizontal = 8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Check,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(17.dp)
                            )
                            Text(
                                text = "Lưu vào thư viện",
                                fontSize = 13.sp,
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
            }
        }
    }
}

@Composable
private fun WdeRangeModeOptionRow(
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
        cornerRadius = 14.dp,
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
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(18.dp)
                    .clip(CircleShape)
                    .background(if (selected) IosBlue else Color.Transparent)
                    .border(1.5.dp, if (selected) borderCol else secondaryInk, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                if (selected) {
                    Icon(
                        imageVector = Icons.Rounded.Check,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(12.dp)
                    )
                }
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = primaryInk,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = subtitle,
                    fontSize = 10.5.sp,
                    color = secondaryInk,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun WdeRangeModeCompactChip(
    title: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    testTag: String
) {
    val trayBg = neoSecondaryPaperColor()
    val borderCol = neoInkBorderColor()
    val shadowCol = neoHardShadowColor()
    val primaryInk = MaterialTheme.colorScheme.onSurface

    NeoBrutalistPressBox(
        onClick = onClick,
        cornerRadius = 12.dp,
        shadowOffset = if (selected) 2.5.dp else 1.5.dp,
        pressDepth = 1.5.dp,
        borderWidth = if (selected) 1.6.dp else 1.2.dp,
        containerColor = if (selected) IosBlue else trayBg,
        borderColor = borderCol,
        shadowColor = shadowCol,
        modifier = modifier
            .height(40.dp)
            .testTag(testTag)
    ) {
        Text(
            text = title,
            fontSize = 12.sp,
            fontWeight = FontWeight.ExtraBold,
            color = if (selected) Color.White else primaryInk,
            maxLines = 1
        )
    }
}

@Composable
private fun WdeNumericRangeField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    testTag: String
) {
    val trayBg = neoSecondaryPaperColor()
    val borderCol = neoInkBorderColor()
    val primaryInk = MaterialTheme.colorScheme.onSurface
    val secondaryInk = MaterialTheme.colorScheme.onSurfaceVariant

    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Text(
            text = label,
            fontSize = 10.5.sp,
            fontWeight = FontWeight.Bold,
            color = secondaryInk
        )
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(trayBg)
                .border(1.4.dp, borderCol, RoundedCornerShape(12.dp))
                .padding(horizontal = 12.dp, vertical = 9.dp)
        ) {
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                textStyle = TextStyle(
                    fontSize = 13.5.sp,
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
}

@Composable
private fun WdeLabeledTextField(
    label: String,
    value: String,
    placeholder: String,
    onValueChange: (String) -> Unit,
    testTag: String
) {
    val trayBg = neoSecondaryPaperColor()
    val borderCol = neoInkBorderColor()
    val primaryInk = MaterialTheme.colorScheme.onSurface
    val secondaryInk = MaterialTheme.colorScheme.onSurfaceVariant

    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            text = label,
            fontSize = 11.sp,
            fontWeight = FontWeight.ExtraBold,
            color = primaryInk
        )
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(trayBg)
                .border(1.4.dp, borderCol, RoundedCornerShape(12.dp))
                .padding(horizontal = 12.dp, vertical = 10.dp),
            contentAlignment = Alignment.CenterStart
        ) {
            if (value.isEmpty()) {
                Text(
                    text = placeholder,
                    fontSize = 12.sp,
                    color = secondaryInk.copy(alpha = 0.65f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                singleLine = true,
                textStyle = TextStyle(
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = primaryInk
                ),
                cursorBrush = SolidColor(IosBlue),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag(testTag)
            )
        }
    }
}
