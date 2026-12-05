package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.FilterList
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.audio.vieneu.VieNeuVoiceMeta
import com.example.ui.theme.IosBlue
import com.example.ui.theme.IosGreen
import com.example.ui.theme.IosOrange
import com.example.ui.theme.IosRed
import com.example.ui.theme.NeoInkDark
import com.example.ui.theme.NeoInkLight
import com.example.ui.theme.NeoShadowDark
import com.example.ui.theme.NeoShadowLight
import java.text.Normalizer

enum class VieNeuVoiceFilter(val key: String, val label: String) {
    ALL("all", "Tất cả"),
    CUSTOM("custom", "Tự tạo"),
    FEMALE("female", "Nữ"),
    MALE("male", "Nam"),
    NORTH("north", "Miền Bắc"),
    SOUTH("south", "Miền Nam"),
    STORY("story", "Đọc truyện")
}

private fun normalizeVietnameseSearch(text: String): String {
    val nfd = Normalizer.normalize(text.lowercase(), Normalizer.Form.NFD)
    return nfd.replace(Regex("\\p{InCombiningDiacriticalMarks}+"), "").replace('đ', 'd')
}

fun filterVieNeuVoices(
    voices: List<VieNeuVoiceMeta>,
    query: String,
    filter: VieNeuVoiceFilter
): List<VieNeuVoiceMeta> {
    val qNorm = normalizeVietnameseSearch(query.trim())
    return voices
        .asSequence()
        .filter { v ->
            when (filter) {
                VieNeuVoiceFilter.ALL -> true
                VieNeuVoiceFilter.CUSTOM -> v.isCustom
                VieNeuVoiceFilter.FEMALE -> v.isFemale
                VieNeuVoiceFilter.MALE -> v.isMale
                VieNeuVoiceFilter.NORTH -> v.description.contains("Bắc", ignoreCase = true)
                VieNeuVoiceFilter.SOUTH -> v.description.contains("· Nam ·", ignoreCase = true) ||
                    v.description.contains("miền Nam", ignoreCase = true)
                VieNeuVoiceFilter.STORY -> v.description.contains("truyện", ignoreCase = true) ||
                    v.description.contains("chuyện", ignoreCase = true)
            }
        }
        .filter { v ->
            if (qNorm.isEmpty()) true
            else {
                normalizeVietnameseSearch(v.name).contains(qNorm) ||
                    normalizeVietnameseSearch(v.description).contains(qNorm) ||
                    normalizeVietnameseSearch(v.shortTag).contains(qNorm)
            }
        }
        .sortedWith(compareByDescending<VieNeuVoiceMeta> { it.isCustom })
        .toList()
}

/**
 * Cửa sổ nổi khối 3D bo tròn (Swiss Neo-Brutalist) cho **Thư viện giọng VieNeu**:
 * - Khung nổi 3D đồng bộ toàn ứng dụng (viền mực sắc nét + bóng khối cứng 4dp + bo tròn 22dp)
 * - Ô tìm kiếm thời gian thực (hỗ trợ tìm không dấu)
 * - Thanh nút lọc nổi khối 3D (Tất cả / Tự tạo / Nữ / Nam / Miền Bắc / Miền Nam / Đọc truyện)
 * - Nghe thử trực tiếp từng giọng & nút Xóa xác nhận 2 lần cho giọng tự tạo.
 */
@Composable
fun VieNeuVoiceLibraryDialog(
    voices: List<VieNeuVoiceMeta>,
    selectedVoiceName: String,
    onSelectVoice: (String) -> Unit,
    onDismiss: () -> Unit,
    isDarkOverride: Boolean? = null,
    activePreviewTag: String? = null,
    isSynthesizingAi: Boolean = false,
    onPreviewVoice: ((VieNeuVoiceMeta) -> Unit)? = null,
    onDeleteCustomVoice: ((String) -> Unit)? = null
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        val popupBg = when (isDarkOverride) {
            true -> Color(0xFF1F1F23)
            false -> neoPaperSurfaceColor()
            null -> neoPaperSurfaceColor()
        }
        val popupBorder = when (isDarkOverride) {
            true -> NeoInkDark
            false -> NeoInkLight
            null -> neoInkBorderColor()
        }
        val popupShadow = when (isDarkOverride) {
            true -> NeoShadowDark
            false -> NeoShadowLight
            null -> neoHardShadowColor()
        }
        val cardShape = RoundedCornerShape(22.dp)

        NeoSpringPopupBackdrop(
            onDismissRequest = onDismiss,
            contentAlignment = Alignment.Center,
            scrimColor = Color(0x66000000),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 20.dp)
        ) {
            Box(
                modifier = Modifier
                    .navigationBarsPadding()
                    .widthIn(max = 480.dp)
                    .fillMaxWidth()
                    .padding(end = 4.dp, bottom = 4.dp)
                    .neoHardOffsetShadow(
                        cornerRadius = 22.dp,
                        offsetX = 4.dp,
                        offsetY = 4.dp,
                        shadowColor = popupShadow
                    )
                    .clip(cardShape)
                    .background(popupBg)
                    .border(width = 1.8.dp, color = popupBorder, shape = cardShape)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {}
                    )
            ) {
                VieNeuVoiceLibraryContent(
                    voices = voices,
                    selectedVoiceName = selectedVoiceName,
                    onSelectVoice = onSelectVoice,
                    onClose = onDismiss,
                    isDarkOverride = isDarkOverride,
                    activePreviewTag = activePreviewTag,
                    isSynthesizingAi = isSynthesizingAi,
                    onPreviewVoice = onPreviewVoice,
                    onDeleteCustomVoice = onDeleteCustomVoice
                )
            }
        }
    }
}

