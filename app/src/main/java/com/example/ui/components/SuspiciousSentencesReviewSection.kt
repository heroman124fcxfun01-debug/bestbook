package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.material.icons.rounded.AddCircleOutline
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DoneAll
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.ReportProblem
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.pipeline.SuspiciousSentenceEntry
import com.example.ui.theme.IosGreen
import com.example.ui.theme.IosOrange
import com.example.ui.theme.IosRed
import com.example.ui.theme.JetBrainsMonoFamily
import kotlin.math.roundToInt

// ==================== PHẦN 3 (Lớp 2): MỤC "CÂU CẦN KIỂM TRA" GOM NHÓM DROPDOWN & TÍCH ĐỀ XUẤT ====================

data class SuspiciousTokenGroup(
    val tokenKey: String,
    val displayToken: String,
    val entries: List<SuspiciousSentenceEntry>
) {
    val totalCount: Int get() = entries.size
    val unresolvedCount: Int get() = entries.count { !it.resolved }
    val suggestibleEntries: List<SuspiciousSentenceEntry>
        get() = entries.filter { !it.resolved && !it.suggestedSentence.isNullOrBlank() }
    val acceptedSuggestionCount: Int
        get() = suggestibleEntries.count { it.suggestionAccepted }
    val allSuggestionsAccepted: Boolean
        get() = suggestibleEntries.isNotEmpty() && acceptedSuggestionCount == suggestibleEntries.size
    val dominantSuggestedToken: String?
        get() = entries
            .mapNotNull { it.suggestedToken?.takeIf { s -> s.isNotBlank() } }
            .groupingBy { it.lowercase() }
            .eachCount()
            .maxByOrNull { it.value }
            ?.key
}

/**
 * Groups suspicious sentences sharing the same primary suspect word/token into collapsible
 * Neo-brutalist groups sorted by unresolved status and descending occurrence count
 * (e.g. `"ứ"` • `50 lần`).
 */
fun groupSuspiciousEntriesByToken(entries: List<SuspiciousSentenceEntry>): List<SuspiciousTokenGroup> {
    if (entries.isEmpty()) return emptyList()
    val grouped = LinkedHashMap<String, MutableList<SuspiciousSentenceEntry>>()
    val displayByKey = HashMap<String, String>()

    for (entry in entries) {
        val rawTok = entry.suspectTokens.firstOrNull()?.trim().orEmpty()
        val key = if (rawTok.isNotEmpty()) rawTok.lowercase() else "__low_semantic__"
        val display = if (rawTok.isNotEmpty()) rawTok else "Câu ngữ nghĩa thấp"
        displayByKey.putIfAbsent(key, display)
        grouped.getOrPut(key) { mutableListOf() }.add(entry)
    }

    return grouped.entries
        .map { (key, list) ->
            SuspiciousTokenGroup(
                tokenKey = key,
                displayToken = displayByKey[key] ?: key,
                entries = list
            )
        }
        .sortedWith(
            compareByDescending<SuspiciousTokenGroup> { it.unresolvedCount > 0 }
                .thenByDescending { it.totalCount }
                .thenBy { it.displayToken }
        )
}

/**
 * Header bar for "CÂU CẦN KIỂM TRA" featuring:
 * - Unresolved / total count + group count
 * - "Tích tất cả đề xuất" pill toggle
 * - "Áp dụng (N)" immediate batch-apply pill when >= 1 suggestion is checked
 */
