package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BookmarkAdded
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.DoneAll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.pipeline.GroupedSpellingFix
import com.example.pipeline.SpellingFixSource
import com.example.ui.theme.IosBlue
import com.example.ui.theme.IosGreen
import com.example.ui.theme.IosRed
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.LocalIsDarkTheme

// ==================== PHẦN 3: CHẾ ĐỘ SỬA CHÍNH TẢ (GOM NHÓM LỖI & TÍCH ÁP DỤNG) ====================

/**
 * Circular checkmark toggle used across CleanBook's "Chế độ sửa chính tả" and
 * grouped "CÂU CẦN KIỂM TRA" cards:
 * - Checked: Deep crimson-red filled circle with crisp ink border & white checkmark.
 * - Unchecked: Warm paper circle with light ink border.
 * Wraps the visual circle inside a 48dp touch target for Android accessibility compliance.
 */
@Composable
fun NeoCircularCheckToggle(
    checked: Boolean,
    onClick: () -> Unit,
    contentDescription: String,
    modifier: Modifier = Modifier,
    circleSize: Dp = 26.dp,
    enabled: Boolean = true
) {
    val isDark = LocalIsDarkTheme.current
    val inkBorder = neoInkBorderColor()
    val paperBg = neoPaperSurfaceColor()
    val activeRed = if (isDark) Color(0xFFE53935) else Color(0xFFC62828)

    Box(
        modifier = modifier
            .size(48.dp)
            .clip(CircleShape)
            .clickable(
                enabled = enabled,
                role = Role.Checkbox,
                onClick = onClick
            ),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .size(circleSize)
                .clip(CircleShape)
                .background(
                    when {
                        !enabled -> MaterialTheme.colorScheme.surfaceVariant
                        checked -> activeRed
                        else -> paperBg
                    }
                )
                .border(
                    width = if (checked) 1.5.dp else 1.4.dp,
                    color = when {
                        !enabled -> inkBorder.copy(alpha = 0.25f)
                        checked -> inkBorder
                        else -> inkBorder.copy(alpha = 0.42f)
                    },
                    shape = CircleShape
                ),
            contentAlignment = Alignment.Center
        ) {
            if (checked) {
                Icon(
                    imageVector = Icons.Rounded.Check,
                    contentDescription = contentDescription,
                    tint = Color.White,
                    modifier = Modifier.size(circleSize * 0.62f)
                )
            }
        }
    }
}

/**
 * Header for CleanBook's "Chế độ sửa chính tả" section with "Tích tất cả" bulk toggle
 * and quick "Ghi nhớ" action to persist confirmed selections into ErrorMemoryManager.
 */
@Composable
fun GroupedSpellingModeHeader(
    selectedCount: Int,
    totalCount: Int,
    totalOccurrences: Int,
    allSelected: Boolean,
    onToggleSelectAll: () -> Unit,
    onMemorizeSelected: () -> Unit,
    modifier: Modifier = Modifier
) {
    val inkBorder = neoInkBorderColor()
    val hardShadow = neoHardShadowColor()

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(top = 4.dp, bottom = 2.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.review_section_spelling_mode),
                    fontSize = 12.sp,
                    lineHeight = 16.sp,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = 0.7.sp,
                    color = MaterialTheme.colorScheme.onBackground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "$selectedCount/$totalCount nhóm từ • $totalOccurrences lượt sửa",
                    fontSize = 11.sp,
                    lineHeight = 14.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            if (selectedCount > 0) {
                NeoBrutalistPressBox(
                    onClick = onMemorizeSelected,
                    isPill = true,
                    shadowOffset = 2.dp,
                    pressDepth = 1.5.dp,
                    containerColor = MaterialTheme.colorScheme.secondaryContainer,
                    borderColor = inkBorder,
                    shadowColor = hardShadow,
                    modifier = Modifier.testTag("spelling_mode_memorize_btn")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.BookmarkAdded,
                            contentDescription = stringResource(R.string.review_spelling_memorize),
                            tint = IosGreen,
                            modifier = Modifier.size(13.dp)
                        )
                        Text(
                            text = stringResource(R.string.review_spelling_memorize),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = IosGreen,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
            }

            NeoBrutalistPressBox(
                onClick = onToggleSelectAll,
                isPill = true,
                shadowOffset = 2.dp,
                pressDepth = 1.5.dp,
                containerColor = if (allSelected) {
                    MaterialTheme.colorScheme.errorContainer
                } else {
                    MaterialTheme.colorScheme.primaryContainer
                },
                borderColor = inkBorder,
                shadowColor = hardShadow,
                modifier = Modifier.testTag("spelling_mode_select_all_btn")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.DoneAll,
                        contentDescription = null,
                        tint = if (allSelected) IosRed else MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(13.dp)
                    )
                    Text(
                        text = if (allSelected) {
                            stringResource(R.string.review_spelling_uncheck_all)
                        } else {
                            stringResource(R.string.review_spelling_check_all)
                        },
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (allSelected) IosRed else MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
        }
    }
}

