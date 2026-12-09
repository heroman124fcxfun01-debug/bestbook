package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Stop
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
import com.example.ui.theme.LocalIsDarkTheme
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
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false
        )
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
    val resolvedDark = isDarkOverride ?: LocalIsDarkTheme.current
    val itemBg = when (isDarkOverride) {
        true -> Color(0xFF28282E)
        false -> neoSecondaryPaperColor()
        null -> neoSecondaryPaperColor()
    }
    // Màu nền đặc sắc nét cho giọng đang chọn (tránh nền bán trong suốt bị bóng đen phía sau đè làm tối chữ)
    val selectedBg = if (resolvedDark) Color(0xFF1F3354) else Color(0xFFE7F0FF)
    val selectedTitleColor = if (resolvedDark) Color(0xFF93C5FD) else IosBlue
    val selectedDescColor = if (resolvedDark) Color(0xFFD5E3FA) else Color(0xFF334155)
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
    var filterMenuExpanded by remember { mutableStateOf(false) }

    val customCount = remember(voices) { voices.count { it.isCustom } }
    val filteredVoices = remember(voices, searchQuery, activeFilter) {
        filterVieNeuVoices(voices, searchQuery, activeFilter)
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 12.dp)
            .testTag("vieneu_voice_library_dialog"),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Header row: Tiêu đề "Thư viện giọng" cỡ chữ đồng bộ rõ ràng với nền Studio
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.weight(1f)
            ) {
                Box(
                    modifier = Modifier
                        .size(30.dp)
                        .clip(CircleShape)
                        .background(IosBlue.copy(alpha = 0.16f))
                        .border(1.2.dp, borderCol, CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.AutoAwesome,
                        contentDescription = null,
                        tint = IosBlue,
                        modifier = Modifier.size(16.dp)
                    )
                }
                Text(
                    text = "Thư viện giọng",
                    fontSize = 15.sp,
                    lineHeight = 19.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = primaryInk,
                    maxLines = 1,
                    softWrap = true,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .weight(1f)
                        .padding(end = 6.dp)
                )
            }

            NeoBrutalistPressBox(
                onClick = onClose,
                isCircle = true,
                shadowOffset = 1.5.dp,
                pressDepth = 1.dp,
                borderWidth = 1.3.dp,
                containerColor = itemBg,
                borderColor = borderCol,
                shadowColor = shadowCol,
                modifier = Modifier
                    .size(32.dp)
                    .testTag("vieneu_library_close_button")
            ) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = "Đóng thư viện giọng",
                    tint = primaryInk,
                    modifier = Modifier.size(16.dp)
                )
            }
        }

        // Hàng tìm kiếm + nút bộ lọc xổ xuống ôm gọn nội dung, cỡ chữ đồng bộ nền Studio
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .height(40.dp)
                    .clip(RoundedCornerShape(20.dp))
                    .background(itemBg)
                    .border(1.3.dp, borderCol, RoundedCornerShape(20.dp))
                    .padding(horizontal = 12.dp)
                    .testTag("vieneu_library_search_box"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(7.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Search,
                    contentDescription = "Tìm kiếm giọng đọc",
                    tint = IosBlue,
                    modifier = Modifier.size(16.dp)
                )
                Box(modifier = Modifier.weight(1f)) {
                    if (searchQuery.isEmpty()) {
                        Text(
                            text = "Tìm tên giọng...",
                            fontSize = 13.sp,
                            lineHeight = 16.sp,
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
                            fontSize = 13.sp,
                            lineHeight = 16.sp,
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
                            .size(20.dp)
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
                            modifier = Modifier.size(12.dp)
                        )
                    }
                }
            }

            Box(modifier = Modifier.wrapContentWidth()) {
                val activeFilterLabel = if (activeFilter == VieNeuVoiceFilter.CUSTOM && customCount > 0) {
                    "${activeFilter.label} ($customCount)"
                } else {
                    activeFilter.label
                }
                val isFiltered = activeFilter != VieNeuVoiceFilter.ALL
                NeoBrutalistPressBox(
                    onClick = { filterMenuExpanded = true },
                    isPill = true,
                    shadowOffset = 1.5.dp,
                    pressDepth = 1.dp,
                    borderWidth = 1.3.dp,
                    containerColor = if (isFiltered) IosBlue else itemBg,
                    borderColor = borderCol,
                    shadowColor = shadowCol,
                    modifier = Modifier
                        .wrapContentWidth()
                        .height(40.dp)
                        .testTag("vieneu_library_filter_dropdown")
                ) {
                    Row(
                        modifier = Modifier
                            .padding(horizontal = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = activeFilterLabel,
                            fontSize = 12.5.sp,
                            lineHeight = 16.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = if (isFiltered) Color.White else primaryInk,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis
                        )
                        Icon(
                            imageVector = Icons.Rounded.KeyboardArrowDown,
                            contentDescription = "Chọn bộ lọc giọng",
                            tint = if (isFiltered) Color.White else primaryInk,
                            modifier = Modifier.size(17.dp)
                        )
                    }
                }

                Neo3DDropdownMenu(
                    expanded = filterMenuExpanded,
                    onDismissRequest = { filterMenuExpanded = false },
                    containerColor = if (resolvedDark) Color(0xFF1F1F23) else neoPaperSurfaceColor(),
                    borderColor = borderCol,
                    shadowColor = shadowCol,
                    cornerRadius = 14.dp,
                    shadowOffset = 2.5.dp
                ) {
                    VieNeuVoiceFilter.entries.forEach { filter ->
                        val isSelected = activeFilter == filter
                        val label = if (filter == VieNeuVoiceFilter.CUSTOM && customCount > 0) {
                            "${filter.label} ($customCount)"
                        } else {
                            filter.label
                        }
                        DropdownMenuItem(
                            text = {
                                Text(
                                    text = label,
                                    fontSize = 13.sp,
                                    fontWeight = if (isSelected) FontWeight.ExtraBold else FontWeight.SemiBold,
                                    color = if (isSelected) IosBlue else primaryInk,
                                    maxLines = 1
                                )
                            },
                            trailingIcon = if (isSelected) {
                                {
                                    Icon(
                                        imageVector = Icons.Rounded.Check,
                                        contentDescription = null,
                                        tint = IosBlue,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            } else {
                                null
                            },
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                            modifier = Modifier
                                .height(40.dp)
                                .testTag("vieneu_filter_${filter.key}"),
                            onClick = {
                                activeFilter = filter
                                filterMenuExpanded = false
                            }
                        )
                    }
                }
            }
        }

        HorizontalDivider(thickness = 0.8.dp, color = borderCol.copy(alpha = 0.22f))

        // Danh sách thẻ giọng cỡ chữ rõ ràng bằng nền Studio & chiều ngang ôm vừa khít nội dung
        if (filteredVoices.isEmpty()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 20.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "Không tìm thấy giọng VieNeu phù hợp.",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    color = secondaryInk
                )
                NeoBrutalistPressBox(
                    onClick = {
                        searchQuery = ""
                        activeFilter = VieNeuVoiceFilter.ALL
                    },
                    isPill = true,
                    shadowOffset = 1.5.dp,
                    pressDepth = 1.dp,
                    borderWidth = 1.2.dp,
                    containerColor = IosBlue,
                    borderColor = borderCol,
                    shadowColor = shadowCol,
                    modifier = Modifier.testTag("vieneu_library_reset_filters")
                ) {
                    Text(
                        text = "Hiển thị tất cả giọng",
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = Color.White,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp)
                    )
                }
            }
        } else {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 440.dp)
                    .verticalScroll(rememberScrollState())
                    .padding(bottom = 4.dp)
                    .testTag("vieneu_library_voice_list")
            ) {
                LiquidDropletSelectionContainer(
                    selectedKey = selectedVoiceName,
                    accentColor = IosBlue,
                    cornerRadius = 18.dp,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.Start,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        filteredVoices.forEach { voice ->
                            val selected = voice.name == selectedVoiceName
                            val rowPreviewTag = "library_preview_${voice.name}"
                            val isPreviewingThis = activePreviewTag == rowPreviewTag

                            NeoBrutalistPressBox(
                                onClick = { onSelectVoice(voice.name) },
                                cornerRadius = 18.dp,
                                shadowOffset = if (selected) 1.5.dp else 1.5.dp,
                                pressDepth = 1.dp,
                                borderWidth = 1.2.dp,
                                containerColor = if (selected) Color.Transparent else itemBg,
                                borderColor = if (selected) borderCol.copy(alpha = 0.25f) else borderCol,
                                shadowColor = if (selected) Color.Transparent else shadowCol,
                                contentAlignment = Alignment.CenterStart,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .liquidDropletOption(voice.name)
                                    .testTag("vieneu_library_voice_item_${voice.name}")
                            ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(
                                        text = voice.name,
                                        fontSize = 14.sp,
                                        lineHeight = 18.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = if (selected) selectedTitleColor else primaryInk,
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
                                        fontSize = 10.5.sp,
                                        lineHeight = 13.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = Color.White,
                                        maxLines = 1,
                                        softWrap = false,
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(6.dp))
                                            .background(tagColor)
                                            .padding(horizontal = 6.dp, vertical = 2.dp)
                                    )
                                    if (voice.isCustom && voice.preferredSteps != null) {
                                        Text(
                                            text = "${voice.preferredSteps}b",
                                            fontSize = 10.5.sp,
                                            lineHeight = 13.sp,
                                            fontWeight = FontWeight.ExtraBold,
                                            color = primaryInk,
                                            maxLines = 1,
                                            softWrap = false,
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(6.dp))
                                                .background(borderCol.copy(alpha = 0.14f))
                                                .padding(horizontal = 6.dp, vertical = 2.dp)
                                        )
                                    }
                                }
                                Text(
                                    text = voice.description.ifBlank { "Giọng tiếng Việt tự nhiên" },
                                    fontSize = 12.sp,
                                    lineHeight = 15.5.sp,
                                    color = if (selected) selectedDescColor else secondaryInk,
                                    maxLines = 2,
                                    softWrap = true,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }

                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                if (onPreviewVoice != null) {
                                    NeoBrutalistPressBox(
                                        onClick = { onPreviewVoice(voice) },
                                        isCircle = true,
                                        shadowOffset = 1.2.dp,
                                        pressDepth = 0.8.dp,
                                        borderWidth = 1.2.dp,
                                        containerColor = if (isPreviewingThis) IosRed else neoPaperSurfaceColor(),
                                        borderColor = borderCol,
                                        shadowColor = shadowCol,
                                        modifier = Modifier
                                            .size(32.dp)
                                            .testTag("vieneu_library_preview_${voice.name}")
                                    ) {
                                        if (isPreviewingThis && isSynthesizingAi) {
                                            CircularProgressIndicator(
                                                modifier = Modifier.size(14.dp),
                                                strokeWidth = 1.8.dp,
                                                color = Color.White
                                            )
                                        } else {
                                            Icon(
                                                imageVector = if (isPreviewingThis) Icons.Rounded.Stop else Icons.Rounded.PlayArrow,
                                                contentDescription = if (isPreviewingThis) "Dừng nghe thử ${voice.name}" else "Nghe thử ${voice.name}",
                                                tint = if (isPreviewingThis) Color.White else IosBlue,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                    }
                                }

                                if (voice.isCustom && onDeleteCustomVoice != null) {
                                    TwoTapDeleteIconButton(
                                        onConfirmedDelete = { onDeleteCustomVoice(voice.name) },
                                        contentDescription = "Xóa giọng tự tạo ${voice.name}",
                                        key = voice.name,
                                        iconSize = 16.dp,
                                        buttonSize = 32.dp,
                                        borderColor = borderCol,
                                        modifier = Modifier.testTag("vieneu_delete_custom_voice_${voice.name}")
                                    )
                                }

                                if (selected) {
                                    Box(
                                        modifier = Modifier
                                            .size(24.dp)
                                            .clip(CircleShape)
                                            .background(IosBlue),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Check,
                                            contentDescription = "Đang chọn",
                                            tint = Color.White,
                                            modifier = Modifier.size(14.dp)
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
        }

        Spacer(modifier = Modifier.height(2.dp))
    }
}
