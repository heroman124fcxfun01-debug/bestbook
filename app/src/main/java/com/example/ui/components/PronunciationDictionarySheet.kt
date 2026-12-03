package com.example.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.audio.vieneu.PronunciationRule
import com.example.audio.vieneu.PronunciationScope
import com.example.ui.theme.IosBlue

// ==================== PHẦN 2: MÀN HÌNH ĐỌC SÁCH (Font chữ, nền vân giấy, chạm lật trang, hiệu ứng, phóng to ảnh) ====================

/**
 * Cửa sổ trượt từ dưới lên "Sửa cách đọc" (Pronunciation Dictionary) trong Cài đặt nghe sách:
 * - Ô "Chữ trong sách" (placeholder: Vd. TP.HCM)
 * - Ô "Đọc là" (chú thích "để trống: bỏ qua chữ này khi đọc", placeholder: Vd. thành phố Hồ Chí Minh)
 *   kèm nút tròn nghe thử (▶) trực tiếp bằng giọng VieNeu-TTS
 * - Nút chọn phạm vi dạng viên thuốc 2 ngăn: "Chỉ cuốn này" | "Mọi sách"
 * - Nút "Lưu" bo tròn tự động sáng khi ô "Chữ trong sách" có nội dung
 * - Chú thích nhỏ bên dưới nút Lưu
 * - Danh sách quy tắc đã lưu chia nhóm "CHỈ CUỐN NÀY" và "MỌI SÁCH" trên từng thẻ trắng bo tròn
 *   với định dạng `từ gốc → cách đọc`, chạm thẻ để sửa và nút tròn `X` bên phải để xóa nhanh.
 */