/**
 * Single Neo-brutalist grouped typo row inside "Chế độ sửa chính tả":
 * - Top line: `khôgn → không • 59 lần`
 * - Subtitle: `tự sửa` / `tự sửa • theo lựa chọn trước của bạn` / `tự sửa theo ngữ cảnh • đã soát`
 * - Right: Deep-red circular checkmark toggle
 */
@Composable
fun GroupedSpellingFixRowCard(
    fix: GroupedSpellingFix,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier
) {
    val inkBorder = neoInkBorderColor()
    val paperBg = neoPaperSurfaceColor()
    val hardShadow = neoHardShadowColor()
    val shape = RoundedCornerShape(14.dp)

    val sourceColor = when (fix.source) {
        SpellingFixSource.USER_MEMORY -> IosGreen
        SpellingFixSource.CONTEXTUAL_VERIFIED -> IosBlue
        SpellingFixSource.AUTO_FIX -> MaterialTheme.colorScheme.onSurfaceVariant
    }

    val titleLine = buildAnnotatedString {
        withStyle(
            SpanStyle(
                color = if (fix.selected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                fontWeight = FontWeight.ExtraBold
            )
        ) {
            append(fix.wrongText)
        }
        withStyle(
            SpanStyle(
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontWeight = FontWeight.Bold
            )
        ) {
            append(" → ")
        }
        withStyle(
            SpanStyle(
                color = if (fix.selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                fontWeight = FontWeight.ExtraBold
            )
        ) {
            append(fix.rightText)
        }
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(end = 2.dp, bottom = 2.dp)
            .neoHardOffsetShadow(
                cornerRadius = 14.dp,
                offsetX = 2.dp,
                offsetY = 2.dp,
                shadowColor = hardShadow
            )
            .clip(shape)
            .background(paperBg)
            .border(
                width = if (fix.selected) 1.5.dp else 1.2.dp,
                color = if (fix.selected) inkBorder else inkBorder.copy(alpha = 0.45f),
                shape = shape
            )
            .clickable(onClick = onToggle)
            .testTag("grouped_spelling_row_${fix.id}")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 13.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = titleLine,
                        fontSize = 14.sp,
                        lineHeight = 18.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = if (fix.selected) {
                            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.85f)
                        } else {
                            MaterialTheme.colorScheme.surfaceVariant
                        }
                    ) {
                        Text(
                            text = "${fix.occurrenceCount} lần",
                            fontSize = 10.sp,
                            lineHeight = 13.sp,
                            fontFamily = JetBrainsMonoFamily,
                            fontWeight = FontWeight.Bold,
                            color = if (fix.selected) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            maxLines = 1,
                            softWrap = false,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(3.dp))

                Text(
                    text = fix.source.displayLabel,
                    fontSize = 11.sp,
                    lineHeight = 14.sp,
                    fontWeight = if (fix.source == SpellingFixSource.AUTO_FIX) {
                        FontWeight.Medium
                    } else {
                        FontWeight.SemiBold
                    },
                    color = sourceColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Spacer(modifier = Modifier.width(6.dp))

            NeoCircularCheckToggle(
                checked = fix.selected,
                onClick = onToggle,
                contentDescription = if (fix.selected) {
                    "Đã chọn sửa ${fix.wrongText} thành ${fix.rightText}"
                } else {
                    "Bỏ chọn sửa ${fix.wrongText} thành ${fix.rightText}"
                },
                modifier = Modifier.testTag("grouped_spelling_check_${fix.id}")
            )
        }
    }
}
