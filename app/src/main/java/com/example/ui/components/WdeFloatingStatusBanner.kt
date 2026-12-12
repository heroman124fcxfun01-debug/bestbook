package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoStories
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.IosBlue
import com.example.ui.theme.IosGreen
import com.example.ui.theme.IosOrange
import com.example.ui.theme.IosRed
import com.example.ui.theme.NeoInkLight
import com.example.wde.WdeScrapePhase
import com.example.wde.WdeSessionState

/**
 * Thanh viên thuốc nổi khối hiển thị tiến độ khi WDE đang quét ẩn dưới nền
 * (VD: "Đang quét ẩn: 18/50 chương..." kèm nút "Mở lại" và "Dừng"),
 * khi quét xong chờ lưu (nút "Lưu sách"), gặp sự cố cần xử lý, hoặc đã gộp/tạo xong EPUB (nút "Đọc ngay").
 */
@Composable
fun FloatingWdeStatusBanner(
    wdeState: WdeSessionState,
    onOpenBrowser: () -> Unit,
    onStopAndFinish: () -> Unit,
    onCancelAndExit: () -> Unit,
    onOpenCompletedBook: (String) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    onOpenSaveDialog: () -> Unit = onOpenBrowser
) {
    val paperBg = neoPaperSurfaceColor()
    val borderCol = neoInkBorderColor()
    val shadowCol = neoHardShadowColor()
    val primaryInk = MaterialTheme.colorScheme.onSurface
    val secondaryInk = MaterialTheme.colorScheme.onSurfaceVariant

    val accent = when (wdeState.phase) {
        WdeScrapePhase.PAUSED_OBSTACLE -> IosOrange
        WdeScrapePhase.READY_TO_SAVE -> IosGreen
        WdeScrapePhase.COMPLETED -> IosGreen
        WdeScrapePhase.ERROR -> IosRed
        else -> IosBlue
    }

    val unitLabel = wdeState.scanUnit.label
    val targetCount = wdeState.scanTargetCount

    Row(
        modifier = modifier
            .fillMaxWidth()
            .neoHardOffsetShadow(
                cornerRadius = 999.dp,
                offsetX = 3.dp,
                offsetY = 3.dp,
                shadowColor = shadowCol
            )
            .clip(RoundedCornerShape(50))
            .background(paperBg)
            .border(1.5.dp, accent, RoundedCornerShape(50))
            .clickable {
                when (wdeState.phase) {
                    WdeScrapePhase.COMPLETED -> {
                        wdeState.completedBookId?.let(onOpenCompletedBook)
                    }
                    WdeScrapePhase.READY_TO_SAVE -> onOpenSaveDialog()
                    else -> onOpenBrowser()
                }
            }
            .padding(start = 12.dp, end = 8.dp, top = 7.dp, bottom = 7.dp)
            .testTag("floating_wde_status_banner"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        when (wdeState.phase) {
            WdeScrapePhase.RUNNING, WdeScrapePhase.BUILDING_EPUB -> {
                CircularProgressIndicator(
                    modifier = Modifier.size(16.dp),
                    strokeWidth = 2.dp,
                    color = IosBlue
                )
            }

            WdeScrapePhase.PAUSED_OBSTACLE -> {
                Icon(
                    imageVector = Icons.Rounded.WarningAmber,
                    contentDescription = null,
                    tint = IosOrange,
                    modifier = Modifier.size(18.dp)
                )
            }

            WdeScrapePhase.READY_TO_SAVE,
            WdeScrapePhase.COMPLETED -> {
                Icon(
                    imageVector = Icons.Rounded.CheckCircle,
                    contentDescription = null,
                    tint = IosGreen,
                    modifier = Modifier.size(18.dp)
                )
            }

            else -> Unit
        }

        Column(modifier = Modifier.weight(1f)) {
            val title = when (wdeState.phase) {
                WdeScrapePhase.RUNNING -> {
                    if (targetCount > 0) {
                        "Đang quét ẩn: ${wdeState.scrapedChapterCount}/$targetCount $unitLabel…"
                    } else {
                        "Đang quét ẩn: ${wdeState.scrapedChapterCount} $unitLabel…"
                    }
                }
                WdeScrapePhase.BUILDING_EPUB -> {
                    if (wdeState.isAppendSession) {
                        "Đang gộp chương vào EPUB…"
                    } else {
                        "Đang đóng gói EPUB…"
                    }
                }
                WdeScrapePhase.PAUSED_OBSTACLE -> "Tạm dừng (${wdeState.scrapedChapterCount} $unitLabel)"
                WdeScrapePhase.READY_TO_SAVE -> "Quét xong ${wdeState.scrapedChapterCount} $unitLabel • Chờ lưu"
                WdeScrapePhase.COMPLETED -> {
                    if (wdeState.isAppendCompleted) {
                        "Đã gộp thêm ${wdeState.completedAddedChapterCount} $unitLabel mới vào ${wdeState.completedBookTitle.orEmpty()}"
                    } else {
                        "Hoàn thành: ${wdeState.completedBookTitle.orEmpty()}"
                    }
                }
                else -> ""
            }
            val sub = when (wdeState.phase) {
                WdeScrapePhase.PAUSED_OBSTACLE -> wdeState.obstacleReason.orEmpty()
                WdeScrapePhase.READY_TO_SAVE -> "${wdeState.bookTitle.ifBlank { "Truyện mới" }} — Chạm để đặt tên & chọn bìa"
                WdeScrapePhase.COMPLETED -> {
                    if (wdeState.isAppendCompleted) {
                        "Tổng ${wdeState.completedChapterCount} chương • Đã giữ nguyên vị trí đọc"
                    } else {
                        "${wdeState.completedChapterCount} chương đã lưu vào Thư viện"
                    }
                }
                WdeScrapePhase.RUNNING -> {
                    if (wdeState.isAppendSession) {
                        "Gộp vào: ${wdeState.appendTargetBookTitle.orEmpty()}"
                    } else {
                        wdeState.lastChapterTitle.ifBlank { wdeState.bookTitle }
                    }
                }
                else -> wdeState.lastChapterTitle.ifBlank { wdeState.bookTitle }
            }
            Text(
                text = title,
                fontSize = 11.5.sp,
                fontWeight = FontWeight.ExtraBold,
                color = primaryInk,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (sub.isNotBlank()) {
                Text(
                    text = sub,
                    fontSize = 10.sp,
                    color = secondaryInk,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        when (wdeState.phase) {
            WdeScrapePhase.PAUSED_OBSTACLE -> {
                Box(
                    modifier = Modifier
                        .height(32.dp)
                        .clip(RoundedCornerShape(50))
                        .background(IosOrange)
                        .border(1.2.dp, borderCol, RoundedCornerShape(50))
                        .clickable(onClick = onOpenBrowser)
                        .padding(horizontal = 9.dp)
                        .testTag("floating_wde_continue_button"),
                    contentAlignment = Alignment.Center
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.PlayArrow,
                            contentDescription = "Mở lại",
                            tint = NeoInkLight,
                            modifier = Modifier.size(13.dp)
                        )
                        Text(
                            text = "Mở lại",
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = NeoInkLight,
                            maxLines = 1,
                            softWrap = true,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                if (wdeState.scrapedChapterCount > 0) {
                    Box(
                        modifier = Modifier
                            .height(32.dp)
                            .clip(RoundedCornerShape(50))
                            .background(IosRed)
                            .border(1.2.dp, borderCol, RoundedCornerShape(50))
                            .clickable(onClick = onStopAndFinish)
                            .padding(horizontal = 9.dp)
                            .testTag("floating_wde_stop_finish_button"),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "Lưu",
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = Color.White,
                            maxLines = 1,
                            softWrap = true,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .clip(CircleShape)
                        .clickable(onClick = onCancelAndExit)
                        .testTag("floating_wde_cancel_exit_button"),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Thoát chế độ quét",
                        tint = secondaryInk,
                        modifier = Modifier.size(15.dp)
                    )
                }
            }

            WdeScrapePhase.READY_TO_SAVE -> {
                Box(
                    modifier = Modifier
                        .height(32.dp)
                        .clip(RoundedCornerShape(50))
                        .background(IosGreen)
                        .border(1.2.dp, borderCol, RoundedCornerShape(50))
                        .clickable(onClick = onOpenSaveDialog)
                        .padding(horizontal = 11.dp)
                        .testTag("floating_wde_save_book_button"),
                    contentAlignment = Alignment.Center
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Save,
                            contentDescription = "Lưu sách",
                            tint = Color.White,
                            modifier = Modifier.size(13.dp)
                        )
                        Text(
                            text = "Lưu sách",
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = Color.White,
                            maxLines = 1,
                            softWrap = true,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .clip(CircleShape)
                        .clickable(onClick = onDismiss)
                        .testTag("floating_wde_dismiss_ready_button"),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Để sau",
                        tint = secondaryInk,
                        modifier = Modifier.size(15.dp)
                    )
                }
            }

            WdeScrapePhase.COMPLETED -> {
                val bookId = wdeState.completedBookId
                if (!bookId.isNullOrBlank()) {
                    Box(
                        modifier = Modifier
                            .height(32.dp)
                            .clip(RoundedCornerShape(50))
                            .background(IosGreen)
                            .border(1.2.dp, borderCol, RoundedCornerShape(50))
                            .clickable { onOpenCompletedBook(bookId) }
                            .padding(horizontal = 11.dp)
                            .testTag("floating_wde_open_book_button"),
                        contentAlignment = Alignment.Center
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.AutoStories,
                                contentDescription = "Đọc ngay",
                                tint = Color.White,
                                modifier = Modifier.size(13.dp)
                            )
                            Text(
                                text = "Đọc ngay",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = Color.White,
                                maxLines = 1,
                                softWrap = true,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .clip(CircleShape)
                        .clickable(onClick = onDismiss)
                        .testTag("floating_wde_dismiss_completed_button"),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Đóng",
                        tint = secondaryInk,
                        modifier = Modifier.size(15.dp)
                    )
                }
            }

            WdeScrapePhase.RUNNING -> {
                Box(
                    modifier = Modifier
                        .height(30.dp)
                        .clip(RoundedCornerShape(50))
                        .background(IosBlue)
                        .border(1.1.dp, borderCol, RoundedCornerShape(50))
                        .clickable(onClick = onOpenBrowser)
                        .padding(horizontal = 9.dp)
                        .testTag("floating_wde_reopen_button"),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "Mở lại",
                        fontSize = 10.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = Color.White,
                        maxLines = 1,
                        softWrap = true,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Box(
                    modifier = Modifier
                        .height(30.dp)
                        .clip(RoundedCornerShape(50))
                        .background(IosRed)
                        .border(1.1.dp, borderCol, RoundedCornerShape(50))
                        .clickable {
                            if (wdeState.scrapedChapterCount > 0) onStopAndFinish() else onCancelAndExit()
                        }
                        .padding(horizontal = 9.dp)
                        .testTag("floating_wde_running_stop_button"),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "Tạm dừng",
                        fontSize = 10.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = Color.White,
                        maxLines = 1,
                        softWrap = true,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            else -> {
                Box(
                    modifier = Modifier
                        .height(30.dp)
                        .clip(RoundedCornerShape(50))
                        .background(IosBlue)
                        .border(1.1.dp, borderCol, RoundedCornerShape(50))
                        .clickable(onClick = onOpenBrowser)
                        .padding(horizontal = 10.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "Mở lại",
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = Color.White
                    )
                }
            }
        }
    }
}
