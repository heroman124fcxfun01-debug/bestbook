package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoStories
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.FormatSize
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.LibraryAdd
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.SwipeLeft
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material.icons.rounded.VerticalAlignBottom
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.example.ui.components.LiquidDropletSelectionContainer
import com.example.ui.components.neoHardOffsetShadow
import com.example.ui.theme.IosBlue
import com.example.ui.theme.IosGreen
import com.example.ui.theme.IosOrange
import com.example.ui.theme.IosRed
import com.example.wde.WdeCustomNextTarget
import com.example.wde.WdeLivePageTurnMode
import com.example.wde.WdeLiveReaderState

/**
 * Lớp giao diện nổi cho chế độ "Đọc trực tiếp WebView (Live Reader + Vision OCR + VieNeu-TTS)":
 * - Thanh điều khiển nổi tối giản có thể ẩn/hiện:
 *   + Nghe đọc (OCR) bằng giọng VieNeu-TTS v3 Turbo (48 kHz) gối đầu 1 trang chính + 1 trang đệm.
 *   + Nút "Gom EPUB" (bật sáng xanh để lưu đồng thời các trang đang đọc thành file EPUB mới).
 *   + Nút "Gom tiếp" bên cạnh (chọn file EPUB có sẵn -> bật sáng cam -> bấm Nghe đọc OCR để nối tiếp vào file đó).
 *   + 2 chế độ chuyển trang dùng chung với Quét WDE: Vuốt ngang & Tìm nút chương (+ khóa nút chuyển chương thủ công).
 * - Thanh phụ đề nổi gọn dưới đáy hiển thị chính xác câu VieNeu đang đọc.
 * - Chế độ "Màn hình đen tiết kiệm pin" (#000000 OLED).
 */
