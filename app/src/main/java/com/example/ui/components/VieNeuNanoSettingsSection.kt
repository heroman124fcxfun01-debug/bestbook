package com.example.ui.components

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.material.icons.rounded.AudioFile
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.FileUpload
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Tune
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.audio.vieneu.VieNeuModelDownloadState
import com.example.audio.vieneu.VieNeuNanoModelManager
import com.example.audio.vieneu.VieNeuTurboModelManager
import com.example.audio.vieneu.VieNeuVoiceMeta
import com.example.data.LibraryManager
import com.example.data.ReaderPreferences
import com.example.data.TtsEngineType
import com.example.ui.VieNeuCloneUiState
import com.example.ui.theme.IosBlue
import com.example.ui.theme.IosGreen
import com.example.ui.theme.IosOrange
import com.example.ui.theme.IosRed
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Bộ chọn chuyển đổi giữa TTS Hệ thống và VieNeu-TTS v3 Nano (ONNX AI 24 kHz).
 */
@Composable
fun TtsEngineModeSelector(
    selectedEngine: TtsEngineType,
    onSelectEngine: (TtsEngineType) -> Unit,
    modifier: Modifier = Modifier
) {
    val cardBg = neoSecondaryPaperColor()
    val itemBg = neoPaperSurfaceColor()
    val borderCol = neoInkBorderColor()
    val shadowCol = neoHardShadowColor()
    val primaryInk = MaterialTheme.colorScheme.onSurface
    val secondaryInk = MaterialTheme.colorScheme.onSurfaceVariant

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(end = 3.dp, bottom = 3.dp)
            .neoHardOffsetShadow(cornerRadius = 15.dp, offsetX = 3.dp, offsetY = 3.dp, shadowColor = shadowCol)
            .clip(RoundedCornerShape(15.dp))
            .background(cardBg)
            .border(1.5.dp, borderCol, RoundedCornerShape(15.dp))
            .padding(12.dp)
            .testTag("tts_engine_selector_card"),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            text = "Bộ máy đọc sách (TTS Engine)",
            fontSize = 12.sp,
            fontWeight = FontWeight.ExtraBold,
            color = primaryInk
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            TtsEngineType.entries.forEach { engine ->
                val selected = selectedEngine == engine
                val icon = when (engine) {
                    TtsEngineType.SYSTEM_TTS -> Icons.Rounded.RecordVoiceOver
                    TtsEngineType.VIENEU_NANO -> Icons.Rounded.AutoAwesome
                    TtsEngineType.VIENEU_TURBO -> Icons.Rounded.GraphicEq
                }
                val shortTitle = when (engine) {
                    TtsEngineType.SYSTEM_TTS -> "Hệ thống"
                    TtsEngineType.VIENEU_NANO -> "v3 Nano"
                    TtsEngineType.VIENEU_TURBO -> "v3 Turbo"
                }
                val subLabel = when (engine) {
                    TtsEngineType.SYSTEM_TTS -> "Có sẵn"
                    TtsEngineType.VIENEU_NANO -> "AI 24 kHz"
                    TtsEngineType.VIENEU_TURBO -> "AI 48 kHz"
                }
                NeoBrutalistPressBox(
                    onClick = { onSelectEngine(engine) },
                    isPill = false,
                    cornerRadius = 12.dp,
                    shadowOffset = 2.dp,
                    pressDepth = 2.dp,
                    borderWidth = 1.5.dp,
                    containerColor = if (selected) IosBlue else itemBg,
                    borderColor = borderCol,
                    shadowColor = shadowCol,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("tts_engine_option_${engine.storageKey}")
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 6.dp, vertical = 9.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Icon(
                            imageVector = icon,
                            contentDescription = engine.label,
                            tint = if (selected) Color.White else IosBlue,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = shortTitle,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = if (selected) Color.White else primaryInk,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = subLabel,
                            fontSize = 9.sp,
                            color = if (selected) Color.White.copy(alpha = 0.88f) else secondaryInk,
                            maxLines = 1
                        )
                    }
                }
            }
        }
    }
}

