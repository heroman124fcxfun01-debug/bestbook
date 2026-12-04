package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AddCircleOutline
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Edit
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
import com.example.ui.theme.JetBrainsMonoFamily
import kotlin.math.roundToInt

// ==================== PHẦN 3 (Lớp 2): MỤC XEM NHANH "CÂU CẦN KIỂM TRA" ====================

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SuspiciousSentenceCard(
    entry: SuspiciousSentenceEntry,
    onEditClick: () -> Unit,
    onAddQuickReplaceClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val scorePct = (entry.semanticScore * 100f).roundToInt().coerceIn(0, 100)
    val badgeBg = if (entry.resolved) {
        MaterialTheme.colorScheme.secondaryContainer
    } else {
        MaterialTheme.colorScheme.tertiaryContainer
    }
    val badgeTextColor = if (entry.resolved) IosGreen else IosOrange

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
                            color = IosOrange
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

    IosCard(
        modifier = modifier.testTag("suspicious_sentence_card_${entry.id}"),
        contentPadding = PaddingValues(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = if (entry.resolved) Icons.Rounded.CheckCircle else Icons.Rounded.ReportProblem,
                contentDescription = if (entry.resolved) {
                    stringResource(R.string.review_suspicious_resolved)
                } else {
                    stringResource(R.string.review_section_suspicious)
                },
                tint = badgeTextColor,
                modifier = Modifier.size(18.dp)
            )
            Text(
                text = entry.chapterTitle,
                fontSize = 12.sp,
                lineHeight = 16.sp,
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
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                )
            }
        }

        if (entry.reason.isNotBlank() && !entry.resolved) {
            Spacer(modifier = Modifier.height(6.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(50),
                    color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.72f)
                ) {
                    Text(
                        text = entry.reason,
                        fontSize = 10.sp,
                        lineHeight = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(
                    if (entry.resolved) {
                        MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.6f)
                    } else {
                        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.75f)
                    }
                )
                .border(
                    width = 1.dp,
                    color = neoInkBorderColor().copy(alpha = 0.35f),
                    shape = RoundedCornerShape(12.dp)
                )
                .padding(10.dp)
        ) {
            Text(
                text = highlightedSentence,
                fontSize = 12.sp,
                lineHeight = 18.sp,
                color = MaterialTheme.colorScheme.onSurface
            )
        }

        Spacer(modifier = Modifier.height(10.dp))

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
                borderColor = neoInkBorderColor(),
                shadowColor = neoHardShadowColor(),
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .testTag("suspicious_edit_btn_${entry.id}")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Edit,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(15.dp)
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
                borderColor = neoInkBorderColor(),
                shadowColor = neoHardShadowColor(),
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .testTag("suspicious_quick_replace_btn_${entry.id}")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.AddCircleOutline,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.secondary,
                        modifier = Modifier.size(15.dp)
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
    var replaceText by remember(entry.id) { mutableStateOf("") }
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
