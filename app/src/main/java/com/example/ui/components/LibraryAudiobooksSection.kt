package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Forward10
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Replay10
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.audio.ExternalAudiobookPlaybackState
import com.example.data.ExternalAudiobookItem
import com.example.ui.theme.IosBlue
import com.example.ui.theme.IosGreen
import com.example.ui.theme.IosOrange
import com.example.ui.theme.IosRed
import com.example.ui.theme.LibraryCoralRed
import com.example.ui.theme.LocalIsDarkTheme
import com.example.ui.theme.NeoInkLight
import java.util.Locale
import kotlin.math.roundToInt

/**
 * External Audiobooks ("Sách nói") tab inside Book Library.
 * Allows importing offline audio files (MP3, M4A, M4B, WAV, OGG, FLAC, AAC) via zero-permission SAF
 * and listening right inside the app with step-based speed controls and background/lockscreen controls.
 */
@Composable
fun LibraryAudiobooksSection(
    audiobooks: List<ExternalAudiobookItem>,
    searchQuery: String,
    isImporting: Boolean,
    playbackState: ExternalAudiobookPlaybackState,
    onImportAudiobooksClick: () -> Unit,
    onPlayOrToggle: (ExternalAudiobookItem) -> Unit,
    onStopPlayback: () -> Unit,
    onSeekBy: (Long) -> Unit,
    onSetSpeed: (Float) -> Unit,
    onRenameAudiobook: (id: String, newTitle: String) -> Unit,
    onDeleteAudiobook: (String) -> Unit
) {
    val isDark = LocalIsDarkTheme.current
    val inkBorder = neoInkBorderColor()
    val hardShadow = neoHardShadowColor()

    var renamingItem by remember { mutableStateOf<ExternalAudiobookItem?>(null) }

    val filteredItems = remember(audiobooks, searchQuery) {
        val q = searchQuery.trim().lowercase(Locale.ROOT)
        if (q.isEmpty()) audiobooks
        else audiobooks.filter {
            it.title.lowercase(Locale.ROOT).contains(q) ||
                it.author.lowercase(Locale.ROOT).contains(q)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .testTag("library_audiobooks_section"),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // Top action row: "+ Thêm sách nói" button + count badge
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            NeoBrutalistPressBox(
                onClick = { if (!isImporting) onImportAudiobooksClick() },
                isPill = true,
                shadowOffset = 2.5.dp,
                pressDepth = 1.8.dp,
                containerColor = IosOrange,
                borderColor = inkBorder,
                shadowColor = hardShadow,
                modifier = Modifier.testTag("import_audiobooks_pill_button")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 13.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    if (isImporting) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(14.dp),
                            strokeWidth = 2.dp,
                            color = NeoInkLight
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Rounded.Add,
                            contentDescription = null,
                            tint = NeoInkLight,
                            modifier = Modifier.size(15.dp)
                        )
                    }
                    Text(
                        text = if (isImporting) "Đang thêm..." else "Thêm sách nói",
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = NeoInkLight,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }

            Text(
                text = "${audiobooks.size} tệp âm thanh",
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        // Inline Now Playing card when an external audiobook is active
        AnimatedVisibility(visible = playbackState.activeId != null) {
            val activeItem = remember(audiobooks, playbackState.activeId) {
                audiobooks.firstOrNull { it.id == playbackState.activeId }
            }
            val dur = playbackState.durationMs.coerceAtLeast(1L)
            val progressFrac = (playbackState.positionMs.toFloat() / dur.toFloat()).coerceIn(0f, 1f)
            val playerShape = RoundedCornerShape(14.dp)

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(end = 3.dp, bottom = 3.dp)
                    .neoHardOffsetShadow(
                        cornerRadius = 14.dp,
                        offsetX = 3.dp,
                        offsetY = 3.dp,
                        shadowColor = hardShadow
                    )
                    .clip(playerShape)
                    .background(if (isDark) Color(0xFF1F242D) else Color(0xFFFFF8EC))
                    .border(1.5.dp, inkBorder, playerShape)
                    .padding(horizontal = 12.dp, vertical = 10.dp)
                    .testTag("audiobook_now_playing_card")
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .clip(CircleShape)
                                .background(LibraryCoralRed.copy(alpha = 0.16f))
                                .border(1.2.dp, inkBorder, CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.GraphicEq,
                                contentDescription = null,
                                tint = LibraryCoralRed,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = playbackState.title.ifBlank { "Đang phát sách nói" },
                                fontSize = 13.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "${formatAudioDurationMs(playbackState.positionMs)} / ${formatAudioDurationMs(playbackState.durationMs)}",
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        // Close / Stop All button
                        Box(
                            modifier = Modifier
                                .size(30.dp)
                                .clip(CircleShape)
                                .background(IosRed.copy(alpha = 0.14f))
                                .border(1.2.dp, IosRed.copy(alpha = 0.7f), CircleShape)
                                .clickable { onStopPlayback() }
                                .testTag("audiobook_stop_button"),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "Tắt sách nói",
                                tint = IosRed,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }

                    // Visual progress bar (no drag slider per user spec)
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(RoundedCornerShape(50))
                            .background(if (isDark) Color(0xFF2D333F) else Color(0xFFE7DFD0))
                            .border(0.8.dp, inkBorder.copy(alpha = 0.35f), RoundedCornerShape(50))
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxHeight()
                                .fillMaxWidth(progressFrac.coerceAtLeast(0.02f))
                                .clip(RoundedCornerShape(50))
                                .background(LibraryCoralRed)
                        )
                    }

                    // Transport controls + Speed [-] / [+] buttons
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Ios3DCircleIconButton(
                                onClick = { onSeekBy(-15_000L) },
                                size = 34.dp,
                                modifier = Modifier.testTag("audiobook_rewind_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Replay10,
                                    contentDescription = "Lùi 15 giây",
                                    tint = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.size(17.dp)
                                )
                            }
                            Ios3DCircleIconButton(
                                onClick = { activeItem?.let(onPlayOrToggle) },
                                size = 40.dp,
                                highlighted = true,
                                highlightBg = LibraryCoralRed,
                                modifier = Modifier.testTag("audiobook_play_pause_button")
                            ) {
                                Icon(
                                    imageVector = if (playbackState.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                    contentDescription = if (playbackState.isPlaying) "Tạm dừng" else "Phát tiếp",
                                    tint = Color.White,
                                    modifier = Modifier.size(21.dp)
                                )
                            }
                            Ios3DCircleIconButton(
                                onClick = { onSeekBy(15_000L) },
                                size = 34.dp,
                                modifier = Modifier.testTag("audiobook_forward_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Forward10,
                                    contentDescription = "Tua tới 15 giây",
                                    tint = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.size(17.dp)
                                )
                            }
                        }

                        // Speed [-] / [1.0x] / [+] stepper
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(28.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(neoSecondaryPaperColor())
                                    .border(1.2.dp, inkBorder, RoundedCornerShape(8.dp))
                                    .clickable {
                                        onSetSpeed(((playbackState.speed - 0.1f) * 10f).roundToInt() / 10f)
                                    }
                                    .testTag("audiobook_speed_minus"),
                                contentAlignment = Alignment.Center
                            ) {
                                Text("−", fontSize = 14.sp, fontWeight = FontWeight.Black, color = MaterialTheme.colorScheme.onSurface)
                            }
                            Text(
                                text = String.format(Locale.US, "%.1fx", playbackState.speed),
                                fontSize = 11.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.padding(horizontal = 3.dp)
                            )
                            Box(
                                modifier = Modifier
                                    .size(28.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(neoSecondaryPaperColor())
                                    .border(1.2.dp, inkBorder, RoundedCornerShape(8.dp))
                                    .clickable {
                                        onSetSpeed(((playbackState.speed + 0.1f) * 10f).roundToInt() / 10f)
                                    }
                                    .testTag("audiobook_speed_plus"),
                                contentAlignment = Alignment.Center
                            ) {
                                Text("+", fontSize = 14.sp, fontWeight = FontWeight.Black, color = MaterialTheme.colorScheme.onSurface)
                            }
                        }
                    }

                    if (!playbackState.errorMessage.isNullOrBlank()) {
                        Text(
                            text = playbackState.errorMessage,
                            fontSize = 10.5.sp,
                            color = IosRed
                        )
                    }
                }
            }
        }

        if (filteredItems.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(bottom = 94.dp),
                contentAlignment = Alignment.Center
            ) {
                NeoPaperStackContainer(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(210.dp),
                    cornerRadius = 14.dp,
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 22.dp, vertical = 20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(7.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Headphones,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(30.dp)
                        )
                        Text(
                            text = if (searchQuery.isNotBlank()) "Không tìm thấy sách nói phù hợp" else "Chưa có sách nói nào",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = MaterialTheme.colorScheme.onSurface,
                            textAlign = TextAlign.Center
                        )
                        Text(
                            text = "Nhập các tệp âm thanh sách nói (MP3, M4A, M4B, WAV, OGG...) từ nguồn ngoài để nghe trực tiếp ngoại tuyến ngay trong ứng dụng.",
                            fontSize = 11.sp,
                            lineHeight = 15.5.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        NeoBrutalistPressBox(
                            onClick = onImportAudiobooksClick,
                            isPill = true,
                            shadowOffset = 2.5.dp,
                            pressDepth = 1.8.dp,
                            containerColor = IosBlue,
                            modifier = Modifier.height(36.dp)
                        ) {
                            Text(
                                text = "+ Chọn tệp sách nói",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color.White,
                                modifier = Modifier.padding(horizontal = 16.dp)
                            )
                        }
                    }
                }
            }
        } else {
            val cardShape = RoundedCornerShape(13.dp)
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .testTag("library_audiobooks_list"),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(top = 2.dp, bottom = 96.dp)
            ) {
                items(filteredItems, key = { it.id }) { item ->
                    val isCurrent = playbackState.activeId == item.id
                    val isThisPlaying = isCurrent && playbackState.isPlaying
                    val displayPos = if (isCurrent) playbackState.positionMs else item.positionMs
                    val displayDur = (if (isCurrent) playbackState.durationMs else item.durationMs).coerceAtLeast(1L)
                    val pct = if (item.durationMs > 0L || isCurrent) {
                        ((displayPos.toFloat() / displayDur.toFloat()) * 100f).roundToInt().coerceIn(0, 100)
                    } else 0
                    var menuOpen by remember(item.id) { mutableStateOf(false) }

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(end = 2.dp, bottom = 2.dp)
                            .neoHardOffsetShadow(
                                shadowColor = hardShadow,
                                offsetX = 2.dp,
                                offsetY = 2.dp,
                                cornerRadius = 13.dp
                            )
                            .clip(cardShape)
                            .background(
                                if (isCurrent) {
                                    if (isDark) Color(0xFF232732) else Color(0xFFFFF4E0)
                                } else {
                                    neoPaperSurfaceColor()
                                }
                            )
                            .border(
                                width = if (isCurrent) 1.8.dp else 1.4.dp,
                                color = if (isCurrent) LibraryCoralRed else inkBorder,
                                shape = cardShape
                            )
                            .clickable { onPlayOrToggle(item) }
                            .testTag("audiobook_item_${item.id}")
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 10.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(42.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(if (isThisPlaying) LibraryCoralRed else neoSecondaryPaperColor())
                                    .border(1.3.dp, inkBorder, RoundedCornerShape(10.dp)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = if (isThisPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                    contentDescription = if (isThisPlaying) "Tạm dừng" else "Phát sách nói",
                                    tint = if (isThisPlaying) Color.White else MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.size(22.dp)
                                )
                            }

                            Spacer(modifier = Modifier.width(10.dp))

                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Text(
                                    text = item.title,
                                    fontSize = 13.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = buildString {
                                        append(item.author)
                                        if (displayDur > 1000L) {
                                            append(" • ")
                                            append(formatAudioDurationMs(displayDur))
                                        }
                                        if (pct > 0) {
                                            append(" • ")
                                            append("$pct%")
                                        }
                                    },
                                    fontSize = 11.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }

                            Box {
                                Box(
                                    modifier = Modifier
                                        .size(30.dp)
                                        .clip(CircleShape)
                                        .clickable { menuOpen = true }
                                        .testTag("audiobook_menu_${item.id}"),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.MoreVert,
                                        contentDescription = "Tùy chọn sách nói",
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(17.dp)
                                    )
                                }
                                Neo3DDropdownMenu(
                                    expanded = menuOpen,
                                    onDismissRequest = { menuOpen = false },
                                    containerColor = neoPaperSurfaceColor(),
                                    unfoldVertically = true
                                ) {
                                    DropdownMenuItem(
                                        text = {
                                            Text(
                                                text = "Sửa tên",
                                                fontSize = 11.5.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = MaterialTheme.colorScheme.onSurface
                                            )
                                        },
                                        leadingIcon = {
                                            Icon(
                                                imageVector = Icons.Rounded.Edit,
                                                contentDescription = null,
                                                tint = IosOrange,
                                                modifier = Modifier.size(15.dp)
                                            )
                                        },
                                        onClick = {
                                            menuOpen = false
                                            renamingItem = item
                                        }
                                    )
                                    HorizontalDivider(
                                        modifier = Modifier.padding(horizontal = 10.dp),
                                        thickness = 0.8.dp,
                                        color = inkBorder.copy(alpha = 0.16f)
                                    )
                                    TwoTapDeleteMenuItem(
                                        label = "Xóa sách nói",
                                        armedLabel = "Bấm lại để xóa",
                                        menuExpanded = menuOpen,
                                        fontSize = 11.5.sp,
                                        iconSize = 15.dp,
                                        onConfirmedDelete = {
                                            menuOpen = false
                                            onDeleteAudiobook(item.id)
                                        }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    val targetRename = renamingItem
    if (targetRename != null) {
        RenameCollectionDialog(
            currentName = targetRename.title,
            onConfirm = { newTitle ->
                onRenameAudiobook(targetRename.id, newTitle)
                renamingItem = null
            },
            onDismiss = { renamingItem = null }
        )
    }
}

private fun formatAudioDurationMs(ms: Long): String {
    if (ms <= 0L) return "0:00"
    val totalSec = ms / 1000L
    val hours = totalSec / 3600L
    val mins = (totalSec % 3600L) / 60L
    val secs = totalSec % 60L
    return if (hours > 0L) {
        String.format(Locale.US, "%d:%02d:%02d", hours, mins, secs)
    } else {
        String.format(Locale.US, "%d:%02d", mins, secs)
    }
}