@Composable
fun WdeLiveReaderOverlay(
    liveState: WdeLiveReaderState,
    savedNextTarget: WdeCustomNextTarget?,
    isDarkSurface: Boolean,
    onTogglePlayPause: () -> Unit,
    onStopSpeaking: () -> Unit,
    onToggleCollectNewEpub: () -> Unit,
    onOpenAppendBookPicker: () -> Unit,
    onClearAppendTarget: () -> Unit,
    onSelectPageTurnMode: (WdeLivePageTurnMode) -> Unit,
    onStartPickNextButton: () -> Unit,
    onCancelPickNextButton: () -> Unit,
    onPickNextButtonCoordinate: (relX: Float, relY: Float) -> Unit,
    onClearSavedNextTarget: () -> Unit,
    onOpenStylePopover: () -> Unit,
    onSetControlsVisible: (Boolean) -> Unit,
    onSetBlackScreenSaver: (Boolean) -> Unit,
    onExitLiveReader: () -> Unit,
    modifier: Modifier = Modifier
) {
    if (!liveState.isLiveReaderActive && !liveState.isPickingNextButton) return

    val cardBg = if (isDarkSurface) Color(0xEB1A1B20) else Color(0xF2FBF9F4)
    val cardBorder = if (isDarkSurface) Color.White.copy(alpha = 0.20f) else Color.White.copy(alpha = 0.90f)
    val outerStroke = if (isDarkSurface) Color.Black.copy(alpha = 0.55f) else Color.Black.copy(alpha = 0.14f)
    val primaryText = if (isDarkSurface) Color(0xFFF5F5F7) else Color(0xFF1A1B1E)
    val secondaryText = if (isDarkSurface) Color(0xFFB5B6BE) else Color(0xFF5A5C66)
    val chipBg = if (isDarkSurface) Color.White.copy(alpha = 0.10f) else Color.Black.copy(alpha = 0.055f)

    Box(modifier = modifier.fillMaxSize()) {
        // =====================================================================
        // 1. THANH ĐIỀU KHIỂN NỔI TỐI GIẢN (CÓ THỂ ẨN / HIỆN)
        // =====================================================================
        AnimatedVisibility(
            visible = liveState.isLiveReaderActive &&
                liveState.areControlsVisible &&
                !liveState.isBlackScreenSaver &&
                !liveState.isPickingNextButton,
            enter = slideInVertically { -it } + fadeIn(),
            exit = slideOutVertically { -it } + fadeOut(),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(horizontal = 10.dp, vertical = 8.dp)
                .widthIn(max = 520.dp)
        ) {
            val raisedShadowColor = if (isDarkSurface) Color(0x88000000) else Color(0x2E1A1B1E)
            val raisedOutlineColor = if (isDarkSurface) Color.White.copy(alpha = 0.24f) else Color(0xFF1A1B1E).copy(alpha = 0.22f)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .neoHardOffsetShadow(
                        cornerRadius = 22.dp,
                        offsetX = 2.dp,
                        offsetY = 3.dp,
                        shadowColor = raisedShadowColor
                    )
                    .clip(RoundedCornerShape(22.dp))
                    .background(cardBg)
                    .border(1.3.dp, cardBorder, RoundedCornerShape(22.dp))
                    .border(1.0.dp, raisedOutlineColor, RoundedCornerShape(22.dp))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {}
                    )
                    .padding(horizontal = 12.dp, vertical = 10.dp)
                    .testTag("wde_live_reader_controls_panel"),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                // Hàng 1: Trạng thái đọc + nút Giao diện (Aa), Màn hình đen, Thu gọn, Thoát
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(28.dp)
                            .clip(CircleShape)
                            .background(
                                if (liveState.isSpeaking) IosGreen.copy(alpha = 0.18f)
                                else IosBlue.copy(alpha = 0.16f)
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        if (liveState.isOcrBusy) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(14.dp),
                                strokeWidth = 2.dp,
                                color = IosBlue
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Rounded.AutoStories,
                                contentDescription = null,
                                tint = if (liveState.isSpeaking) IosGreen else IosBlue,
                                modifier = Modifier.size(15.dp)
                            )
                        }
                    }

                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = when {
                                liveState.isSpeaking && liveState.bufferedPageNumber > liveState.currentReadingPageNumber ->
                                    "Trang ${liveState.currentReadingPageNumber} • Đệm T${liveState.bufferedPageNumber}"
                                liveState.isSpeaking ->
                                    "Đang đọc Trang ${liveState.currentReadingPageNumber.coerceAtLeast(1)}"
                                else -> "Đọc trực tiếp WebView"
                            },
                            fontSize = 12.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = primaryText,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            softWrap = true
                        )
                        if (liveState.statusMessage.isNotBlank()) {
                            Text(
                                text = liveState.statusMessage,
                                fontSize = 10.sp,
                                lineHeight = 12.5.sp,
                                color = secondaryText,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                softWrap = true
                            )
                        }
                    }

                    LiveReaderMiniIconButton(
                        icon = Icons.Rounded.FormatSize,
                        contentDescription = "Cài đặt nền giấy & phông chữ",
                        tint = primaryText,
                        bgColor = chipBg,
                        testTagName = "wde_live_reader_style_button",
                        onClick = onOpenStylePopover
                    )
                    LiveReaderMiniIconButton(
                        icon = Icons.Rounded.DarkMode,
                        contentDescription = "Màn hình đen tiết kiệm pin",
                        tint = IosOrange,
                        bgColor = IosOrange.copy(alpha = 0.15f),
                        testTagName = "wde_live_reader_black_screen_button",
                        onClick = { onSetBlackScreenSaver(true) }
                    )
                    LiveReaderMiniIconButton(
                        icon = Icons.Rounded.ExpandLess,
                        contentDescription = "Thu gọn thanh điều khiển",
                        tint = primaryText,
                        bgColor = chipBg,
                        testTagName = "wde_live_reader_collapse_button",
                        onClick = { onSetControlsVisible(false) }
                    )
                    LiveReaderMiniIconButton(
                        icon = Icons.Rounded.Close,
                        contentDescription = "Thoát đọc trực tiếp",
                        tint = IosRed,
                        bgColor = IosRed.copy(alpha = 0.14f),
                        testTagName = "wde_live_reader_exit_button",
                        onClick = onExitLiveReader
                    )
                }

                // Hàng 2: Nghe đọc (OCR) + [Dừng] + "Gom EPUB" + "Gom tiếp"
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    val isPlayingActive = liveState.isSpeaking && !liveState.isPaused
                    Row(
                        modifier = Modifier
                            .weight(1.15f)
                            .height(38.dp)
                            .clip(RoundedCornerShape(13.dp))
                            .background(if (isPlayingActive) IosOrange else IosBlue)
                            .clickable(onClick = onTogglePlayPause)
                            .padding(horizontal = 8.dp)
                            .testTag("wde_live_reader_play_pause_button"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        Icon(
                            imageVector = if (isPlayingActive) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                            contentDescription = if (isPlayingActive) "Tạm dừng đọc" else "Nghe đọc OCR bằng giọng VieNeu",
                            tint = Color.White,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(3.dp))
                        Text(
                            text = when {
                                isPlayingActive -> "Tạm dừng"
                                liveState.isSpeaking && liveState.isPaused -> "Tiếp tục"
                                else -> "Nghe đọc (OCR)"
                            },
                            fontSize = 11.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            softWrap = false
                        )
                    }

                    if (liveState.isSpeaking) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(RoundedCornerShape(13.dp))
                                .background(IosRed.copy(alpha = 0.16f))
                                .border(1.dp, IosRed.copy(alpha = 0.45f), RoundedCornerShape(13.dp))
                                .clickable(onClick = onStopSpeaking)
                                .testTag("wde_live_reader_stop_button"),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Stop,
                                contentDescription = "Dừng đọc",
                                tint = IosRed,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }

                    // Nút "Gom EPUB" (thay thế "Trang sau") — sáng xanh khi bật
                    val collectNewOn = liveState.collectNewEpubEnabled
                    Row(
                        modifier = Modifier
                            .height(38.dp)
                            .clip(RoundedCornerShape(13.dp))
                            .background(if (collectNewOn) IosGreen else chipBg)
                            .border(
                                width = if (collectNewOn) 1.2.dp else 1.dp,
                                color = if (collectNewOn) IosGreen else outerStroke,
                                shape = RoundedCornerShape(13.dp)
                            )
                            .clickable(onClick = onToggleCollectNewEpub)
                            .padding(horizontal = 8.dp)
                            .testTag("wde_live_reader_collect_epub_button"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Save,
                            contentDescription = "Gom EPUB khi nghe đọc",
                            tint = if (collectNewOn) Color.White else primaryText,
                            modifier = Modifier.size(14.dp)
                        )
                        Spacer(modifier = Modifier.width(3.dp))
                        Text(
                            text = if (collectNewOn && liveState.collectedPageCount > 0) {
                                "Gom (${liveState.collectedPageCount})"
                            } else {
                                "Gom EPUB"
                            },
                            fontSize = 11.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = if (collectNewOn) Color.White else primaryText,
                            maxLines = 1,
                            softWrap = false
                        )
                    }

                    // Nút "Gom tiếp" bên cạnh nút "Gom EPUB" — chọn file EPUB -> sáng cam khi đã chọn
                    val appendOn = liveState.isAppendCollectActive
                    Row(
                        modifier = Modifier
                            .height(38.dp)
                            .clip(RoundedCornerShape(13.dp))
                            .background(if (appendOn) IosOrange else chipBg)
                            .border(
                                width = if (appendOn) 1.2.dp else 1.dp,
                                color = if (appendOn) IosOrange else outerStroke,
                                shape = RoundedCornerShape(13.dp)
                            )
                            .clickable(onClick = onOpenAppendBookPicker)
                            .padding(horizontal = 8.dp)
                            .testTag("wde_live_reader_collect_continue_button"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.LibraryAdd,
                            contentDescription = "Gom tiếp vào file EPUB đã chọn",
                            tint = if (appendOn) Color.White else primaryText,
                            modifier = Modifier.size(14.dp)
                        )
                        Spacer(modifier = Modifier.width(3.dp))
                        Text(
                            text = if (appendOn && liveState.collectedPageCount > 0) {
                                "Tiếp (${liveState.collectedPageCount})"
                            } else {
                                "Gom tiếp"
                            },
                            fontSize = 11.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = if (appendOn) Color.White else primaryText,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }

                // Dải hiển thị sách đang bật "Gom tiếp" hoặc tiến độ "Gom EPUB"
                AnimatedVisibility(visible = liveState.isAppendCollectActive || liveState.collectNewEpubEnabled) {
                    val isAppend = liveState.isAppendCollectActive
                    val pillAccent = if (isAppend) IosOrange else IosGreen
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(11.dp))
                            .background(pillAccent.copy(alpha = if (isDarkSurface) 0.20f else 0.13f))
                            .border(1.dp, pillAccent.copy(alpha = 0.45f), RoundedCornerShape(11.dp))
                            .padding(horizontal = 9.dp, vertical = 5.dp)
                            .testTag("wde_live_reader_collect_status_pill"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = if (isAppend) Icons.Rounded.LibraryAdd else Icons.Rounded.Save,
                            contentDescription = null,
                            tint = pillAccent,
                            modifier = Modifier.size(13.dp)
                        )
                        Text(
                            text = if (isAppend) {
                                "Gom tiếp: ${liveState.appendTargetBookTitle.orEmpty()} • ${liveState.collectedPageCount} trang"
                            } else {
                                "Đang bật Gom EPUB mới • Đã gom ${liveState.collectedPageCount} trang"
                            },
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = primaryText,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        if (isAppend) {
                            Box(
                                modifier = Modifier
                                    .size(20.dp)
                                    .clip(CircleShape)
                                    .background(IosRed.copy(alpha = 0.16f))
                                    .clickable(onClick = onClearAppendTarget)
                                    .testTag("wde_live_reader_clear_append_target_button"),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = "Tắt gom tiếp",
                                    tint = IosRed,
                                    modifier = Modifier.size(12.dp)
                                )
                            }
                        }
                    }
                }

                // Hàng 3: 2 nút chuyển chế độ sang trang (dùng chung lõi với Quét & Quét tiếp + hiệu ứng giọt nước nhảy ngang)
                LiquidDropletSelectionContainer(
                    selectedKey = liveState.pageTurnMode,
                    accentColor = IosBlue,
                    cornerRadius = 12.dp,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        val isSwipeMode = liveState.pageTurnMode == WdeLivePageTurnMode.HORIZONTAL_SWIPE
                        LiveReaderModeChip(
                            icon = Icons.Rounded.SwipeLeft,
                            label = "Vuốt ngang",
                            selected = isSwipeMode,
                            isDarkSurface = isDarkSurface,
                            primaryText = primaryText,
                            chipBg = chipBg,
                            testTagName = "wde_live_mode_swipe_button",
                            onClick = { onSelectPageTurnMode(WdeLivePageTurnMode.HORIZONTAL_SWIPE) },
                            modifier = Modifier
                                .weight(1f)
                                .liquidDropletOption(WdeLivePageTurnMode.HORIZONTAL_SWIPE)
                        )
                        LiveReaderModeChip(
                            icon = Icons.Rounded.VerticalAlignBottom,
                            label = "Tìm nút chương",
                            selected = !isSwipeMode,
                            isDarkSurface = isDarkSurface,
                            primaryText = primaryText,
                            chipBg = chipBg,
                            testTagName = "wde_live_mode_scroll_next_button",
                            onClick = { onSelectPageTurnMode(WdeLivePageTurnMode.VERTICAL_SCROLL_NEXT) },
                            modifier = Modifier
                                .weight(1f)
                                .liquidDropletOption(WdeLivePageTurnMode.VERTICAL_SCROLL_NEXT)
                        )
                    }
                }

                // Hàng 3b (khi chọn Chế độ 2): Nút "Chọn nút chuyển chương" thủ công + trạng thái nút đã khóa
                AnimatedVisibility(visible = liveState.pageTurnMode == WdeLivePageTurnMode.VERTICAL_SCROLL_NEXT) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(chipBg)
                            .padding(horizontal = 8.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .background(IosBlue.copy(alpha = 0.16f))
                                .border(1.dp, IosBlue.copy(alpha = 0.45f), RoundedCornerShape(10.dp))
                                .clickable(onClick = onStartPickNextButton)
                                .padding(horizontal = 9.dp, vertical = 5.dp)
                                .testTag("wde_live_pick_next_chapter_button"),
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
                                fontWeight = FontWeight.SemiBold,
                                color = IosGreen,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                softWrap = true,
                                modifier = Modifier.weight(1f)
                            )
                            Box(
                                modifier = Modifier
                                    .size(22.dp)
                                    .clip(CircleShape)
                                    .background(IosRed.copy(alpha = 0.14f))
                                    .clickable(onClick = onClearSavedNextTarget)
                                    .testTag("wde_live_clear_next_chapter_button"),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = "Bỏ khóa nút chuyển chương",
                                    tint = IosRed,
                                    modifier = Modifier.size(12.dp)
                                )
                            }
                        } else {
                            Text(
                                text = "Tự tìm nút ở cuối trang",
                                fontSize = 10.5.sp,
                                color = secondaryText,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                softWrap = true,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            }
        }

        // =====================================================================
        // 2. THÔNG BÁO "NGHE ẨN" GỌN NHẸ TRÊN ĐỈNH KHI ĐANG NGHE (CHẠM VÀO ĐỂ OUT RA)
        //    Giữ trống hoàn toàn khung đọc WebView để thao tác sang trang không bao giờ ảnh hưởng việc nghe!
        // =====================================================================
        AnimatedVisibility(
            visible = liveState.isLiveReaderActive &&
                liveState.isSpeaking &&
                !liveState.areControlsVisible &&
                !liveState.isBlackScreenSaver &&
                !liveState.isPickingNextButton,
            enter = slideInVertically { -it } + fadeIn(),
            exit = slideOutVertically { -it } + fadeOut(),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = 6.dp, start = 12.dp, end = 12.dp)
                .widthIn(max = 420.dp)
        ) {
            val pillShadow = if (isDarkSurface) Color(0x99000000) else Color(0x381A1B1E)
            val collectSuffix = if (liveState.isCollectingEpub && liveState.collectedPageCount > 0) {
                " • Gom ${liveState.collectedPageCount}"
            } else {
                ""
            }
            val voiceSuffix = liveState.activeVoiceLabel.takeIf { it.isNotBlank() }?.let { " • $it" }.orEmpty()
            Row(
                modifier = Modifier
                    .neoHardOffsetShadow(
                        cornerRadius = 999.dp,
                        offsetX = 1.5.dp,
                        offsetY = 2.dp,
                        shadowColor = pillShadow
                    )
                    .clip(RoundedCornerShape(50))
                    .background(Color(0xEB151922))
                    .border(1.2.dp, IosGreen.copy(alpha = 0.72f), RoundedCornerShape(50))
                    .clickable(onClick = onStopSpeaking)
                    .padding(start = 10.dp, end = 8.dp, top = 6.dp, bottom = 6.dp)
                    .testTag("wde_live_reader_discreet_listening_banner"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(26.dp)
                        .clip(CircleShape)
                        .background(IosGreen.copy(alpha = 0.22f)),
                    contentAlignment = Alignment.Center
                ) {
                    if (liveState.isOcrBusy) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(13.dp),
                            strokeWidth = 2.dp,
                            color = IosGreen
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Rounded.Headphones,
                            contentDescription = "Đang nghe ẩn",
                            tint = Color(0xFF7CF5A4),
                            modifier = Modifier.size(15.dp)
                        )
                    }
                }
                Column(modifier = Modifier.weight(1f, fill = false)) {
                    Text(
                        text = "Đang nghe ẩn • Trang ${liveState.currentReadingPageNumber.coerceAtLeast(1)}$voiceSuffix$collectSuffix",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "Chạm vào thông báo này để dừng & thoát nghe",
                        fontSize = 9.5.sp,
                        fontWeight = FontWeight.Medium,
                        color = Color(0xFFB7C4D6),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Box(
                    modifier = Modifier
                        .size(24.dp)
                        .clip(CircleShape)
                        .background(IosRed.copy(alpha = 0.26f))
                        .border(0.8.dp, IosRed.copy(alpha = 0.65f), CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Thoát chế độ nghe ẩn",
                        tint = Color(0xFFFF8E8E),
                        modifier = Modifier.size(14.dp)
                    )
                }
            }
        }

        // =====================================================================
        // 2b. NÚT VIÊN THUỐC NHỎ MỞ LẠI THANH ĐIỀU KHIỂN KHI KHÔNG NGHE & ĐANG THU GỌN
        // =====================================================================
        AnimatedVisibility(
            visible = liveState.isLiveReaderActive &&
                !liveState.isSpeaking &&
                !liveState.areControlsVisible &&
                !liveState.isBlackScreenSaver &&
                !liveState.isPickingNextButton,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(top = 10.dp, end = 10.dp)
        ) {
            val pillShadow = if (isDarkSurface) Color(0x88000000) else Color(0x301A1B1E)
            val pillOutline = if (isDarkSurface) Color.White.copy(alpha = 0.28f) else Color(0xFF1A1B1E).copy(alpha = 0.22f)
            Row(
                modifier = Modifier
                    .neoHardOffsetShadow(
                        cornerRadius = 18.dp,
                        offsetX = 1.5.dp,
                        offsetY = 2.dp,
                        shadowColor = pillShadow
                    )
                    .clip(RoundedCornerShape(50))
                    .background(cardBg)
                    .border(1.1.dp, cardBorder, RoundedCornerShape(50))
                    .border(0.9.dp, pillOutline, RoundedCornerShape(50))
                    .clickable { onSetControlsVisible(true) }
                    .padding(horizontal = 10.dp, vertical = 6.dp)
                    .testTag("wde_live_reader_expand_pill"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.AutoStories,
                    contentDescription = "Mở thanh điều khiển đọc sách",
                    tint = IosBlue,
                    modifier = Modifier.size(14.dp)
                )
                Text(
                    text = "Đọc",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = primaryText,
                    maxLines = 1
                )
                Icon(
                    imageVector = Icons.Rounded.ExpandMore,
                    contentDescription = null,
                    tint = secondaryText,
                    modifier = Modifier.size(15.dp)
                )
            }
        }

        // =====================================================================
        // 3. THANH PHỤ ĐỀ NỔI GỌN DƯỚI ĐÁY (CHỈ HIỆN KHI MỞ THANH ĐIỀU KHIỂN, KHÔNG CHE TRANG KHI NGHE ẨN)
        // =====================================================================
        AnimatedVisibility(
            visible = liveState.isLiveReaderActive &&
                liveState.isSpeaking &&
                liveState.areControlsVisible &&
                (liveState.currentSubtitle.isNotBlank() || liveState.isOcrBusy) &&
                !liveState.isBlackScreenSaver &&
                !liveState.isPickingNextButton,
            enter = slideInVertically { it } + fadeIn(),
            exit = slideOutVertically { it } + fadeOut(),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(start = 12.dp, end = 12.dp, bottom = 12.dp)
                .widthIn(max = 520.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(if (isDarkSurface) Color(0xEE14151A) else Color(0xF51D2028))
                    .border(1.dp, Color.White.copy(alpha = 0.22f), RoundedCornerShape(18.dp))
                    .padding(horizontal = 12.dp, vertical = 9.dp)
                    .testTag("wde_live_reader_subtitle_bar"),
                verticalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(IosGreen.copy(alpha = 0.22f))
                            .padding(horizontal = 7.dp, vertical = 2.dp)
                    ) {
                        Text(
                            text = if (liveState.bufferedPageNumber > liveState.currentReadingPageNumber) {
                                "Trang ${liveState.currentReadingPageNumber} ▸ Đệm T${liveState.bufferedPageNumber}"
                            } else {
                                "Trang ${liveState.currentReadingPageNumber.coerceAtLeast(1)}"
                            },
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color(0xFF7CF5A4),
                            maxLines = 1
                        )
                    }

                    if (liveState.isCollectingEpub) {
                        val badgeColor = if (liveState.isAppendCollectActive) IosOrange else IosGreen
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .background(badgeColor.copy(alpha = 0.24f))
                                .padding(horizontal = 7.dp, vertical = 2.dp)
                        ) {
                            Text(
                                text = "EPUB: ${liveState.collectedPageCount}",
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (liveState.isAppendCollectActive) Color(0xFFFFD08A) else Color(0xFF8CFFB3),
                                maxLines = 1
                            )
                        }
                    }

                    Spacer(modifier = Modifier.weight(1f))

                    // Nút Tạm dừng / Tiếp tục ngay trên thanh phụ đề
                    Box(
                        modifier = Modifier
                            .size(28.dp)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.14f))
                            .clickable(onClick = onTogglePlayPause)
                            .testTag("wde_live_subtitle_play_pause_button"),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = if (liveState.isPaused) Icons.Rounded.PlayArrow else Icons.Rounded.Pause,
                            contentDescription = if (liveState.isPaused) "Tiếp tục đọc" else "Tạm dừng đọc",
                            tint = Color.White,
                            modifier = Modifier.size(16.dp)
                        )
                    }

                    // Nút bật nhanh Màn hình đen tiết kiệm pin ngay trên thanh phụ đề
                    Box(
                        modifier = Modifier
                            .size(28.dp)
                            .clip(CircleShape)
                            .background(IosOrange.copy(alpha = 0.22f))
                            .clickable { onSetBlackScreenSaver(true) }
                            .testTag("wde_live_subtitle_black_screen_button"),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.DarkMode,
                            contentDescription = "Màn hình đen tiết kiệm pin",
                            tint = Color(0xFFFFC168),
                            modifier = Modifier.size(15.dp)
                        )
                    }
                }

                Text(
                    text = liveState.currentSubtitle.ifBlank { liveState.statusMessage },
                    fontSize = 13.sp,
                    lineHeight = 18.sp,
                    fontWeight = FontWeight.Medium,
                    color = Color.White,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                    softWrap = true
                )
            }
        }

        // =====================================================================
        // 4. LỚP CHẠM KHÓA "CHỌN NÚT CHUYỂN CHƯƠNG" (DÙNG CHUNG CHO ĐỌC SÁCH & QUÉT)
        // =====================================================================
        if (liveState.isPickingNextButton) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .zIndex(90f)
                    .background(Color(0x550F172A))
                    .pointerInput(Unit) {
                        detectTapGestures { offset ->
                            val w = size.width.coerceAtLeast(1).toFloat()
                            val h = size.height.coerceAtLeast(1).toFloat()
                            onPickNextButtonCoordinate(
                                (offset.x / w).coerceIn(0.02f, 0.98f),
                                (offset.y / h).coerceIn(0.02f, 0.98f)
                            )
                        }
                    }
                    .testTag("wde_live_next_button_picker_overlay")
            ) {
                Row(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(horizontal = 12.dp, vertical = 12.dp)
                        .widthIn(max = 480.dp)
                        .clip(RoundedCornerShape(18.dp))
                        .background(Color(0xF51E293B))
                        .border(1.2.dp, IosBlue, RoundedCornerShape(18.dp))
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = {}
                        )
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.TouchApp,
                        contentDescription = null,
                        tint = Color(0xFF60A5FA),
                        modifier = Modifier.size(20.dp)
                    )
                    Text(
                        text = "Chạm chính xác vào nút Chuyển chương ở cuối trang web để khóa vị trí",
                        fontSize = 12.sp,
                        lineHeight = 16.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = Color.White,
                        softWrap = true,
                        modifier = Modifier.weight(1f)
                    )
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(IosRed.copy(alpha = 0.24f))
                            .clickable(onClick = onCancelPickNextButton)
                            .padding(horizontal = 10.dp, vertical = 6.dp)
                            .testTag("wde_live_picker_cancel_button")
                    ) {
                        Text(
                            text = "Hủy",
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color(0xFFFF9A9A)
                        )
                    }
                }
            }
        }
    }
}