@Composable
fun SuspiciousSectionHeader(
    unresolvedCount: Int,
    totalCount: Int,
    groupCount: Int,
    suggestibleCount: Int,
    acceptedSuggestionCount: Int,
    allSuggestionsAccepted: Boolean,
    onToggleSelectAllSuggestions: () -> Unit,
    onApplyCheckedSuggestions: () -> Unit,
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
                    text = "${stringResource(R.string.review_section_suspicious)} ($unresolvedCount/$totalCount)",
                    fontSize = 12.sp,
                    lineHeight = 16.sp,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = 0.7.sp,
                    color = MaterialTheme.colorScheme.onBackground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "Gom thành $groupCount nhóm từ nghi lỗi • chạm thẻ để xổ xuống",
                    fontSize = 11.sp,
                    lineHeight = 14.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            if (suggestibleCount > 0) {
                NeoBrutalistPressBox(
                    onClick = onToggleSelectAllSuggestions,
                    isPill = true,
                    shadowOffset = 2.dp,
                    pressDepth = 1.5.dp,
                    containerColor = if (allSuggestionsAccepted) {
                        MaterialTheme.colorScheme.errorContainer
                    } else {
                        MaterialTheme.colorScheme.tertiaryContainer
                    },
                    borderColor = inkBorder,
                    shadowColor = hardShadow,
                    modifier = Modifier.testTag("suspicious_select_all_suggestions_btn")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.DoneAll,
                            contentDescription = null,
                            tint = if (allSuggestionsAccepted) IosRed else MaterialTheme.colorScheme.tertiary,
                            modifier = Modifier.size(13.dp)
                        )
                        Text(
                            text = if (allSuggestionsAccepted) {
                                stringResource(R.string.review_suspicious_uncheck_all_suggestions)
                            } else {
                                stringResource(R.string.review_suspicious_check_all_suggestions)
                            },
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (allSuggestionsAccepted) IosRed else MaterialTheme.colorScheme.tertiary,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
            }
        }

        if (acceptedSuggestionCount > 0) {
            NeoBrutalistPressBox(
                onClick = onApplyCheckedSuggestions,
                isPill = true,
                shadowOffset = 3.dp,
                pressDepth = 2.dp,
                containerColor = MaterialTheme.colorScheme.secondaryContainer,
                borderColor = inkBorder,
                shadowColor = hardShadow,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("suspicious_apply_checked_suggestions_btn")
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.AutoFixHigh,
                        contentDescription = null,
                        tint = IosGreen,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "Áp dụng $acceptedSuggestionCount đề xuất đã tích vào sách",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = IosGreen,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

/**
 * Collapsible Neo-brutalist dropdown card grouping all sentences sharing the same suspect token
 * (e.g. `"ứ"` • `50 lần`). Tapping the header expands/collapses its sentences; the right checkmark
 * toggles all auto-suggestions in this group at once.
 */
@Composable
fun SuspiciousTokenGroupCard(
    group: SuspiciousTokenGroup,
    initiallyExpanded: Boolean = false,
    onToggleGroupSuggestions: (Boolean) -> Unit,
    onToggleEntrySuggestion: (String) -> Unit,
    onEditEntryClick: (SuspiciousSentenceEntry) -> Unit,
    onAddQuickReplaceClick: (SuspiciousSentenceEntry) -> Unit,
    modifier: Modifier = Modifier
) {
    var expanded by remember(group.tokenKey) { mutableStateOf(initiallyExpanded) }
    val inkBorder = neoInkBorderColor()
    val paperBg = neoPaperSurfaceColor()
    val hardShadow = neoHardShadowColor()
    val cardShape = RoundedCornerShape(16.dp)
    val allResolved = group.unresolvedCount == 0

    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(end = 3.dp, bottom = 3.dp)
            .neoHardOffsetShadow(
                cornerRadius = 16.dp,
                offsetX = 3.dp,
                offsetY = 3.dp,
                shadowColor = hardShadow
            )
            .clip(cardShape)
            .background(paperBg)
            .border(1.5.dp, inkBorder, cardShape)
            .testTag("suspicious_group_card_${group.tokenKey}")
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            // Dropdown Header Row
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { expanded = !expanded }
                    .padding(start = 12.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Expand/Collapse indicator circle
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .clip(CircleShape)
                        .background(
                            if (allResolved) {
                                MaterialTheme.colorScheme.secondaryContainer
                            } else {
                                MaterialTheme.colorScheme.tertiaryContainer
                            }
                        )
                        .border(1.2.dp, inkBorder, CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                        contentDescription = if (expanded) "Thu gọn nhóm ${group.displayToken}" else "Mở rộng nhóm ${group.displayToken}",
                        tint = if (allResolved) IosGreen else MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.size(18.dp)
                    )
                }

                Spacer(modifier = Modifier.width(10.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        // Suspect token pill
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = if (allResolved) {
                                MaterialTheme.colorScheme.secondaryContainer
                            } else {
                                MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.85f)
                            }
                        ) {
                            Text(
                                text = "\"${group.displayToken}\"",
                                fontSize = 13.sp,
                                lineHeight = 16.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = if (allResolved) IosGreen else MaterialTheme.colorScheme.error,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                            )
                        }

                        // Occurrence count badge ("50 lần")
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = MaterialTheme.colorScheme.surfaceVariant
                        ) {
                            Text(
                                text = "${group.totalCount} lần",
                                fontSize = 10.sp,
                                lineHeight = 13.sp,
                                fontFamily = JetBrainsMonoFamily,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                softWrap = false,
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                            )
                        }

                        // Optional dominant suggestion preview
                        val dominantSug = group.dominantSuggestedToken
                        if (!allResolved && !dominantSug.isNullOrBlank()) {
                            Text(
                                text = "→ $dominantSug",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(3.dp))

                    val subtitle = when {
                        allResolved -> "Đã xử lý toàn bộ ${group.totalCount} câu"
                        group.suggestibleEntries.isNotEmpty() ->
                            "Có ${group.suggestibleEntries.size} đề xuất tự động • ${group.acceptedSuggestionCount} đã tích"
                        else ->
                            "${group.unresolvedCount} câu cần xem thủ công (chạm để mở)"
                    }
                    Text(
                        text = subtitle,
                        fontSize = 11.sp,
                        lineHeight = 14.sp,
                        color = if (allResolved) IosGreen else MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                // Group-level circular checkmark toggle when auto-suggestions exist
                if (group.suggestibleEntries.isNotEmpty()) {
                    NeoCircularCheckToggle(
                        checked = group.allSuggestionsAccepted,
                        onClick = { onToggleGroupSuggestions(!group.allSuggestionsAccepted) },
                        contentDescription = if (group.allSuggestionsAccepted) {
                            "Bỏ tích toàn bộ đề xuất nhóm ${group.displayToken}"
                        } else {
                            "Tích chọn toàn bộ đề xuất nhóm ${group.displayToken}"
                        },
                        modifier = Modifier.testTag("suspicious_group_check_${group.tokenKey}")
                    )
                } else if (allResolved) {
                    Box(
                        modifier = Modifier.size(40.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.CheckCircle,
                            contentDescription = stringResource(R.string.review_suspicious_resolved),
                            tint = IosGreen,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }
            }

            // Expandable Dropdown List of Sentences in this Suspect-Token Group
            AnimatedVisibility(
                visible = expanded,
                enter = expandVertically(),
                exit = shrinkVertically()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 10.dp, end = 10.dp, bottom = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    IosHairlineDivider()
                    group.entries.forEach { entry ->
                        SuspiciousSentenceItemRow(
                            entry = entry,
                            onToggleSuggestion = { onToggleEntrySuggestion(entry.id) },
                            onEditClick = { onEditEntryClick(entry) },
                            onAddQuickReplaceClick = { onAddQuickReplaceClick(entry) }
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SuspiciousSentenceItemRow(
    entry: SuspiciousSentenceEntry,
    onToggleSuggestion: () -> Unit,
    onEditClick: () -> Unit,
    onAddQuickReplaceClick: () -> Unit
) {
    val scorePct = (entry.semanticScore * 100f).roundToInt().coerceIn(0, 100)
    val badgeBg = if (entry.resolved) {
        MaterialTheme.colorScheme.secondaryContainer
    } else {
        MaterialTheme.colorScheme.tertiaryContainer
    }
    val badgeTextColor = if (entry.resolved) IosGreen else IosOrange
    val inkBorder = neoInkBorderColor()

    val highlightedSentence = remember(entry.sentenceText, entry.suspectTokens, entry.resolved) {
        buildAnnotatedString {
            val text = entry.sentenceText
            if (entry.resolved || entry.suspectTokens.isEmpty()) {
                append(text)
            } else {
                val lowerText = text.lowercase()
                val ranges = mutableListOf<IntRange>()
                for (tok in entry.suspectTokens) {
                    val needle = tok.lowercase()
                    if (needle.isEmpty()) continue
                    var start = lowerText.indexOf(needle)
                    while (start >= 0) {
                        ranges.add(start until (start + needle.length))
                        start = lowerText.indexOf(needle, startIndex = start + needle.length)
                    }
                }
                val sorted = ranges.sortedBy { it.first }
                var cursor = 0
                for (r in sorted) {
                    if (r.first < cursor) continue
                    if (r.first > cursor) append(text.substring(cursor, r.first))
                    withStyle(
                        SpanStyle(
                            fontWeight = FontWeight.ExtraBold,
                            color = IosRed
                        )
                    ) {
                        append(text.substring(r.first, r.last + 1))
                    }
                    cursor = r.last + 1
                }
                if (cursor < text.length) append(text.substring(cursor))
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(
                if (entry.resolved) {
                    MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.45f)
                } else {
                    MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.58f)
                }
            )
            .border(1.1.dp, inkBorder.copy(alpha = 0.35f), RoundedCornerShape(12.dp))
            .padding(10.dp)
            .testTag("suspicious_sentence_card_${entry.id}")
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(
                imageVector = if (entry.resolved) Icons.Rounded.CheckCircle else Icons.Rounded.ReportProblem,
                contentDescription = if (entry.resolved) {
                    stringResource(R.string.review_suspicious_resolved)
                } else {
                    stringResource(R.string.review_section_suspicious)
                },
                tint = badgeTextColor,
                modifier = Modifier.size(15.dp)
            )
            Text(
                text = entry.chapterTitle,
                fontSize = 11.sp,
                lineHeight = 14.sp,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Surface(
                shape = RoundedCornerShape(50),
                color = badgeBg
            ) {
                Text(
                    text = if (entry.resolved) {
                        stringResource(R.string.review_suspicious_resolved)
                    } else {
                        "Ngữ nghĩa $scorePct%"
                    },
                    fontSize = 10.sp,
                    fontFamily = JetBrainsMonoFamily,
                    fontWeight = FontWeight.Bold,
                    color = badgeTextColor,
                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                )
            }
        }

        Spacer(modifier = Modifier.height(6.dp))

        // Original sentence excerpt
        Text(
            text = highlightedSentence,
            fontSize = 12.sp,
            lineHeight = 18.sp,
            color = MaterialTheme.colorScheme.onSurface
        )

        // Auto-suggestion strip with circular checkmark toggle (when available)
        if (!entry.resolved && !entry.suggestedSentence.isNullOrBlank()) {
            Spacer(modifier = Modifier.height(7.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(neoPaperSurfaceColor())
                    .border(
                        width = if (entry.suggestionAccepted) 1.4.dp else 1.dp,
                        color = if (entry.suggestionAccepted) inkBorder else inkBorder.copy(alpha = 0.35f),
                        shape = RoundedCornerShape(10.dp)
                    )
                    .clickable(onClick = onToggleSuggestion)
                    .padding(start = 10.dp, end = 2.dp, top = 4.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    val sugTok = entry.suggestedToken
                    Text(
                        text = if (!sugTok.isNullOrBlank()) "Đề xuất sửa → $sugTok" else "Đề xuất sửa tự động",
                        fontSize = 10.sp,
                        lineHeight = 13.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = entry.suggestedSentence,
                        fontSize = 11.sp,
                        lineHeight = 15.sp,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                NeoCircularCheckToggle(
                    checked = entry.suggestionAccepted,
                    onClick = onToggleSuggestion,
                    circleSize = 24.dp,
                    contentDescription = if (entry.suggestionAccepted) {
                        "Bỏ chọn đề xuất sửa câu này"
                    } else {
                        "Chọn áp dụng đề xuất sửa câu này"
                    },
                    modifier = Modifier.testTag("suspicious_suggestion_check_${entry.id}")
                )
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        // Preserved manual action buttons: "Sửa trực tiếp" & "Thay thế nhanh"
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            NeoBrutalistPressBox(
                onClick = onEditClick,
                isPill = true,
                shadowOffset = 2.dp,
                pressDepth = 1.5.dp,
                containerColor = MaterialTheme.colorScheme.primaryContainer,
                borderColor = inkBorder,
                shadowColor = neoHardShadowColor(),
                modifier = Modifier
                    .weight(1f)
                    .height(40.dp)
                    .testTag("suspicious_edit_btn_${entry.id}")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Edit,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(14.dp)
                    )
                    Spacer(modifier = Modifier.width(5.dp))
                    Text(
                        text = stringResource(R.string.review_suspicious_edit),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            NeoBrutalistPressBox(
                onClick = onAddQuickReplaceClick,
                isPill = true,
                shadowOffset = 2.dp,
                pressDepth = 1.5.dp,
                containerColor = neoPaperSurfaceColor(),
                borderColor = inkBorder,
                shadowColor = neoHardShadowColor(),
                modifier = Modifier
                    .weight(1f)
                    .height(40.dp)
                    .testTag("suspicious_quick_replace_btn_${entry.id}")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.AddCircleOutline,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.secondary,
                        modifier = Modifier.size(14.dp)
                    )
                    Spacer(modifier = Modifier.width(5.dp))
                    Text(
                        text = stringResource(R.string.review_suspicious_add_replace),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

/**
 * Legacy single-card wrapper preserved for compatibility if referenced elsewhere.
 */
@Composable
fun SuspiciousSentenceCard(
    entry: SuspiciousSentenceEntry,
    onEditClick: () -> Unit,
    onAddQuickReplaceClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    IosCard(
        modifier = modifier,
        contentPadding = PaddingValues(8.dp)
    ) {
        SuspiciousSentenceItemRow(
            entry = entry,
            onToggleSuggestion = {},
            onEditClick = onEditClick,
            onAddQuickReplaceClick = onAddQuickReplaceClick
        )
    }
}

@Composable
fun EditSuspiciousSentenceDialog(
    entry: SuspiciousSentenceEntry,
    onSave: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var draft by remember(entry.id, entry.sentenceText) { mutableStateOf(entry.sentenceText) }

    IosFloatingDialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp)
        ) {
            Text(
                text = stringResource(R.string.review_suspicious_edit_dialog_title),
                fontSize = 16.sp,
                lineHeight = 20.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = entry.chapterTitle,
                fontSize = 11.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.height(12.dp))
            OutlinedTextField(
                value = draft,
                onValueChange = { draft = it },
                minLines = 3,
                maxLines = 6,
                label = { Text("Nội dung câu sau khi sửa") },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("suspicious_edit_textfield")
            )
            if (!entry.suggestedSentence.isNullOrBlank() && draft.trim() != entry.suggestedSentence.trim()) {
                Spacer(modifier = Modifier.height(8.dp))
                NeoBrutalistPressBox(
                    onClick = { draft = entry.suggestedSentence },
                    isPill = true,
                    shadowOffset = 2.dp,
                    pressDepth = 1.5.dp,
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    borderColor = neoInkBorderColor(),
                    shadowColor = neoHardShadowColor(),
                    modifier = Modifier.testTag("suspicious_edit_use_suggestion_btn")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.AutoFixHigh,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = "Dùng đề xuất: ${entry.suggestedToken ?: "Tự sửa"}",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
            Spacer(modifier = Modifier.height(14.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Ios3DSurfacePillButton(
                    text = "Hủy",
                    height = 44.dp,
                    recessed = true,
                    onClick = onDismiss,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("suspicious_edit_cancel")
                )
                IosPrimaryButton(
                    text = "Lưu sửa",
                    height = 44.dp,
                    enabled = draft.isNotBlank() && draft.trim() != entry.sentenceText.trim(),
                    onClick = { onSave(draft.trim()) },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("suspicious_edit_save")
                )
            }
        }
    }
}

@Composable
fun QuickReplaceFromSuspiciousDialog(
    entry: SuspiciousSentenceEntry,
    onSaveRule: (findText: String, replaceText: String, applyImmediately: Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    var findText by remember(entry.id) {
        mutableStateOf(entry.suspectTokens.firstOrNull().orEmpty())
    }
    var replaceText by remember(entry.id) {
        mutableStateOf(entry.suggestedToken.orEmpty())
    }
    var applyNow by remember(entry.id) { mutableStateOf(true) }

    IosFloatingDialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp)
        ) {
            Text(
                text = stringResource(R.string.review_suspicious_replace_dialog_title),
                fontSize = 16.sp,
                lineHeight = 20.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = entry.sentenceText,
                fontSize = 11.sp,
                lineHeight = 16.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.height(12.dp))
            OutlinedTextField(
                value = findText,
                onValueChange = { findText = it },
                singleLine = true,
                label = { Text("Từ / cụm lỗi cần tìm") },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("suspicious_replace_find_input")
            )
            Spacer(modifier = Modifier.height(8.dp))
            OutlinedTextField(
                value = replaceText,
                onValueChange = { replaceText = it },
                singleLine = true,
                label = { Text("Thay thế thành") },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("suspicious_replace_target_input")
            )
            Spacer(modifier = Modifier.height(8.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                Checkbox(
                    checked = applyNow,
                    onCheckedChange = { applyNow = it },
                    modifier = Modifier.testTag("suspicious_replace_apply_checkbox")
                )
                Text(
                    text = "Áp dụng sửa ngay trên câu này",
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
            Spacer(modifier = Modifier.height(12.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Ios3DSurfacePillButton(
                    text = "Hủy",
                    height = 44.dp,
                    recessed = true,
                    onClick = onDismiss,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("suspicious_replace_cancel")
                )
                IosPrimaryButton(
                    text = "Lưu quy tắc",
                    height = 44.dp,
                    enabled = findText.isNotBlank() && findText.trim() != replaceText.trim(),
                    onClick = { onSaveRule(findText.trim(), replaceText.trim(), applyNow) },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("suspicious_replace_save")
                )
            }
        }
    }
}
