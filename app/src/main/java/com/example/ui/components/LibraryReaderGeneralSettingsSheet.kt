package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoStories
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.FileUpload
import androidx.compose.material.icons.rounded.FontDownload
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.material.icons.rounded.TextFields
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.CustomImportedFont
import com.example.data.HorizontalPageEffect
import com.example.data.LibraryManager
import com.example.data.ReaderFontWeight
import com.example.data.ReaderPaperTheme
import com.example.data.ReaderPreferences
import com.example.data.ReaderScrollDirection
import com.example.ui.theme.IosBlue
import com.example.ui.theme.IosDarkBlue
import com.example.ui.theme.IosRed
import com.example.ui.theme.LocalIsDarkTheme
import com.example.ui.theme.ReaderBrownPaper
import com.example.ui.theme.ReaderCreamPaper
import com.example.ui.theme.ReaderDarkInk
import com.example.ui.theme.ReaderDarkPaper
import com.example.ui.theme.ReaderFontRegistry
import com.example.ui.theme.ReaderWhitePaper
import java.util.Locale
import kotlin.math.roundToInt

// ==================== PHẦN 2: CÀI ĐẶT ĐỌC SÁCH CHUNG (ĐỒNG BỘ 1-1 VỚI MENU + TRÌNH ĐỌC) ====================