/**
 * Chế độ "Màn hình đen tiết kiệm pin" (#000000 OLED) phủ toàn màn hình (bao gồm thanh trạng thái),
 * chỉ hiển thị mờ tiến độ trang đang đọc và nút mở lại màn hình.
 */
@Composable
fun WdeBlackBatterySaverOverlay(
    liveState: WdeLiveReaderState,
    onTogglePlayPause: () -> Unit,
    onUnlock: () -> Unit,
    modifier: Modifier = Modifier
) {
    if (!liveState.isLiveReaderActive || !liveState.isBlackScreenSaver) return

    Box(
        modifier = modifier
            .fillMaxSize()
            .zIndex(200f)
            .background(Color.Black)
            .statusBarsPadding()
            .navigationBarsPadding()
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = {}
            )
            .testTag("wde_live_black_screen_overlay"),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.DarkMode,
                contentDescription = null,
                tint = Color(0xFF4C4C52),
                modifier = Modifier.size(28.dp)
            )

            Text(
                text = if (liveState.isSpeaking) {
                    "Đang đọc Trang ${liveState.currentReadingPageNumber.coerceAtLeast(1)}"
                } else {
                    "Màn hình đen tiết kiệm pin"
                },
                fontSize = 18.sp,
                fontWeight = FontWeight.SemiBold,
                color = Color(0xFF6E6E75),
                textAlign = TextAlign.Center,
                softWrap = true
            )

            if (liveState.bufferedPageNumber > liveState.currentReadingPageNumber) {
                Text(
                    text = "Đã đệm sẵn Trang ${liveState.bufferedPageNumber}",
                    fontSize = 12.sp,
                    color = Color(0xFF45454C),
                    textAlign = TextAlign.Center
                )
            }

            if (liveState.isSpeaking && liveState.currentSubtitle.isNotBlank()) {
                Text(
                    text = liveState.currentSubtitle,
                    fontSize = 12.5.sp,
                    lineHeight = 18.sp,
                    color = Color(0xFF4E4E55),
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    softWrap = true,
                    modifier = Modifier.widthIn(max = 320.dp)
                )
            }

            Spacer(modifier = Modifier.height(10.dp))

            Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (liveState.isSpeaking) {
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(Color(0xFF141417))
                            .border(1.dp, Color(0xFF2B2B30), RoundedCornerShape(50))
                            .clickable(onClick = onTogglePlayPause)
                            .padding(horizontal = 16.dp, vertical = 10.dp)
                            .testTag("wde_live_black_screen_play_pause_button"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = if (liveState.isPaused) Icons.Rounded.PlayArrow else Icons.Rounded.Pause,
                            contentDescription = if (liveState.isPaused) "Tiếp tục" else "Tạm dừng",
                            tint = Color(0xFF7B7B84),
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = if (liveState.isPaused) "Tiếp tục" else "Tạm dừng",
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.Medium,
                            color = Color(0xFF7B7B84)
                        )
                    }
                }

                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(Color(0xFF141417))
                        .border(1.dp, Color(0xFF33333A), RoundedCornerShape(50))
                        .clickable(onClick = onUnlock)
                        .padding(horizontal = 18.dp, vertical = 10.dp)
                        .testTag("wde_live_black_screen_unlock_button"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.WbSunny,
                        contentDescription = "Mở lại màn hình",
                        tint = Color(0xFF8B8B94),
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = "Mở lại màn hình",
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Medium,
                        color = Color(0xFF8B8B94)
                    )
                }
            }
        }
    }
}