@Composable
fun VieNeuVoiceLibraryContent(
    voices: List<VieNeuVoiceMeta>,
    selectedVoiceName: String,
    onSelectVoice: (String) -> Unit,
    onClose: () -> Unit,
    isDarkOverride: Boolean? = null,
    activePreviewTag: String? = null,
    isSynthesizingAi: Boolean = false,
    onPreviewVoice: ((VieNeuVoiceMeta) -> Unit)? = null,
    onDeleteCustomVoice: ((String) -> Unit)? = null
) {
    val itemBg = when (isDarkOverride) {
        true -> Color(0xFF28282E)
        false -> neoSecondaryPaperColor()
        null -> neoSecondaryPaperColor()
    }
    val selectedBg = if (isDarkOverride == true) IosBlue.copy(alpha = 0.24f) else IosBlue.copy(alpha = 0.14f)
    val borderCol = when (isDarkOverride) {
        true -> NeoInkDark
        false -> NeoInkLight
        null -> neoInkBorderColor()
    }
    val shadowCol = when (isDarkOverride) {
        true -> NeoShadowDark
        false -> NeoShadowLight
        null -> neoHardShadowColor()
    }
    val primaryInk = when (isDarkOverride) {
        true -> Color(0xFFF4F1EA)
        false -> NeoInkLight
        null -> MaterialTheme.colorScheme.onSurface
    }
    val secondaryInk = when (isDarkOverride) {
        true -> Color(0xFFA1A1AA)
        false -> MaterialTheme.colorScheme.onSurfaceVariant
        null -> MaterialTheme.colorScheme.onSurfaceVariant
    }

    var searchQuery by remember { mutableStateOf("") }
    var activeFilter by remember { mutableStateOf(VieNeuVoiceFilter.ALL) }
    var showFilterBar by remember { mutableStateOf(true) }

    val customCount = remember(voices) { voices.count { it.isCustom } }
    val filteredVoices = remember(voices, searchQuery, activeFilter) {
        filterVieNeuVoices(voices, searchQuery, activeFilter)
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 10.dp, vertical = 9.dp)
            .testTag("vieneu_voice_library_dialog"),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        // Header row (thu gọn 50% đồng bộ Studio PHẦN 5 & Trình đọc PHẦN 2)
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
                Box(
                    modifier = Modifier
                        .size(20.dp)
                        .clip(CircleShape)
                        .background(IosBlue.copy(alpha = 0.16f))
                        .border(1.dp, borderCol, CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.AutoAwesome,
                        contentDescription = null,
                        tint = IosBlue,
                        modifier = Modifier.size(10.dp)
                    )
                }
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(end = 4.dp)
                ) {
                    Text(
                        text = "Thư viện giọng",
                        fontSize = 11.5.sp,
                        lineHeight = 13.5.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = primaryInk,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${filteredVoices.size}/${voices.size} giọng • AI",
                        fontSize = 9.5.sp,
                        lineHeight = 11.5.sp,
                        color = secondaryInk,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                // Nút lọc bật/tắt thanh bộ lọc (Hình tròn 1:1 thu gọn)
                NeoBrutalistPressBox(
                    onClick = { showFilterBar = !showFilterBar },
                    isCircle = true,
                    shadowOffset = 1.2.dp,
                    pressDepth = 1.dp,
                    borderWidth = 1.dp,
                    containerColor = if (showFilterBar || activeFilter != VieNeuVoiceFilter.ALL) {
                        IosBlue
                    } else {
                        itemBg
                    },
                    borderColor = borderCol,
                    shadowColor = shadowCol,
                    modifier = Modifier
                        .size(22.dp)
                        .testTag("vieneu_library_filter_toggle")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.FilterList,
                        contentDescription = "Bộ lọc giọng VieNeu",
                        tint = if (showFilterBar || activeFilter != VieNeuVoiceFilter.ALL) Color.White else primaryInk,
                        modifier = Modifier.size(11.dp)
                    )
                }

                // Nút đóng (Hình tròn 1:1 thu gọn)
                NeoBrutalistPressBox(
                    onClick = onClose,
                    isCircle = true,
                    shadowOffset = 1.2.dp,
                    pressDepth = 1.dp,
                    borderWidth = 1.dp,
                    containerColor = itemBg,
                    borderColor = borderCol,
                    shadowColor = shadowCol,
                    modifier = Modifier
                        .size(22.dp)
                        .testTag("vieneu_library_close_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Đóng thư viện giọng",
                        tint = primaryInk,
                        modifier = Modifier.size(11.dp)
                    )
                }
            }
        }

        // Thanh tìm kiếm nổi khối gọn nhẹ (tỷ lệ 50%)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 27.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(itemBg)
                .border(1.dp, borderCol, RoundedCornerShape(8.dp))
                .padding(horizontal = 7.dp, vertical = 4.dp)
                .testTag("vieneu_library_search_box"),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.Search,
                contentDescription = "Tìm kiếm giọng đọc",
                tint = IosBlue,
                modifier = Modifier.size(11.dp)
            )
            Box(modifier = Modifier.weight(1f)) {
                if (searchQuery.isEmpty()) {
                    Text(
                        text = "Tìm tên giọng, vùng miền, phong cách...",
                        fontSize = 10.5.sp,
                        lineHeight = 13.sp,
                        color = secondaryInk.copy(alpha = 0.78f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                BasicTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    singleLine = true,
                    textStyle = TextStyle(
                        fontSize = 10.5.sp,
                        lineHeight = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = primaryInk
                    ),
                    cursorBrush = SolidColor(IosBlue),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("vieneu_library_search_input")
                )
            }
            if (searchQuery.isNotEmpty()) {
                Box(
                    modifier = Modifier
                        .size(16.dp)
                        .clip(CircleShape)
                        .background(borderCol.copy(alpha = 0.14f))
                        .clickable { searchQuery = "" }
                        .testTag("vieneu_library_search_clear"),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Xóa từ khóa tìm kiếm",
                        tint = primaryInk,
                        modifier = Modifier.size(9.5.dp)
                    )
                }
            }
        }

        // Hàng nút lọc nổi khối thu nhỏ gọn gàng (22-24dp cao, 10sp, nằm trọn 1 hàng không cắt chữ)
        if (showFilterBar) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .testTag("vieneu_library_filter_row"),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                VieNeuVoiceFilter.entries.forEach { filter ->
                    val isSelected = activeFilter == filter
                    val label = if (filter == VieNeuVoiceFilter.CUSTOM && customCount > 0) {
                        "${filter.label} ($customCount)"
                    } else {
                        filter.label
                    }
                    NeoBrutalistPressBox(
                        onClick = { activeFilter = filter },
                        isPill = true,
                        shadowOffset = 1.2.dp,
                        pressDepth = 0.9.dp,
                        borderWidth = 1.dp,
                        containerColor = if (isSelected) IosBlue else itemBg,
                        borderColor = borderCol,
                        shadowColor = shadowCol,
                        modifier = Modifier
                            .height(23.dp)
                            .testTag("vieneu_filter_${filter.key}")
                    ) {
                        Box(
                            modifier = Modifier.padding(horizontal = 7.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = label,
                                fontSize = 10.sp,
                                lineHeight = 12.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = if (isSelected) Color.White else primaryInk,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                }
            }
        }

        HorizontalDivider(thickness = 0.8.dp, color = borderCol.copy(alpha = 0.20f))

        // Danh sách giọng đọc nổi khối 3D tỷ lệ 50% (hiển thị nhiều giọng hơn trên 1 khung hình)
        if (filteredVoices.isEmpty()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 18.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(7.dp)
            ) {
                Text(
                    text = "Không tìm thấy giọng VieNeu phù hợp.",
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.Bold,
                    color = secondaryInk
                )
                NeoBrutalistPressBox(
                    onClick = {
                        searchQuery = ""
                        activeFilter = VieNeuVoiceFilter.ALL
                    },
                    isPill = true,
                    shadowOffset = 1.2.dp,
                    pressDepth = 1.dp,
                    borderWidth = 1.dp,
                    containerColor = IosBlue,
                    borderColor = borderCol,
                    shadowColor = shadowCol,
                    modifier = Modifier.testTag("vieneu_library_reset_filters")
                ) {
                    Text(
                        text = "Hiển thị tất cả giọng",
                        fontSize = 10.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = Color.White,
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                    )
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 360.dp)
                    .testTag("vieneu_library_voice_list"),
                verticalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                items(
                    items = filteredVoices,
                    key = { "${it.isCustom}_${it.name}" }
                ) { voice ->
                    val selected = voice.name == selectedVoiceName
                    val rowPreviewTag = "library_preview_${voice.name}"
                    val isPreviewingThis = activePreviewTag == rowPreviewTag

                    NeoBrutalistPressBox(
                        onClick = { onSelectVoice(voice.name) },
                        cornerRadius = 9.dp,
                        shadowOffset = if (selected) 2.dp else 1.4.dp,
                        pressDepth = 1.dp,
                        borderWidth = if (selected) 1.3.dp else 1.dp,
                        containerColor = if (selected) selectedBg else itemBg,
                        borderColor = if (selected) IosBlue else borderCol,
                        shadowColor = shadowCol,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 38.dp)
                            .testTag("vieneu_library_voice_item_${voice.name}")
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 8.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .padding(end = 6.dp),
                                verticalArrangement = Arrangement.spacedBy(1.5.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Text(
                                        text = voice.name,
                                        fontSize = 11.5.sp,
                                        lineHeight = 14.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = if (selected) IosBlue else primaryInk,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f, fill = false)
                                    )
                                    val tagColor = when {
                                        voice.isCustom -> IosGreen
                                        voice.isFemale -> IosOrange
                                        else -> IosBlue
                                    }
                                    Text(
                                        text = voice.shortTag,
                                        fontSize = 8.5.sp,
                                        lineHeight = 10.5.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = Color.White,
                                        maxLines = 1,
                                        softWrap = false,
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(4.dp))
                                            .background(tagColor)
                                            .padding(horizontal = 4.dp, vertical = 1.dp)
                                    )
                                    if (voice.isCustom && voice.preferredSteps != null) {
                                        Text(
                                            text = "${voice.preferredSteps}b",
                                            fontSize = 8.5.sp,
                                            lineHeight = 10.5.sp,
                                            fontWeight = FontWeight.ExtraBold,
                                            color = primaryInk,
                                            maxLines = 1,
                                            softWrap = false,
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(4.dp))
                                                .background(borderCol.copy(alpha = 0.12f))
                                                .padding(horizontal = 4.dp, vertical = 1.dp)
                                        )
                                    }
                                }
                                Text(
                                    text = voice.description.ifBlank { "Giọng tiếng Việt tự nhiên" },
                                    fontSize = 9.5.sp,
                                    lineHeight = 12.sp,
                                    color = secondaryInk,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }

                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                if (onPreviewVoice != null) {
                                    NeoBrutalistPressBox(
                                        onClick = { onPreviewVoice(voice) },
                                        isCircle = true,
                                        shadowOffset = 1.dp,
                                        pressDepth = 0.8.dp,
                                        borderWidth = 1.dp,
                                        containerColor = if (isPreviewingThis) IosRed else neoPaperSurfaceColor(),
                                        borderColor = borderCol,
                                        shadowColor = shadowCol,
                                        modifier = Modifier
                                            .size(19.dp)
                                            .testTag("vieneu_library_preview_${voice.name}")
                                    ) {
                                        if (isPreviewingThis && isSynthesizingAi) {
                                            CircularProgressIndicator(
                                                modifier = Modifier.size(9.dp),
                                                strokeWidth = 1.3.dp,
                                                color = Color.White
                                            )
                                        } else {
                                            Icon(
                                                imageVector = if (isPreviewingThis) Icons.Rounded.Stop else Icons.Rounded.PlayArrow,
                                                contentDescription = if (isPreviewingThis) "Dừng nghe thử ${voice.name}" else "Nghe thử ${voice.name}",
                                                tint = if (isPreviewingThis) Color.White else IosBlue,
                                                modifier = Modifier.size(10.5.dp)
                                            )
                                        }
                                    }
                                }

                                if (voice.isCustom && onDeleteCustomVoice != null) {
                                    TwoTapDeleteIconButton(
                                        onConfirmedDelete = { onDeleteCustomVoice(voice.name) },
                                        contentDescription = "Xóa giọng tự tạo ${voice.name}",
                                        key = voice.name,
                                        iconSize = 10.5.dp,
                                        buttonSize = 19.dp,
                                        borderColor = borderCol,
                                        modifier = Modifier.testTag("vieneu_delete_custom_voice_${voice.name}")
                                    )
                                }

                                if (selected) {
                                    Box(
                                        modifier = Modifier
                                            .size(18.dp)
                                            .clip(CircleShape)
                                            .background(IosBlue.copy(alpha = 0.14f)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Check,
                                            contentDescription = "Đang chọn",
                                            tint = IosBlue,
                                            modifier = Modifier.size(11.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(1.dp))
    }
}
