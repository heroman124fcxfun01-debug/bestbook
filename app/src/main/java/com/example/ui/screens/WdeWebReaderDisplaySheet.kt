package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.CustomImportedFont
import com.example.data.HorizontalPageEffect
import com.example.data.LibraryManager
import com.example.data.ReaderFontWeight
import com.example.data.ReaderPaperTheme
import com.example.data.ReaderPreferences
import com.example.data.ReaderScrollDirection
import com.example.ui.components.CustomReaderBackgroundControlPanel
import com.example.ui.components.DepthAntiquePaperSwatchBackdrop
import com.example.ui.components.LiquidDropletSelectionContainer
import com.example.ui.components.LiquidDropletSlider
import com.example.ui.components.NeoBrutalistPressBox
import com.example.ui.components.PaperThemeTextureBackdrop
import com.example.ui.components.ReaderPaperTextureCache
import com.example.ui.components.neoHardShadowColor
import com.example.ui.components.neoInkBorderColor
import com.example.ui.components.neoPaperSurfaceColor
import com.example.ui.components.neoSecondaryPaperColor
import com.example.ui.theme.IosBlue
import com.example.ui.theme.IosGreen
import com.example.ui.theme.IosRed
import com.example.ui.theme.NeoInkLight
import com.example.ui.theme.ReaderBrownPaper
import com.example.ui.theme.ReaderCreamPaper
import com.example.ui.theme.ReaderDarkInk
import com.example.ui.theme.ReaderDarkPaper
import com.example.ui.theme.ReaderFontRegistry
import com.example.ui.theme.ReaderWhitePaper
import java.util.Locale
import kotlinx.coroutines.launch

/**
 * Bảng "Cài đặt hiển thị" viết riêng hoàn toàn cho chế độ Đọc web trong WDE:
 * - Thiết kế đồng nhất 1:1 với Trình đọc sách chính của ứng dụng (vuốt xuống để đóng, danh sách font cuộn độc lập mượt mà).
 * - Tách biệt 100% dữ liệu & tùy chọn khỏi Trình đọc sách chính (thay đổi trong WDE không ảnh hưởng tới sách EPUB/app và ngược lại).
 */
