package com.example.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import com.example.ui.theme.IosOrange
import com.example.ui.theme.NeoInkLight

// ==================== PHẦN 2: MÀN HÌNH ĐỌC SÁCH (Font chữ, nền vân giấy, chạm lật trang, hiệu ứng, phóng to ảnh) ====================

/**
 * Cửa sổ "Sửa cách đọc" (Pronunciation Dictionary) trong Cài đặt nghe sách — đồng bộ phong cách
 * nổi khối Neo-brutalist / Raised Block (nền kem ấm/slate đồng bộ app, viền đen mảnh sắc nét,
 * đổ bóng khối nổi 3D và hiệu ứng nhấn nổi khối trên toàn bộ ô nhập, nút nghe thử, bộ chọn phạm vi
 * và danh sách quy tắc).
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
    val sheetBg = MaterialTheme.colorScheme.background
    val cardBg = neoPaperSurfaceColor()
    val trayBg = neoSecondaryPaperColor()
    val inkBorder = neoInkBorderColor()
    val hardShadow = neoHardShadowColor()
    val primaryInk = MaterialTheme.colorScheme.onSurface
    val secondaryInk = MaterialTheme.colorScheme.onSurfaceVariant
    val placeholderInk = secondaryInk.copy(alpha = 0.65f)

    var sourceInput by remember { mutableStateOf("") }
    var spokenInput by remember { mutableStateOf("") }
    var selectedScope by remember(bookId) {
        mutableStateOf(PronunciationScope.ALL_BOOKS)
    }
    var editingRuleId by remember { mutableStateOf<String?>(null) }

    val canSave = sourceInput.trim().isNotEmpty()
    val canPreview = spokenInput.trim().isNotEmpty()

    val saveBtnBg by animateColorAsState(
        targetValue = if (canSave) IosBlue else trayBg,
        label = "pronunciation_save_bg"
    )
    val saveBtnText by animateColorAsState(
        targetValue = if (canSave) Color.White else secondaryInk,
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
        // Header: Tiêu đề "Sửa cách đọc" + nút tròn nổi khối đóng X góc phải
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Sửa cách đọc",
                fontSize = 20.sp,
                fontWeight = FontWeight.ExtraBold,
                color = primaryInk,
                softWrap = true,
                modifier = Modifier.weight(1f)
            )

            Ios3DCircleIconButton(
                onClick = onClose,
                size = 38.dp,
                modifier = Modifier.testTag("pronunciation_close_button")
            ) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = "Đóng sửa cách đọc",
                    tint = primaryInk,
                    modifier = Modifier.size(18.dp)
                )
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
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Chữ trong sách",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
                                color = primaryInk,
                                softWrap = true,
                                modifier = Modifier.weight(1f)
                            )
                            if (editingRuleId != null) {
                                Text(
                                    text = "Đang sửa • Hủy",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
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

                        PronunciationNeoInputField(
                            value = sourceInput,
                            onValueChange = { sourceInput = it },
                            placeholder = "Vd. TP.HCM",
                            cardBg = cardBg,
                            borderColor = inkBorder,
                            shadowColor = hardShadow,
                            textColor = primaryInk,
                            placeholderColor = placeholderInk,
                            imeAction = ImeAction.Next,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("pronunciation_source_input")
                        )
                    }

                    // Ô nhập 2: Đọc là + chú thích + nút tròn nổi khối nghe thử (▶)
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = "Đọc là",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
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
                            PronunciationNeoInputField(
                                value = spokenInput,
                                onValueChange = { spokenInput = it },
                                placeholder = "Vd. thành phố Hồ Chí Minh",
                                cardBg = cardBg,
                                borderColor = inkBorder,
                                shadowColor = hardShadow,
                                textColor = primaryInk,
                                placeholderColor = placeholderInk,
                                imeAction = ImeAction.Done,
                                onImeAction = { commitRule() },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("pronunciation_spoken_input")
                            )

                            // Nút tròn nổi khối nghe thử (▶) trực tiếp bằng giọng VieNeu-TTS
                            val previewBtnActive = isPreviewingPhrase || canPreview
                            NeoBrutalistPressBox(
                                onClick = { onPreviewPhrase(spokenInput.trim()) },
                                enabled = previewBtnActive,
                                isCircle = true,
                                shadowOffset = 3.dp,
                                pressDepth = 2.dp,
                                borderWidth = 1.5.dp,
                                containerColor = when {
                                    isPreviewingPhrase -> IosBlue
                                    canPreview -> IosOrange
                                    else -> trayBg
                                },
                                borderColor = inkBorder,
                                shadowColor = hardShadow,
                                modifier = Modifier
                                    .size(49.dp)
                                    .testTag("pronunciation_preview_button")
                            ) {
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
                                            tint = if (canPreview) NeoInkLight else placeholderInk,
                                            modifier = Modifier.size(22.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // Phạm vi áp dụng: Thanh chuyển nổi khối 2 ngăn "Chỉ cuốn này" | "Mọi sách"
                    val pillShape = RoundedCornerShape(999.dp)
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(end = 3.dp, bottom = 3.dp)
                            .neoHardOffsetShadow(
                                cornerRadius = 999.dp,
                                offsetX = 3.dp,
                                offsetY = 3.dp,
                                shadowColor = hardShadow
                            )
                            .clip(pillShape)
                            .background(trayBg)
                            .border(1.5.dp, inkBorder, pillShape)
                            .padding(4.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            val canPickThisBook = !bookId.isNullOrBlank()
                            ScopePillSegment(
                                label = "Chỉ cuốn này",
                                selected = selectedScope == PronunciationScope.THIS_BOOK,
                                enabled = canPickThisBook,
                                inkBorder = inkBorder,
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
                                inkBorder = inkBorder,
                                inactiveTextColor = secondaryInk,
                                onClick = { selectedScope = PronunciationScope.ALL_BOOKS },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("pronunciation_scope_all_books")
                            )
                        }
                    }

                    // Nút chính "Lưu" dạng nổi khối
                    NeoBrutalistPressBox(
                        onClick = { commitRule() },
                        enabled = canSave,
                        isPill = true,
                        shadowOffset = 3.dp,
                        pressDepth = 2.dp,
                        borderWidth = 1.5.dp,
                        containerColor = saveBtnBg,
                        borderColor = inkBorder,
                        shadowColor = hardShadow,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp)
                            .testTag("pronunciation_save_button")
                    ) {
                        Text(
                            text = if (editingRuleId != null) "Cập nhật quy tắc" else "Lưu",
                            fontSize = 14.5.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = saveBtnText
                        )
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
                    IosSectionHeader(
                        title = "CHỈ CUỐN NÀY (${bookRules.size})",
                        modifier = Modifier.padding(top = 6.dp)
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
                        trayBg = trayBg,
                        inkBorder = inkBorder,
                        hardShadow = hardShadow,
                        primaryInk = primaryInk,
                        secondaryInk = secondaryInk,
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
                    IosSectionHeader(
                        title = "MỌI SÁCH (${globalRules.size})",
                        modifier = Modifier.padding(top = 6.dp)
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
                        trayBg = trayBg,
                        inkBorder = inkBorder,
                        hardShadow = hardShadow,
                        primaryInk = primaryInk,
                        secondaryInk = secondaryInk,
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

            // Trạng thái trống dạng thẻ nổi khối
            if (bookRules.isEmpty() && globalRules.isEmpty()) {
                item(key = "empty_pronunciation_rules") {
                    val emptyShape = RoundedCornerShape(14.dp)
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 4.dp, end = 3.dp, bottom = 3.dp)
                            .neoHardOffsetShadow(
                                cornerRadius = 14.dp,
                                offsetX = 3.dp,
                                offsetY = 3.dp,
                                shadowColor = hardShadow
                            )
                            .clip(emptyShape)
                            .background(trayBg)
                            .border(1.5.dp, inkBorder, emptyShape)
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
private fun PronunciationNeoInputField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    cardBg: Color,
    borderColor: Color,
    shadowColor: Color,
    textColor: Color,
    placeholderColor: Color,
    imeAction: ImeAction,
    onImeAction: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val fieldShape = RoundedCornerShape(13.dp)
    Box(
        modifier = modifier
            .padding(end = 2.5.dp, bottom = 2.5.dp)
            .heightIn(min = 48.dp)
            .neoHardOffsetShadow(
                cornerRadius = 13.dp,
                offsetX = 2.5.dp,
                offsetY = 2.5.dp,
                shadowColor = shadowColor
            )
            .clip(fieldShape)
            .background(cardBg)
            .border(1.5.dp, borderColor, fieldShape),
        contentAlignment = Alignment.CenterStart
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
                    fontWeight = FontWeight.SemiBold,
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
    inkBorder: Color,
    inactiveTextColor: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val pillShape = RoundedCornerShape(999.dp)
    val bg by animateColorAsState(
        targetValue = if (selected) IosOrange else Color.Transparent,
        label = "scope_pill_bg"
    )
    Box(
        modifier = modifier
            .height(38.dp)
            .clip(pillShape)
            .background(bg)
            .then(
                if (selected) Modifier.border(1.3.dp, inkBorder, pillShape) else Modifier
            )
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            fontSize = 13.sp,
            fontWeight = if (selected) FontWeight.ExtraBold else FontWeight.SemiBold,
            color = when {
                !enabled -> inactiveTextColor.copy(alpha = 0.45f)
                selected -> NeoInkLight
                else -> inactiveTextColor
            },
            maxLines = 1,
            softWrap = true,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun PronunciationRuleCard(
    rule: PronunciationRule,
    isEditing: Boolean,
    cardBg: Color,
    trayBg: Color,
    inkBorder: Color,
    hardShadow: Color,
    primaryInk: Color,
    secondaryInk: Color,
    onEditClick: () -> Unit,
    onDeleteClick: () -> Unit
) {
    val cardShape = RoundedCornerShape(14.dp)
    val resolvedBg = if (isEditing) IosOrange.copy(alpha = 0.20f) else cardBg
    val resolvedBorder = if (isEditing) IosBlue else inkBorder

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
            .clip(cardShape)
            .background(resolvedBg)
            .border(if (isEditing) 1.8.dp else 1.5.dp, resolvedBorder, cardShape)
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
                    withStyle(SpanStyle(fontWeight = FontWeight.Bold, color = primaryInk)) {
                        append(rule.sourceText)
                    }
                    withStyle(SpanStyle(fontWeight = FontWeight.Bold, color = IosBlue)) {
                        append("  →  ")
                    }
                    if (rule.isSkipRule) {
                        withStyle(SpanStyle(fontStyle = FontStyle.Italic, color = secondaryInk)) {
                            append("(bỏ qua)")
                        }
                    } else {
                        withStyle(SpanStyle(fontWeight = FontWeight.SemiBold, color = primaryInk)) {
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

            // Nút tròn X nổi khối bên phải để xóa nhanh (vùng chạm 48dp đạt chuẩn tiếp cận)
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
                        .background(trayBg)
                        .border(1.2.dp, inkBorder, CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Xóa quy tắc ${rule.sourceText}",
                        tint = primaryInk,
                        modifier = Modifier.size(14.dp)
                    )
                }
            }
        }
    }
}