/**
 * Khối cài đặt cho VieNeu-TTS v3 Nano:
 * - Khi [showVoiceCloning] = `true` (trong tab **Studio**):
 *   + Quản lý tải/xóa (2 chạm) 4 tệp mô hình ONNX
 *   + Thư viện giọng VieNeu nổi khối 3D (có Tìm kiếm + Lọc + Nghe thử + Xóa 2 chạm)
 *   + Nhân bản giọng đọc mới (Import -> mở khóa sáng Bước 8/12/16 & Lọc ồn AI+DSP -> Tạo -> Nghe thử -> Lưu -> tự khóa tối lại)
 *   + Độ thanh thoát (CFG), Tốc độ đọc, Ngắt nghỉ giữa câu
 * - Khi [showVoiceCloning] = `false` (trong **Cài đặt nghe sách**):
 *   + Bỏ hoàn toàn phần Import / Nhân bản giọng & phần quản lý bước/lọc ồn
 *   + Chỉ giữ gọn: Chọn giọng (Thư viện nổi khối 3D có Tìm kiếm & Lọc), Độ thanh thoát, Tốc độ đọc, Độ ngắt nghỉ.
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
    onSelectCloneSteps: (Int) -> Unit = {},
    onToggleCloneDenoise: (Boolean) -> Unit = {},
    onCreateClonedVoice: () -> Unit = {},
    onSaveClonedVoice: () -> Unit = {},
    onSelectSteps: (Int) -> Unit = {},
    onSelectCfg: (Float) -> Unit = {},
    onToggleClarityBoost: (Boolean) -> Unit = {},
    onChangeSpeechRate: (Float) -> Unit,
    onChangeSentencePauseMs: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val cardBg = neoSecondaryPaperColor()
    val itemBg = neoPaperSurfaceColor()
    val borderCol = neoInkBorderColor()
    val shadowCol = neoHardShadowColor()
    val primaryInk = MaterialTheme.colorScheme.onSurface
    val secondaryInk = MaterialTheme.colorScheme.onSurfaceVariant

    var showVoiceLibraryDialog by remember { mutableStateOf(false) }
    val isTurbo = readerPrefs.ttsEngineType == TtsEngineType.VIENEU_TURBO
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

    // Zero-permission SAF audio document picker (WAV, MP3, M4A, OGG, AAC, FLAC)
    val cloneAudioPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
        onResult = { uri ->
            if (uri != null) {
                onImportCloneAudio(uri)
            }
        }
    )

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
                    imageVector = if (isTurbo) Icons.Rounded.GraphicEq else Icons.Rounded.AutoAwesome,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(15.dp)
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = if (isTurbo) {
                        "VieNeu-TTS v3 Turbo (AI 48 kHz)"
                    } else {
                        "VieNeu-TTS v3 Nano (AI Offline)"
                    },
                    fontSize = 13.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = primaryInk
                )
                Text(
                    text = when {
                        isTurbo && showVoiceCloning -> "MOSS Codec 48 kHz • ONNX CPU • Nhân bản giọng 3–8 giây"
                        isTurbo -> "Chọn giọng đọc 48 kHz, tốc độ & ngắt nghỉ"
                        showVoiceCloning -> "48M tham số • ONNX CPU 24 kHz • Hỗ trợ nhân bản giọng"
                        else -> "Chọn giọng đọc, độ thanh thoát, tốc độ & ngắt nghỉ"
                    },
                    fontSize = 10.sp,
                    color = secondaryInk
                )
            }
        }

        // 1. Khối trạng thái & tải 4 tệp mô hình ONNX
        // Trong Studio luôn hiện để quản lý/xóa; trong Cài đặt nghe sách chỉ hiện khi chưa tải xong.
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
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.CheckCircle,
                                    contentDescription = "Mô hình sẵn sàng",
                                    tint = IosGreen,
                                    modifier = Modifier.size(18.dp)
                                )
                                Column {
                                    Text(
                                        text = if (isTurbo) {
                                            "Sẵn sàng đọc Offline 48 kHz (Turbo ONNX + MOSS Codec)"
                                        } else {
                                            "Sẵn sàng đọc Offline (ONNX + cấu hình chuẩn)"
                                        },
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = primaryInk
                                    )
                                    Text(
                                        text = "Dung lượng lưu máy: ${VieNeuNanoModelManager.formatBytes(modelState.totalSizeBytes)}",
                                        fontSize = 10.sp,
                                        color = secondaryInk
                                    )
                                }
                            }

                            TwoTapDeletePillButton(
                                label = "Xóa",
                                armedLabel = "Bấm lại xóa",
                                contentDescription = "Xóa mô hình VieNeu",
                                onConfirmedDelete = onDeleteModels,
                                shadowColor = shadowCol,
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
                                    "${VieNeuNanoModelManager.formatBytes(modelState.fileBytesDownloaded)} / ${VieNeuNanoModelManager.formatBytes(modelState.fileTotalBytes)} • $pct%"
                                } else {
                                    "${VieNeuNanoModelManager.formatBytes(modelState.fileBytesDownloaded)} • $pct%"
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
                        Text(
                            text = if (modelState.downloadedCount > 0) {
                                "Đã tải ${modelState.downloadedCount}/${modelState.totalCount} tệp mô hình. Tải tiếp để đọc sách 100% ngoại tuyến."
                            } else if (isTurbo) {
                                "Cần tải 1 lần ${VieNeuTurboModelManager.CORE_ARTIFACTS.size} tệp trọng số ONNX (${VieNeuTurboModelManager.HF_TURBO_REPO_ID} & ${VieNeuTurboModelManager.HF_CODEC_REPO_ID}) để đọc sách chuẩn 48 kHz ngoại tuyến."
                            } else {
                                "Cần tải 1 lần 4 tệp trọng số ONNX kèm config.json & constants.npz từ HuggingFace (${VieNeuNanoModelManager.HF_REPO_ID}) để đọc sách chuẩn nét không cần mạng."
                            },
                            fontSize = 10.5.sp,
                            lineHeight = 14.sp,
                            color = secondaryInk
                        )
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
                                .testTag("vieneu_download_models_button")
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
                                    text = when {
                                        isTurbo && modelState.downloadedCount > 0 -> "Tải tiếp mô hình VieNeu v3 Turbo"
                                        isTurbo -> "Tải mô hình VieNeu v3 Turbo"
                                        modelState.downloadedCount > 0 -> "Tải tiếp mô hình VieNeu v3 Nano"
                                        else -> "Tải mô hình VieNeu v3 Nano"
                                    },
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = Color.White
                                )
                            }
                        }
                    }
                }
            }
        }

        // 2. Chọn giọng đọc (mở Thư viện giọng VieNeu nổi khối 3D có Tìm kiếm & Lọc) + Nghe thử
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (isTurbo) "Thư viện giọng VieNeu Turbo (48 kHz)" else "Thư viện giọng VieNeu",
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.Bold,
                    color = primaryInk
                )
                Text(
                    text = "${voices.size} giọng • Bấm để tìm & lọc",
                    fontSize = 9.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = IosBlue
                )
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
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Text(
                                    text = activeVoiceName,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = primaryInk,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f, fill = false)
                                )
                                if (selectedVoiceMeta?.isCustom == true) {
                                    Text(
                                        text = "Tự tạo",
                                        fontSize = 9.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = Color.White,
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(6.dp))
                                            .background(IosGreen)
                                            .padding(horizontal = 5.dp, vertical = 1.dp)
                                    )
                                }
                                if (selectedVoiceMeta?.preferredSteps != null) {
                                    Text(
                                        text = "${selectedVoiceMeta.preferredSteps}b",
                                        fontSize = 9.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = primaryInk,
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(6.dp))
                                            .background(borderCol.copy(alpha = 0.12f))
                                            .padding(horizontal = 5.dp, vertical = 1.dp)
                                    )
                                }
                            }
                            Text(
                                text = selectedVoiceMeta?.description ?: "Giọng tiếng Việt tự nhiên",
                                fontSize = 10.sp,
                                color = secondaryInk,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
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
                        val effectiveSteps = selectedVoiceMeta?.preferredSteps ?: readerPrefs.vieNeuSteps
                        onPreviewVoice(
                            activeVoiceName,
                            effectiveSteps,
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

        // 2.5 KHỐI NHÂN BẢN GIỌNG ĐỌC MỚI — CHỈ HIỂN THỊ TRONG STUDIO (bỏ khỏi Cài đặt nghe sách!)
        if (showVoiceCloning) {
            val tuningUnlocked = cloneState.isTuningUnlocked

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
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = "Nhân bản giọng đọc mới (Voice Clone)",
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = primaryInk
                    )
                    Text(
                        text = if (isTurbo) {
                            "Import âm thanh mẫu (3–8s) để mở khóa lọc ồn AI + DSP, sau đó bấm Tạo → Nghe thử → Lưu."
                        } else {
                            "Import âm thanh mẫu (5–30s) để mở khóa chọn bước (8/12/16) & lọc ồn, sau đó bấm Tạo → Nghe thử → Lưu."
                        },
                        fontSize = 10.sp,
                        lineHeight = 13.5.sp,
                        color = secondaryInk
                    )
                }

                // Nút IMPORT ở trên cùng
                NeoBrutalistPressBox(
                    onClick = {
                        if (!cloneState.isCloning) {
                            cloneAudioPicker.launch(arrayOf("audio/*"))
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

                // Ô đặt tên giọng đọc mới (hiện ngay khi đã import tệp âm thanh)
                if (cloneState.importedUri != null) {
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
                }

                // KHỐI TINH CHỈNH TẠO GIỌNG: CHỈ SÁNG KHI ĐÃ IMPORT ÂM THANH — TỐI LẠI SAU KHI LƯU!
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
                        .padding(9.dp)
                        .testTag("vieneu_clone_tuning_box"),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (!isTurbo) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Icon(
                                    imageVector = if (tuningUnlocked) Icons.Rounded.GraphicEq else Icons.Rounded.Lock,
                                    contentDescription = null,
                                    tint = if (tuningUnlocked) IosBlue else secondaryInk,
                                    modifier = Modifier.size(14.dp)
                                )
                                Text(
                                    text = "Chất lượng tạo giọng (Bước 8 / 12 / 16)",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = if (tuningUnlocked) primaryInk else secondaryInk
                                )
                            }
                            Text(
                                text = if (tuningUnlocked) "${cloneState.cloneSteps} bước" else "Chờ import",
                                fontSize = 10.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = if (tuningUnlocked) IosBlue else secondaryInk
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            val stepOptions = listOf(
                                Triple(8, "Nhanh", "1 đoạn · nhẹ"),
                                Triple(12, "Mượt", "2 đoạn · cân bằng"),
                                Triple(16, "Chi tiết", "3 đoạn · nét nhất")
                            )
                            stepOptions.forEach { (stepVal, title, sub) ->
                                val selected = cloneState.cloneSteps == stepVal
                                if (tuningUnlocked) {
                                    NeoBrutalistPressBox(
                                        onClick = { onSelectCloneSteps(stepVal) },
                                        isPill = false,
                                        cornerRadius = 10.dp,
                                        shadowOffset = 2.dp,
                                        pressDepth = 1.dp,
                                        borderWidth = 1.2.dp,
                                        containerColor = if (selected) IosBlue else itemBg,
                                        borderColor = borderCol,
                                        shadowColor = shadowCol,
                                        modifier = Modifier
                                            .weight(1f)
                                            .testTag("vieneu_clone_steps_$stepVal")
                                    ) {
                                        Column(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(vertical = 6.dp, horizontal = 3.dp),
                                            horizontalAlignment = Alignment.CenterHorizontally
                                        ) {
                                            Text(
                                                text = "$stepVal bước",
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.ExtraBold,
                                                color = if (selected) Color.White else primaryInk
                                            )
                                            Text(
                                                text = title,
                                                fontSize = 9.5.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = if (selected) Color.White.copy(alpha = 0.92f) else IosBlue,
                                                maxLines = 1
                                            )
                                            Text(
                                                text = sub,
                                                fontSize = 8.5.sp,
                                                color = if (selected) Color.White.copy(alpha = 0.80f) else secondaryInk,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                } else {
                                    // Khóa tối khi chưa import hoặc sau khi Lưu xong
                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(itemBg)
                                            .border(1.dp, borderCol.copy(alpha = 0.45f), RoundedCornerShape(10.dp))
                                            .padding(vertical = 6.dp, horizontal = 3.dp)
                                            .testTag("vieneu_clone_steps_$stepVal"),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                            Text(
                                                text = "$stepVal bước",
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = secondaryInk
                                            )
                                            Text(
                                                text = title,
                                                fontSize = 9.sp,
                                                color = secondaryInk,
                                                maxLines = 1
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // Công tắc Lọc tạp âm & khử ồn giọng mẫu (AI Denoiser + STFT Wiener DSP + HPF 90 Hz)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(itemBg)
                            .border(1.dp, borderCol.copy(alpha = 0.45f), RoundedCornerShape(10.dp))
                            .clickable(enabled = tuningUnlocked) {
                                onToggleCloneDenoise(!cloneState.cloneDenoiseEnabled)
                            }
                            .padding(horizontal = 9.dp, vertical = 6.dp)
                            .testTag("vieneu_clone_denoise_row"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                            Text(
                                text = "Lọc tạp âm & khử ồn giọng mẫu",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (tuningUnlocked) primaryInk else secondaryInk
                            )
                            Text(
                                text = when {
                                    !tuningUnlocked -> "Sẽ sáng lên sau khi Import tệp giọng mẫu"
                                    cloneState.cloneDenoiseEnabled -> "Đang bật: AI Denoiser + Wiener DSP + Cắt ù 90 Hz"
                                    else -> "Đang tắt: Giữ nguyên tệp âm thanh gốc"
                                },
                                fontSize = 9.5.sp,
                                color = if (tuningUnlocked && cloneState.cloneDenoiseEnabled) IosGreen else secondaryInk,
                                lineHeight = 13.sp
                            )
                        }
                        Switch(
                            checked = cloneState.cloneDenoiseEnabled,
                            onCheckedChange = { if (tuningUnlocked) onToggleCloneDenoise(it) },
                            enabled = tuningUnlocked,
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = Color.White,
                                checkedTrackColor = IosGreen,
                                disabledCheckedThumbColor = Color.White,
                                disabledCheckedTrackColor = secondaryInk.copy(alpha = 0.45f)
                            ),
                            modifier = Modifier.testTag("vieneu_clone_denoise_switch")
                        )
                    }
                }

                // Cảnh báo nhẹ nếu người dùng đổi bước/lọc ồn sau khi đã Tạo xong
                if (cloneState.needsRecreateForNewSettings && !cloneState.isCloning) {
                    Text(
                        text = if (isTurbo) {
                            "Bạn vừa đổi thiết lập (${if (cloneState.cloneDenoiseEnabled) "Lọc ồn" else "Âm gốc"}). Bấm Tạo lại để áp dụng vào giọng Turbo 48 kHz!"
                        } else {
                            "Bạn vừa đổi thiết lập (${cloneState.cloneSteps} bước • ${if (cloneState.cloneDenoiseEnabled) "Lọc ồn" else "Âm gốc"}). Bấm Tạo lại để áp dụng hoàn toàn vào đặc trưng giọng!"
                        },
                        fontSize = 9.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = IosOrange,
                        lineHeight = 13.sp
                    )
                }

                // Thanh tiến trình khi đang Tạo giọng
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
                            lineHeight = 13.5.sp
                        )
                    }
                } else if (cloneState.draftReady && !cloneState.cloneStatusText.isNullOrBlank()) {
                    Row(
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
                            lineHeight = 13.5.sp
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
                    // 1. Nút TẠO / TẠO LẠI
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

                    // 2. Nút NGHE THỬ (dùng đúng số bước 8/12/16 đang chọn!)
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

                    // 3. Nút LƯU (lưu giọng & khóa tối lại phần chỉnh bước/lọc ồn!)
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

        if (!isTurbo) {
            HorizontalDivider(thickness = 0.8.dp, color = borderCol.copy(alpha = 0.25f))

            // 3. Độ thanh thoát giọng đọc (CFG — chỉ áp dụng cho Flow-Matching của v3 Nano)
            Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Tune,
                            contentDescription = null,
                            tint = IosBlue,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = "Độ thanh thoát (CFG)",
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = primaryInk
                        )
                    }
                    Text(
                        text = String.format(Locale.US, "%.1f", readerPrefs.vieNeuCfg),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = IosBlue
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    val cfgOptions = listOf(
                        2.0f to "Mềm mại",
                        2.5f to "Thanh thoát",
                        3.0f to "Rõ nét"
                    )
                    cfgOptions.forEach { (cfgVal, label) ->
                        val selected = abs(readerPrefs.vieNeuCfg - cfgVal) < 0.15f
                        NeoBrutalistPressBox(
                            onClick = { onSelectCfg(cfgVal) },
                            isPill = false,
                            cornerRadius = 10.dp,
                            shadowOffset = 2.dp,
                            pressDepth = 1.dp,
                            borderWidth = 1.2.dp,
                            containerColor = if (selected) IosBlue else itemBg,
                            borderColor = borderCol,
                            shadowColor = shadowCol,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("vieneu_cfg_${(cfgVal * 10).roundToInt()}")
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 6.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Text(
                                    text = String.format(Locale.US, "%.1f", cfgVal),
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = if (selected) Color.White else primaryInk
                                )
                                Text(
                                    text = label,
                                    fontSize = 9.sp,
                                    color = if (selected) Color.White.copy(alpha = 0.88f) else secondaryInk,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }
            }
        }

        HorizontalDivider(thickness = 0.8.dp, color = borderCol.copy(alpha = 0.25f))

        // 4. Tốc độ đọc & Độ ngắt nghỉ giữa các câu
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("Tốc độ đọc", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = primaryInk)
                Text(
                    text = String.format(Locale.US, "%.2fx", effectiveSpeed),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = IosBlue
                )
            }
            Slider(
                value = effectiveSpeed.coerceIn(LibraryManager.MIN_ADVANCED_RATE, LibraryManager.MAX_ADVANCED_RATE),
                onValueChange = onChangeSpeechRate,
                valueRange = LibraryManager.MIN_ADVANCED_RATE..LibraryManager.MAX_ADVANCED_RATE,
                colors = SliderDefaults.colors(
                    thumbColor = IosBlue,
                    activeTrackColor = IosBlue,
                    inactiveTrackColor = borderCol.copy(alpha = 0.25f)
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(26.dp)
                    .testTag("vieneu_speed_slider")
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("Độ ngắt nghỉ giữa câu", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = primaryInk)
                Text(
                    text = "${readerPrefs.sentencePauseMs} ms",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = IosBlue
                )
            }
            Slider(
                value = readerPrefs.sentencePauseMs.toFloat().coerceIn(
                    LibraryManager.MIN_SENTENCE_PAUSE_MS.toFloat(),
                    LibraryManager.MAX_SENTENCE_PAUSE_MS.toFloat()
                ),
                onValueChange = { onChangeSentencePauseMs(it.roundToInt()) },
                valueRange = LibraryManager.MIN_SENTENCE_PAUSE_MS.toFloat()..LibraryManager.MAX_SENTENCE_PAUSE_MS.toFloat(),
                colors = SliderDefaults.colors(
                    thumbColor = IosBlue,
                    activeTrackColor = IosBlue,
                    inactiveTrackColor = borderCol.copy(alpha = 0.25f)
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(26.dp)
                    .testTag("vieneu_pause_slider")
            )
        }
    }

    // Cửa sổ nổi khối 3D bo tròn: Thư viện giọng VieNeu (có tìm kiếm + lọc + nghe thử + xóa 2 lần chạm)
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
                val stepsForVoice = voice.preferredSteps ?: readerPrefs.vieNeuSteps
                val tag = "library_preview_${voice.name}"
                if (onPreviewLibraryVoice != null) {
                    onPreviewLibraryVoice(voice.name, stepsForVoice, effectiveSpeed, tag)
                } else {
                    onPreviewVoice(voice.name, stepsForVoice, effectiveSpeed)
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
            cornerRadius = 10.dp,
            shadowOffset = 2.dp,
            pressDepth = 2.dp,
            borderWidth = 1.5.dp,
            containerColor = activeColor,
            borderColor = borderCol,
            shadowColor = shadowCol,
            modifier = modifier
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 8.dp, horizontal = 4.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                if (isLoading) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(17.dp),
                        strokeWidth = 2.dp,
                        color = Color.White
                    )
                } else {
                    Icon(
                        imageVector = icon,
                        contentDescription = contentDescription,
                        tint = Color.White,
                        modifier = Modifier.size(18.dp)
                    )
                }
                Text(
                    text = label,
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    } else {
        // Trạng thái mờ / tắt (chưa sáng)
        Box(
            modifier = modifier
                .alpha(0.42f)
                .clip(RoundedCornerShape(10.dp))
                .background(inactiveBg)
                .border(1.2.dp, borderCol.copy(alpha = 0.5f), RoundedCornerShape(10.dp))
                .padding(vertical = 8.dp, horizontal = 4.dp),
            contentAlignment = Alignment.Center
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = contentDescription,
                    tint = inactiveInk,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = label,
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.Bold,
                    color = inactiveInk,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}
