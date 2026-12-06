package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.FindReplace
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.LibraryBooks
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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

/**
 * Swiss Neo-Brutalist Edit-Mode Bulk Replace Panel inside CleanBook ManualEditorScreen ("Sửa tiếp" -> "Sửa"):
 * 1. Two inputs: "Ô nhập" (findText) -> "Thay thế thành" (replaceText). Tapping apply replaces all occurrences
 *    across the entire book AND saves the rule directly into "Thư viện thay thế".
 * 2. One-tap "Thay thế toàn bộ với Thư viện thay thế" button applying every saved rule across the entire book.
 */
@Composable
fun SepiaEditBulkReplacePanel(
    findText: String,
    replaceText: String,
    libraryRuleCount: Int,
    expanded: Boolean,
    onToggleExpanded: () -> Unit,
    onFindTextChange: (String) -> Unit,
    onReplaceTextChange: (String) -> Unit,
    onBulkReplaceAndSave: () -> Unit,
    onApplyAllLibraryRules: () -> Unit,
    onOpenLibraryDialog: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(SepiaChrome)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 7.dp)
                .neoHardOffsetShadow(
                    shadowColor = SepiaInk,
                    offsetX = 2.5.dp,
                    offsetY = 2.5.dp,
                    cornerRadius = 12.dp
                )
                .clip(RoundedCornerShape(12.dp))
                .background(SepiaCard)
                .border(1.5.dp, SepiaInk, RoundedCornerShape(12.dp))
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // Header row: title + library shortcut pill + collapse/expand chevron
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 32.dp)
                    .clickable(onClick = onToggleExpanded)
                    .testTag("edit_bulk_replace_header"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.FindReplace,
                    contentDescription = null,
                    tint = SepiaAccent,
                    modifier = Modifier.size(16.dp)
                )
                Text(
                    text = "Thay thế hàng loạt",
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = SepiaInk,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )

                // Quick badge to view/manage Thư viện thay thế
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(SepiaBg)
                        .border(1.2.dp, SepiaInk, RoundedCornerShape(50))
                        .clickable(onClick = onOpenLibraryDialog)
                        .padding(horizontal = 8.dp, vertical = 4.dp)
                        .testTag("edit_bulk_open_library_button"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.LibraryBooks,
                        contentDescription = "Mở Thư viện thay thế",
                        tint = SepiaInk,
                        modifier = Modifier.size(12.dp)
                    )
                    Text(
                        text = "Thư viện ($libraryRuleCount)",
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = SepiaInk,
                        maxLines = 1,
                        softWrap = false
                    )
                }

                Icon(
                    imageVector = if (expanded) Icons.Rounded.KeyboardArrowUp else Icons.Rounded.KeyboardArrowDown,
                    contentDescription = if (expanded) "Thu gọn bảng thay thế" else "Mở rộng bảng thay thế",
                    tint = SepiaInk,
                    modifier = Modifier.size(20.dp)
                )
            }

            AnimatedVisibility(
                visible = expanded,
                enter = expandVertically() + fadeIn(),
                exit = shrinkVertically() + fadeOut()
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    // Row 1: Two side-by-side input boxes ("Ô nhập" -> "Thay thế thành")
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        BulkReplaceInputBox(
                            value = findText,
                            onValueChange = onFindTextChange,
                            placeholder = "Ô nhập từ lỗi…",
                            clearContentDescription = "Xóa ô nhập",
                            modifier = Modifier
                                .weight(1f)
                                .testTag("edit_bulk_find_input")
                        )

                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                            contentDescription = "Thay thành",
                            tint = SepiaInkMuted,
                            modifier = Modifier.size(16.dp)
                        )

                        BulkReplaceInputBox(
                            value = replaceText,
                            onValueChange = onReplaceTextChange,
                            placeholder = "Thay thế thành…",
                            clearContentDescription = "Xóa ô thay thế thành",
                            modifier = Modifier
                                .weight(1f)
                                .testTag("edit_bulk_replace_input")
                        )
                    }

                    // Row 2: Bulk replace & automatically save into Thư viện thay thế
                    val canApplyPair = findText.isNotEmpty()
                    NeoBrutalistPressBox(
                        onClick = onBulkReplaceAndSave,
                        enabled = canApplyPair,
                        cornerRadius = 10.dp,
                        shadowOffset = if (canApplyPair) 2.5.dp else 0.dp,
                        pressDepth = 2.dp,
                        borderWidth = 1.5.dp,
                        containerColor = if (canApplyPair) SepiaAccent else SepiaChrome,
                        borderColor = SepiaInk,
                        shadowColor = if (canApplyPair) SepiaInk else Color.Transparent,
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("edit_bulk_replace_apply_button")
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.FindReplace,
                                contentDescription = null,
                                tint = if (canApplyPair) Color.White else SepiaInkMuted,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "Thay thế hàng loạt & Lưu vào Thư viện",
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = if (canApplyPair) Color.White else SepiaInkMuted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    // Row 3: Apply ALL saved rules in Thư viện thay thế across the entire book
                    val hasLibraryRules = libraryRuleCount > 0
                    NeoBrutalistPressBox(
                        onClick = onApplyAllLibraryRules,
                        cornerRadius = 10.dp,
                        shadowOffset = 2.5.dp,
                        pressDepth = 2.dp,
                        borderWidth = 1.5.dp,
                        containerColor = if (hasLibraryRules) SepiaAmber else SepiaBg,
                        borderColor = SepiaInk,
                        shadowColor = SepiaInk,
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("edit_apply_library_all_button")
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.AutoFixHigh,
                                contentDescription = null,
                                tint = SepiaInk,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "Thay thế toàn bộ với Thư viện thay thế ($libraryRuleCount)",
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = SepiaInk,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }
        HorizontalDivider(thickness = 1.dp, color = SepiaBorder)
    }
}

@Composable
private fun BulkReplaceInputBox(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    clearContentDescription: String,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .defaultMinSize(minHeight = 48.dp)
            .clip(RoundedCornerShape(9.dp))
            .background(SepiaBg)
            .border(1.4.dp, SepiaInk, RoundedCornerShape(9.dp))
            .padding(horizontal = 9.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier.weight(1f),
            contentAlignment = Alignment.CenterStart
        ) {
            if (value.isEmpty()) {
                Text(
                    text = placeholder,
                    fontSize = 12.sp,
                    color = SepiaInkMuted.copy(alpha = 0.7f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                singleLine = true,
                textStyle = TextStyle(
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = SepiaInk
                ),
                cursorBrush = SolidColor(SepiaAccent),
                modifier = Modifier.fillMaxWidth()
            )
        }
        if (value.isNotEmpty()) {
            Spacer(modifier = Modifier.width(4.dp))
            Box(
                modifier = Modifier
                    .size(22.dp)
                    .clip(RoundedCornerShape(50))
                    .clickable { onValueChange("") },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = clearContentDescription,
                    tint = SepiaInkMuted,
                    modifier = Modifier.size(14.dp)
                )
            }
        }
    }
}
