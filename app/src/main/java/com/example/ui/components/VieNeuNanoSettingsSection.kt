package com.example.ui.components

import android.Manifest
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AudioFile
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.FileUpload
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.audio.vieneu.VieNeuModelDownloadState
import com.example.audio.vieneu.VieNeuTurboModelManager
import com.example.audio.vieneu.VieNeuVoiceMeta
import com.example.data.LibraryManager
import com.example.data.ReaderPreferences
import com.example.pipeline.FilePathResolver
import com.example.data.TtsEngineType
import com.example.ui.VieNeuCloneUiState
import com.example.ui.theme.IosBlue
import com.example.ui.theme.IosGreen
import com.example.ui.theme.IosOrange
import com.example.ui.theme.IosRed
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Bộ chọn chuyển đổi giữa TTS hệ thống và VieNeu V3 Turbo nằm gọn trên 1 hình viên thuốc dài,
 * có giọt nước kính lỏng trắng sữa trượt mượt qua lại (đồng bộ thanh dock & tab Thư viện).
 */
@Composable
fun TtsEngineModeSelector(
    selectedEngine: TtsEngineType,
    onSelectEngine: (TtsEngineType) -> Unit,
    modifier: Modifier = Modifier
) {
    val trayBg = neoSecondaryPaperColor()
    val borderCol = neoInkBorderColor()
    val shadowCol = neoHardShadowColor()
    val primaryInk = MaterialTheme.colorScheme.onSurface
    val secondaryInk = MaterialTheme.colorScheme.onSurfaceVariant

    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(end = 2.dp, bottom = 2.dp)
            .neoHardOffsetShadow(
                cornerRadius = 999.dp,
                offsetX = 2.5.dp,
                offsetY = 2.5.dp,
                shadowColor = shadowCol
            )
            .clip(CircleShape)
            .background(trayBg)
            .border(1.4.dp, borderCol, CircleShape)
            .padding(4.dp)
            .testTag("tts_engine_selector_card")
    ) {
        LiquidDropletSelectionContainer(
            selectedKey = selectedEngine.storageKey,
            accentColor = IosBlue,
            cornerRadius = 22.dp,
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                TtsEngineType.entries.forEach { engine ->
                    val selected = selectedEngine == engine
                    val label = when (engine) {
                        TtsEngineType.SYSTEM_TTS -> "TTS hệ thống"
                        TtsEngineType.VIENEU_TURBO -> "VieNeu V3 Turbo"
                    }
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 42.dp)
                            .liquidDropletOption(engine.storageKey)
                            .clip(CircleShape)
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null
                            ) { onSelectEngine(engine) }
                            .padding(horizontal = 10.dp, vertical = 9.dp)
                            .testTag("tts_engine_option_${engine.storageKey}"),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = label,
                            fontSize = 12.5.sp,
                            fontWeight = if (selected) FontWeight.ExtraBold else FontWeight.SemiBold,
                            color = if (selected) primaryInk else secondaryInk,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

/**
 * Khối cài đặt cho VieNeu-TTS v3 Turbo (AI 48 kHz):
 * - Khi [showVoiceCloning] = `true` (trong tab **Studio**):
 *   + Quản lý tải/xóa (2 chạm) bộ trọng số ONNX Turbo 48 kHz + MOSS Codec
 *   + Thư viện giọng VieNeu Turbo nổi khối 3D (Tìm kiếm + Lọc + Nghe thử + Xóa 2 chạm)
 *   + Nhân bản giọng đọc mới (Import 3–8s -> mở khóa lọc ồn AI + DSP -> Tạo -> Nghe thử -> Lưu)
 *   + Tốc độ đọc, Ngắt nghỉ giữa câu
 * - Khi [showVoiceCloning] = `false` (trong **Cài đặt nghe sách**):
 *   + Giữ gọn: Chọn giọng đọc 48 kHz, tốc độ đọc, độ ngắt nghỉ giữa câu.
 */
@Composable
fun VieNeuNanoSettingsSection(
    readerPrefs: ReaderPreferences,
    modelState: VieNeuModelDownloadState,
    voices: List<VieNeuVoiceMeta>,
    cloneState: VieNeuCloneUiState = VieNeuCloneUiState(),
    activePreviewTag: String?,
    isSynthesizingAi: Boolean,
    previewTag: String,
    showVoiceCloning: Boolean = true,
    onDownloadModels: () -> Unit,
    onCancelDownload: () -> Unit,
    onDeleteModels: () -> Unit,
    onSelectVoice: (String) -> Unit,
    onDeleteCustomVoice: (String) -> Unit = {},
    onPreviewVoice: (voiceName: String, steps: Int, speed: Float) -> Unit,
    onPreviewLibraryVoice: ((voiceName: String, steps: Int, speed: Float, tag: String) -> Unit)? = null,
    onPreviewCloneDraft: (steps: Int, speed: Float) -> Unit = { _, _ -> },
    onImportCloneAudio: (Uri) -> Unit = {},
    onUpdateCloneVoiceName: (String) -> Unit = {},
    onUpdateCloneVoiceDescription: (String) -> Unit = {},
    onSelectCloneSteps: (Int) -> Unit = {},
    onToggleCloneDenoise: (Boolean) -> Unit = {},
    onCreateClonedVoice: () -> Unit = {},
    onSaveClonedVoice: () -> Unit = {},
    onSelectSteps: (Int) -> Unit = {},
    onSelectCfg: (Float) -> Unit = {},
    onToggleClarityBoost: (Boolean) -> Unit = {},
    onChangeSpeechRate: (Float) -> Unit,
    onChangeSentencePauseMs: (Int) -> Unit,
    modifier: Modifier = Modifier,
    bottomContent: (@Composable () -> Unit)? = null
) {
    val cardBg = neoSecondaryPaperColor()
    val itemBg = neoPaperSurfaceColor()
    val borderCol = neoInkBorderColor()
    val shadowCol = neoHardShadowColor()
    val primaryInk = MaterialTheme.colorScheme.onSurface
    val secondaryInk = MaterialTheme.colorScheme.onSurfaceVariant

    var showVoiceLibraryDialog by remember { mutableStateOf(false) }
    val activeVoiceName = readerPrefs.activeVieNeuVoiceName
    val selectedVoiceMeta = voices.firstOrNull { it.name == activeVoiceName }
    val isPreviewingThis = activePreviewTag == previewTag
    val clonePreviewTag = "${previewTag}_clone_draft"
    val isPreviewingCloneDraft = activePreviewTag == clonePreviewTag
    val isReady = modelState is VieNeuModelDownloadState.Ready
    val effectiveSpeed = if (readerPrefs.advancedCustomEnabled) {
        readerPrefs.customSpeechRate
    } else {
        readerPrefs.speechRate
    }

    val context = LocalContext.current
    var showCloneStoragePermissionDialog by remember { mutableStateOf(false) }

    val legacyCloneStorageLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions(),
        onResult = { /* permission checked live on next tap */ }
    )

    // SAF audio document picker (WAV, MP3, M4A, OGG, AAC, FLAC), gated behind unified storage permission
    val cloneAudioPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
        onResult = { uri ->
            if (uri != null) {
                onImportCloneAudio(uri)
            }
        }
    )

    if (showCloneStoragePermissionDialog) {
        StoragePermissionRequiredDialog(
            featureLabel = "nhập âm thanh giọng mẫu",
            onGrantPermission = {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    val intent = FilePathResolver.buildAllFilesAccessIntent(context)
                    runCatching { context.startActivity(intent) }
                } else {
                    legacyCloneStorageLauncher.launch(
                        arrayOf(
                            Manifest.permission.READ_EXTERNAL_STORAGE,
                            Manifest.permission.WRITE_EXTERNAL_STORAGE
                        )
                    )
                }
            },
            onDismiss = { showCloneStoragePermissionDialog = false }
        )
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(end = 3.dp, bottom = 3.dp)
            .neoHardOffsetShadow(cornerRadius = 15.dp, offsetX = 3.dp, offsetY = 3.dp, shadowColor = shadowCol)
            .clip(RoundedCornerShape(15.dp))
            .background(cardBg)
            .border(1.5.dp, borderCol, RoundedCornerShape(15.dp))
            .padding(12.dp)
            .testTag("vieneu_nano_settings_section"),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Header
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(28.dp)
                    .clip(CircleShape)
                    .background(IosBlue)
                    .border(1.5.dp, borderCol, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.GraphicEq,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(15.dp)
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = if (showVoiceCloning) {
                        "VieNeu V3 Turbo"
                    } else {
                        "Thư viện giọng"
                    },
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = primaryInk
                )
                if (!showVoiceCloning) {
                    Text(
                        text = "Tạo giọng ở Studio",
                        fontSize = 10.sp,
                        color = secondaryInk
                    )
                }
            }
        }

        // 1. Khối trạng thái & tải mô hình ONNX Turbo 48 kHz
        if (showVoiceCloning || !isReady) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(itemBg)
                    .border(1.5.dp, borderCol, RoundedCornerShape(12.dp))
                    .padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                when (modelState) {
                    is VieNeuModelDownloadState.Ready -> {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.CheckCircle,
                                    contentDescription = "Gói giọng VieNeu đã sẵn sàng",
                                    tint = IosGreen,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = "Gói giọng VieNeu (496 MB)",
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = primaryInk,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }

                            TwoTapDeleteIconButton(
                                onConfirmedDelete = onDeleteModels,
                                contentDescription = "Xóa gói giọng VieNeu",
                                key = "vieneu_model_package",
                                iconSize = 16.dp,
                                borderColor = borderCol,
                                modifier = Modifier.testTag("vieneu_delete_models_button")
                            )
                        }
                    }

                    is VieNeuModelDownloadState.Downloading -> {
                        val pct = (modelState.overallProgress * 100f).roundToInt().coerceIn(0, 100)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Đang tải tệp ${modelState.fileIndex}/${modelState.totalFiles}: ${modelState.currentFileName}",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = primaryInk,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                val sizeLabel = if (modelState.fileTotalBytes > 0L) {
                                    "${VieNeuTurboModelManager.formatBytes(modelState.fileBytesDownloaded)} / ${VieNeuTurboModelManager.formatBytes(modelState.fileTotalBytes)} • $pct%"
                                } else {
                                    "${VieNeuTurboModelManager.formatBytes(modelState.fileBytesDownloaded)} • $pct%"
                                }
                                Text(
                                    text = sizeLabel,
                                    fontSize = 10.sp,
                                    color = secondaryInk
                                )
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            NeoBrutalistPressBox(
                                onClick = onCancelDownload,
                                isPill = true,
                                shadowOffset = 2.dp,
                                pressDepth = 1.dp,
                                borderWidth = 1.2.dp,
                                containerColor = IosRed.copy(alpha = 0.14f),
                                borderColor = IosRed,
                                shadowColor = shadowCol,
                                modifier = Modifier.testTag("vieneu_cancel_download_button")
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Close,
                                        contentDescription = "Hủy tải",
                                        tint = IosRed,
                                        modifier = Modifier.size(13.dp)
                                    )
                                    Text(
                                        text = "Hủy",
                                        fontSize = 10.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = IosRed
                                    )
                                }
                            }
                        }

                        LinearProgressIndicator(
                            progress = { modelState.overallProgress.coerceIn(0f, 1f) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(7.dp)
                                .clip(RoundedCornerShape(50)),
                            color = IosBlue,
                            trackColor = borderCol.copy(alpha = 0.25f)
                        )
                    }

                    is VieNeuModelDownloadState.Error -> {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.ErrorOutline,
                                contentDescription = "Lỗi tải mô hình",
                                tint = IosRed,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = modelState.message,
                                fontSize = 10.5.sp,
                                color = IosRed,
                                modifier = Modifier.weight(1f)
                            )
                        }
                        NeoBrutalistPressBox(
                            onClick = onDownloadModels,
                            isPill = false,
                            cornerRadius = 10.dp,
                            shadowOffset = 2.dp,
                            pressDepth = 2.dp,
                            borderWidth = 1.5.dp,
                            containerColor = IosBlue,
                            borderColor = borderCol,
                            shadowColor = shadowCol,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("vieneu_retry_download_button")
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 9.dp),
                                horizontalArrangement = Arrangement.Center,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.CloudDownload,
                                    contentDescription = null,
                                    tint = Color.White,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = "Thử tải tiếp (${modelState.downloadedCount}/${modelState.totalCount} tệp xong)",
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = Color.White
                                )
                            }
                        }
                    }

                    is VieNeuModelDownloadState.NotDownloaded -> {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "Gói giọng VieNeu (496 MB)",
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = primaryInk,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            NeoBrutalistPressBox(
                                onClick = onDownloadModels,
                                isPill = true,
                                shadowOffset = 2.dp,
                                pressDepth = 1.5.dp,
                                borderWidth = 1.4.dp,
                                containerColor = IosBlue,
                                borderColor = borderCol,
                                shadowColor = shadowCol,
                                modifier = Modifier.testTag("vieneu_download_models_button")
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                                    horizontalArrangement = Arrangement.Center,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.CloudDownload,
                                        contentDescription = "Tải gói giọng VieNeu",
                                        tint = Color.White,
                                        modifier = Modifier.size(15.dp)
                                    )
                                    Spacer(modifier = Modifier.width(5.dp))
                                    Text(
                                        text = if (modelState.downloadedCount > 0) "Tải tiếp" else "Tải gói",
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = Color.White,
                                        maxLines = 1,
                                        softWrap = false
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // 2. Chọn giọng đọc (mở Thư viện giọng VieNeu Turbo 48 kHz) + Nghe thử
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            if (showVoiceCloning) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Thư viện giọng",
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = primaryInk
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                NeoBrutalistPressBox(
                    onClick = { showVoiceLibraryDialog = true },
                    isPill = false,
                    cornerRadius = 12.dp,
                    shadowOffset = 2.dp,
                    pressDepth = 2.dp,
                    borderWidth = 1.5.dp,
                    containerColor = itemBg,
                    borderColor = borderCol,
                    shadowColor = shadowCol,
                    contentAlignment = Alignment.CenterStart,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("vieneu_voice_dropdown_button")
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = activeVoiceName,
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = primaryInk,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            val activeDesc = selectedVoiceMeta?.displayDescription
                                ?: if (selectedVoiceMeta == null) "Giọng tiếng Việt tự nhiên" else ""
                            if (activeDesc.isNotEmpty()) {
                                Text(
                                    text = activeDesc,
                                    fontSize = 10.sp,
                                    color = secondaryInk,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        Icon(
                            imageVector = Icons.Rounded.KeyboardArrowDown,
                            contentDescription = "Mở thư viện giọng VieNeu",
                            tint = IosBlue,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }

                // Nút nghe thử / dừng giọng AI đang chọn
                NeoBrutalistPressBox(
                    onClick = {
                        onPreviewVoice(
                            activeVoiceName,
                            readerPrefs.vieNeuSteps,
                            effectiveSpeed
                        )
                    },
                    isPill = false,
                    cornerRadius = 12.dp,
                    shadowOffset = 2.dp,
                    pressDepth = 2.dp,
                    borderWidth = 1.5.dp,
                    containerColor = when {
                        isPreviewingThis -> IosRed
                        isReady -> IosBlue
                        else -> itemBg
                    },
                    borderColor = borderCol,
                    shadowColor = shadowCol,
                    modifier = Modifier.testTag("vieneu_preview_voice_button")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 11.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        if (isPreviewingThis && isSynthesizingAi) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(14.dp),
                                strokeWidth = 2.dp,
                                color = Color.White
                            )
                        } else {
                            Icon(
                                imageVector = if (isPreviewingThis) Icons.Rounded.Stop else Icons.Rounded.PlayArrow,
                                contentDescription = if (isPreviewingThis) "Dừng nghe thử" else "Nghe thử giọng VieNeu",
                                tint = if (isPreviewingThis || isReady) Color.White else secondaryInk,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                        Text(
                            text = if (isPreviewingThis) "Dừng" else "Thử",
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = if (isPreviewingThis || isReady) Color.White else secondaryInk
                        )
                    }
                }
            }
        }

        // 2.5 KHỐI NHÂN BẢN GIỌNG ĐỌC MỚI — CHỈ HIỂN THỊ TRONG STUDIO
        if (showVoiceCloning) {
            val tuningUnlocked = cloneState.isTuningUnlocked
            var cloneGuideExpanded by remember { mutableStateOf(false) }
            val guideArrowRotation by animateFloatAsState(
                targetValue = if (cloneGuideExpanded) 180f else 0f,
                label = "clone_guide_arrow_rotation"
            )

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(itemBg)
                    .border(1.5.dp, borderCol, RoundedCornerShape(12.dp))
                    .padding(10.dp)
                    .testTag("vieneu_voice_clone_card"),
                verticalArrangement = Arrangement.spacedBy(9.dp)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null
                            ) { cloneGuideExpanded = !cloneGuideExpanded }
                            .padding(vertical = 2.dp)
                            .testTag("vieneu_clone_guide_header"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = "Nhân bản giọng",
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = primaryInk
                        )
                        Box(
                            modifier = Modifier
                                .size(20.dp)
                                .clip(RoundedCornerShape(6.dp))
                                .background(if (cloneGuideExpanded) IosBlue.copy(alpha = 0.14f) else cardBg)
                                .border(1.dp, borderCol, RoundedCornerShape(6.dp))
                                .testTag("vieneu_clone_guide_toggle_arrow"),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.KeyboardArrowDown,
                                contentDescription = if (cloneGuideExpanded) "Ẩn hướng dẫn nhân bản giọng" else "Xem hướng dẫn nhân bản giọng",
                                tint = IosBlue,
                                modifier = Modifier
                                    .size(15.dp)
                                    .rotate(guideArrowRotation)
                            )
                        }
                    }

                    AnimatedVisibility(
                        visible = cloneGuideExpanded,
                        enter = expandVertically() + fadeIn(),
                        exit = shrinkVertically() + fadeOut()
                    ) {
                        Text(
                            text = "Import âm thanh mẫu (3–8 giây) để mở khóa lọc ồn AI + DSP, sau đó bấm Tạo → Nghe thử → Lưu.",
                            fontSize = 10.sp,
                            lineHeight = 14.sp,
                            color = secondaryInk,
                            modifier = Modifier.padding(top = 2.dp)
                        )
                    }
                }

                // Nút IMPORT ở trên cùng
                NeoBrutalistPressBox(
                    onClick = {
                        if (!cloneState.isCloning) {
                            if (FilePathResolver.hasAllFilesAccess(context)) {
                                cloneAudioPicker.launch(arrayOf("audio/*"))
                            } else {
                                showCloneStoragePermissionDialog = true
                            }
                        }
                    },
                    isPill = false,
                    cornerRadius = 11.dp,
                    shadowOffset = 2.dp,
                    pressDepth = 2.dp,
                    borderWidth = 1.5.dp,
                    containerColor = if (cloneState.importedUri != null) IosBlue.copy(alpha = 0.13f) else cardBg,
                    borderColor = if (cloneState.importedUri != null) IosBlue else borderCol,
                    shadowColor = shadowCol,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("vieneu_clone_import_button")
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = if (cloneState.importedUri != null) Icons.Rounded.AudioFile else Icons.Rounded.FileUpload,
                            contentDescription = "Import tệp âm thanh giọng mẫu",
                            tint = IosBlue,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(7.dp))
                        Text(
                            text = if (cloneState.importedFileName != null) {
                                "Đã chọn: ${cloneState.importedFileName}"
                            } else {
                                "Import âm thanh giọng mẫu"
                            },
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = if (cloneState.importedUri != null) IosBlue else primaryInk,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                // Ô đặt tên giọng đọc mới & ô mô tả kiểu giọng
                OutlinedTextField(
                    value = cloneState.customVoiceName,
                    onValueChange = onUpdateCloneVoiceName,
                    enabled = !cloneState.isCloning,
                    singleLine = true,
                    label = {
                        Text(
                            text = "Tên giọng đọc mới",
                            fontSize = 11.sp
                        )
                    },
                    placeholder = {
                        Text(
                            text = "VD: Giọng kể chuyện...",
                            fontSize = 11.5.sp,
                            color = secondaryInk.copy(alpha = 0.65f)
                        )
                    },
                    textStyle = MaterialTheme.typography.bodyMedium.copy(
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = primaryInk
                    ),
                    shape = RoundedCornerShape(10.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = IosBlue,
                        unfocusedBorderColor = borderCol.copy(alpha = 0.6f),
                        focusedLabelColor = IosBlue,
                        unfocusedLabelColor = secondaryInk
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("vieneu_clone_name_input")
                )

                OutlinedTextField(
                    value = cloneState.customVoiceDescription,
                    onValueChange = onUpdateCloneVoiceDescription,
                    enabled = !cloneState.isCloning,
                    singleLine = true,
                    label = {
                        Text(
                            text = "Mô tả",
                            fontSize = 11.sp
                        )
                    },
                    placeholder = {
                        Text(
                            text = "VD: Giọng trầm ấm đọc tiên hiệp, kể truyện...",
                            fontSize = 11.5.sp,
                            color = secondaryInk.copy(alpha = 0.65f)
                        )
                    },
                    textStyle = MaterialTheme.typography.bodyMedium.copy(
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        color = primaryInk
                    ),
                    shape = RoundedCornerShape(10.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = IosBlue,
                        unfocusedBorderColor = borderCol.copy(alpha = 0.6f),
                        focusedLabelColor = IosBlue,
                        unfocusedLabelColor = secondaryInk
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("vieneu_clone_description_input")
                )

                // KHỐI LỌC TẠP ÂM GIỌNG MẪU: CHỈ SÁNG KHI ĐÃ IMPORT ÂM THANH
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .alpha(if (tuningUnlocked) 1f else 0.38f)
                        .clip(RoundedCornerShape(11.dp))
                        .background(cardBg)
                        .border(
                            width = 1.2.dp,
                            color = if (tuningUnlocked) IosBlue.copy(alpha = 0.6f) else borderCol.copy(alpha = 0.45f),
                            shape = RoundedCornerShape(11.dp)
                        )
                        .padding(8.dp)
                        .testTag("vieneu_clone_tuning_box"),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(9.dp))
                            .background(itemBg)
                            .border(1.dp, borderCol.copy(alpha = 0.45f), RoundedCornerShape(9.dp))
                            .clickable(enabled = tuningUnlocked) {
                                onToggleCloneDenoise(!cloneState.cloneDenoiseEnabled)
                            }
                            .padding(horizontal = 9.dp, vertical = 6.dp)
                            .testTag("vieneu_clone_denoise_row"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "Lọc tạp âm & khử ồn giọng mẫu",
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (tuningUnlocked) primaryInk else secondaryInk,
                            modifier = Modifier
                                .weight(1f)
                                .padding(end = 8.dp)
                        )
                        LiquidDropletSwitch(
                            checked = cloneState.cloneDenoiseEnabled,
                            onCheckedChange = { if (tuningUnlocked) onToggleCloneDenoise(it) },
                            enabled = tuningUnlocked,
                            accentColor = IosGreen,
                            modifier = Modifier.testTag("vieneu_clone_denoise_switch")
                        )
                    }
                }

                if (cloneState.needsRecreateForNewSettings && !cloneState.isCloning) {
                    Text(
                        text = "Bạn vừa đổi thiết lập (${if (cloneState.cloneDenoiseEnabled) "Lọc ồn" else "Âm gốc"}). Bấm Tạo lại để áp dụng vào giọng Turbo 48 kHz!",
                        fontSize = 9.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = IosOrange,
                        lineHeight = 13.sp
                    )
                }

                if (cloneState.isCloning) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = cloneState.cloneStatusText ?: "Đang trích xuất đặc trưng giọng đọc...",
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            color = IosBlue,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        LinearProgressIndicator(
                            progress = { cloneState.cloneProgress.coerceIn(0f, 1f) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .clip(RoundedCornerShape(50)),
                            color = IosBlue,
                            trackColor = borderCol.copy(alpha = 0.2f)
                        )
                    }
                } else if (!cloneState.errorMessage.isNullOrBlank()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.ErrorOutline,
                            contentDescription = null,
                            tint = IosRed,
                            modifier = Modifier.size(15.dp)
                        )
                        Text(
                            text = cloneState.errorMessage,
                            fontSize = 10.sp,
                            color = IosRed,
                            lineHeight = 13.5.sp,
                            softWrap = true,
                            modifier = Modifier.weight(1f)
                        )
                    }
                } else if (cloneState.draftReady && !cloneState.cloneStatusText.isNullOrBlank()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.CheckCircle,
                            contentDescription = null,
                            tint = IosGreen,
                            modifier = Modifier.size(15.dp)
                        )
                        Text(
                            text = cloneState.cloneStatusText,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            color = IosGreen,
                            lineHeight = 13.5.sp,
                            softWrap = true,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                // Hàng 3 nút phía dưới: [ Tạo ]  [ Nghe thử ]  [ Lưu ]
                val canCreate = cloneState.importedUri != null && !cloneState.isCloning
                val postCreateActionsLit = cloneState.draftReady && !cloneState.isCloning

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(7.dp)
                ) {
                    CloneActionTileButton(
                        label = when {
                            cloneState.isCloning -> "Đang tạo"
                            cloneState.needsRecreateForNewSettings -> "Tạo lại"
                            else -> "Tạo"
                        },
                        icon = Icons.Rounded.AutoFixHigh,
                        contentDescription = "Tạo giọng đọc nhân bản",
                        enabled = canCreate,
                        isLit = canCreate,
                        isLoading = cloneState.isCloning,
                        activeColor = if (cloneState.needsRecreateForNewSettings) IosOrange else IosBlue,
                        inactiveBg = cardBg,
                        borderCol = borderCol,
                        shadowCol = shadowCol,
                        inactiveInk = secondaryInk,
                        onClick = onCreateClonedVoice,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("vieneu_clone_create_button")
                    )

                    CloneActionTileButton(
                        label = if (isPreviewingCloneDraft) "Dừng" else "Nghe thử",
                        icon = if (isPreviewingCloneDraft) Icons.Rounded.Stop else Icons.Rounded.PlayArrow,
                        contentDescription = if (isPreviewingCloneDraft) "Dừng nghe thử giọng vừa tạo" else "Nghe thử giọng vừa tạo",
                        enabled = postCreateActionsLit,
                        isLit = postCreateActionsLit,
                        isLoading = isPreviewingCloneDraft && isSynthesizingAi,
                        activeColor = if (isPreviewingCloneDraft) IosRed else IosBlue,
                        inactiveBg = cardBg,
                        borderCol = borderCol,
                        shadowCol = shadowCol,
                        inactiveInk = secondaryInk,
                        onClick = {
                            onPreviewCloneDraft(cloneState.cloneSteps, effectiveSpeed)
                        },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("vieneu_clone_preview_button")
                    )

                    CloneActionTileButton(
                        label = "Lưu",
                        icon = Icons.Rounded.Save,
                        contentDescription = "Lưu giọng đọc mới",
                        enabled = postCreateActionsLit,
                        isLit = postCreateActionsLit,
                        isLoading = false,
                        activeColor = IosGreen,
                        inactiveBg = cardBg,
                        borderCol = borderCol,
                        shadowCol = shadowCol,
                        inactiveInk = secondaryInk,
                        onClick = onSaveClonedVoice,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("vieneu_clone_save_button")
                    )
                }
            }
        }

        HorizontalDivider(thickness = 0.8.dp, color = borderCol.copy(alpha = 0.25f))

        // 3. Tốc độ đọc & Độ ngắt nghỉ giữa các câu (Tiêu đề bên trái — [ - ] [ số ] [ + ] bên phải)
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            LiquidDropletSlider(
                label = "Tốc độ đọc",
                value = effectiveSpeed.coerceIn(LibraryManager.MIN_ADVANCED_RATE, LibraryManager.MAX_ADVANCED_RATE),
                onValueChange = onChangeSpeechRate,
                valueRange = LibraryManager.MIN_ADVANCED_RATE..LibraryManager.MAX_ADVANCED_RATE,
                stepDelta = LibraryManager.STEP_ADVANCED_RATE,
                valueFormatter = { String.format(Locale.US, "%.2fx", it) },
                accentColor = IosBlue,
                modifier = Modifier.testTag("vieneu_speed_slider")
            )

            LiquidDropletSlider(
                label = "Độ ngắt nghỉ giữa câu",
                value = readerPrefs.sentencePauseMs.toFloat().coerceIn(
                    LibraryManager.MIN_SENTENCE_PAUSE_MS.toFloat(),
                    LibraryManager.MAX_SENTENCE_PAUSE_MS.toFloat()
                ),
                onValueChange = { onChangeSentencePauseMs(it.roundToInt()) },
                valueRange = LibraryManager.MIN_SENTENCE_PAUSE_MS.toFloat()..LibraryManager.MAX_SENTENCE_PAUSE_MS.toFloat(),
                stepDelta = LibraryManager.STEP_SENTENCE_PAUSE_MS.toFloat(),
                valueFormatter = { "${it.roundToInt()} ms" },
                accentColor = IosBlue,
                modifier = Modifier.testTag("vieneu_pause_slider")
            )
        }

        if (bottomContent != null) {
            HorizontalDivider(thickness = 0.8.dp, color = borderCol.copy(alpha = 0.25f))
            bottomContent()
        }
    }

    // Cửa sổ nổi khối 3D bo tròn: Thư viện giọng VieNeu Turbo 48 kHz
    if (showVoiceLibraryDialog) {
        VieNeuVoiceLibraryDialog(
            voices = voices,
            selectedVoiceName = activeVoiceName,
            onSelectVoice = { voiceName ->
                onSelectVoice(voiceName)
                showVoiceLibraryDialog = false
            },
            onDismiss = { showVoiceLibraryDialog = false },
            activePreviewTag = activePreviewTag,
            isSynthesizingAi = isSynthesizingAi,
            onPreviewVoice = if (isReady) { voice ->
                val tag = "library_preview_${voice.name}"
                if (onPreviewLibraryVoice != null) {
                    onPreviewLibraryVoice(voice.name, readerPrefs.vieNeuSteps, effectiveSpeed, tag)
                } else {
                    onPreviewVoice(voice.name, readerPrefs.vieNeuSteps, effectiveSpeed)
                }
            } else null,
            onDeleteCustomVoice = onDeleteCustomVoice
        )
    }
}

