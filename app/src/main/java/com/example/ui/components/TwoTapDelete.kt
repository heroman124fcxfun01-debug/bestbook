package com.example.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DeleteForever
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.IosRed
import kotlinx.coroutines.delay

/**
 * Shared 2-tap confirmation state holder for every destructive delete button across the app.
 * - 1st tap: arms the button (`value = true`) and starts a 3.5-second auto-reset timer.
 * - 2nd tap while armed: invokes the confirmed delete callback and disarms.
 */
@Composable
fun rememberTwoTapDeleteArmed(
    key: Any? = Unit,
    timeoutMs: Long = 3500L
): MutableState<Boolean> {
    val armed = remember(key) { mutableStateOf(false) }
    LaunchedEffect(armed.value, key) {
        if (armed.value) {
            delay(timeoutMs)
            armed.value = false
        }
    }
    return armed
}

/**
 * Compact icon delete button that requires 2 taps to confirm deletion.
 * - Tap 1: expands smoothly into a vivid red confirmation pill ("Xóa?").
 * - Tap 2: executes [onConfirmedDelete].
 */
@Composable
fun TwoTapDeleteIconButton(
    onConfirmedDelete: () -> Unit,
    contentDescription: String,
    modifier: Modifier = Modifier,
    key: Any? = Unit,
    icon: ImageVector = Icons.Rounded.DeleteOutline,
    iconSize: Dp = 16.dp,
    buttonSize: Dp = 28.dp,
    tint: Color = IosRed,
    armedLabel: String = "Xóa?",
    borderColor: Color = neoInkBorderColor()
) {
    val armedState = rememberTwoTapDeleteArmed(key = key)
    val isArmed = armedState.value
    val bgColor by animateColorAsState(
        targetValue = if (isArmed) IosRed else Color.Transparent,
        label = "two_tap_delete_icon_bg"
    )

    Box(
        modifier = modifier
            .animateContentSize()
            .heightIn(min = buttonSize)
            .widthIn(min = buttonSize)
            .clip(if (isArmed) RoundedCornerShape(50) else CircleShape)
            .background(bgColor)
            .then(
                if (isArmed) {
                    Modifier.border(1.2.dp, borderColor, RoundedCornerShape(50))
                } else {
                    Modifier
                }
            )
            .clickable {
                if (isArmed) {
                    armedState.value = false
                    onConfirmedDelete()
                } else {
                    armedState.value = true
                }
            }
            .padding(
                horizontal = if (isArmed) 8.dp else 4.dp,
                vertical = 4.dp
            ),
        contentAlignment = Alignment.Center
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Icon(
                imageVector = if (isArmed) Icons.Rounded.DeleteForever else icon,
                contentDescription = if (isArmed) "Bấm lần nữa để xác nhận $contentDescription" else contentDescription,
                tint = if (isArmed) Color.White else tint,
                modifier = Modifier.size(iconSize)
            )
            if (isArmed) {
                Text(
                    text = armedLabel,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = Color.White,
                    maxLines = 1,
                    softWrap = false
                )
            }
        }
    }
}

/**
 * Tactile 3D pill delete button requiring 2 taps to confirm deletion.
 * Used for labeled delete buttons ("Xóa", "Xóa tất cả", "Xóa khỏi danh sách", "Reset 0", etc.).
 */
@Composable
fun TwoTapDeletePillButton(
    label: String,
    onConfirmedDelete: () -> Unit,
    modifier: Modifier = Modifier,
    key: Any? = Unit,
    armedLabel: String = "Bấm lại để xóa",
    icon: ImageVector? = Icons.Rounded.DeleteOutline,
    contentDescription: String = label,
    cornerRadius: Dp = 50.dp,
    isPill: Boolean = true,
    shadowOffset: Dp = 2.dp,
    borderColor: Color = IosRed,
    shadowColor: Color = neoHardShadowColor(),
    unarmedContainerColor: Color = IosRed.copy(alpha = 0.12f),
    unarmedContentColor: Color = IosRed
) {
    val armedState = rememberTwoTapDeleteArmed(key = key)
    val isArmed = armedState.value

    NeoBrutalistPressBox(
        onClick = {
            if (isArmed) {
                armedState.value = false
                onConfirmedDelete()
            } else {
                armedState.value = true
            }
        },
        isPill = isPill,
        cornerRadius = cornerRadius,
        shadowOffset = shadowOffset,
        pressDepth = 1.2.dp,
        borderWidth = 1.2.dp,
        containerColor = if (isArmed) IosRed else unarmedContainerColor,
        borderColor = if (isArmed) neoInkBorderColor() else borderColor,
        shadowColor = shadowColor,
        modifier = modifier.animateContentSize()
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            if (icon != null) {
                Icon(
                    imageVector = if (isArmed) Icons.Rounded.DeleteForever else icon,
                    contentDescription = if (isArmed) "Bấm lần nữa để xác nhận $contentDescription" else contentDescription,
                    tint = if (isArmed) Color.White else unarmedContentColor,
                    modifier = Modifier.size(14.dp)
                )
            }
            Text(
                text = if (isArmed) armedLabel else label,
                fontSize = 10.5.sp,
                fontWeight = FontWeight.ExtraBold,
                color = if (isArmed) Color.White else unarmedContentColor,
                maxLines = 1,
                softWrap = false
            )
        }
    }
}

/**
 * DropdownMenuItem delete action requiring 2 taps to confirm.
 * IMPORTANT: 1st tap arms the item WITHOUT closing the menu; 2nd tap invokes [onConfirmedDelete]
 * (where caller closes the menu and deletes). Pass [menuExpanded] so disarm resets automatically
 * whenever the dropdown closes.
 */
@Composable
fun TwoTapDeleteMenuItem(
    label: String,
    menuExpanded: Boolean,
    onConfirmedDelete: () -> Unit,
    modifier: Modifier = Modifier,
    armedLabel: String = "Bấm lần nữa để xóa",
    icon: ImageVector = Icons.Rounded.DeleteOutline,
    fontSize: androidx.compose.ui.unit.TextUnit = 12.5.sp,
    iconSize: androidx.compose.ui.unit.Dp = 17.dp
) {
    val armedState = rememberTwoTapDeleteArmed(key = menuExpanded)
    LaunchedEffect(menuExpanded) {
        if (!menuExpanded) {
            armedState.value = false
        }
    }
    val isArmed = armedState.value

    DropdownMenuItem(
        text = {
            Text(
                text = if (isArmed) armedLabel else label,
                fontSize = fontSize,
                fontWeight = FontWeight.ExtraBold,
                color = if (isArmed) Color.White else IosRed
            )
        },
        leadingIcon = {
            Icon(
                imageVector = if (isArmed) Icons.Rounded.DeleteForever else icon,
                contentDescription = null,
                tint = if (isArmed) Color.White else IosRed,
                modifier = Modifier.size(iconSize)
            )
        },
        onClick = {
            if (isArmed) {
                armedState.value = false
                onConfirmedDelete()
            } else {
                armedState.value = true
            }
        },
        modifier = modifier
            .then(
                if (isArmed) {
                    Modifier
                        .padding(horizontal = 4.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(IosRed)
                } else {
                    Modifier
                }
            )
    )
}
