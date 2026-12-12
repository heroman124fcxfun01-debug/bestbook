package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.R
import com.example.ui.theme.IosAmberPillInk
import com.example.ui.theme.IosOrange

/**
 * Hộp thoại thống nhất yêu cầu cấp quyền truy cập toàn bộ bộ nhớ (dùng chung luồng cấp quyền
 * ở góc phải trên cùng của mục CleanBook) cho mọi nút Import trong ứng dụng:
 * CleanBook, Thư viện sách, Sách nói, phông chữ, âm thanh nền, thư viện lỗi, sao lưu & giọng mẫu.
 */
@Composable
fun StoragePermissionRequiredDialog(
    featureLabel: String,
    onGrantPermission: () -> Unit,
    onDismiss: () -> Unit
) {
    val borderCol = neoInkBorderColor()
    val shadowCol = neoHardShadowColor()
    val cardBg = MaterialTheme.colorScheme.surface
    val inkCol = MaterialTheme.colorScheme.onSurface
    val subInkCol = MaterialTheme.colorScheme.onSurfaceVariant

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 22.dp)
                .padding(end = 4.dp, bottom = 4.dp)
                .neoHardOffsetShadow(
                    cornerRadius = 20.dp,
                    offsetX = 4.dp,
                    offsetY = 4.dp,
                    shadowColor = shadowCol
                )
                .clip(RoundedCornerShape(20.dp))
                .background(cardBg)
                .border(2.dp, borderCol, RoundedCornerShape(20.dp))
                .padding(18.dp)
                .testTag("storage_permission_required_dialog")
        ) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(IosOrange)
                            .border(1.5.dp, borderCol, CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Security,
                            contentDescription = stringResource(R.string.storage_permission_dialog_title),
                            tint = IosAmberPillInk,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.storage_permission_dialog_title),
                            fontSize = 16.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = inkCol
                        )
                        Text(
                            text = stringResource(R.string.storage_permission_dialog_subtitle),
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = subInkCol
                        )
                    }
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f))
                        .border(1.dp, borderCol.copy(alpha = 0.35f), RoundedCornerShape(12.dp))
                        .padding(12.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.Top,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.FolderOpen,
                            contentDescription = null,
                            tint = IosOrange,
                            modifier = Modifier
                                .padding(top = 1.dp)
                                .size(18.dp)
                        )
                        Text(
                            text = stringResource(
                                R.string.storage_permission_dialog_message_format,
                                featureLabel
                            ),
                            fontSize = 13.sp,
                            lineHeight = 18.5.sp,
                            color = inkCol
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    NeoBrutalistPressBox(
                        onClick = onDismiss,
                        isPill = false,
                        cornerRadius = 12.dp,
                        shadowOffset = 2.5.dp,
                        pressDepth = 2.dp,
                        containerColor = MaterialTheme.colorScheme.surfaceVariant,
                        borderColor = borderCol,
                        shadowColor = shadowCol,
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("storage_permission_dialog_dismiss_button")
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 12.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = stringResource(R.string.storage_permission_dialog_later),
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = inkCol
                            )
                        }
                    }

                    NeoBrutalistPressBox(
                        onClick = {
                            onDismiss()
                            onGrantPermission()
                        },
                        isPill = false,
                        cornerRadius = 12.dp,
                        shadowOffset = 2.5.dp,
                        pressDepth = 2.dp,
                        containerColor = IosOrange,
                        borderColor = borderCol,
                        shadowColor = shadowCol,
                        modifier = Modifier
                            .weight(1.3f)
                            .heightIn(min = 48.dp)
                            .testTag("storage_permission_dialog_grant_button")
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 12.dp, horizontal = 10.dp),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Security,
                                contentDescription = null,
                                tint = IosAmberPillInk,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = stringResource(R.string.storage_permission_action),
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = Color(0xFF1F1400)
                            )
                        }
                    }
                }
            }
        }
    }
}
