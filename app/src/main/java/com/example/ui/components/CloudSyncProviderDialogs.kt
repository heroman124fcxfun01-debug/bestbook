package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Inventory2
import androidx.compose.material.icons.rounded.LinkOff
import androidx.compose.material.icons.rounded.Login
import androidx.compose.material.icons.rounded.Logout
import androidx.compose.material.icons.rounded.NetworkCheck
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.sync.CloudProviderType
import com.example.sync.CloudSyncConstants
import com.example.sync.DropboxProvider
import com.example.sync.ProviderNotice
import com.example.ui.CloudSyncUiState
import com.example.ui.theme.IosBlue
import com.example.ui.theme.IosGreen
import com.example.ui.theme.IosOrange
import com.example.ui.theme.IosRed
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.LocalIsDarkTheme

/**
 * Dedicated modal window & status notification for Google Drive (`drive.file`).
 */
@Composable
fun GoogleDriveProviderDialog(
    uiState: CloudSyncUiState,
    onSignIn: () -> Unit,
    onTestConnection: () -> Unit,
    onSetActive: () -> Unit,
    onDisconnect: () -> Unit,
    onBackupJsonToDrive: () -> Unit = {},
    onRestoreJsonFromDrive: () -> Unit = {},
    onDismiss: () -> Unit
) {
    val isTesting = uiState.isTestingProvider == CloudProviderType.GOOGLE_DRIVE
    val isDriveBusy = isTesting || uiState.isGoogleDriveJsonBusy

    IosFloatingDialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(18.dp)
                .testTag("google_drive_provider_dialog"),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            ProviderDialogHeader(
                title = "Google Drive",
                subtitle = "Quyền bảo mật nhẹ: drive.file • Thư mục ${CloudSyncConstants.SYNC_FOLDER_NAME}",
                icon = Icons.Rounded.Cloud,
                accentColor = Color(0xFF1A73E8)
            )

            ProviderInfoBox(
                text = if (uiState.googleDriveConnected) {
                    "Đang đăng nhập: ${uiState.googleDriveEmail ?: "Google Drive"}. Ứng dụng chỉ truy cập tệp do chính ứng dụng tạo (drive.file, giới hạn tải về tối đa 50 MB)."
                } else {
                    "Ứng dụng sử dụng Google Sign-In với duy nhất phạm vi drive.file (không truy cập các tệp cá nhân khác trên Drive của bạn)."
                }
            )

            ProviderDedicatedNoticeBanner(
                notice = uiState.googleDriveNotice,
                testTagName = "google_drive_notice_banner"
            )

            if (!uiState.googleDriveConnected) {
                IosPrimaryButton(
                    text = "Đăng nhập Google",
                    enabled = !isDriveBusy,
                    height = 48.dp,
                    onClick = onSignIn,
                    modifier = Modifier.testTag("google_drive_signin_button"),
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Rounded.Login,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                )
            } else {
                IosPrimaryButton(
                    text = if (uiState.isGoogleDriveJsonBusy) "Đang xử lý Google Drive..." else "Sao lưu lên Drive",
                    enabled = !isDriveBusy,
                    height = 48.dp,
                    onClick = onBackupJsonToDrive,
                    modifier = Modifier.testTag("google_drive_dialog_backup_button"),
                    leadingIcon = {
                        if (uiState.isGoogleDriveJsonBusy) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp,
                                color = Color.White
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Rounded.CloudUpload,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                )

                Ios3DSurfacePillButton(
                    text = "Khôi phục từ Drive",
                    enabled = !isDriveBusy,
                    height = 48.dp,
                    recessed = true,
                    onClick = onRestoreJsonFromDrive,
                    modifier = Modifier.testTag("google_drive_dialog_restore_button"),
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Rounded.CloudDownload,
                            contentDescription = null,
                            tint = IosGreen,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                )

                Ios3DSurfacePillButton(
                    text = if (isTesting) "Đang kiểm tra kết nối Drive..." else "Kiểm tra kết nối Google Drive",
                    enabled = !isDriveBusy,
                    height = 48.dp,
                    recessed = true,
                    onClick = onTestConnection,
                    modifier = Modifier.testTag("google_drive_test_button"),
                    leadingIcon = {
                        if (isTesting) {
                            CircularProgressIndicator(modifier = Modifier.size(15.dp), strokeWidth = 2.dp)
                        } else {
                            Icon(
                                imageVector = Icons.Rounded.NetworkCheck,
                                contentDescription = null,
                                tint = IosBlue,
                                modifier = Modifier.size(17.dp)
                            )
                        }
                    }
                )

                Ios3DSurfacePillButton(
                    text = "Đổi tài khoản Google",
                    enabled = !isDriveBusy,
                    height = 48.dp,
                    onClick = onSignIn,
                    modifier = Modifier.testTag("google_drive_signin_button"),
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Rounded.Login,
                            contentDescription = null,
                            tint = IosBlue,
                            modifier = Modifier.size(17.dp)
                        )
                    }
                )

                if (uiState.activeProvider != CloudProviderType.GOOGLE_DRIVE) {
                    Ios3DSurfacePillButton(
                        text = "Chọn Google Drive làm dịch vụ đồng bộ chính",
                        enabled = !isDriveBusy,
                        height = 48.dp,
                        onClick = onSetActive
                    )
                }

                Ios3DSurfacePillButton(
                    text = "Đăng xuất",
                    enabled = !isDriveBusy,
                    height = 48.dp,
                    onClick = onDisconnect,
                    modifier = Modifier.testTag("google_drive_disconnect_button"),
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Rounded.Logout,
                            contentDescription = null,
                            tint = IosRed,
                            modifier = Modifier.size(17.dp)
                        )
                    }
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End
            ) {
                TextButton(onClick = onDismiss) {
                    Text("Đóng", fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

/**
 * Dedicated modal window & status notification for Dropbox (OAuth2 PKCE + App Folder).
 */
@Composable
fun DropboxProviderDialog(
    uiState: CloudSyncUiState,
    onSignIn: () -> Unit,
    onTestConnection: () -> Unit,
    onSetActive: () -> Unit,
    onDisconnect: () -> Unit,
    onDismiss: () -> Unit
) {
    val isTesting = uiState.isTestingProvider == CloudProviderType.DROPBOX

    IosFloatingDialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(18.dp)
                .testTag("dropbox_provider_dialog"),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            ProviderDialogHeader(
                title = "Dropbox",
                subtitle = "OAuth2 PKCE • Thư mục ứng dụng /${CloudSyncConstants.SYNC_FOLDER_NAME}",
                icon = Icons.Rounded.Inventory2,
                accentColor = Color(0xFF0061FF)
            )

            ProviderInfoBox(
                text = if (uiState.dropboxConnected) {
                    "Đã liên kết Dropbox: ${uiState.dropboxAccountLabel ?: "App Folder"}. Dữ liệu được đồng bộ trong App Folder riêng biệt."
                } else if (!uiState.dropboxAppKeyConfigured) {
                    "Hằng số DROPBOX_APP_KEY hiện đang đặt là \"${DropboxProvider.DROPBOX_APP_KEY}\". Sau khi điền App Key thật vào DropboxProvider.kt và AndroidManifest.xml (db-<APP_KEY>), nhấn nút bên dưới để đăng nhập OAuth2 PKCE."
                } else {
                    "Nhấn đăng nhập để mở luồng xác thực OAuth2 PKCE an toàn của Dropbox và cấp quyền cho thư mục ứng dụng."
                }
            )

            ProviderDedicatedNoticeBanner(
                notice = uiState.dropboxNotice,
                testTagName = "dropbox_notice_banner"
            )

            IosPrimaryButton(
                text = if (uiState.dropboxConnected) "Đăng nhập lại Dropbox" else "Đăng nhập Dropbox",
                enabled = !isTesting,
                height = 44.dp,
                onClick = onSignIn,
                modifier = Modifier.testTag("dropbox_signin_button"),
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Rounded.Login,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(18.dp)
                    )
                }
            )

            if (uiState.dropboxConnected) {
                Ios3DSurfacePillButton(
                    text = if (isTesting) "Đang kiểm tra Dropbox..." else "Kiểm tra kết nối Dropbox",
                    enabled = !isTesting,
                    height = 42.dp,
                    recessed = true,
                    onClick = onTestConnection,
                    modifier = Modifier.testTag("dropbox_test_button"),
                    leadingIcon = {
                        if (isTesting) {
                            CircularProgressIndicator(modifier = Modifier.size(15.dp), strokeWidth = 2.dp)
                        } else {
                            Icon(
                                imageVector = Icons.Rounded.NetworkCheck,
                                contentDescription = null,
                                tint = IosBlue,
                                modifier = Modifier.size(17.dp)
                            )
                        }
                    }
                )

                if (uiState.activeProvider != CloudProviderType.DROPBOX) {
                    Ios3DSurfacePillButton(
                        text = "Chọn Dropbox làm dịch vụ đồng bộ chính",
                        enabled = !isTesting,
                        height = 40.dp,
                        onClick = onSetActive
                    )
                }

                Ios3DSurfacePillButton(
                    text = "Ngắt kết nối Dropbox",
                    enabled = !isTesting,
                    height = 40.dp,
                    onClick = onDisconnect,
                    modifier = Modifier.testTag("dropbox_disconnect_button"),
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Rounded.LinkOff,
                            contentDescription = null,
                            tint = IosRed,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End
            ) {
                TextButton(onClick = onDismiss) {
                    Text("Đóng", fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

/**
 * Dedicated modal window & status notification for WebDAV (URL, Username, Password + Kiểm tra kết nối).
 */
@Composable
fun WebDavProviderDialog(
    uiState: CloudSyncUiState,
    onUpdateDraft: (url: String, username: String, password: String) -> Unit,
    onTestConnection: () -> Unit,
    onSaveAndConnect: () -> Unit,
    onSetActive: () -> Unit,
    onDisconnect: () -> Unit,
    onDismiss: () -> Unit
) {
    val isTesting = uiState.isTestingProvider == CloudProviderType.WEBDAV
    var showPassword by remember { mutableStateOf(false) }

    IosFloatingDialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(18.dp)
                .testTag("webdav_provider_dialog"),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            ProviderDialogHeader(
                title = "WebDAV",
                subtitle = "Basic Auth • Tự tạo thư mục ${CloudSyncConstants.SYNC_FOLDER_NAME} bằng MKCOL",
                icon = Icons.Rounded.Dns,
                accentColor = IosOrange
            )

            ProviderInfoBox(
                text = "Hỗ trợ Nextcloud, OwnCloud, Synology NAS, Koofr, TeraCLOUD... Thông tin đăng nhập được mã hóa an toàn bằng EncryptedSharedPreferences."
            )

            OutlinedTextField(
                value = uiState.webDavUrl,
                onValueChange = { onUpdateDraft(it, uiState.webDavUsername, uiState.webDavPassword) },
                label = { Text("URL máy chủ WebDAV", fontSize = 12.sp) },
                placeholder = {
                    Text(
                        "https://cloud.example.com/remote.php/dav/files/user/",
                        fontSize = 11.5.sp,
                        fontFamily = JetBrainsMonoFamily
                    )
                },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("webdav_url_input")
            )

            OutlinedTextField(
                value = uiState.webDavUsername,
                onValueChange = { onUpdateDraft(uiState.webDavUrl, it, uiState.webDavPassword) },
                label = { Text("Tên đăng nhập (Username)", fontSize = 12.sp) },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("webdav_username_input")
            )

            OutlinedTextField(
                value = uiState.webDavPassword,
                onValueChange = { onUpdateDraft(uiState.webDavUrl, uiState.webDavUsername, it) },
                label = { Text("Mật khẩu / App Password", fontSize = 12.sp) },
                singleLine = true,
                visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                trailingIcon = {
                    IconButton(onClick = { showPassword = !showPassword }) {
                        Icon(
                            imageVector = if (showPassword) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                            contentDescription = if (showPassword) "Ẩn mật khẩu" else "Hiện mật khẩu"
                        )
                    }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("webdav_password_input")
            )

            ProviderDedicatedNoticeBanner(
                notice = uiState.webDavNotice,
                testTagName = "webdav_notice_banner"
            )

            Spacer(modifier = Modifier.height(2.dp))

            // "Kiểm tra kết nối" button
            Ios3DSurfacePillButton(
                text = if (isTesting) "Đang kiểm tra kết nối..." else "Kiểm tra kết nối",
                enabled = !isTesting,
                height = 42.dp,
                recessed = true,
                onClick = onTestConnection,
                modifier = Modifier.testTag("webdav_test_connection_button"),
                leadingIcon = {
                    if (isTesting) {
                        CircularProgressIndicator(modifier = Modifier.size(15.dp), strokeWidth = 2.dp)
                    } else {
                        Icon(
                            imageVector = Icons.Rounded.NetworkCheck,
                            contentDescription = null,
                            tint = IosBlue,
                            modifier = Modifier.size(17.dp)
                        )
                    }
                }
            )

            // Save & Connect button
            IosPrimaryButton(
                text = if (isTesting) "Đang kết nối WebDAV..." else "Lưu & Kết nối WebDAV",
                enabled = !isTesting,
                height = 44.dp,
                onClick = onSaveAndConnect,
                modifier = Modifier.testTag("webdav_save_connect_button")
            )

            if (uiState.webDavConnected) {
                if (uiState.activeProvider != CloudProviderType.WEBDAV) {
                    Ios3DSurfacePillButton(
                        text = "Chọn WebDAV làm dịch vụ đồng bộ chính",
                        enabled = !isTesting,
                        height = 40.dp,
                        onClick = onSetActive
                    )
                }

                Ios3DSurfacePillButton(
                    text = "Ngắt kết nối WebDAV",
                    enabled = !isTesting,
                    height = 40.dp,
                    onClick = onDisconnect,
                    modifier = Modifier.testTag("webdav_disconnect_button"),
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Rounded.LinkOff,
                            contentDescription = null,
                            tint = IosRed,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End
            ) {
                TextButton(onClick = onDismiss) {
                    Text("Đóng", fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
private fun ProviderDialogHeader(
    title: String,
    subtitle: String,
    icon: ImageVector,
    accentColor: Color
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(accentColor.copy(alpha = 0.16f))
                .border(1.2.dp, neoInkBorderColor(), RoundedCornerShape(12.dp)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = title,
                tint = accentColor,
                modifier = Modifier.size(21.dp)
            )
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                fontSize = 17.sp,
                fontWeight = FontWeight.ExtraBold,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = subtitle,
                fontSize = 11.5.sp,
                lineHeight = 15.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun ProviderInfoBox(text: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(neoSecondaryPaperColor())
            .border(1.dp, neoInkBorderColor().copy(alpha = 0.35f), RoundedCornerShape(12.dp))
            .padding(10.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.Top
    ) {
        Icon(
            imageVector = Icons.Rounded.Info,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier
                .padding(top = 1.dp)
                .size(16.dp)
        )
        Text(
            text = text,
            fontSize = 11.5.sp,
            lineHeight = 16.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun ProviderDedicatedNoticeBanner(
    notice: ProviderNotice?,
    testTagName: String
) {
    if (notice == null || notice.message.isBlank()) return
    val isDark = LocalIsDarkTheme.current
    val bg = if (notice.isError) {
        MaterialTheme.colorScheme.errorContainer
    } else {
        IosGreen.copy(alpha = if (isDark) 0.22f else 0.14f)
    }
    val fg = if (notice.isError) MaterialTheme.colorScheme.error else IosGreen

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(bg)
            .border(1.2.dp, neoInkBorderColor(), RoundedCornerShape(12.dp))
            .padding(10.dp)
            .testTag(testTagName),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.Top
    ) {
        Icon(
            imageVector = if (notice.isError) Icons.Rounded.ErrorOutline else Icons.Rounded.CheckCircle,
            contentDescription = null,
            tint = fg,
            modifier = Modifier
                .padding(top = 1.dp)
                .size(17.dp)
        )
        Text(
            text = notice.message,
            fontSize = 12.sp,
            lineHeight = 16.sp,
            color = if (notice.isError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
        )
    }
}