@Composable
private fun CloneActionTileButton(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    contentDescription: String,
    enabled: Boolean,
    isLit: Boolean,
    isLoading: Boolean,
    activeColor: Color,
    inactiveBg: Color,
    borderCol: Color,
    shadowCol: Color,
    inactiveInk: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    if (isLit || isLoading) {
        NeoBrutalistPressBox(
            onClick = { if (enabled) onClick() },
            isPill = false,
            cornerRadius = 7.dp,
            shadowOffset = 1.5.dp,
            pressDepth = 1.2.dp,
            borderWidth = 1.3.dp,
            containerColor = activeColor,
            borderColor = borderCol,
            shadowColor = shadowCol,
            modifier = modifier.height(33.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 6.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (isLoading) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(13.dp),
                        strokeWidth = 1.8.dp,
                        color = Color.White
                    )
                } else {
                    Icon(
                        imageVector = icon,
                        contentDescription = contentDescription,
                        tint = Color.White,
                        modifier = Modifier.size(14.dp)
                    )
                }
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                    text = label,
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = Color.White,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    } else {
        Box(
            modifier = modifier
                .height(33.dp)
                .alpha(0.45f)
                .clip(RoundedCornerShape(7.dp))
                .background(inactiveBg)
                .border(1.2.dp, borderCol.copy(alpha = 0.5f), RoundedCornerShape(7.dp))
                .padding(horizontal = 6.dp, vertical = 4.dp),
            contentAlignment = Alignment.Center
        ) {
            Row(
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = contentDescription,
                    tint = inactiveInk,
                    modifier = Modifier.size(14.dp)
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                    text = label,
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.Bold,
                    color = inactiveInk,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}