/**
 * Hộp thoại **Cài đặt đọc sách** mở từ nút mắt xích trên màn hình Thư viện (`PHẦN 1`).
 * Chứa trọn bộ 1-1 các tùy chọn hiển thị đọc sách giống hệt menu `+` trong màn hình đọc sách (`PHẦN 2`),
 * lược bỏ hoàn toàn các mục âm thanh/giọng đọc (đã quy hoạch riêng tại tab Studio).
 * Mọi thay đổi được lưu chung và áp dụng đồng bộ cho tất cả sách trong Thư viện.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LibraryReaderGeneralSettingsSheet(
    readerPrefs: ReaderPreferences,
    customFonts: List<CustomImportedFont>,
    onSelectFont: (String) -> Unit,
    onSelectFontWeight: (ReaderFontWeight) -> Unit,
    onImportFontClick: () -> Unit,
    onDeleteCustomFont: (String) -> Unit,
    onSetFontSize: (Float) -> Unit,
    onAdjustFontSize: (Float) -> Unit,
    onSelectPaperTheme: (ReaderPaperTheme) -> Unit,
    onImportCustomPaperBgClick: () -> Unit,
    onClearCustomPaperBg: () -> Unit,
    onAdjustPageMargin: (Float) -> Unit,
    onSetTopMargin: (Float) -> Unit,
    onAdjustTopMargin: (Float) -> Unit,
    onSetBottomMargin: (Float) -> Unit,
    onAdjustBottomMargin: (Float) -> Unit,
    onAdjustLineHeight: (Float) -> Unit,
    onSetParagraphSpacing: (Float) -> Unit,
    onAdjustParagraphSpacing: (Float) -> Unit,
    onAdjustLetterSpacing: (Float) -> Unit,
    onSelectScrollDirection: (ReaderScrollDirection) -> Unit,
    onSelectHorizontalPageEffect: (HorizontalPageEffect) -> Unit,
    onSetPageTurnSpeed: (Float) -> Unit = {},
    onResetPageTurnSpeed: () -> Unit = {},
    onDismiss: () -> Unit
) {
    val isDark = LocalIsDarkTheme.current
    val sheetBg = MaterialTheme.colorScheme.background
    val cardBg = neoPaperSurfaceColor()
    val itemBg = neoSecondaryPaperColor()
    val borderCol = neoInkBorderColor()
    val hardShadow = neoHardShadowColor()
    val primaryInk = MaterialTheme.colorScheme.onSurface
    val secondaryInk = MaterialTheme.colorScheme.onSurfaceVariant
    val accentBlue = if (isDark) IosDarkBlue else IosBlue

    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val allFonts = remember(customFonts) { ReaderFontRegistry.allFontOptions(customFonts) }
    val currentPreviewFamily = remember(readerPrefs.fontId, customFonts) {
        ReaderFontRegistry.resolveFontFamily(readerPrefs.fontId, customFonts)
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp),
        containerColor = sheetBg,
        contentColor = primaryInk,
        scrimColor = Color(0x66000000)
    ) {
        val currentDensity = LocalDensity.current
        CompositionLocalProvider(
            LocalDensity provides Density(
                density = currentDensity.density,
                fontScale = currentDensity.fontScale.coerceAtMost(1.0f)
            )
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 4.dp)
                    .testTag("library_reader_general_settings_sheet")
            ) {
                // Header
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(32.dp)
                                .clip(CircleShape)
                                .background(accentBlue.copy(alpha = 0.14f))
                                .border(1.3.dp, borderCol, CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.AutoStories,
                                contentDescription = null,
                                tint = accentBlue,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                        Column {
                            Text(
                                text = "Cài đặt đọc sách",
                                fontSize = 15.5.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = primaryInk
                            )
                            Text(
                                text = "Lưu cấu hình chung & áp dụng đồng bộ cho tất cả sách",
                                fontSize = 10.sp,
                                color = secondaryInk
                            )
                        }
                    }

                    Ios3DCircleIconButton(
                        onClick = onDismiss,
                        size = 32.dp,
                        modifier = Modifier.testTag("library_general_settings_close_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Đóng Cài đặt đọc sách",
                            tint = primaryInk,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }

                HorizontalDivider(thickness = 1.dp, color = MaterialTheme.colorScheme.outline)

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 530.dp)
                        .verticalScroll(rememberScrollState())
                        .padding(vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    // =========================================================================
                    // 1. FONT CHỮ & ĐỘ ĐẬM CHỮ (3 MỨC: MẢNH / ĐẬM VỪA / ĐẬM)
                    // =========================================================================
                    NeoSettingsBlockCard(cardBg = cardBg, borderCol = borderCol) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                modifier = Modifier.weight(1f),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(7.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.FontDownload,
                                    contentDescription = null,
                                    tint = accentBlue,
                                    modifier = Modifier.size(16.dp)
                                )
                                Column {
                                    Text(
                                        text = "Font chữ đọc sách",
                                        fontSize = 12.5.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = primaryInk
                                    )
                                    Text(
                                        text = "Cuộn chọn font có sẵn hoặc nhập tệp .ttf / .otf",
                                        fontSize = 10.sp,
                                        color = secondaryInk
                                    )
                                }
                            }

                            NeoBrutalistPressBox(
                                onClick = onImportFontClick,
                                cornerRadius = 50.dp,
                                shadowOffset = 2.dp,
                                pressDepth = 1.5.dp,
                                borderWidth = 1.3.dp,
                                containerColor = accentBlue,
                                borderColor = borderCol,
                                shadowColor = hardShadow,
                                modifier = Modifier
                                    .height(31.dp)
                                    .testTag("general_import_font_button")
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.FileUpload,
                                        contentDescription = "Import font",
                                        tint = Color.White,
                                        modifier = Modifier.size(13.dp)
                                    )
                                    Text(
                                        text = "Import font",
                                        fontSize = 10.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = Color.White
                                    )
                                }
                            }
                        }

                        var pendingDeleteFontId by remember { mutableStateOf<String?>(null) }
                        LazyColumn(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(166.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(itemBg)
                                .border(1.1.dp, borderCol.copy(alpha = 0.65f), RoundedCornerShape(10.dp))
                                .testTag("general_font_scroll_window")
                        ) {
                            itemsIndexed(allFonts, key = { _, opt -> opt.id }) { idx, opt ->
                                val selected = readerPrefs.fontId == opt.id
                                val isConfirmingDelete = pendingDeleteFontId == opt.id
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .background(if (selected) accentBlue.copy(alpha = 0.14f) else Color.Transparent)
                                        .clickable {
                                            pendingDeleteFontId = null
                                            onSelectFont(opt.id)
                                        }
                                        .padding(horizontal = 11.dp, vertical = 8.dp)
                                        .testTag("general_font_option_${opt.id}"),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    val optFamily = remember(opt.id, customFonts) {
                                        ReaderFontRegistry.resolveFontFamily(opt.id, customFonts)
                                    }
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = opt.displayName,
                                            fontSize = 13.5.sp,
                                            fontFamily = optFamily,
                                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                            color = if (selected) accentBlue else primaryInk,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = if (opt.isCustom) "Font đã nhập • Tiếng Việt" else opt.subtitle,
                                            fontSize = 9.5.sp,
                                            color = secondaryInk,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        if (opt.isCustom) {
                                            Surface(
                                                shape = RoundedCornerShape(7.dp),
                                                color = if (isConfirmingDelete) IosRed else cardBg,
                                                border = BorderStroke(
                                                    1.dp,
                                                    if (isConfirmingDelete) borderCol else borderCol.copy(alpha = 0.55f)
                                                ),
                                                modifier = Modifier
                                                    .clip(RoundedCornerShape(7.dp))
                                                    .clickable {
                                                        if (isConfirmingDelete) {
                                                            pendingDeleteFontId = null
                                                            onDeleteCustomFont(opt.id)
                                                        } else {
                                                            pendingDeleteFontId = opt.id
                                                        }
                                                    }
                                                    .testTag("general_delete_custom_font_${opt.id}")
                                            ) {
                                                if (isConfirmingDelete) {
                                                    Text(
                                                        text = "Xóa?",
                                                        fontSize = 10.sp,
                                                        fontWeight = FontWeight.ExtraBold,
                                                        color = Color.White,
                                                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                                                    )
                                                } else {
                                                    Icon(
                                                        imageVector = Icons.Rounded.DeleteOutline,
                                                        contentDescription = "Xóa font đã nhập",
                                                        tint = IosRed,
                                                        modifier = Modifier
                                                            .padding(4.dp)
                                                            .size(14.dp)
                                                    )
                                                }
                                            }
                                        }
                                        if (selected) {
                                            Icon(
                                                imageVector = Icons.Rounded.Check,
                                                contentDescription = "Font đang chọn",
                                                tint = accentBlue,
                                                modifier = Modifier.size(16.dp)
                                            )
                                        }
                                    }
                                }
                                if (idx < allFonts.lastIndex) {
                                    HorizontalDivider(
                                        modifier = Modifier.padding(horizontal = 10.dp),
                                        thickness = 0.6.dp,
                                        color = borderCol.copy(alpha = 0.14f)
                                    )
                                }
                            }
                        }

                        HorizontalDivider(thickness = 0.8.dp, color = borderCol.copy(alpha = 0.14f))

                        // Độ đậm chữ 3 mức: Mảnh / Đậm vừa / Đậm
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                text = "Độ đậm chữ",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = primaryInk
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                ReaderFontWeight.entries.forEach { weightOpt ->
                                    val selected = readerPrefs.fontWeight == weightOpt
                                    val previewWeight = ReaderFontRegistry.toComposeFontWeight(weightOpt)
                                    NeoBrutalistPressBox(
                                        onClick = { onSelectFontWeight(weightOpt) },
                                        cornerRadius = 9.dp,
                                        shadowOffset = 2.dp,
                                        pressDepth = 1.5.dp,
                                        borderWidth = if (selected) 1.8.dp else 1.3.dp,
                                        containerColor = if (selected) accentBlue else itemBg,
                                        borderColor = borderCol,
                                        shadowColor = hardShadow,
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(35.dp)
                                            .testTag("general_font_weight_${weightOpt.storageKey}")
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxSize()
                                                .padding(horizontal = 4.dp),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Text(
                                                text = weightOpt.label,
                                                fontSize = 11.5.sp,
                                                fontFamily = currentPreviewFamily,
                                                fontWeight = previewWeight,
                                                color = if (selected) Color.White else primaryInk,
                                                maxLines = 1,
                                                softWrap = false,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // =========================================================================
                    // 2. CỠ CHỮ
                    // =========================================================================
                    NeoSettingsBlockCard(cardBg = cardBg, borderCol = borderCol) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(7.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.TextFields,
                                    contentDescription = null,
                                    tint = accentBlue,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = "Cỡ chữ",
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = primaryInk
                                )
                            }
                            Text(
                                text = "${readerPrefs.fontSizeSp.roundToInt()} sp",
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = accentBlue
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            GeneralStepperButton(
                                label = "−",
                                enabled = readerPrefs.fontSizeSp > LibraryManager.MIN_FONT_SIZE_SP,
                                itemBg = itemBg,
                                borderCol = borderCol,
                                ink = primaryInk,
                                testTag = "general_font_size_decrease",
                                onClick = { onAdjustFontSize(-1f) }
                            )
                            Slider(
                                value = readerPrefs.fontSizeSp.coerceIn(
                                    LibraryManager.MIN_FONT_SIZE_SP,
                                    LibraryManager.MAX_FONT_SIZE_SP
                                ),
                                onValueChange = { onSetFontSize(it.roundToInt().toFloat()) },
                                valueRange = LibraryManager.MIN_FONT_SIZE_SP..LibraryManager.MAX_FONT_SIZE_SP,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("general_font_size_slider"),
                                colors = SliderDefaults.colors(
                                    thumbColor = accentBlue,
                                    activeTrackColor = accentBlue,
                                    inactiveTrackColor = borderCol.copy(alpha = 0.2f)
                                )
                            )
                            GeneralStepperButton(
                                label = "+",
                                enabled = readerPrefs.fontSizeSp < LibraryManager.MAX_FONT_SIZE_SP,
                                itemBg = itemBg,
                                borderCol = borderCol,
                                ink = primaryInk,
                                testTag = "general_font_size_increase",
                                onClick = { onAdjustFontSize(1f) }
                            )
                        }
                    }

                    // =========================================================================
                    // 3. MÀU NỀN ĐỌC SÁCH (GIẤY CỔ ĐIỂN MẪU CHUẨN, IMPORT ẢNH NỀN & CÁC MÀU GIẤY)
                    // =========================================================================
                    NeoSettingsBlockCard(cardBg = cardBg, borderCol = borderCol) {
                        val deepBlackInk = Color(0xFF0D0D0D)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(7.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Palette,
                                    contentDescription = null,
                                    tint = accentBlue,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = "Màu nền đọc & Màu chữ",
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = primaryInk
                                )
                            }
                            Text(
                                text = if (readerPrefs.paperTheme == ReaderPaperTheme.DARK_NIGHT) "Chữ sáng dịu" else "Mực đen sắc nét",
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                color = secondaryInk
                            )
                        }

                        // Nền giấy cổ điển (Mẫu chuẩn sách in — #EAE0CC + vân sợi giấy nhẹ)
                        val isClassicSampleSelected = readerPrefs.paperTheme == ReaderPaperTheme.CLASSIC_SAMPLE
                        NeoBrutalistPressBox(
                            onClick = { onSelectPaperTheme(ReaderPaperTheme.CLASSIC_SAMPLE) },
                            cornerRadius = 11.dp,
                            shadowOffset = 2.dp,
                            pressDepth = 1.5.dp,
                            borderWidth = if (isClassicSampleSelected) 2.dp else 1.3.dp,
                            containerColor = Color(0xFFEAE0CC),
                            borderColor = if (isClassicSampleSelected) accentBlue else borderCol,
                            shadowColor = hardShadow,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(40.dp)
                                .testTag("general_paper_theme_classic_sample")
                        ) {
                            Box(modifier = Modifier.fillMaxSize()) {
                                Image(
                                    painter = painterResource(id = R.drawable.img_paper_mulberry_book),
                                    contentDescription = null,
                                    contentScale = ContentScale.Crop,
                                    alpha = 0.34f,
                                    modifier = Modifier.fillMaxSize()
                                )
                                Row(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .padding(horizontal = 11.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = "Giấy cổ điển (Mẫu chuẩn)",
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = deepBlackInk,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    if (isClassicSampleSelected) {
                                        Icon(
                                            imageVector = Icons.Rounded.Check,
                                            contentDescription = "Đang chọn Giấy cổ điển mẫu chuẩn",
                                            tint = accentBlue,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                }
                            }
                        }

                        // Nút Import ảnh nền riêng (Android Photo Picker — không xin quyền bộ nhớ)
                        val hasCustomBg = !readerPrefs.customPaperBgPath.isNullOrBlank()
                        val isCustomBgSelected = readerPrefs.paperTheme == ReaderPaperTheme.CUSTOM_IMAGE && hasCustomBg
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            NeoBrutalistPressBox(
                                onClick = onImportCustomPaperBgClick,
                                cornerRadius = 10.dp,
                                shadowOffset = 2.dp,
                                pressDepth = 1.5.dp,
                                borderWidth = if (isCustomBgSelected) 1.8.dp else 1.3.dp,
                                containerColor = if (isCustomBgSelected) accentBlue else itemBg,
                                borderColor = borderCol,
                                shadowColor = hardShadow,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(36.dp)
                                    .testTag("general_import_custom_bg_button")
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .padding(horizontal = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.PhotoLibrary,
                                        contentDescription = "Import ảnh nền",
                                        tint = if (isCustomBgSelected) Color.White else accentBlue,
                                        modifier = Modifier.size(15.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = if (hasCustomBg) "Đổi ảnh nền riêng" else "Import ảnh nền",
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = if (isCustomBgSelected) Color.White else primaryInk,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                            if (hasCustomBg) {
                                if (!isCustomBgSelected) {
                                    NeoBrutalistPressBox(
                                        onClick = { onSelectPaperTheme(ReaderPaperTheme.CUSTOM_IMAGE) },
                                        cornerRadius = 10.dp,
                                        shadowOffset = 2.dp,
                                        pressDepth = 1.5.dp,
                                        borderWidth = 1.3.dp,
                                        containerColor = itemBg,
                                        borderColor = borderCol,
                                        shadowColor = hardShadow,
                                        modifier = Modifier
                                            .height(36.dp)
                                            .testTag("general_paper_theme_custom_image")
                                    ) {
                                        Box(
                                            modifier = Modifier.padding(horizontal = 10.dp),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Text(
                                                text = "Dùng",
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = accentBlue
                                            )
                                        }
                                    }
                                }
                                NeoBrutalistPressBox(
                                    onClick = onClearCustomPaperBg,
                                    cornerRadius = 10.dp,
                                    shadowOffset = 2.dp,
                                    pressDepth = 1.5.dp,
                                    borderWidth = 1.3.dp,
                                    containerColor = itemBg,
                                    borderColor = borderCol,
                                    shadowColor = hardShadow,
                                    modifier = Modifier
                                        .size(36.dp)
                                        .testTag("general_clear_custom_bg_button")
                                ) {
                                    Box(
                                        modifier = Modifier.fillMaxSize(),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Close,
                                            contentDescription = "Xóa ảnh nền riêng",
                                            tint = secondaryInk,
                                            modifier = Modifier.size(15.dp)
                                        )
                                    }
                                }
                            }
                        }

                        // Hàng 1 màu giấy cơ bản
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            GeneralPaperSwatchCard(
                                color = ReaderBrownPaper,
                                label = "Cổ điển",
                                labelInk = deepBlackInk,
                                selected = readerPrefs.paperTheme == ReaderPaperTheme.BOOK_BROWN,
                                borderCol = borderCol,
                                accentBlue = accentBlue,
                                hardShadow = hardShadow,
                                tag = "general_paper_brown",
                                onClick = { onSelectPaperTheme(ReaderPaperTheme.BOOK_BROWN) },
                                modifier = Modifier.weight(1f)
                            )
                            GeneralPaperSwatchCard(
                                color = ReaderCreamPaper,
                                label = "Vàng ấm",
                                labelInk = deepBlackInk,
                                selected = readerPrefs.paperTheme == ReaderPaperTheme.WARM_CREAM,
                                borderCol = borderCol,
                                accentBlue = accentBlue,
                                hardShadow = hardShadow,
                                tag = "general_paper_cream",
                                onClick = { onSelectPaperTheme(ReaderPaperTheme.WARM_CREAM) },
                                modifier = Modifier.weight(1f)
                            )
                            GeneralPaperSwatchCard(
                                color = ReaderWhitePaper,
                                label = "Ngà sáng",
                                labelInk = deepBlackInk,
                                selected = readerPrefs.paperTheme == ReaderPaperTheme.PURE_WHITE,
                                borderCol = borderCol,
                                accentBlue = accentBlue,
                                hardShadow = hardShadow,
                                tag = "general_paper_white",
                                onClick = { onSelectPaperTheme(ReaderPaperTheme.PURE_WHITE) },
                                modifier = Modifier.weight(1f)
                            )
                            GeneralPaperSwatchCard(
                                color = ReaderDarkPaper,
                                label = "Tối",
                                labelInk = ReaderDarkInk,
                                selected = readerPrefs.paperTheme == ReaderPaperTheme.DARK_NIGHT,
                                borderCol = borderCol,
                                accentBlue = accentBlue,
                                hardShadow = hardShadow,
                                tag = "general_paper_dark",
                                onClick = { onSelectPaperTheme(ReaderPaperTheme.DARK_NIGHT) },
                                modifier = Modifier.weight(1f)
                            )
                        }

                        // Hàng 2 tông màu giấy trơn
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            GeneralPaperSwatchCard(
                                color = Color(0xFFE2D3B8),
                                label = "Giấy cũ",
                                labelInk = deepBlackInk,
                                selected = readerPrefs.paperTheme == ReaderPaperTheme.OLD_BOOK_PAPER,
                                borderCol = borderCol,
                                accentBlue = accentBlue,
                                hardShadow = hardShadow,
                                tag = "general_paper_old_book",
                                onClick = { onSelectPaperTheme(ReaderPaperTheme.OLD_BOOK_PAPER) },
                                modifier = Modifier.weight(1f)
                            )
                            GeneralPaperSwatchCard(
                                color = Color(0xFFECE3CE),
                                label = "Ngả vàng",
                                labelInk = deepBlackInk,
                                selected = readerPrefs.paperTheme == ReaderPaperTheme.YELLOWED_BOOK_PAPER,
                                borderCol = borderCol,
                                accentBlue = accentBlue,
                                hardShadow = hardShadow,
                                tag = "general_paper_yellowed_book",
                                onClick = { onSelectPaperTheme(ReaderPaperTheme.YELLOWED_BOOK_PAPER) },
                                modifier = Modifier.weight(1f)
                            )
                            GeneralPaperSwatchCard(
                                color = Color(0xFFD9BE8C),
                                label = "Sách tuổi",
                                labelInk = deepBlackInk,
                                selected = readerPrefs.paperTheme == ReaderPaperTheme.AGED_BOOK_PAPER,
                                borderCol = borderCol,
                                accentBlue = accentBlue,
                                hardShadow = hardShadow,
                                tag = "general_paper_aged_book",
                                onClick = { onSelectPaperTheme(ReaderPaperTheme.AGED_BOOK_PAPER) },
                                modifier = Modifier.weight(1f)
                            )
                        }

                        // Hàng 3 tông màu giấy trơn
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            GeneralPaperSwatchCard(
                                color = Color(0xFFF2EBDC),
                                label = "Dâu tằm",
                                labelInk = deepBlackInk,
                                selected = readerPrefs.paperTheme == ReaderPaperTheme.MULBERRY_BOOK_PAPER,
                                borderCol = borderCol,
                                accentBlue = accentBlue,
                                hardShadow = hardShadow,
                                tag = "general_paper_mulberry_book",
                                onClick = { onSelectPaperTheme(ReaderPaperTheme.MULBERRY_BOOK_PAPER) },
                                modifier = Modifier.weight(1f)
                            )
                            GeneralPaperSwatchCard(
                                color = Color(0xFFDFD2B8),
                                label = "Kem cổ",
                                labelInk = deepBlackInk,
                                selected = readerPrefs.paperTheme == ReaderPaperTheme.VINTAGE_FLORAL,
                                borderCol = borderCol,
                                accentBlue = accentBlue,
                                hardShadow = hardShadow,
                                tag = "general_paper_vintage_floral",
                                onClick = { onSelectPaperTheme(ReaderPaperTheme.VINTAGE_FLORAL) },
                                modifier = Modifier.weight(1f)
                            )
                            GeneralPaperSwatchCard(
                                color = Color(0xFFDDC397),
                                label = "Sách cổ",
                                labelInk = deepBlackInk,
                                selected = readerPrefs.paperTheme == ReaderPaperTheme.ANTIQUE_PARCHMENT,
                                borderCol = borderCol,
                                accentBlue = accentBlue,
                                hardShadow = hardShadow,
                                tag = "general_paper_antique_parchment",
                                onClick = { onSelectPaperTheme(ReaderPaperTheme.ANTIQUE_PARCHMENT) },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }

                    // =========================================================================
                    // 4. LỀ TRANG & GIÃN DÒNG / ĐOẠN / CHỮ (ĐỒNG BỘ 1-1 VỚI MENU +)
                    // =========================================================================
                    NeoSettingsBlockCard(cardBg = cardBg, borderCol = borderCol) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(7.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Tune,
                                contentDescription = null,
                                tint = accentBlue,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = "Lề trang & Khoảng cách",
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = primaryInk
                            )
                        }

                        // Lề trái / phải
                        GeneralStepperRow(
                            label = "Lề trái / phải",
                            valueText = "${readerPrefs.pageMarginDp.roundToInt()} dp",
                            canDecrease = readerPrefs.pageMarginDp > LibraryManager.MIN_PAGE_MARGIN_DP,
                            canIncrease = readerPrefs.pageMarginDp < LibraryManager.MAX_PAGE_MARGIN_DP,
                            itemBg = itemBg,
                            borderCol = borderCol,
                            ink = primaryInk,
                            accentBlue = accentBlue,
                            decreaseTag = "general_margin_decrease",
                            increaseTag = "general_margin_increase",
                            onDecrease = { onAdjustPageMargin(-4f) },
                            onIncrease = { onAdjustPageMargin(4f) }
                        )

                        // Lề trên (8..64dp, bước 4dp)
                        GeneralSliderStepperControl(
                            label = "Lề trên",
                            value = readerPrefs.topMarginDp,
                            minValue = LibraryManager.MIN_TOP_MARGIN_DP,
                            maxValue = LibraryManager.MAX_TOP_MARGIN_DP,
                            step = LibraryManager.STEP_TOP_MARGIN_DP,
                            valueText = "${readerPrefs.topMarginDp.roundToInt()} dp",
                            itemBg = itemBg,
                            borderCol = borderCol,
                            ink = primaryInk,
                            accentBlue = accentBlue,
                            sliderTag = "general_top_margin_slider",
                            decreaseTag = "general_top_margin_decrease",
                            increaseTag = "general_top_margin_increase",
                            onValueChange = onSetTopMargin,
                            onDecrease = { onAdjustTopMargin(-LibraryManager.STEP_TOP_MARGIN_DP) },
                            onIncrease = { onAdjustTopMargin(LibraryManager.STEP_TOP_MARGIN_DP) }
                        )

                        // Lề dưới (12..72dp, bước 4dp)
                        GeneralSliderStepperControl(
                            label = "Lề dưới",
                            value = readerPrefs.bottomMarginDp,
                            minValue = LibraryManager.MIN_BOTTOM_MARGIN_DP,
                            maxValue = LibraryManager.MAX_BOTTOM_MARGIN_DP,
                            step = LibraryManager.STEP_BOTTOM_MARGIN_DP,
                            valueText = "${readerPrefs.bottomMarginDp.roundToInt()} dp",
                            itemBg = itemBg,
                            borderCol = borderCol,
                            ink = primaryInk,
                            accentBlue = accentBlue,
                            sliderTag = "general_bottom_margin_slider",
                            decreaseTag = "general_bottom_margin_decrease",
                            increaseTag = "general_bottom_margin_increase",
                            onValueChange = onSetBottomMargin,
                            onDecrease = { onAdjustBottomMargin(-LibraryManager.STEP_BOTTOM_MARGIN_DP) },
                            onIncrease = { onAdjustBottomMargin(LibraryManager.STEP_BOTTOM_MARGIN_DP) }
                        )

                        HorizontalDivider(thickness = 0.8.dp, color = borderCol.copy(alpha = 0.14f))

                        // Giãn dòng
                        GeneralStepperRow(
                            label = "Giãn dòng",
                            valueText = String.format(Locale.US, "%.1fx", readerPrefs.lineHeightMultiplier),
                            canDecrease = readerPrefs.lineHeightMultiplier > LibraryManager.MIN_LINE_HEIGHT_MULT + 0.01f,
                            canIncrease = readerPrefs.lineHeightMultiplier < LibraryManager.MAX_LINE_HEIGHT_MULT - 0.01f,
                            itemBg = itemBg,
                            borderCol = borderCol,
                            ink = primaryInk,
                            accentBlue = accentBlue,
                            decreaseTag = "general_line_height_decrease",
                            increaseTag = "general_line_height_increase",
                            onDecrease = { onAdjustLineHeight(-0.1f) },
                            onIncrease = { onAdjustLineHeight(0.1f) }
                        )

                        // Khoảng cách đoạn (0..32dp, bước 2dp)
                        GeneralSliderStepperControl(
                            label = "Khoảng cách đoạn",
                            value = readerPrefs.paragraphSpacingDp,
                            minValue = LibraryManager.MIN_PARAGRAPH_SPACING_DP,
                            maxValue = LibraryManager.MAX_PARAGRAPH_SPACING_DP,
                            step = LibraryManager.STEP_PARAGRAPH_SPACING_DP,
                            valueText = "${readerPrefs.paragraphSpacingDp.roundToInt()} dp",
                            itemBg = itemBg,
                            borderCol = borderCol,
                            ink = primaryInk,
                            accentBlue = accentBlue,
                            sliderTag = "general_paragraph_spacing_slider",
                            decreaseTag = "general_paragraph_spacing_decrease",
                            increaseTag = "general_paragraph_spacing_increase",
                            onValueChange = onSetParagraphSpacing,
                            onDecrease = { onAdjustParagraphSpacing(-LibraryManager.STEP_PARAGRAPH_SPACING_DP) },
                            onIncrease = { onAdjustParagraphSpacing(LibraryManager.STEP_PARAGRAPH_SPACING_DP) }
                        )

                        // Giãn chữ
                        GeneralStepperRow(
                            label = "Giãn chữ",
                            valueText = String.format(Locale.US, "%.2f", readerPrefs.letterSpacingSp),
                            canDecrease = readerPrefs.letterSpacingSp > LibraryManager.MIN_LETTER_SPACING_SP + 0.01f,
                            canIncrease = readerPrefs.letterSpacingSp < LibraryManager.MAX_LETTER_SPACING_SP - 0.01f,
                            itemBg = itemBg,
                            borderCol = borderCol,
                            ink = primaryInk,
                            accentBlue = accentBlue,
                            decreaseTag = "general_letter_spacing_decrease",
                            increaseTag = "general_letter_spacing_increase",
                            onDecrease = { onAdjustLetterSpacing(-0.05f) },
                            onIncrease = { onAdjustLetterSpacing(0.05f) }
                        )
                    }

                    // =========================================================================
                    // 5. CÁCH LƯỚT TRANG & HIỆU ỨNG LẬT TRANG
                    // =========================================================================
                    NeoSettingsBlockCard(cardBg = cardBg, borderCol = borderCol) {
                        Text(
                            text = "Cách lướt trang",
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = primaryInk
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            val isVertical = readerPrefs.scrollDirection == ReaderScrollDirection.VERTICAL
                            NeoBrutalistPressBox(
                                onClick = { onSelectScrollDirection(ReaderScrollDirection.VERTICAL) },
                                cornerRadius = 10.dp,
                                shadowOffset = 2.dp,
                                pressDepth = 1.5.dp,
                                borderWidth = if (isVertical) 1.8.dp else 1.3.dp,
                                containerColor = if (isVertical) accentBlue else itemBg,
                                borderColor = borderCol,
                                shadowColor = hardShadow,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(38.dp)
                                    .testTag("general_scroll_vertical")
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxSize(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.SwapVert,
                                        contentDescription = null,
                                        tint = if (isVertical) Color.White else primaryInk,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(modifier = Modifier.width(5.dp))
                                    Text(
                                        text = "Cuộn dọc",
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = if (isVertical) Color.White else primaryInk
                                    )
                                }
                            }

                            val isHorizontal = readerPrefs.scrollDirection == ReaderScrollDirection.HORIZONTAL
                            NeoBrutalistPressBox(
                                onClick = { onSelectScrollDirection(ReaderScrollDirection.HORIZONTAL) },
                                cornerRadius = 10.dp,
                                shadowOffset = 2.dp,
                                pressDepth = 1.5.dp,
                                borderWidth = if (isHorizontal) 1.8.dp else 1.3.dp,
                                containerColor = if (isHorizontal) accentBlue else itemBg,
                                borderColor = borderCol,
                                shadowColor = hardShadow,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(38.dp)
                                    .testTag("general_scroll_horizontal")
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxSize(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.SwapHoriz,
                                        contentDescription = null,
                                        tint = if (isHorizontal) Color.White else primaryInk,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(modifier = Modifier.width(5.dp))
                                    Text(
                                        text = "Chạm lật trang",
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = if (isHorizontal) Color.White else primaryInk
                                    )
                                }
                            }
                        }

                        AnimatedVisibility(
                            visible = readerPrefs.scrollDirection == ReaderScrollDirection.HORIZONTAL,
                            enter = expandVertically() + fadeIn(),
                            exit = shrinkVertically() + fadeOut()
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 4.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = "Hiệu ứng lật trang (6 kiểu)",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = secondaryInk
                                )
                                HorizontalPageEffect.entries.chunked(2).forEach { rowEffects ->
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        rowEffects.forEach { effect ->
                                            val selected = readerPrefs.horizontalPageEffect == effect
                                            NeoBrutalistPressBox(
                                                onClick = { onSelectHorizontalPageEffect(effect) },
                                                cornerRadius = 9.dp,
                                                shadowOffset = 2.dp,
                                                pressDepth = 1.5.dp,
                                                borderWidth = if (selected) 1.8.dp else 1.2.dp,
                                                containerColor = if (selected) accentBlue else itemBg,
                                                borderColor = borderCol,
                                                shadowColor = hardShadow,
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .height(34.dp)
                                                    .testTag("general_page_effect_${effect.storageKey}")
                                            ) {
                                                Box(
                                                    modifier = Modifier
                                                        .fillMaxSize()
                                                        .padding(horizontal = 6.dp),
                                                    contentAlignment = Alignment.Center
                                                ) {
                                                    Text(
                                                        text = effect.label,
                                                        fontSize = 10.5.sp,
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

                                // Tốc độ lật trang + Đặt lại
                                if (readerPrefs.horizontalPageEffect != HorizontalPageEffect.NONE) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(
                                            text = "Tốc độ lật trang",
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = primaryInk
                                        )
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            Text(
                                                text = String.format(Locale.US, "%.1fx", readerPrefs.pageTurnSpeed),
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.ExtraBold,
                                                color = accentBlue
                                            )
                                            Text(
                                                text = "Đặt lại",
                                                fontSize = 10.5.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = secondaryInk,
                                                modifier = Modifier
                                                    .clip(RoundedCornerShape(6.dp))
                                                    .clickable(onClick = onResetPageTurnSpeed)
                                                    .padding(horizontal = 6.dp, vertical = 2.dp)
                                                    .testTag("general_reset_page_speed_button")
                                            )
                                        }
                                    }
                                    Slider(
                                        value = readerPrefs.pageTurnSpeed.coerceIn(
                                            LibraryManager.MIN_PAGE_TURN_SPEED,
                                            LibraryManager.MAX_PAGE_TURN_SPEED
                                        ),
                                        onValueChange = { raw ->
                                            val snapped = (raw * 10f).roundToInt() / 10f
                                            onSetPageTurnSpeed(snapped)
                                        },
                                        valueRange = LibraryManager.MIN_PAGE_TURN_SPEED..LibraryManager.MAX_PAGE_TURN_SPEED,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("general_page_turn_speed_slider"),
                                        colors = SliderDefaults.colors(
                                            thumbColor = accentBlue,
                                            activeTrackColor = accentBlue,
                                            inactiveTrackColor = borderCol.copy(alpha = 0.2f)
                                        )
                                    )
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(6.dp))
                }
            }
        }
    }
}

@Composable
private fun NeoSettingsBlockCard(
    cardBg: Color,
    borderCol: Color,
    content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(end = 3.dp, bottom = 3.dp)
            .neoHardOffsetShadow(cornerRadius = 14.dp, offsetX = 3.dp, offsetY = 3.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(cardBg)
            .border(1.5.dp, borderCol, RoundedCornerShape(14.dp))
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        content = content
    )
}

@Composable
private fun GeneralPaperSwatchCard(
    color: Color,
    label: String,
    labelInk: Color,
    selected: Boolean,
    borderCol: Color,
    accentBlue: Color,
    hardShadow: Color,
    tag: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    NeoBrutalistPressBox(
        onClick = onClick,
        cornerRadius = 10.dp,
        shadowOffset = 2.dp,
        pressDepth = 1.5.dp,
        borderWidth = if (selected) 2.dp else 1.2.dp,
        containerColor = color,
        borderColor = if (selected) accentBlue else borderCol,
        shadowColor = hardShadow,
        modifier = modifier
            .height(36.dp)
            .testTag(tag)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 4.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = label,
                fontSize = 10.5.sp,
                fontWeight = if (selected) FontWeight.ExtraBold else FontWeight.Bold,
                color = labelInk,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun GeneralStepperButton(
    label: String,
    enabled: Boolean,
    itemBg: Color,
    borderCol: Color,
    ink: Color,
    testTag: String,
    onClick: () -> Unit
) {
    NeoBrutalistPressBox(
        onClick = onClick,
        enabled = enabled,
        cornerRadius = 9.dp,
        shadowOffset = 2.dp,
        pressDepth = 1.5.dp,
        borderWidth = 1.3.dp,
        containerColor = itemBg,
        borderColor = borderCol.copy(alpha = if (enabled) 1f else 0.45f),
        shadowColor = neoHardShadowColor(),
        modifier = Modifier
            .size(32.dp)
            .testTag(testTag)
    ) {
        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = label,
                fontSize = 15.sp,
                fontWeight = FontWeight.ExtraBold,
                color = if (enabled) ink else ink.copy(alpha = 0.38f)
            )
        }
    }
}

@Composable
private fun GeneralStepperRow(
    label: String,
    valueText: String,
    canDecrease: Boolean,
    canIncrease: Boolean,
    itemBg: Color,
    borderCol: Color,
    ink: Color,
    accentBlue: Color,
    decreaseTag: String,
    increaseTag: String,
    onDecrease: () -> Unit,
    onIncrease: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = label,
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold,
            color = ink
        )
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            GeneralStepperButton(
                label = "−",
                enabled = canDecrease,
                itemBg = itemBg,
                borderCol = borderCol,
                ink = ink,
                testTag = decreaseTag,
                onClick = onDecrease
            )
            Text(
                text = valueText,
                fontSize = 12.sp,
                fontWeight = FontWeight.ExtraBold,
                color = accentBlue
            )
            GeneralStepperButton(
                label = "+",
                enabled = canIncrease,
                itemBg = itemBg,
                borderCol = borderCol,
                ink = ink,
                testTag = increaseTag,
                onClick = onIncrease
            )
        }
    }
}

@Composable
private fun GeneralSliderStepperControl(
    label: String,
    value: Float,
    minValue: Float,
    maxValue: Float,
    step: Float,
    valueText: String,
    itemBg: Color,
    borderCol: Color,
    ink: Color,
    accentBlue: Color,
    sliderTag: String,
    decreaseTag: String,
    increaseTag: String,
    onValueChange: (Float) -> Unit,
    onDecrease: () -> Unit,
    onIncrease: () -> Unit
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = label,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                color = ink
            )
            Text(
                text = valueText,
                fontSize = 12.sp,
                fontWeight = FontWeight.ExtraBold,
                color = accentBlue
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            GeneralStepperButton(
                label = "−",
                enabled = value > minValue + 0.01f,
                itemBg = itemBg,
                borderCol = borderCol,
                ink = ink,
                testTag = decreaseTag,
                onClick = onDecrease
            )
            Slider(
                value = value.coerceIn(minValue, maxValue),
                onValueChange = { raw ->
                    val snapped = ((raw / step).roundToInt() * step).coerceIn(minValue, maxValue)
                    onValueChange(snapped)
                },
                valueRange = minValue..maxValue,
                modifier = Modifier
                    .weight(1f)
                    .testTag(sliderTag),
                colors = SliderDefaults.colors(
                    thumbColor = accentBlue,
                    activeTrackColor = accentBlue,
                    inactiveTrackColor = borderCol.copy(alpha = 0.2f)
                )
            )
            GeneralStepperButton(
                label = "+",
                enabled = value < maxValue - 0.01f,
                itemBg = itemBg,
                borderCol = borderCol,
                ink = ink,
                testTag = increaseTag,
                onClick = onIncrease
            )
        }
    }
}