@Composable
fun PronunciationDictionarySheetContent(
    bookId: String?,
    bookRules: List<PronunciationRule>,
    globalRules: List<PronunciationRule>,
    isPreviewingPhrase: Boolean,
    isSynthesizingPreview: Boolean,
    onSaveRule: (
        sourceText: String,
        spokenText: String,
        scope: PronunciationScope,
        editingRuleId: String?
    ) -> Unit,
    onDeleteRule: (ruleId: String) -> Unit,
    onPreviewPhrase: (phrase: String) -> Unit,
    onClose: () -> Unit
) {
    val isDark = isSystemInDarkTheme() || MaterialTheme.colorScheme.background.red < 0.25f
    val sheetBg = if (isDark) Color(0xFF18181B) else Color(0xFFF2F2F7)
    val cardBg = if (isDark) Color(0xFF26262A) else Color.White
    val pillTrackBg = if (isDark) Color(0xFF2C2C30) else Color(0xFFE5E5EA)
    val cardBorder = if (isDark) Color(0xFF3A3A3F) else Color(0xFFE5E5EA)
    val primaryInk = if (isDark) Color(0xFFF5F5F7) else Color(0xFF1C1C1E)
    val secondaryInk = if (isDark) Color(0xFFA1A1AA) else Color(0xFF8E8E93)
    val placeholderInk = if (isDark) Color(0xFF71717A) else Color(0xFFB0B0B8)
    val deleteCircleBg = if (isDark) Color(0xFF3A3A3F) else Color(0xFFF2F2F7)

    var sourceInput by remember { mutableStateOf("") }
    var spokenInput by remember { mutableStateOf("") }
    var selectedScope by remember(bookId) {
        mutableStateOf(if (!bookId.isNullOrBlank()) PronunciationScope.ALL_BOOKS else PronunciationScope.ALL_BOOKS)
    }
    var editingRuleId by remember { mutableStateOf<String?>(null) }

    val canSave = sourceInput.trim().isNotEmpty()
    val canPreview = spokenInput.trim().isNotEmpty()

    val saveBtnBg by animateColorAsState(
        targetValue = when {
            canSave -> IosBlue
            isDark -> Color(0xFF2F2F35)
            else -> Color(0xFFDCDCE2)
        },
        label = "pronunciation_save_bg"
    )
    val saveBtnText by animateColorAsState(
        targetValue = when {
            canSave -> Color.White
            isDark -> Color(0xFF71717A)
            else -> Color(0xFF8E8E93)
        },
        label = "pronunciation_save_text"
    )

    fun commitRule() {
        if (!canSave) return
        onSaveRule(sourceInput.trim(), spokenInput.trim(), selectedScope, editingRuleId)
        sourceInput = ""
        spokenInput = ""
        editingRuleId = null
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(sheetBg)
            .navigationBarsPadding()
            .imePadding()
            .padding(horizontal = 18.dp)
            .padding(top = 4.dp, bottom = 14.dp)
            .testTag("pronunciation_dictionary_sheet")
    ) {
        // Header: Tiêu đề "Sửa cách đọc" + nút tròn đóng X góc phải
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 14.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Sửa cách đọc",
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
                color = primaryInk
            )

            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .clickable(onClick = onClose)
                    .testTag("pronunciation_close_button"),
                contentAlignment = Alignment.Center
            ) {
                Surface(
                    shape = CircleShape,
                    color = cardBg,
                    border = BorderStroke(1.dp, cardBorder),
                    shadowElevation = 2.dp,
                    modifier = Modifier.size(34.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Đóng sửa cách đọc",
                            tint = primaryInk,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }

        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 560.dp),
            contentPadding = PaddingValues(bottom = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Form nhập quy tắc mới / chỉnh sửa quy tắc đang chọn
            item(key = "pronunciation_form") {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    // Ô nhập 1: Chữ trong sách
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Chữ trong sách",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = primaryInk
                            )
                            if (editingRuleId != null) {
                                Text(
                                    text = "Đang sửa • Hủy",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = IosBlue,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(8.dp))
                                        .clickable {
                                            editingRuleId = null
                                            sourceInput = ""
                                            spokenInput = ""
                                        }
                                        .padding(horizontal = 6.dp, vertical = 2.dp)
                                        .testTag("pronunciation_cancel_edit_button")
                                )
                            }
                        }

                        PronunciationRoundedInputField(
                            value = sourceInput,
                            onValueChange = { sourceInput = it },
                            placeholder = "Vd. TP.HCM",
                            cardBg = cardBg,
                            borderColor = cardBorder,
                            textColor = primaryInk,
                            placeholderColor = placeholderInk,
                            imeAction = ImeAction.Next,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("pronunciation_source_input")
                        )
                    }

                    // Ô nhập 2: Đọc là + chú thích + nút tròn nghe thử (▶)
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = "Đọc là",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = primaryInk
                            )
                            Text(
                                text = "để trống: bỏ qua chữ này khi đọc",
                                fontSize = 11.5.sp,
                                color = secondaryInk,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            PronunciationRoundedInputField(
                                value = spokenInput,
                                onValueChange = { spokenInput = it },
                                placeholder = "Vd. thành phố Hồ Chí Minh",
                                cardBg = cardBg,
                                borderColor = cardBorder,
                                textColor = primaryInk,
                                placeholderColor = placeholderInk,
                                imeAction = ImeAction.Done,
                                onImeAction = { commitRule() },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("pronunciation_spoken_input")
                            )

                            // Nút tròn nghe thử (▶) trực tiếp bằng giọng VieNeu-TTS
                            val previewBtnActive = isPreviewingPhrase || canPreview
                            Surface(
                                shape = CircleShape,
                                color = when {
                                    isPreviewingPhrase -> IosBlue
                                    canPreview -> cardBg
                                    else -> cardBg.copy(alpha = 0.6f)
                                },
                                border = BorderStroke(
                                    width = 1.dp,
                                    color = if (isPreviewingPhrase) IosBlue else cardBorder
                                ),
                                shadowElevation = if (canPreview || isPreviewingPhrase) 2.dp else 0.dp,
                                modifier = Modifier
                                    .size(48.dp)
                                    .clip(CircleShape)
                                    .clickable(enabled = previewBtnActive) {
                                        onPreviewPhrase(spokenInput.trim())
                                    }
                                    .testTag("pronunciation_preview_button")
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    when {
                                        isPreviewingPhrase && isSynthesizingPreview -> {
                                            CircularProgressIndicator(
                                                modifier = Modifier.size(18.dp),
                                                strokeWidth = 2.dp,
                                                color = Color.White
                                            )
                                        }
                                        isPreviewingPhrase -> {
                                            Icon(
                                                imageVector = Icons.Rounded.Stop,
                                                contentDescription = "Dừng nghe thử",
                                                tint = Color.White,
                                                modifier = Modifier.size(20.dp)
                                            )
                                        }
                                        else -> {
                                            Icon(
                                                imageVector = Icons.Rounded.PlayArrow,
                                                contentDescription = "Nghe thử cụm từ thay thế",
                                                tint = if (canPreview) primaryInk else placeholderInk,
                                                modifier = Modifier.size(22.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // Phạm vi áp dụng: Nút viên thuốc 2 ngăn "Chỉ cuốn này" | "Mọi sách"
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(999.dp))
                            .background(pillTrackBg)
                            .padding(3.dp),
                        horizontalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        val canPickThisBook = !bookId.isNullOrBlank()
                        ScopePillSegment(
                            label = "Chỉ cuốn này",
                            selected = selectedScope == PronunciationScope.THIS_BOOK,
                            enabled = canPickThisBook,
                            activeBg = cardBg,
                            activeTextColor = primaryInk,
                            inactiveTextColor = secondaryInk,
                            onClick = { selectedScope = PronunciationScope.THIS_BOOK },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("pronunciation_scope_this_book")
                        )
                        ScopePillSegment(
                            label = "Mọi sách",
                            selected = selectedScope == PronunciationScope.ALL_BOOKS,
                            enabled = true,
                            activeBg = cardBg,
                            activeTextColor = primaryInk,
                            inactiveTextColor = secondaryInk,
                            onClick = { selectedScope = PronunciationScope.ALL_BOOKS },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("pronunciation_scope_all_books")
                        )
                    }

                    // Nút chính "Lưu" bo tròn — tự động sáng khi "Chữ trong sách" có nội dung
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = saveBtnBg,
                        shadowElevation = if (canSave) 2.dp else 0.dp,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .clickable(enabled = canSave) { commitRule() }
                            .testTag("pronunciation_save_button")
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(
                                text = "Lưu",
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold,
                                color = saveBtnText
                            )
                        }
                    }

                    // Chú thích nhỏ bên dưới nút Lưu
                    Text(
                        text = "Chỉ đổi cách giọng đọc đọc — chữ trên trang giữ nguyên. Khớp cả từ, không phân biệt hoa thường.",
                        fontSize = 11.5.sp,
                        lineHeight = 16.sp,
                        color = secondaryInk,
                        modifier = Modifier.padding(horizontal = 2.dp)
                    )
                }
            }

            // Nhóm 1: CHỈ CUỐN NÀY
            if (bookRules.isNotEmpty()) {
                item(key = "header_this_book") {
                    Text(
                        text = "CHỈ CUỐN NÀY",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = 0.7.sp,
                        color = secondaryInk,
                        modifier = Modifier.padding(top = 8.dp, start = 4.dp)
                    )
                }
                items(
                    items = bookRules,
                    key = { "book_${it.id}" }
                ) { rule ->
                    PronunciationRuleCard(
                        rule = rule,
                        isEditing = editingRuleId == rule.id,
                        cardBg = cardBg,
                        borderColor = if (editingRuleId == rule.id) IosBlue else cardBorder,
                        primaryInk = primaryInk,
                        secondaryInk = secondaryInk,
                        deleteCircleBg = deleteCircleBg,
                        onEditClick = {
                            editingRuleId = rule.id
                            sourceInput = rule.sourceText
                            spokenInput = rule.spokenText
                            selectedScope = rule.scope
                        },
                        onDeleteClick = {
                            if (editingRuleId == rule.id) {
                                editingRuleId = null
                                sourceInput = ""
                                spokenInput = ""
                            }
                            onDeleteRule(rule.id)
                        }
                    )
                }
            }

            // Nhóm 2: MỌI SÁCH
            if (globalRules.isNotEmpty()) {
                item(key = "header_all_books") {
                    Text(
                        text = "MỌI SÁCH",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = 0.7.sp,
                        color = secondaryInk,
                        modifier = Modifier.padding(top = 8.dp, start = 4.dp)
                    )
                }
                items(
                    items = globalRules,
                    key = { "global_${it.id}" }
                ) { rule ->
                    PronunciationRuleCard(
                        rule = rule,
                        isEditing = editingRuleId == rule.id,
                        cardBg = cardBg,
                        borderColor = if (editingRuleId == rule.id) IosBlue else cardBorder,
                        primaryInk = primaryInk,
                        secondaryInk = secondaryInk,
                        deleteCircleBg = deleteCircleBg,
                        onEditClick = {
                            editingRuleId = rule.id
                            sourceInput = rule.sourceText
                            spokenInput = rule.spokenText
                            selectedScope = rule.scope
                        },
                        onDeleteClick = {
                            if (editingRuleId == rule.id) {
                                editingRuleId = null
                                sourceInput = ""
                                spokenInput = ""
                            }
                            onDeleteRule(rule.id)
                        }
                    )
                }
            }

            // Trạng thái trống nhẹ nhàng khi chưa có quy tắc nào
            if (bookRules.isEmpty() && globalRules.isEmpty()) {
                item(key = "empty_pronunciation_rules") {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = cardBg.copy(alpha = 0.7f),
                        border = BorderStroke(1.dp, cardBorder),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 6.dp)
                    ) {
                        Text(
                            text = "Chưa có mục sửa cách đọc nào. Bạn có thể thêm từ viết tắt, tên riêng hoặc lỗi tách chữ (vd. n ày → này).",
                            fontSize = 12.sp,
                            lineHeight = 17.sp,
                            color = secondaryInk,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 14.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PronunciationRoundedInputField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    cardBg: Color,
    borderColor: Color,
    textColor: Color,
    placeholderColor: Color,
    imeAction: ImeAction,
    onImeAction: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = cardBg,
        border = BorderStroke(1.dp, borderColor),
        modifier = modifier.heightIn(min = 48.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 13.dp),
            contentAlignment = Alignment.CenterStart
        ) {
            if (value.isEmpty()) {
                Text(
                    text = placeholder,
                    fontSize = 14.sp,
                    color = placeholderColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                singleLine = true,
                textStyle = TextStyle(
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium,
                    color = textColor
                ),
                cursorBrush = SolidColor(IosBlue),
                keyboardOptions = KeyboardOptions(imeAction = imeAction),
                keyboardActions = KeyboardActions(
                    onDone = { onImeAction() }
                ),
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

@Composable
private fun ScopePillSegment(
    label: String,
    selected: Boolean,
    enabled: Boolean,
    activeBg: Color,
    activeTextColor: Color,
    inactiveTextColor: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val bg by animateColorAsState(
        targetValue = if (selected) activeBg else Color.Transparent,
        label = "scope_pill_bg"
    )
    Surface(
        shape = RoundedCornerShape(999.dp),
        color = bg,
        shadowElevation = if (selected) 1.5.dp else 0.dp,
        modifier = modifier
            .height(40.dp)
            .clip(RoundedCornerShape(999.dp))
            .clickable(enabled = enabled, onClick = onClick)
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(
                text = label,
                fontSize = 13.sp,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                color = when {
                    !enabled -> inactiveTextColor.copy(alpha = 0.45f)
                    selected -> activeTextColor
                    else -> inactiveTextColor
                },
                maxLines = 1,
                softWrap = false
            )
        }
    }
}

@Composable
private fun PronunciationRuleCard(
    rule: PronunciationRule,
    isEditing: Boolean,
    cardBg: Color,
    borderColor: Color,
    primaryInk: Color,
    secondaryInk: Color,
    deleteCircleBg: Color,
    onEditClick: () -> Unit,
    onDeleteClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = cardBg,
        border = BorderStroke(if (isEditing) 1.5.dp else 1.dp, borderColor),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onEditClick)
            .testTag("pronunciation_rule_card_${rule.id}")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 14.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = buildAnnotatedString {
                    withStyle(SpanStyle(fontWeight = FontWeight.SemiBold, color = primaryInk)) {
                        append(rule.sourceText)
                    }
                    withStyle(SpanStyle(color = secondaryInk)) {
                        append("  →  ")
                    }
                    if (rule.isSkipRule) {
                        withStyle(SpanStyle(fontStyle = FontStyle.Italic, color = secondaryInk)) {
                            append("(bỏ qua)")
                        }
                    } else {
                        withStyle(SpanStyle(fontWeight = FontWeight.Medium, color = primaryInk)) {
                            append(rule.spokenText)
                        }
                    }
                },
                fontSize = 14.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .weight(1f)
                    .padding(vertical = 10.dp)
            )

            Spacer(modifier = Modifier.width(4.dp))

            // Nút tròn X bên phải để xóa nhanh (vùng chạm 48dp đạt chuẩn tiếp cận)
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .clickable(onClick = onDeleteClick)
                    .testTag("pronunciation_rule_delete_${rule.id}"),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .clip(CircleShape)
                        .background(deleteCircleBg),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Xóa quy tắc ${rule.sourceText}",
                        tint = secondaryInk,
                        modifier = Modifier.size(15.dp)
                    )
                }
            }
        }
    }
}