@Composable
private fun LiveReaderMiniIconButton(
    icon: ImageVector,
    contentDescription: String,
    tint: Color,
    bgColor: Color,
    testTagName: String,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .size(32.dp)
            .neoHardOffsetShadow(
                cornerRadius = 16.dp,
                offsetX = 1.dp,
                offsetY = 1.5.dp,
                shadowColor = Color(0x281A1B1E)
            )
            .clip(CircleShape)
            .background(bgColor)
            .border(0.85.dp, tint.copy(alpha = 0.22f), CircleShape)
            .clickable(onClick = onClick)
            .testTag(testTagName),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = tint,
            modifier = Modifier.size(16.dp)
        )
    }
}

@Composable
private fun LiveReaderModeChip(
    icon: ImageVector,
    label: String,
    selected: Boolean,
    isDarkSurface: Boolean,
    primaryText: Color,
    chipBg: Color,
    testTagName: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val bg = if (selected) {
        IosBlue.copy(alpha = if (isDarkSurface) 0.28f else 0.16f)
    } else {
        chipBg
    }
    val stroke = if (selected) IosBlue else Color.Transparent
    val tint = if (selected) IosBlue else primaryText.copy(alpha = 0.78f)

    Row(
        modifier = modifier
            .height(34.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(bg)
            .border(1.2.dp, stroke, RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp)
            .testTag(testTagName),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(15.dp)
        )
        Spacer(modifier = Modifier.width(5.dp))
        Text(
            text = label,
            fontSize = 11.5.sp,
            fontWeight = if (selected) FontWeight.ExtraBold else FontWeight.SemiBold,
            color = tint,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            softWrap = true
        )
    }
}