@Composable
fun WdeWebReaderDisplaySheet(
    isEnabled: Boolean,
    prefs: ReaderPreferences,
    customFonts: List<CustomImportedFont>,
    onToggleEnabled: (Boolean) -> Unit,
    onSelectFont: (String) -> Unit,
    onSelectFontWeight: (ReaderFontWeight) -> Unit,
    onDecreaseFontSize: () -> Unit,
    onIncreaseFontSize: () -> Unit,
    onSelectScrollDirection: (ReaderScrollDirection) -> Unit,
    onSelectHorizontalPageEffect: (HorizontalPageEffect) -> Unit,
    onSetPageTurnSpeed: (Float) -> Unit,
    onResetPageTurnSpeed: () -> Unit,
    onDecreaseMargin: () -> Unit,
    onIncreaseMargin: () -> Unit,
    onDecreaseTopMargin: () -> Unit,
    onIncreaseTopMargin: () -> Unit,
    onDecreaseBottomMargin: () -> Unit,
    onIncreaseBottomMargin: () -> Unit,
    onDecreaseLineHeight: () -> Unit,
    onIncreaseLineHeight: () -> Unit,
    onDecreaseParagraphSpacing: () -> Unit,
    onIncreaseParagraphSpacing: () -> Unit,
    onDecreaseLetterSpacing: () -> Unit,
    onIncreaseLetterSpacing: () -> Unit,
    onSelectPaperTheme: (ReaderPaperTheme) -> Unit,
    onImportCustomPaperBgClick: () -> Unit,
    onClearCustomPaperBg: () -> Unit,
    onSetCustomPaperBgOverlayAlpha: (Float) -> Unit,
    onSetCustomPaperBgOverlayDark: (Boolean) -> Unit,
    onClose: () -> Unit
) {
    val sheetShape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)
    val cardBg = neoPaperSurfaceColor()
    val trayBg = neoSecondaryPaperColor()
    val inkBorder = neoInkBorderColor()
    val hardShadow = neoHardShadowColor()
    val primaryInk = MaterialTheme.colorScheme.onSurface
    val secondaryInk = MaterialTheme.colorScheme.onSurfaceVariant

    val density = LocalDensity.current
    val dismissThresholdPx = remember(density) { with(density) { 68.dp.toPx() } }
    val dismissSlideOffPx = remember(density) { with(density) { 520.dp.toPx() } }
    val dragOffsetY = remember { Animatable(0f) }
    val sheetScope = rememberCoroutineScope()
    val contentScrollState = rememberScrollState()
    val latestOnClose by rememberUpdatedState(onClose)

    fun settleOrDismissSheet(flingVelocityY: Float = 0f) {
        val currentOffset = dragOffsetY.value
        val shouldDismiss = currentOffset >= dismissThresholdPx ||
            (currentOffset > 12f && flingVelocityY > 650f)
        sheetScope.launch {
            if (shouldDismiss) {
                dragOffsetY.animateTo(
                    targetValue = dismissSlideOffPx,
                    animationSpec = tween(durationMillis = 165)
                )
                latestOnClose()
            } else {
                dragOffsetY.animateTo(
                    targetValue = 0f,
                    animationSpec = spring(dampingRatio = 0.84f, stiffness = 460f)
                )
            }
        }
    }

    val sheetPullDismissNestedScroll = remember(dismissThresholdPx) {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (source == NestedScrollSource.UserInput && available.y < 0f && dragOffsetY.value > 0f) {
                    val consumedY = maxOf(available.y, -dragOffsetY.value)
                    sheetScope.launch {
                        dragOffsetY.snapTo((dragOffsetY.value + consumedY).coerceAtLeast(0f))
                    }
                    return Offset(0f, consumedY)
                }
                return Offset.Zero
            }

            override fun onPostScroll(
                consumed: Offset,
                available: Offset,
                source: NestedScrollSource
            ): Offset {
                if (source == NestedScrollSource.UserInput && available.y > 0f && contentScrollState.value == 0) {
                    sheetScope.launch {
                        dragOffsetY.snapTo((dragOffsetY.value + available.y).coerceAtLeast(0f))
                    }
                    return Offset(0f, available.y)
                }
                return Offset.Zero
            }

            override suspend fun onPreFling(available: Velocity): Velocity {
                if (dragOffsetY.value > 0f) {
                    settleOrDismissSheet(flingVelocityY = available.y)
                    return available
                }
                return Velocity.Zero
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .graphicsLayer {
                translationY = dragOffsetY.value
            }
            .nestedScroll(sheetPullDismissNestedScroll)
            .clip(sheetShape)
            .background(cardBg)
            .border(1.5.dp, inkBorder, sheetShape)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = {}
            )
            .navigationBarsPadding()
            .testTag("wde_web_reader_popover")
    ) {
        // Thanh kéo (Drag handle) + tiêu đề + nút Bật/Tắt đọc web
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .pointerInput(dismissThresholdPx) {
                    var lastDragDelta = 0f
                    detectVerticalDragGestures(
                        onDragStart = { lastDragDelta = 0f },
                        onVerticalDrag = { _, dragAmount ->
                            lastDragDelta = dragAmount
                            sheetScope.launch {
                                dragOffsetY.snapTo((dragOffsetY.value + dragAmount).coerceAtLeast(0f))
                            }
                        },
                        onDragEnd = {
                            settleOrDismissSheet(flingVelocityY = if (lastDragDelta > 12f) 1100f else 0f)
                        },
                        onDragCancel = {
                            settleOrDismissSheet(0f)
                        }
                    )
                }
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp, bottom = 2.dp),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .width(38.dp)
                        .height(4.dp)
                        .clip(RoundedCornerShape(50))
                        .background(inkBorder.copy(alpha = 0.35f))
                )
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Cài đặt đọc web",
                        fontSize = 14.5.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = primaryInk,
                        maxLines = 1
                    )
                    Text(
                        text = if (isEnabled) "Riêng cho WDE • Đang bật" else "Riêng cho WDE • Đang tắt",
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
                        modifier = Modifier.padding(horizontal = 12.dp)
                    )
                }
            }
        }
        HorizontalDivider(thickness = 0.8.dp, color = MaterialTheme.colorScheme.outline)

        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(contentScrollState)
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // 0. Chọn Font chữ (Khung danh sách cuộn dọc độc lập mượt mà qua toàn bộ font)
            var fontMenuExpanded by remember { mutableStateOf(false) }
            val allFontOptions = remember(customFonts) { ReaderFontRegistry.allFontOptions(customFonts) }
            val currentFontName = remember(prefs.fontId, customFonts) {
                ReaderFontRegistry.findFontDisplayName(prefs.fontId, customFonts)
            }
            Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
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
                    NeoBrutalistPressBox(
                        onClick = { fontMenuExpanded = !fontMenuExpanded },
                        isPill = true,
                        shadowOffset = 2.dp,
                        pressDepth = 1.5.dp,
                        borderWidth = 1.5.dp,
                        containerColor = if (fontMenuExpanded) IosBlue else trayBg,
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
                                color = if (fontMenuExpanded) Color.White else IosBlue,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.widthIn(max = 135.dp)
                            )
                            Icon(
                                imageVector = if (fontMenuExpanded) {
                                    Icons.Rounded.KeyboardArrowUp
                                } else {
                                    Icons.Rounded.KeyboardArrowDown
                                },
                                contentDescription = "Chọn font chữ đọc web",
                                tint = if (fontMenuExpanded) Color.White else IosBlue,
                                modifier = Modifier.size(14.dp)
                            )
                        }
                    }
                }

                AnimatedVisibility(visible = fontMenuExpanded) {
                    val fontListScrollLock = remember {
                        object : NestedScrollConnection {
                            override fun onPostScroll(
                                consumed: Offset,
                                available: Offset,
                                source: NestedScrollSource
                            ): Offset = available

                            override suspend fun onPostFling(
                                consumed: Velocity,
                                available: Velocity
                            ): Velocity = available
                        }
                    }
                    val fontTrayShape = RoundedCornerShape(12.dp)
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 224.dp)
                            .clip(fontTrayShape)
                            .background(trayBg)
                            .border(1.2.dp, inkBorder, fontTrayShape)
                            .nestedScroll(fontListScrollLock)
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 224.dp)
                                .verticalScroll(rememberScrollState())
                                .padding(vertical = 4.dp)
                                .testTag("wde_web_reader_font_scroll_list")
                        ) {
                            LiquidDropletSelectionContainer(
                                selectedKey = prefs.fontId,
                                accentColor = IosBlue,
                                cornerRadius = 10.dp,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.fillMaxWidth()) {
                                    allFontOptions.forEachIndexed { idx, fontOpt ->
                                        val selected = prefs.fontId == fontOpt.id
                                        val itemFamily = remember(fontOpt.id, customFonts) {
                                            ReaderFontRegistry.resolveFontFamily(fontOpt.id, customFonts)
                                        }
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .liquidDropletOption(fontOpt.id)
                                                .clip(RoundedCornerShape(10.dp))
                                                .clickable(
                                                    interactionSource = remember { MutableInteractionSource() },
                                                    indication = null
                                                ) {
                                                    onSelectFont(fontOpt.id)
                                                }
                                                .padding(horizontal = 10.dp, vertical = 8.dp)
                                                .testTag("wde_web_reader_font_option_${fontOpt.id}"),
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
                                                    fontWeight = if (selected) FontWeight.ExtraBold else FontWeight.Medium,
                                                    color = primaryInk,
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
                                                    contentDescription = "Đang chọn",
                                                    tint = IosBlue,
                                                    modifier = Modifier.size(15.dp)
                                                )
                                            }
                                        }
                                        if (idx < allFontOptions.lastIndex) {
                                            HorizontalDivider(
                                                modifier = Modifier.padding(horizontal = 10.dp),
                                                thickness = 0.6.dp,
                                                color = MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // 1. Độ đậm chữ: Mảnh (300) / Đậm vừa (400) / Đậm (600)
            val currentPreviewFamily = remember(prefs.fontId, customFonts) {
                ReaderFontRegistry.resolveFontFamily(prefs.fontId, customFonts)
            }
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "Độ đậm chữ",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    color = primaryInk
                )
                LiquidDropletSelectionContainer(
                    selectedKey = prefs.fontWeight,
                    accentColor = IosBlue,
                    cornerRadius = 12.dp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(trayBg)
                        .border(1.3.dp, inkBorder, RoundedCornerShape(14.dp))
                        .padding(3.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        ReaderFontWeight.entries.forEach { weightOpt ->
                            val selected = prefs.fontWeight == weightOpt
                            val previewWeight = ReaderFontRegistry.toComposeFontWeight(weightOpt)
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(38.dp)
                                    .liquidDropletOption(weightOpt)
                                    .clip(RoundedCornerShape(11.dp))
                                    .clickable(
                                        interactionSource = remember { MutableInteractionSource() },
                                        indication = null
                                    ) { onSelectFontWeight(weightOpt) }
                                    .testTag("wde_web_font_weight_${weightOpt.storageKey}"),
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
                                        fontSize = 11.sp,
                                        lineHeight = 12.5.sp,
                                        fontFamily = currentPreviewFamily,
                                        fontWeight = if (selected) FontWeight.ExtraBold else previewWeight,
                                        color = if (selected) primaryInk else secondaryInk,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "${weightOpt.numericWeight}",
                                        fontSize = 8.5.sp,
                                        lineHeight = 9.5.sp,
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

            HorizontalDivider(thickness = 0.8.dp, color = MaterialTheme.colorScheme.outline)

            // 2. Cỡ chữ (13..48 sp)
            val clampedSize = prefs.fontSizeSp.coerceIn(
                LibraryManager.MIN_FONT_SIZE_SP,
                LibraryManager.MAX_FONT_SIZE_SP
            )
            WdeDisplayStepperRow(
                label = "Cỡ chữ",
                valueText = "${clampedSize.toInt()} sp",
                canDecrease = clampedSize > LibraryManager.MIN_FONT_SIZE_SP,
                canIncrease = clampedSize < LibraryManager.MAX_FONT_SIZE_SP,
                decreaseTag = "wde_web_reader_font_decrease",
                increaseTag = "wde_web_reader_font_increase",
                onDecrease = onDecreaseFontSize,
                onIncrease = onIncreaseFontSize
            )

            HorizontalDivider(thickness = 0.8.dp, color = MaterialTheme.colorScheme.outline)

            // 3. Kiểu lật trang (Cuộn dọc | Lật ngang) + Hiệu ứng lật trang + Tốc độ
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "Kiểu lật trang",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    color = primaryInk
                )
                LiquidDropletSelectionContainer(
                    selectedKey = prefs.scrollDirection,
                    accentColor = IosBlue,
                    cornerRadius = 50.dp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(50))
                        .background(trayBg)
                        .border(1.3.dp, inkBorder, RoundedCornerShape(50))
                        .padding(3.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        ReaderScrollDirection.entries.forEach { dir ->
                            val active = prefs.scrollDirection == dir
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(32.dp)
                                    .liquidDropletOption(dir)
                                    .clip(RoundedCornerShape(50))
                                    .clickable(
                                        interactionSource = remember { MutableInteractionSource() },
                                        indication = null
                                    ) { onSelectScrollDirection(dir) }
                                    .testTag("wde_web_scroll_${dir.storageKey}"),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = dir.label,
                                    fontSize = 11.sp,
                                    fontWeight = if (active) FontWeight.ExtraBold else FontWeight.SemiBold,
                                    color = if (active) primaryInk else secondaryInk,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }

                if (prefs.scrollDirection == ReaderScrollDirection.HORIZONTAL) {
                    Text(
                        text = "Hiệu ứng lật trang",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = secondaryInk,
                        modifier = Modifier.padding(top = 2.dp)
                    )
                    val effectRows = HorizontalPageEffect.entries.chunked(2)
                    LiquidDropletSelectionContainer(
                        selectedKey = prefs.horizontalPageEffect,
                        accentColor = IosBlue,
                        cornerRadius = 15.dp,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(trayBg)
                            .border(1.2.dp, inkBorder.copy(alpha = 0.8f), RoundedCornerShape(14.dp))
                            .padding(3.dp)
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            effectRows.forEach { rowEffects ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    rowEffects.forEach { effect ->
                                        val selected = prefs.horizontalPageEffect == effect
                                        val shortName = when (effect) {
                                            HorizontalPageEffect.PAGE_CURL -> "Lật trang 3D"
                                            HorizontalPageEffect.SLIDE -> "Đẩy ngang"
                                            HorizontalPageEffect.COVER -> "Chồng trang"
                                            HorizontalPageEffect.FLIP_3D -> "Gập trang 3D"
                                            HorizontalPageEffect.FADE -> "Mờ dần"
                                            HorizontalPageEffect.NONE -> "Không hiệu ứng"
                                        }
                                        Box(
                                            modifier = Modifier
                                                .weight(1f)
                                                .height(30.dp)
                                                .liquidDropletOption(effect)
                                                .clip(RoundedCornerShape(12.dp))
                                                .clickable(
                                                    interactionSource = remember { MutableInteractionSource() },
                                                    indication = null
                                                ) { onSelectHorizontalPageEffect(effect) }
                                                .testTag("wde_web_horizontal_effect_${effect.storageKey}"),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Text(
                                                text = shortName,
                                                fontSize = 10.sp,
                                                fontWeight = if (selected) FontWeight.ExtraBold else FontWeight.SemiBold,
                                                color = if (selected) primaryInk else secondaryInk,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 2.dp),
                        verticalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Text(
                                    text = "Tốc độ",
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = primaryInk,
                                    maxLines = 1
                                )
                                NeoBrutalistPressBox(
                                    onClick = onResetPageTurnSpeed,
                                    isPill = true,
                                    shadowOffset = 1.2.dp,
                                    pressDepth = 1.dp,
                                    borderWidth = 1.1.dp,
                                    containerColor = trayBg,
                                    borderColor = inkBorder,
                                    shadowColor = hardShadow,
                                    modifier = Modifier.testTag("wde_web_reset_page_speed_button")
                                ) {
                                    Text(
                                        text = "Đặt lại",
                                        fontSize = 9.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = IosBlue,
                                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                    )
                                }
                            }
                            LiquidDropletSlider(
                                value = prefs.pageTurnSpeed,
                                onValueChange = onSetPageTurnSpeed,
                                valueRange = LibraryManager.MIN_PAGE_TURN_SPEED..LibraryManager.MAX_PAGE_TURN_SPEED,
                                stepDelta = 0.1f,
                                valueFormatter = { String.format(Locale.US, "%.1fx", it) },
                                accentColor = IosBlue,
                                modifier = Modifier.testTag("wde_web_page_speed_slider")
                            )
                        }
                        Text(
                            text = "Chạm 2 mép hoặc vuốt ngang để lật trang trực tiếp trên web",
                            fontSize = 9.5.sp,
                            color = secondaryInk,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            HorizontalDivider(thickness = 0.8.dp, color = MaterialTheme.colorScheme.outline)

            // 4. Lề trái/phải, Lề trên, Lề dưới
            WdeDisplayStepperRow(
                label = "Lề trái / phải",
                valueText = "${prefs.pageMarginDp.toInt()} dp",
                canDecrease = prefs.pageMarginDp > LibraryManager.MIN_PAGE_MARGIN_DP,
                canIncrease = prefs.pageMarginDp < LibraryManager.MAX_PAGE_MARGIN_DP,
                decreaseTag = "wde_web_margin_decrease",
                increaseTag = "wde_web_margin_increase",
                onDecrease = onDecreaseMargin,
                onIncrease = onIncreaseMargin
            )

            WdeDisplayStepperRow(
                label = "Lề trên",
                valueText = "${prefs.topMarginDp.toInt()} dp",
                canDecrease = prefs.topMarginDp > LibraryManager.MIN_TOP_MARGIN_DP + 0.01f,
                canIncrease = prefs.topMarginDp < LibraryManager.MAX_TOP_MARGIN_DP - 0.01f,
                decreaseTag = "wde_web_top_margin_decrease",
                increaseTag = "wde_web_top_margin_increase",
                onDecrease = onDecreaseTopMargin,
                onIncrease = onIncreaseTopMargin
            )

            WdeDisplayStepperRow(
                label = "Lề dưới",
                valueText = "${prefs.bottomMarginDp.toInt()} dp",
                canDecrease = prefs.bottomMarginDp > LibraryManager.MIN_BOTTOM_MARGIN_DP + 0.01f,
                canIncrease = prefs.bottomMarginDp < LibraryManager.MAX_BOTTOM_MARGIN_DP - 0.01f,
                decreaseTag = "wde_web_bottom_margin_decrease",
                increaseTag = "wde_web_bottom_margin_increase",
                onDecrease = onDecreaseBottomMargin,
                onIncrease = onIncreaseBottomMargin
            )

            HorizontalDivider(thickness = 0.8.dp, color = MaterialTheme.colorScheme.outline)

            // 5. Giãn dòng, Khoảng cách đoạn, Giãn chữ
            WdeDisplayStepperRow(
                label = "Giãn dòng",
                valueText = String.format(Locale.US, "%.1fx", prefs.lineHeightMultiplier),
                canDecrease = prefs.lineHeightMultiplier > LibraryManager.MIN_LINE_HEIGHT_MULT + 0.01f,
                canIncrease = prefs.lineHeightMultiplier < LibraryManager.MAX_LINE_HEIGHT_MULT - 0.01f,
                decreaseTag = "wde_web_line_decrease",
                increaseTag = "wde_web_line_increase",
                onDecrease = onDecreaseLineHeight,
                onIncrease = onIncreaseLineHeight
            )

            WdeDisplayStepperRow(
                label = "Khoảng cách đoạn",
                valueText = "${prefs.paragraphSpacingDp.toInt()} dp",
                canDecrease = prefs.paragraphSpacingDp > LibraryManager.MIN_PARAGRAPH_SPACING_DP + 0.01f,
                canIncrease = prefs.paragraphSpacingDp < LibraryManager.MAX_PARAGRAPH_SPACING_DP - 0.01f,
                decreaseTag = "wde_web_paragraph_spacing_decrease",
                increaseTag = "wde_web_paragraph_spacing_increase",
                onDecrease = onDecreaseParagraphSpacing,
                onIncrease = onIncreaseParagraphSpacing
            )

            WdeDisplayStepperRow(
                label = "Giãn chữ",
                valueText = String.format(Locale.US, "%.2f", prefs.letterSpacingSp),
                canDecrease = prefs.letterSpacingSp > LibraryManager.MIN_LETTER_SPACING_SP + 0.01f,
                canIncrease = prefs.letterSpacingSp < LibraryManager.MAX_LETTER_SPACING_SP - 0.01f,
                decreaseTag = "wde_web_letter_decrease",
                increaseTag = "wde_web_letter_increase",
                onDecrease = onDecreaseLetterSpacing,
                onIncrease = onIncreaseLetterSpacing
            )

            HorizontalDivider(thickness = 0.8.dp, color = MaterialTheme.colorScheme.outline)

            // 6. Màu nền đọc (Giấy cổ chiều sâu, Ảnh nền tùy chỉnh riêng của WDE & 11 mẫu giấy)
            Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                Text(
                    text = "Màu nền đọc",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    color = primaryInk
                )

                val deepBlackInk = ReaderPaperTextureCache.DeepEspressoInk

                val isClassicSampleSelected = prefs.paperTheme == ReaderPaperTheme.CLASSIC_SAMPLE
                NeoBrutalistPressBox(
                    onClick = { onSelectPaperTheme(ReaderPaperTheme.CLASSIC_SAMPLE) },
                    cornerRadius = 11.dp,
                    shadowOffset = 2.dp,
                    pressDepth = 1.5.dp,
                    borderWidth = if (isClassicSampleSelected) 2.dp else 1.3.dp,
                    containerColor = ReaderPaperTextureCache.DepthPaperCenter,
                    borderColor = if (isClassicSampleSelected) IosBlue else inkBorder,
                    shadowColor = hardShadow,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(40.dp)
                        .testTag("wde_paper_classic_sample")
                ) {
                    Box(modifier = Modifier.fillMaxSize()) {
                        DepthAntiquePaperSwatchBackdrop(modifier = Modifier.fillMaxSize())
                        Row(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(horizontal = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = "Giấy cổ chiều sâu",
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = deepBlackInk,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            if (isClassicSampleSelected) {
                                Icon(
                                    imageVector = Icons.Rounded.Check,
                                    contentDescription = "Đang chọn Giấy cổ chiều sâu",
                                    tint = IosBlue,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    }
                }

                CustomReaderBackgroundControlPanel(
                    paperTheme = prefs.paperTheme,
                    customImagePath = prefs.customPaperBgPath,
                    customImageUpdatedAt = prefs.customPaperBgUpdatedAt,
                    overlayAlpha = prefs.customPaperBgOverlayAlpha,
                    overlayDark = prefs.customPaperBgOverlayDark,
                    accentColor = IosBlue,
                    trayBg = trayBg,
                    borderCol = inkBorder,
                    hardShadow = hardShadow,
                    primaryInk = primaryInk,
                    secondaryInk = secondaryInk,
                    tagPrefix = "wde_web",
                    onSelectCustomTheme = { onSelectPaperTheme(ReaderPaperTheme.CUSTOM_IMAGE) },
                    onImportClick = onImportCustomPaperBgClick,
                    onDeleteClick = onClearCustomPaperBg,
                    onOverlayAlphaChange = onSetCustomPaperBgOverlayAlpha,
                    onOverlayDarkChange = onSetCustomPaperBgOverlayDark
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
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            WdePaperSwatchCard(
                                theme = ReaderPaperTheme.EINK_WHITE,
                                color = Color(0xFFFFFFFF),
                                label = "Trắng",
                                labelInk = Color(0xFF000000),
                                selected = prefs.paperTheme == ReaderPaperTheme.EINK_WHITE,
                                contentDescription = "Nền giấy trắng E-Ink",
                                tag = "wde_paper_eink_white",
                                onClick = { onSelectPaperTheme(ReaderPaperTheme.EINK_WHITE) },
                                modifier = Modifier.weight(1f).liquidDropletOption(ReaderPaperTheme.EINK_WHITE)
                            )
                            WdePaperSwatchCard(
                                theme = ReaderPaperTheme.BOOK_BROWN,
                                color = ReaderBrownPaper,
                                label = "Cổ điển",
                                labelInk = deepBlackInk,
                                selected = prefs.paperTheme == ReaderPaperTheme.BOOK_BROWN,
                                contentDescription = "Nền cổ điển",
                                tag = "wde_paper_brown",
                                onClick = { onSelectPaperTheme(ReaderPaperTheme.BOOK_BROWN) },
                                modifier = Modifier.weight(1f).liquidDropletOption(ReaderPaperTheme.BOOK_BROWN)
                            )
                            WdePaperSwatchCard(
                                theme = ReaderPaperTheme.WARM_CREAM,
                                color = ReaderCreamPaper,
                                label = "Vàng ấm",
                                labelInk = deepBlackInk,
                                selected = prefs.paperTheme == ReaderPaperTheme.WARM_CREAM,
                                contentDescription = "Nền vàng ấm",
                                tag = "wde_paper_cream",
                                onClick = { onSelectPaperTheme(ReaderPaperTheme.WARM_CREAM) },
                                modifier = Modifier.weight(1f).liquidDropletOption(ReaderPaperTheme.WARM_CREAM)
                            )
                            WdePaperSwatchCard(
                                theme = ReaderPaperTheme.PURE_WHITE,
                                color = ReaderWhitePaper,
                                label = "Ngà sáng",
                                labelInk = deepBlackInk,
                                selected = prefs.paperTheme == ReaderPaperTheme.PURE_WHITE,
                                contentDescription = "Nền ngà sáng",
                                tag = "wde_paper_white",
                                onClick = { onSelectPaperTheme(ReaderPaperTheme.PURE_WHITE) },
                                modifier = Modifier.weight(1f).liquidDropletOption(ReaderPaperTheme.PURE_WHITE)
                            )
                            WdePaperSwatchCard(
                                theme = ReaderPaperTheme.DARK_NIGHT,
                                color = ReaderDarkPaper,
                                label = "Tối",
                                labelInk = ReaderDarkInk,
                                selected = prefs.paperTheme == ReaderPaperTheme.DARK_NIGHT,
                                contentDescription = "Chế độ nền tối",
                                tag = "wde_paper_dark",
                                onClick = { onSelectPaperTheme(ReaderPaperTheme.DARK_NIGHT) },
                                modifier = Modifier.weight(1f).liquidDropletOption(ReaderPaperTheme.DARK_NIGHT)
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            WdePaperSwatchCard(
                                theme = ReaderPaperTheme.OLD_BOOK_PAPER,
                                color = Color(0xFFE5D7BD),
                                label = "Giấy cũ",
                                labelInk = deepBlackInk,
                                selected = prefs.paperTheme == ReaderPaperTheme.OLD_BOOK_PAPER,
                                contentDescription = "Nền chất liệu giấy cũ",
                                tag = "wde_paper_old_book",
                                onClick = { onSelectPaperTheme(ReaderPaperTheme.OLD_BOOK_PAPER) },
                                modifier = Modifier.weight(1f).liquidDropletOption(ReaderPaperTheme.OLD_BOOK_PAPER)
                            )
                            WdePaperSwatchCard(
                                theme = ReaderPaperTheme.YELLOWED_BOOK_PAPER,
                                color = Color(0xFFECE3CE),
                                label = "Ngả vàng",
                                labelInk = deepBlackInk,
                                selected = prefs.paperTheme == ReaderPaperTheme.YELLOWED_BOOK_PAPER,
                                contentDescription = "Nền chất liệu ngả vàng",
                                tag = "wde_paper_yellowed_book",
                                onClick = { onSelectPaperTheme(ReaderPaperTheme.YELLOWED_BOOK_PAPER) },
                                modifier = Modifier.weight(1f).liquidDropletOption(ReaderPaperTheme.YELLOWED_BOOK_PAPER)
                            )
                            WdePaperSwatchCard(
                                theme = ReaderPaperTheme.AGED_BOOK_PAPER,
                                color = Color(0xFFDDC494),
                                label = "Sách tuổi",
                                labelInk = deepBlackInk,
                                selected = prefs.paperTheme == ReaderPaperTheme.AGED_BOOK_PAPER,
                                contentDescription = "Nền chất liệu sách tuổi",
                                tag = "wde_paper_aged_book",
                                onClick = { onSelectPaperTheme(ReaderPaperTheme.AGED_BOOK_PAPER) },
                                modifier = Modifier.weight(1f).liquidDropletOption(ReaderPaperTheme.AGED_BOOK_PAPER)
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            WdePaperSwatchCard(
                                theme = ReaderPaperTheme.MULBERRY_BOOK_PAPER,
                                color = Color(0xFFF5F0E4),
                                label = "Dâu tằm",
                                labelInk = deepBlackInk,
                                selected = prefs.paperTheme == ReaderPaperTheme.MULBERRY_BOOK_PAPER,
                                contentDescription = "Nền chất liệu giấy dâu tằm",
                                tag = "wde_paper_mulberry_book",
                                onClick = { onSelectPaperTheme(ReaderPaperTheme.MULBERRY_BOOK_PAPER) },
                                modifier = Modifier.weight(1f).liquidDropletOption(ReaderPaperTheme.MULBERRY_BOOK_PAPER)
                            )
                            WdePaperSwatchCard(
                                theme = ReaderPaperTheme.VINTAGE_FLORAL,
                                color = Color(0xFFE3D7BF),
                                label = "Kem cổ",
                                labelInk = deepBlackInk,
                                selected = prefs.paperTheme == ReaderPaperTheme.VINTAGE_FLORAL,
                                contentDescription = "Nền chất liệu kem cổ",
                                tag = "wde_paper_vintage_floral",
                                onClick = { onSelectPaperTheme(ReaderPaperTheme.VINTAGE_FLORAL) },
                                modifier = Modifier.weight(1f).liquidDropletOption(ReaderPaperTheme.VINTAGE_FLORAL)
                            )
                            WdePaperSwatchCard(
                                theme = ReaderPaperTheme.ANTIQUE_PARCHMENT,
                                color = Color(0xFFE0C89E),
                                label = "Sách cổ",
                                labelInk = deepBlackInk,
                                selected = prefs.paperTheme == ReaderPaperTheme.ANTIQUE_PARCHMENT,
                                contentDescription = "Nền chất liệu sách cổ",
                                tag = "wde_paper_antique_parchment",
                                onClick = { onSelectPaperTheme(ReaderPaperTheme.ANTIQUE_PARCHMENT) },
                                modifier = Modifier.weight(1f).liquidDropletOption(ReaderPaperTheme.ANTIQUE_PARCHMENT)
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(6.dp))
        }
    }
}

@Composable
private fun WdeDisplayStepperRow(
    label: String,
    valueText: String,
    canDecrease: Boolean,
    canIncrease: Boolean,
    decreaseTag: String,
    increaseTag: String,
    onDecrease: () -> Unit,
    onIncrease: () -> Unit
) {
    val primaryInk = MaterialTheme.colorScheme.onSurface
    val secondaryInk = MaterialTheme.colorScheme.onSurfaceVariant
    val trayBg = neoSecondaryPaperColor()
    val inkBorder = neoInkBorderColor()
    val hardShadow = neoHardShadowColor()

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold,
            color = primaryInk,
            softWrap = true,
            modifier = Modifier.weight(1f)
        )

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            NeoBrutalistPressBox(
                onClick = onDecrease,
                enabled = canDecrease,
                isCircle = true,
                shadowOffset = 2.dp,
                pressDepth = 2.dp,
                borderWidth = 1.5.dp,
                containerColor = trayBg,
                borderColor = inkBorder,
                shadowColor = hardShadow,
                modifier = Modifier
                    .size(30.dp)
                    .testTag(decreaseTag)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Remove,
                    contentDescription = "Giảm $label",
                    tint = if (canDecrease) primaryInk else secondaryInk.copy(alpha = 0.4f),
                    modifier = Modifier.size(14.dp)
                )
            }

            Box(
                modifier = Modifier
                    .widthIn(min = 52.dp)
                    .height(28.dp)
                    .clip(RoundedCornerShape(50))
                    .background(trayBg)
                    .border(1.2.dp, inkBorder, RoundedCornerShape(50))
                    .padding(horizontal = 8.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = valueText,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = primaryInk,
                    textAlign = TextAlign.Center,
                    maxLines = 1
                )
            }

            NeoBrutalistPressBox(
                onClick = onIncrease,
                enabled = canIncrease,
                isCircle = true,
                shadowOffset = 2.dp,
                pressDepth = 2.dp,
                borderWidth = 1.5.dp,
                containerColor = trayBg,
                borderColor = inkBorder,
                shadowColor = hardShadow,
                modifier = Modifier
                    .size(30.dp)
                    .testTag(increaseTag)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Add,
                    contentDescription = "Tăng $label",
                    tint = if (canIncrease) primaryInk else secondaryInk.copy(alpha = 0.4f),
                    modifier = Modifier.size(14.dp)
                )
            }
        }
    }
}

@Composable
private fun WdePaperSwatchCard(
    theme: ReaderPaperTheme,
    color: Color,
    label: String,
    labelInk: Color,
    selected: Boolean,
    contentDescription: String,
    tag: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val swatchShape = RoundedCornerShape(9.dp)
    Box(
        modifier = modifier
            .height(38.dp)
            .clip(swatchShape)
            .background(color)
            .border(
                width = if (selected) 1.6.dp else 1.2.dp,
                color = if (selected) IosBlue.copy(alpha = 0.72f) else neoInkBorderColor().copy(alpha = 0.65f),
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
                .padding(horizontal = 3.dp),
            contentAlignment = Alignment.Center
        ) {
            if (selected) {
                Box(
                    modifier = Modifier
                        .size(20.dp)
                        .clip(CircleShape)
                        .background(IosGreen)
                        .border(1.2.dp, NeoInkLight, CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Check,
                        contentDescription = contentDescription,
                        tint = Color.White,
                        modifier = Modifier.size(12.dp)
                    )
                }
            } else {
                Text(
                    text = label,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    color = labelInk,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center
                )
            }
        }
    }
}
