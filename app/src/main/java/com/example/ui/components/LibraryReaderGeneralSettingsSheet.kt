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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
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
    onSetCustomPaperBgOverlayAlpha: (Float) -> Unit = {},
    onSetCustomPaperBgOverlayDark: (Boolean) -> Unit = {},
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
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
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
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Cài đặt đọc sách",
                                fontSize = 15.5.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = primaryInk,
                                softWrap = true
                            )
                            Text(
                                text = "Lưu cấu hình chung & áp dụng đồng bộ cho tất cả sách",
                                fontSize = 10.sp,
                                color = secondaryInk,
                                softWrap = true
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
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "Font chữ đọc sách",
                                        fontSize = 12.5.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = primaryInk,
                                        softWrap = true
                                    )
                                    Text(
                                        text = "Cuộn chọn font có sẵn hoặc nhập tệp .ttf / .otf",
                                        fontSize = 10.sp,
                                        color = secondaryInk,
                                        softWrap = true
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
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(166.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(itemBg)
                                .border(1.1.dp, borderCol.copy(alpha = 0.65f), RoundedCornerShape(10.dp))
                                .verticalScroll(rememberScrollState())
                                .testTag("general_font_scroll_window")
                        ) {
                            LiquidDropletSelectionContainer(
                                selectedKey = readerPrefs.fontId,
                                accentColor = accentBlue,
                                cornerRadius = 10.dp,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                            Column(modifier = Modifier.fillMaxWidth()) {
                            allFonts.forEachIndexed { idx, opt ->
                                val selected = readerPrefs.fontId == opt.id
                                val isConfirmingDelete = pendingDeleteFontId == opt.id
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .liquidDropletOption(opt.id)
                                        .clip(RoundedCornerShape(10.dp))
                                        .clickable(
                                            interactionSource = remember { MutableInteractionSource() },
                                            indication = null
                                        ) {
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
                                            fontWeight = if (selected) FontWeight.ExtraBold else FontWeight.Medium,
                                            color = primaryInk,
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
                            }
                        }

                        HorizontalDivider(thickness = 0.8.dp, color = borderCol.copy(alpha = 0.14f))

                        // Độ đậm chữ 3 mức: Mảnh (300) / Đậm vừa (400) / Đậm (600)
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                text = "Độ đậm chữ",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = primaryInk
                            )
                            LiquidDropletSelectionContainer(
                                selectedKey = readerPrefs.fontWeight,
                                accentColor = accentBlue,
                                cornerRadius = 11.dp,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(itemBg)
                                    .border(1.3.dp, borderCol, RoundedCornerShape(14.dp))
                                    .padding(3.dp)
                            ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                ReaderFontWeight.entries.forEach { weightOpt ->
                                    val selected = readerPrefs.fontWeight == weightOpt
                                    val previewWeight = ReaderFontRegistry.toComposeFontWeight(weightOpt)
                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(40.dp)
                                            .liquidDropletOption(weightOpt)
                                            .clip(RoundedCornerShape(11.dp))
                                            .clickable(
                                                interactionSource = remember { MutableInteractionSource() },
                                                indication = null
                                            ) { onSelectFontWeight(weightOpt) }
                                            .testTag("general_font_weight_${weightOpt.storageKey}"),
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
                                                fontSize = 11.5.sp,
                                                lineHeight = 13.sp,
                                                fontFamily = currentPreviewFamily,
                                                fontWeight = if (selected) FontWeight.ExtraBold else previewWeight,
                                                color = if (selected) primaryInk else secondaryInk,
                                                maxLines = 1,
                                                softWrap = true,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                text = "${weightOpt.numericWeight}",
                                                fontSize = 9.sp,
                                                lineHeight = 10.sp,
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
                    }

                    // =========================================================================
                    // 2. CỠ CHỮ (Tiêu đề bên trái — [ - ] [ số ] [ + ] gọn bên phải)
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
                                    imageVector = Icons.Rounded.TextFields,
                                    contentDescription = null,
                                    tint = accentBlue,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = "Cỡ chữ",
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = primaryInk,
                                    softWrap = true,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                            LiquidDropletSlider(
                                value = readerPrefs.fontSizeSp.coerceIn(
                                    LibraryManager.MIN_FONT_SIZE_SP,
                                    LibraryManager.MAX_FONT_SIZE_SP
                                ),
                                onValueChange = { onSetFontSize(it.roundToInt().toFloat()) },
                                valueRange = LibraryManager.MIN_FONT_SIZE_SP..LibraryManager.MAX_FONT_SIZE_SP,
                                stepDelta = 1f,
                                valueFormatter = { "${it.roundToInt()} sp" },
                                accentColor = accentBlue,
                                modifier = Modifier.testTag("general_font_size_slider")
                            )
                        }
                    }

                    // =========================================================================
                    // 3. MÀU NỀN ĐỌC SÁCH (GIẤY CỔ CHIỀU SÂU 3D, IMPORT ẢNH NỀN & CÁC MÀU GIẤY)
                    // =========================================================================
                    NeoSettingsBlockCard(cardBg = cardBg, borderCol = borderCol) {
                        val deepBlackInk = ReaderPaperTextureCache.DeepEspressoInk
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                modifier = Modifier.weight(1f),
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
                                    color = primaryInk,
                                    softWrap = true,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                            Text(
                                text = if (readerPrefs.paperTheme.isDarkPaper ||
                                    (readerPrefs.paperTheme == ReaderPaperTheme.CUSTOM_IMAGE && readerPrefs.customPaperBgOverlayDark)
                                ) {
                                    "Chữ sáng dịu"
                                } else {
                                    "Mực in nổi #1A140E"
                                },
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                color = secondaryInk,
                                maxLines = 1,
                                softWrap = true,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        // Nền mặc định "Giấy cổ chiều sâu" vẽ Canvas (radialGradient #F3ECDC -> #DDD0B8 -> #C7B693 + hạt & xơ giấy)
                        val isClassicSampleSelected = readerPrefs.paperTheme == ReaderPaperTheme.CLASSIC_SAMPLE
                        NeoBrutalistPressBox(
                            onClick = { onSelectPaperTheme(ReaderPaperTheme.CLASSIC_SAMPLE) },
                            cornerRadius = 11.dp,
                            shadowOffset = 2.dp,
                            pressDepth = 1.5.dp,
                            borderWidth = if (isClassicSampleSelected) 2.dp else 1.3.dp,
                            containerColor = ReaderPaperTextureCache.DepthPaperCenter,
                            borderColor = if (isClassicSampleSelected) accentBlue else borderCol,
                            shadowColor = hardShadow,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(42.dp)
                                .testTag("general_paper_theme_classic_sample")
                        ) {
                            Box(modifier = Modifier.fillMaxSize()) {
                                DepthAntiquePaperSwatchBackdrop(modifier = Modifier.fillMaxSize())
                                Row(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .padding(horizontal = 11.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text(
                                        text = "Giấy cổ chiều sâu",
                                        fontSize = 12.sp,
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
                                            tint = accentBlue,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                }
                            }
                        }

                        // Cụm Import ảnh nền + Ảnh thu nhỏ xem trước + Xóa ảnh + Thanh trượt "Độ phủ dịu mắt" (0%..70%, mặc định 25%)
                        CustomReaderBackgroundControlPanel(
                            paperTheme = readerPrefs.paperTheme,
                            customImagePath = readerPrefs.customPaperBgPath,
                            customImageUpdatedAt = readerPrefs.customPaperBgUpdatedAt,
                            overlayAlpha = readerPrefs.customPaperBgOverlayAlpha,
                            overlayDark = readerPrefs.customPaperBgOverlayDark,
                            accentColor = accentBlue,
                            trayBg = itemBg,
                            borderCol = borderCol,
                            hardShadow = hardShadow,
                            primaryInk = primaryInk,
                            secondaryInk = secondaryInk,
                            tagPrefix = "general",
                            onSelectCustomTheme = { onSelectPaperTheme(ReaderPaperTheme.CUSTOM_IMAGE) },
                            onImportClick = onImportCustomPaperBgClick,
                            onDeleteClick = onClearCustomPaperBg,
                            onOverlayAlphaChange = onSetCustomPaperBgOverlayAlpha,
                            onOverlayDarkChange = onSetCustomPaperBgOverlayDark
                        )

                        LiquidDropletSelectionContainer(
                            selectedKey = readerPrefs.paperTheme,
                            accentColor = accentBlue,
                            cornerRadius = 11.dp,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        // Hàng 1 chất liệu giấy hạt mịn, giấy trắng E-Ink & nền tối
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            GeneralPaperSwatchCard(
                                theme = ReaderPaperTheme.EINK_WHITE,
                                color = Color(0xFFFFFFFF),
                                label = "Trắng",
                                labelInk = Color(0xFF000000),
                                selected = readerPrefs.paperTheme == ReaderPaperTheme.EINK_WHITE,
                                borderCol = borderCol,
                                accentBlue = accentBlue,
                                hardShadow = hardShadow,
                                tag = "general_paper_eink_white",
                                onClick = { onSelectPaperTheme(ReaderPaperTheme.EINK_WHITE) },
                                modifier = Modifier.weight(1f).liquidDropletOption(ReaderPaperTheme.EINK_WHITE)
                            )
                            GeneralPaperSwatchCard(
                                theme = ReaderPaperTheme.BOOK_BROWN,
                                color = ReaderBrownPaper,
                                label = "Cổ điển",
                                labelInk = deepBlackInk,
                                selected = readerPrefs.paperTheme == ReaderPaperTheme.BOOK_BROWN,
                                borderCol = borderCol,
                                accentBlue = accentBlue,
                                hardShadow = hardShadow,
                                tag = "general_paper_brown",
                                onClick = { onSelectPaperTheme(ReaderPaperTheme.BOOK_BROWN) },
                                modifier = Modifier.weight(1f).liquidDropletOption(ReaderPaperTheme.BOOK_BROWN)
                            )
                            GeneralPaperSwatchCard(
                                theme = ReaderPaperTheme.WARM_CREAM,
                                color = ReaderCreamPaper,
                                label = "Vàng ấm",
                                labelInk = deepBlackInk,
                                selected = readerPrefs.paperTheme == ReaderPaperTheme.WARM_CREAM,
                                borderCol = borderCol,
                                accentBlue = accentBlue,
                                hardShadow = hardShadow,
                                tag = "general_paper_cream",
                                onClick = { onSelectPaperTheme(ReaderPaperTheme.WARM_CREAM) },
                                modifier = Modifier.weight(1f).liquidDropletOption(ReaderPaperTheme.WARM_CREAM)
                            )
                            GeneralPaperSwatchCard(
                                theme = ReaderPaperTheme.PURE_WHITE,
                                color = ReaderWhitePaper,
                                label = "Ngà sáng",
                                labelInk = deepBlackInk,
                                selected = readerPrefs.paperTheme == ReaderPaperTheme.PURE_WHITE,
                                borderCol = borderCol,
                                accentBlue = accentBlue,
                                hardShadow = hardShadow,
                                tag = "general_paper_white",
                                onClick = { onSelectPaperTheme(ReaderPaperTheme.PURE_WHITE) },
                                modifier = Modifier.weight(1f).liquidDropletOption(ReaderPaperTheme.PURE_WHITE)
                            )
                            GeneralPaperSwatchCard(
                                theme = ReaderPaperTheme.DARK_NIGHT,
                                color = ReaderDarkPaper,
                                label = "Tối",
                                labelInk = ReaderDarkInk,
                                selected = readerPrefs.paperTheme == ReaderPaperTheme.DARK_NIGHT,
                                borderCol = borderCol,
                                accentBlue = accentBlue,
                                hardShadow = hardShadow,
                                tag = "general_paper_dark",
                                onClick = { onSelectPaperTheme(ReaderPaperTheme.DARK_NIGHT) },
                                modifier = Modifier.weight(1f).liquidDropletOption(ReaderPaperTheme.DARK_NIGHT)
                            )
                        }

                        // Hàng 2 chất liệu giấy cổ & ngả vàng
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            GeneralPaperSwatchCard(
                                theme = ReaderPaperTheme.OLD_BOOK_PAPER,
                                color = Color(0xFFE5D7BD),
                                label = "Giấy cũ",
                                labelInk = deepBlackInk,
                                selected = readerPrefs.paperTheme == ReaderPaperTheme.OLD_BOOK_PAPER,
                                borderCol = borderCol,
                                accentBlue = accentBlue,
                                hardShadow = hardShadow,
                                tag = "general_paper_old_book",
                                onClick = { onSelectPaperTheme(ReaderPaperTheme.OLD_BOOK_PAPER) },
                                modifier = Modifier.weight(1f).liquidDropletOption(ReaderPaperTheme.OLD_BOOK_PAPER)
                            )
                            GeneralPaperSwatchCard(
                                theme = ReaderPaperTheme.YELLOWED_BOOK_PAPER,
                                color = Color(0xFFECE3CE),
                                label = "Ngả vàng",
                                labelInk = deepBlackInk,
                                selected = readerPrefs.paperTheme == ReaderPaperTheme.YELLOWED_BOOK_PAPER,
                                borderCol = borderCol,
                                accentBlue = accentBlue,
                                hardShadow = hardShadow,
                                tag = "general_paper_yellowed_book",
                                onClick = { onSelectPaperTheme(ReaderPaperTheme.YELLOWED_BOOK_PAPER) },
                                modifier = Modifier.weight(1f).liquidDropletOption(ReaderPaperTheme.YELLOWED_BOOK_PAPER)
                            )
                            GeneralPaperSwatchCard(
                                theme = ReaderPaperTheme.AGED_BOOK_PAPER,
                                color = Color(0xFFDDC494),
                                label = "Sách tuổi",
                                labelInk = deepBlackInk,
                                selected = readerPrefs.paperTheme == ReaderPaperTheme.AGED_BOOK_PAPER,
                                borderCol = borderCol,
                                accentBlue = accentBlue,
                                hardShadow = hardShadow,
                                tag = "general_paper_aged_book",
                                onClick = { onSelectPaperTheme(ReaderPaperTheme.AGED_BOOK_PAPER) },
                                modifier = Modifier.weight(1f).liquidDropletOption(ReaderPaperTheme.AGED_BOOK_PAPER)
                            )
                        }

                        // Hàng 3 chất liệu giấy dâu tằm, kem cổ & sách cổ
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            GeneralPaperSwatchCard(
                                theme = ReaderPaperTheme.MULBERRY_BOOK_PAPER,
                                color = Color(0xFFF5F0E4),
                                label = "Dâu tằm",
                                labelInk = deepBlackInk,
                                selected = readerPrefs.paperTheme == ReaderPaperTheme.MULBERRY_BOOK_PAPER,
                                borderCol = borderCol,
                                accentBlue = accentBlue,
                                hardShadow = hardShadow,
                                tag = "general_paper_mulberry_book",
                                onClick = { onSelectPaperTheme(ReaderPaperTheme.MULBERRY_BOOK_PAPER) },
                                modifier = Modifier.weight(1f).liquidDropletOption(ReaderPaperTheme.MULBERRY_BOOK_PAPER)
                            )
                            GeneralPaperSwatchCard(
                                theme = ReaderPaperTheme.VINTAGE_FLORAL,
                                color = Color(0xFFE3D7BF),
                                label = "Kem cổ",
                                labelInk = deepBlackInk,
                                selected = readerPrefs.paperTheme == ReaderPaperTheme.VINTAGE_FLORAL,
                                borderCol = borderCol,
                                accentBlue = accentBlue,
                                hardShadow = hardShadow,
                                tag = "general_paper_vintage_floral",
                                onClick = { onSelectPaperTheme(ReaderPaperTheme.VINTAGE_FLORAL) },
                                modifier = Modifier.weight(1f).liquidDropletOption(ReaderPaperTheme.VINTAGE_FLORAL)
                            )
                            GeneralPaperSwatchCard(
                                theme = ReaderPaperTheme.ANTIQUE_PARCHMENT,
                                color = Color(0xFFE0C89E),
                                label = "Sách cổ",
                                labelInk = deepBlackInk,
                                selected = readerPrefs.paperTheme == ReaderPaperTheme.ANTIQUE_PARCHMENT,
                                borderCol = borderCol,
                                accentBlue = accentBlue,
                                hardShadow = hardShadow,
                                tag = "general_paper_antique_parchment",
                                onClick = { onSelectPaperTheme(ReaderPaperTheme.ANTIQUE_PARCHMENT) },
                                modifier = Modifier.weight(1f).liquidDropletOption(ReaderPaperTheme.ANTIQUE_PARCHMENT)
                            )
                        }

                        // Hàng 4 chất liệu giấy nghệ thuật tuyển chọn: Trà ngọc, Lụa đào, Sương lam, Đêm xanh
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            GeneralPaperSwatchCard(
                                theme = ReaderPaperTheme.MATCHA_CELADON,
                                color = Color(0xFFDFE7DC),
                                label = "Trà ngọc",
                                labelInk = Color(0xFF19271E),
                                selected = readerPrefs.paperTheme == ReaderPaperTheme.MATCHA_CELADON,
                                borderCol = borderCol,
                                accentBlue = accentBlue,
                                hardShadow = hardShadow,
                                tag = "general_paper_matcha_celadon",
                                onClick = { onSelectPaperTheme(ReaderPaperTheme.MATCHA_CELADON) },
                                modifier = Modifier.weight(1f).liquidDropletOption(ReaderPaperTheme.MATCHA_CELADON)
                            )
                            GeneralPaperSwatchCard(
                                theme = ReaderPaperTheme.SAKURA_SILK,
                                color = Color(0xFFF2E6E2),
                                label = "Lụa đào",
                                labelInk = Color(0xFF2B1C1E),
                                selected = readerPrefs.paperTheme == ReaderPaperTheme.SAKURA_SILK,
                                borderCol = borderCol,
                                accentBlue = accentBlue,
                                hardShadow = hardShadow,
                                tag = "general_paper_sakura_silk",
                                onClick = { onSelectPaperTheme(ReaderPaperTheme.SAKURA_SILK) },
                                modifier = Modifier.weight(1f).liquidDropletOption(ReaderPaperTheme.SAKURA_SILK)
                            )
                            GeneralPaperSwatchCard(
                                theme = ReaderPaperTheme.MIST_SLATE_BLUE,
                                color = Color(0xFFDFE6EC),
                                label = "Sương lam",
                                labelInk = Color(0xFF162231),
                                selected = readerPrefs.paperTheme == ReaderPaperTheme.MIST_SLATE_BLUE,
                                borderCol = borderCol,
                                accentBlue = accentBlue,
                                hardShadow = hardShadow,
                                tag = "general_paper_mist_slate_blue",
                                onClick = { onSelectPaperTheme(ReaderPaperTheme.MIST_SLATE_BLUE) },
                                modifier = Modifier.weight(1f).liquidDropletOption(ReaderPaperTheme.MIST_SLATE_BLUE)
                            )
                            GeneralPaperSwatchCard(
                                theme = ReaderPaperTheme.MIDNIGHT_INDIGO,
                                color = Color(0xFF151C28),
                                label = "Đêm xanh",
                                labelInk = Color(0xFFE6E2D6),
                                selected = readerPrefs.paperTheme == ReaderPaperTheme.MIDNIGHT_INDIGO,
                                borderCol = borderCol,
                                accentBlue = accentBlue,
                                hardShadow = hardShadow,
                                tag = "general_paper_midnight_indigo",
                                onClick = { onSelectPaperTheme(ReaderPaperTheme.MIDNIGHT_INDIGO) },
                                modifier = Modifier.weight(1f).liquidDropletOption(ReaderPaperTheme.MIDNIGHT_INDIGO)
                            )
                        }
                        }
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
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                            modifier = Modifier.weight(1f)
                                        ) {
                                            Text(
                                                text = "Tốc độ lật trang",
                                                fontSize = 11.5.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = primaryInk,
                                                softWrap = true
                                            )
                                            Text(
                                                text = "Đặt lại",
                                                fontSize = 10.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = accentBlue,
                                                modifier = Modifier
                                                    .clip(RoundedCornerShape(6.dp))
                                                    .clickable(onClick = onResetPageTurnSpeed)
                                                    .padding(horizontal = 5.dp, vertical = 2.dp)
                                                    .testTag("general_reset_page_speed_button")
                                            )
                                        }
                                        LiquidDropletSlider(
                                            value = readerPrefs.pageTurnSpeed.coerceIn(
                                                LibraryManager.MIN_PAGE_TURN_SPEED,
                                                LibraryManager.MAX_PAGE_TURN_SPEED
                                            ),
                                            onValueChange = { raw ->
                                                val snapped = (raw * 10f).roundToInt() / 10f
                                                onSetPageTurnSpeed(snapped)
                                            },
                                            valueRange = LibraryManager.MIN_PAGE_TURN_SPEED..LibraryManager.MAX_PAGE_TURN_SPEED,
                                            stepDelta = 0.1f,
                                            valueFormatter = { String.format(Locale.US, "%.1fx", it) },
                                            accentColor = accentBlue,
                                            modifier = Modifier.testTag("general_page_turn_speed_slider")
                                        )
                                    }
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
    theme: ReaderPaperTheme,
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
    val swatchShape = RoundedCornerShape(10.dp)
    Box(
        modifier = modifier
            .height(36.dp)
            .clip(swatchShape)
            .background(color)
            .border(
                width = if (selected) 1.6.dp else 1.2.dp,
                color = if (selected) accentBlue else borderCol.copy(alpha = 0.65f),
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
        PaperThemeTextureBackdrop(
            theme = theme,
            isSwatch = true,
            modifier = Modifier.fillMaxSize()
        )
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
                softWrap = true,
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
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            text = label,
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold,
            color = ink,
            softWrap = true,
            modifier = Modifier.weight(1f)
        )
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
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
            Box(
                modifier = Modifier
                    .widthIn(min = 52.dp)
                    .height(30.dp)
                    .clip(RoundedCornerShape(50))
                    .background(itemBg)
                    .border(1.2.dp, borderCol.copy(alpha = 0.72f), RoundedCornerShape(50))
                    .padding(horizontal = 8.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = valueText,
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = ink,
                    maxLines = 1
                )
            }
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
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = label,
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold,
            color = ink,
            softWrap = true,
            modifier = Modifier
                .weight(1f)
                .padding(end = 8.dp)
        )
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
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
            Box(
                modifier = Modifier
                    .widthIn(min = 52.dp)
                    .height(30.dp)
                    .clip(RoundedCornerShape(50))
                    .background(itemBg)
                    .border(1.2.dp, borderCol.copy(alpha = 0.72f), RoundedCornerShape(50))
                    .padding(horizontal = 8.dp)
                    .testTag(sliderTag),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = valueText,
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = ink,
                    maxLines = 1
                )
            }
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
