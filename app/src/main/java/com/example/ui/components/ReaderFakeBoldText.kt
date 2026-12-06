package com.example.ui.components

import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.text.LineBreaker
import android.os.Build
import android.text.Layout
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.StaticLayout
import android.text.TextPaint
import android.text.style.BackgroundColorSpan
import android.text.style.LeadingMarginSpan
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.ceil

/**
 * Trình vẽ văn bản native sử dụng `TextPaint.isFakeBoldText = true` dành riêng cho các tệp font
 * ngoài `.ttf`/`.otf` do người dùng tự nhập chỉ có 1 độ đậm duy nhất khi chọn mức `Hơi đậm (600)` hoặc `Đậm (700)`:
 * - Giữ nguyên căn đều hai bên (`JUSTIFICATION_MODE_INTER_WORD`), thụt đầu dòng 24dp cho đoạn mới,
 *   giãn dòng, giãn chữ, tô sáng từng chữ TTS (PHẦN 5) và chạm đúng vị trí từng chữ.
 */
@Composable
fun FakeBoldNativeParagraphText(
    text: String,
    typeface: Typeface,
    fontSizeSp: Float,
    lineHeightMultiplier: Float,
    letterSpacingSp: Float,
    inkColor: Color,
    firstLineIndentDp: Dp,
    highlightStart: Int = -1,
    highlightEnd: Int = -1,
    highlightBgColor: Color = Color.Transparent,
    horizontalMarginPx: Float = 0f,
    fullViewportWidthPx: Float = 0f,
    isDarkPaper: Boolean = false,
    onTapAtPosition: (tapFraction: Float, charOffset: Int) -> Unit,
    onLongPress: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val density = LocalDensity.current
    val latestOnTap by rememberUpdatedState(onTapAtPosition)
    val latestOnLongPress by rememberUpdatedState(onLongPress)

    BoxWithConstraints(modifier = modifier.fillMaxWidth()) {
        val widthPx = with(density) { maxWidth.toPx().toInt().coerceAtLeast(32) }
        val textSizePx = with(density) { fontSizeSp * density.fontScale * density.density }
        val indentPx = with(density) { firstLineIndentDp.toPx().toInt().coerceAtLeast(0) }
        val inkArgb = inkColor.toArgb()
        val hlArgb = highlightBgColor.toArgb()

        val staticLayout = remember(
            text,
            typeface,
            widthPx,
            textSizePx,
            lineHeightMultiplier,
            letterSpacingSp,
            inkArgb,
            indentPx,
            highlightStart,
            highlightEnd,
            hlArgb,
            isDarkPaper
        ) {
            val paint = TextPaint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
                this.typeface = typeface
                this.textSize = textSizePx
                this.color = inkArgb
                this.isFakeBoldText = true
                if (!isDarkPaper) {
                    setShadowLayer(0.6f, 0f, 1.2f, 0x38FFFFFF)
                }
                if (letterSpacingSp != 0f && fontSizeSp > 0f) {
                    this.letterSpacing = letterSpacingSp / fontSizeSp
                }
            }
            val spannable = SpannableStringBuilder(text)
            if (indentPx > 0 && spannable.isNotEmpty()) {
                spannable.setSpan(
                    LeadingMarginSpan.Standard(indentPx, 0),
                    0,
                    spannable.length,
                    Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
                )
            }
            if (highlightStart >= 0 && highlightEnd > highlightStart && highlightBgColor.alpha > 0f) {
                val safeStart = highlightStart.coerceIn(0, spannable.length)
                val safeEnd = highlightEnd.coerceIn(safeStart, spannable.length)
                if (safeEnd > safeStart) {
                    spannable.setSpan(
                        BackgroundColorSpan(hlArgb),
                        safeStart,
                        safeEnd,
                        Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
                    )
                }
            }

            StaticLayout.Builder.obtain(spannable, 0, spannable.length, paint, widthPx)
                .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                .setLineSpacing(0f, lineHeightMultiplier.coerceIn(1.0f, 2.5f))
                .setIncludePad(false)
                .apply {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                        setBreakStrategy(Layout.BREAK_STRATEGY_HIGH_QUALITY)
                    }
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        setJustificationMode(LineBreaker.JUSTIFICATION_MODE_INTER_WORD)
                    } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                        @Suppress("DEPRECATION")
                        setJustificationMode(Layout.JUSTIFICATION_MODE_INTER_WORD)
                    }
                }
                .build()
        }

        val heightDp = with(density) { ceil(staticLayout.height.toDouble()).toFloat().toDp().coerceAtLeast(16.dp) }

        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(heightDp)
                .pointerInput(staticLayout, text.length, horizontalMarginPx, fullViewportWidthPx) {
                    detectTapGestures(
                        onTap = { offset ->
                            val w = if (fullViewportWidthPx > 1f) {
                                fullViewportWidthPx
                            } else {
                                size.width.coerceAtLeast(1).toFloat()
                            }
                            val globalX = if (fullViewportWidthPx > 1f) {
                                horizontalMarginPx + offset.x
                            } else {
                                offset.x
                            }
                            val fraction = (globalX / w).coerceIn(0f, 1f)
                            val charOffset = if (text.isEmpty()) {
                                0
                            } else {
                                runCatching {
                                    val line = staticLayout.getLineForVertical(offset.y.toInt().coerceAtLeast(0))
                                    staticLayout.getOffsetForHorizontal(line, offset.x)
                                        .coerceIn(0, text.length - 1)
                                }.getOrDefault(0)
                            }
                            latestOnTap(fraction, charOffset)
                        },
                        onLongPress = { latestOnLongPress?.invoke() }
                    )
                }
        ) {
            drawIntoCanvas { canvas ->
                staticLayout.draw(canvas.nativeCanvas)
            }
        }
    }
}
