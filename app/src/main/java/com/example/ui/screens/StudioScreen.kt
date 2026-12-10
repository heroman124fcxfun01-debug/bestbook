package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material.icons.rounded.ArrowDropUp
import androidx.compose.material.icons.rounded.AudioFile
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.LocalCafe
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PriorityHigh
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material.icons.rounded.VolumeOff
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import com.example.ui.components.LiquidDropletSelectionContainer
import com.example.ui.components.LiquidDropletSlider
import com.example.ui.components.LiquidDropletSwitch
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import android.net.Uri
import com.example.audio.AmbientSoundTrack
import com.example.audio.vieneu.VieNeuModelDownloadState
import com.example.audio.vieneu.VieNeuTurboVoiceRepository
import com.example.audio.vieneu.VieNeuVoiceMeta
import com.example.data.CustomAmbientTrack
import com.example.data.LibraryManager
import com.example.data.ReaderPreferences
import com.example.data.ReaderVoiceProfile
import com.example.data.TtsEngineType
import com.example.service.BookAudioPlaybackService
import com.example.service.BookAudioPlaybackState
import com.example.ui.VieNeuCloneUiState
import com.example.ui.components.AdvancedCustomVoiceSettingsSection
import com.example.ui.components.DeviceOfflineVoicesSection
import com.example.ui.components.Ios3DCircleIconButton
import com.example.ui.components.IosFloatingDialog
import com.example.ui.components.IosPrimaryButton
import com.example.ui.components.Neo3DDropdownMenu
import com.example.ui.components.NeoBrutalistPressBox
import com.example.ui.components.TtsEngineModeSelector
import com.example.ui.components.VieNeuNanoSettingsSection
import com.example.ui.components.neoHardOffsetShadow
import com.example.ui.components.neoHardShadowColor
import com.example.ui.components.neoInkBorderColor
import com.example.ui.components.neoPaperSurfaceColor
import com.example.ui.components.neoSecondaryPaperColor
import com.example.ui.theme.IosBlue
import com.example.ui.theme.IosOrange
import com.example.ui.theme.IosRed
import com.example.ui.theme.NeoInkLight
import kotlin.math.roundToInt

/**
 * Tab 3: Studio — Không gian cài đặt âm thanh & giọng đọc Hệ thống Offline chuẩn Swiss Neo-Brutalist 3D:
 * 1. Cài đặt Giọng Hệ thống (Giọng dẫn truyện + Nghe thử bật/tắt, Tùy chỉnh nâng cao, Giọng gốc Offline).
 * 2. Âm thanh nền mặc định & âm lượng.
 */
@Composable
fun StudioScreen(
    readerPrefs: ReaderPreferences,
    audioPlaybackState: BookAudioPlaybackState,
    onSelectNarratorVoice: (ReaderVoiceProfile) -> Unit,
    onSelectSystemVoice: (String?) -> Unit,
    onToggleAdvancedCustom: (Boolean) -> Unit,
    onAdvancedPitchChanged: (Float) -> Unit,
    onAdvancedRateChanged: (Float) -> Unit,
    onSentencePauseChanged: (Int) -> Unit,
    onResetAdvancedDefaults: () -> Unit,
    onSelectAmbientSound: (AmbientSoundTrack) -> Unit,
    customAmbientTracks: List<CustomAmbientTrack> = emptyList(),
    isImportingAmbient: Boolean = false,
    onImportCustomAmbientClick: () -> Unit = {},
    onSelectCustomAmbient: (String) -> Unit = {},
    onDeleteCustomAmbient: (String) -> Unit = {},
    onChangeAmbientVolume: (Float) -> Unit,
    onToggleAutoPlayAmbient: (Boolean) -> Unit,
    vieNeuModelState: VieNeuModelDownloadState = VieNeuModelDownloadState.NotDownloaded(),
    vieNeuVoices: List<VieNeuVoiceMeta> = emptyList(),
    vieNeuCloneState: VieNeuCloneUiState = VieNeuCloneUiState(),
    onSelectTtsEngine: (TtsEngineType) -> Unit = {},
    onSelectVieNeuVoice: (String) -> Unit = {},
    onDeleteCustomVieNeuVoice: (String) -> Unit = {},
    onSelectVieNeuSteps: (Int) -> Unit = {},
    onSelectVieNeuCfg: (Float) -> Unit = {},
    onToggleVieNeuClarityBoost: (Boolean) -> Unit = {},
    onDownloadVieNeuModels: () -> Unit = {},
    onCancelVieNeuDownload: () -> Unit = {},
    onDeleteVieNeuModels: () -> Unit = {},
    onImportVieNeuCloneAudio: (Uri) -> Unit = {},
    onUpdateVieNeuCloneVoiceName: (String) -> Unit = {},
    onUpdateVieNeuCloneVoiceDescription: (String) -> Unit = {},
    onSelectVieNeuCloneSteps: (Int) -> Unit = {},
    onToggleVieNeuCloneDenoise: (Boolean) -> Unit = {},
    onCreateClonedVieNeuVoice: () -> Unit = {},
    onSaveClonedVieNeuVoice: () -> Unit = {}
) {
    val context = LocalContext.current
    var previewingAmbientKey by remember { mutableStateOf<String?>(null) }
    var showStudioInfoDialog by remember { mutableStateOf(false) }

    DisposableEffect(Unit) {
        onDispose {
            BookAudioPlaybackService.setAmbientPreview(context, false)
        }
    }

    // Khóa chặt Engine: CHỈ nạp danh sách giọng Android Offline khi đang chọn TTS Hệ thống
    LaunchedEffect(readerPrefs.ttsEngineType) {
        if (!readerPrefs.ttsEngineType.isVieNeu) {
            BookAudioPlaybackService.refreshDeviceVoices(context)
        }
    }

    val paperBg = neoPaperSurfaceColor()
    val trayBg = neoSecondaryPaperColor()
    val borderCol = neoInkBorderColor()
    val shadowCol = neoHardShadowColor()
    val primaryInk = MaterialTheme.colorScheme.onSurface
    val secondaryInk = MaterialTheme.colorScheme.onSurfaceVariant

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .testTag("studio_screen"),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 600.dp)
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 104.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Header
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = "Studio",
                    fontSize = 22.sp,
                    lineHeight = 26.sp,
                    letterSpacing = (-0.4).sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = MaterialTheme.colorScheme.onBackground,
                    maxLines = 1,
                    softWrap = false,
                    modifier = Modifier.testTag("studio_header_title")
                )
                Spacer(modifier = Modifier.width(6.dp))
                Ios3DCircleIconButton(
                    onClick = { showStudioInfoDialog = true },
                    size = 28.dp,
                    highlighted = showStudioInfoDialog,
                    highlightBg = IosOrange,
                    modifier = Modifier.testTag("studio_info_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.PriorityHigh,
                        contentDescription = "Thông tin Studio âm thanh",
                        tint = if (showStudioInfoDialog) NeoInkLight else MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.size(15.dp)
                    )
                }
            }

            if (showStudioInfoDialog) {
                IosFloatingDialog(onDismissRequest = { showStudioInfoDialog = false }) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = "Studio Âm thanh",
                            fontSize = 16.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "Cài đặt giọng đọc AI VieNeu V3 Turbo (MOSS Codec 48 kHz, nhân bản giọng 3–8 giây), TTS Hệ thống offline và âm thanh nền đọc sách.",
                            fontSize = 12.5.sp,
                            lineHeight = 18.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        IosPrimaryButton(
                            text = "Đã hiểu",
                            onClick = { showStudioInfoDialog = false },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }

            // =================================================================
            // 0. CHỌN BỘ MÁY ĐỌC SÁCH (TTS HỆ THỐNG / VIENEU V3 NANO / TURBO)
            // =================================================================
            TtsEngineModeSelector(
                selectedEngine = readerPrefs.ttsEngineType,
                onSelectEngine = onSelectTtsEngine
            )

            if (readerPrefs.ttsEngineType.isVieNeu) {
                VieNeuNanoSettingsSection(
                    readerPrefs = readerPrefs,
                    modelState = vieNeuModelState,
                    voices = vieNeuVoices,
                    cloneState = vieNeuCloneState,
                    activePreviewTag = audioPlaybackState.activePreviewTag,
                    isSynthesizingAi = audioPlaybackState.isSynthesizingAi,
                    previewTag = "studio_vieneu_preview",
                    showVoiceCloning = true,
                    onDownloadModels = onDownloadVieNeuModels,
                    onCancelDownload = onCancelVieNeuDownload,
                    onDeleteModels = onDeleteVieNeuModels,
                    onSelectVoice = onSelectVieNeuVoice,
                    onDeleteCustomVoice = onDeleteCustomVieNeuVoice,
                    onPreviewVoice = { voiceName, steps, speed ->
                        BookAudioPlaybackService.previewVieNeuVoice(
                            context = context,
                            voiceName = voiceName,
                            steps = steps,
                            speed = speed,
                            previewTag = "studio_vieneu_preview"
                        )
                    },
                    onPreviewLibraryVoice = { voiceName, steps, speed, tag ->
                        BookAudioPlaybackService.previewVieNeuVoice(
                            context = context,
                            voiceName = voiceName,
                            steps = steps,
                            speed = speed,
                            previewTag = tag
                        )
                    },
                    onPreviewCloneDraft = { steps, speed ->
                        BookAudioPlaybackService.previewVieNeuVoice(
                            context = context,
                            voiceName = VieNeuTurboVoiceRepository.DRAFT_VOICE_KEY,
                            steps = steps,
                            speed = speed,
                            previewTag = "studio_vieneu_preview_clone_draft"
                        )
                    },
                    onImportCloneAudio = onImportVieNeuCloneAudio,
                    onUpdateCloneVoiceName = onUpdateVieNeuCloneVoiceName,
                    onUpdateCloneVoiceDescription = onUpdateVieNeuCloneVoiceDescription,
                    onSelectCloneSteps = onSelectVieNeuCloneSteps,
                    onToggleCloneDenoise = onToggleVieNeuCloneDenoise,
                    onCreateClonedVoice = onCreateClonedVieNeuVoice,
                    onSaveClonedVoice = onSaveClonedVieNeuVoice,
                    onSelectSteps = onSelectVieNeuSteps,
                    onSelectCfg = onSelectVieNeuCfg,
                    onToggleClarityBoost = onToggleVieNeuClarityBoost,
                    onChangeSpeechRate = onAdvancedRateChanged,
                    onChangeSentencePauseMs = onSentencePauseChanged
                )
            } else {
            // =================================================================
            // 1. KHỐI CÀI ĐẶT GIỌNG HỆ THỐNG OFFLINE (CHỈ HIỂN THỊ KHI CHỌN TTS HỆ THỐNG)
            // =================================================================
            var systemSectionExpanded by remember { mutableStateOf(true) }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("studio_system_voice_section")
            ) {
                var narratorExpanded by remember { mutableStateOf(false) }
                val isPreviewingStudioSystem = audioPlaybackState.activePreviewTag == "studio_system_narrator"

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(end = 3.dp, bottom = 3.dp)
                        .neoHardOffsetShadow(
                            cornerRadius = 15.dp,
                            offsetX = 3.dp,
                            offsetY = 3.dp,
                            shadowColor = shadowCol
                        )
                        .clip(RoundedCornerShape(15.dp))
                        .background(paperBg)
                        .border(1.5.dp, borderCol, RoundedCornerShape(15.dp))
                        .padding(12.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { systemSectionExpanded = !systemSectionExpanded }
                            .testTag("studio_system_section_header"),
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
                                imageVector = Icons.Rounded.RecordVoiceOver,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(15.dp)
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text(
                                    text = "Cài đặt Giọng Hệ thống",
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = primaryInk,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Box(
                                    modifier = Modifier
                                        .size(20.dp)
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(if (systemSectionExpanded) IosBlue.copy(alpha = 0.14f) else trayBg)
                                        .border(1.dp, borderCol, RoundedCornerShape(6.dp))
                                        .testTag("studio_system_collapse_triangle"),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = if (systemSectionExpanded) Icons.Rounded.ArrowDropUp else Icons.Rounded.ArrowDropDown,
                                        contentDescription = if (systemSectionExpanded) "Thu gọn cài đặt giọng hệ thống" else "Mở rộng cài đặt giọng hệ thống",
                                        tint = IosBlue,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                            Text(
                                text = "Chọn giọng dẫn truyện, tinh chỉnh & giọng gốc offline",
                                fontSize = 10.sp,
                                color = secondaryInk,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    AnimatedVisibility(
                        visible = systemSectionExpanded,
                        enter = expandVertically() + fadeIn(),
                        exit = shrinkVertically() + fadeOut()
                    ) {
                        Column {
                            Spacer(modifier = Modifier.height(10.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Box(modifier = Modifier.weight(1f)) {
                                    NeoBrutalistPressBox(
                                        onClick = { narratorExpanded = true },
                                        isPill = false,
                                        cornerRadius = 12.dp,
                                        shadowOffset = 2.5.dp,
                                        pressDepth = 1.8.dp,
                                        borderWidth = 1.5.dp,
                                        containerColor = trayBg,
                                        borderColor = borderCol,
                                        shadowColor = shadowCol,
                                        contentAlignment = Alignment.CenterStart,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("studio_system_narrator_dropdown")
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 12.dp, vertical = 10.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Text(
                                                text = readerPrefs.voiceProfile.displayName,
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = primaryInk,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.weight(1f)
                                            )
                                            Icon(
                                                imageVector = Icons.Rounded.KeyboardArrowDown,
                                                contentDescription = "Chọn giọng hệ thống",
                                                tint = IosBlue,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                    }

                                    Neo3DDropdownMenu(
                                        expanded = narratorExpanded,
                                        onDismissRequest = { narratorExpanded = false },
                                        containerColor = paperBg
                                    ) {
                                        ReaderVoiceProfile.entries.forEach { profile ->
                                            val selected = readerPrefs.voiceProfile == profile
                                            DropdownMenuItem(
                                                text = {
                                                    Row(
                                                        verticalAlignment = Alignment.CenterVertically,
                                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                                    ) {
                                                        Text(
                                                            text = profile.displayName,
                                                            fontSize = 12.sp,
                                                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                                                            color = if (selected) IosBlue else primaryInk
                                                        )
                                                        if (selected) {
                                                            Icon(
                                                                imageVector = Icons.Rounded.Check,
                                                                contentDescription = null,
                                                                tint = IosBlue,
                                                                modifier = Modifier.size(14.dp)
                                                            )
                                                        }
                                                    }
                                                },
                                                onClick = {
                                                    onSelectNarratorVoice(profile)
                                                    narratorExpanded = false
                                                }
                                            )
                                        }
                                    }
                                }

                                // Nút Nghe thử dạng công tắc (bấm 1 lần phát, bấm lần 2 tắt ngay)
                                NeoBrutalistPressBox(
                                    onClick = {
                                        BookAudioPlaybackService.previewVoice(
                                            context = context,
                                            profile = readerPrefs.voiceProfile,
                                            pitch = readerPrefs.resolvePlaybackPitch(readerPrefs.voiceProfile),
                                            rate = readerPrefs.resolvePlaybackRate(readerPrefs.voiceProfile),
                                            pauseMs = readerPrefs.sentencePauseMs,
                                            previewTag = "studio_system_narrator"
                                        )
                                    },
                                    isPill = false,
                                    cornerRadius = 12.dp,
                                    shadowOffset = 2.5.dp,
                                    pressDepth = 1.8.dp,
                                    borderWidth = 1.5.dp,
                                    containerColor = if (isPreviewingStudioSystem) IosBlue else trayBg,
                                    borderColor = borderCol,
                                    shadowColor = shadowCol,
                                    modifier = Modifier.testTag("studio_system_narrator_preview_button")
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 11.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Icon(
                                            imageVector = if (isPreviewingStudioSystem) Icons.Rounded.Stop else Icons.Rounded.PlayArrow,
                                            contentDescription = if (isPreviewingStudioSystem) "Dừng nghe thử" else "Nghe thử giọng hệ thống",
                                            tint = if (isPreviewingStudioSystem) Color.White else IosBlue,
                                            modifier = Modifier.size(15.dp)
                                        )
                                        Text(
                                            text = if (isPreviewingStudioSystem) "Dừng" else "Nghe thử",
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = if (isPreviewingStudioSystem) Color.White else primaryInk
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                AnimatedVisibility(
                    visible = systemSectionExpanded,
                    enter = expandVertically() + fadeIn(),
                    exit = shrinkVertically() + fadeOut()
                ) {
                    Column(
                        modifier = Modifier.padding(top = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        // Tùy chỉnh nâng cao (Pitch, Tốc độ, Ngắt câu + Nghe thử bật/tắt + OK)
                        AdvancedCustomVoiceSettingsSection(
                            readerPrefs = readerPrefs,
                            onToggleAdvancedEnabled = { enabled ->
                                if (enabled && audioPlaybackState.isPlaying) {
                                    BookAudioPlaybackService.pause(context)
                                }
                                onToggleAdvancedCustom(enabled)
                            },
                            onPitchChanged = onAdvancedPitchChanged,
                            onSpeechRateChanged = onAdvancedRateChanged,
                            onSentencePauseChanged = onSentencePauseChanged,
                            onPreviewAdvanced = { pitch, rate, pauseMs ->
                                BookAudioPlaybackService.previewVoice(
                                    context = context,
                                    profile = readerPrefs.voiceProfile,
                                    pitch = pitch,
                                    rate = rate,
                                    pauseMs = pauseMs,
                                    systemVoiceName = readerPrefs.selectedSystemVoiceName,
                                    previewTag = "studio_advanced_preview"
                                )
                            },
                            onResetDefaults = onResetAdvancedDefaults,
                            isPreviewPlaying = audioPlaybackState.activePreviewTag == "studio_advanced_preview",
                            sectionEnabled = true
                        )

                        // Danh sách giọng gốc trên thiết bị (Offline)
                        DeviceOfflineVoicesSection(
                            availableDeviceVoices = audioPlaybackState.availableDeviceVoices,
                            selectedSystemVoiceName = readerPrefs.selectedSystemVoiceName,
                            onSelectSystemVoice = onSelectSystemVoice,
                            onRefreshDeviceVoices = { BookAudioPlaybackService.refreshDeviceVoices(context) },
                            onPreviewSystemVoice = { voiceName ->
                                BookAudioPlaybackService.previewVoice(
                                    context = context,
                                    profile = readerPrefs.voiceProfile,
                                    pitch = readerPrefs.resolvePlaybackPitch(readerPrefs.voiceProfile),
                                    rate = readerPrefs.resolvePlaybackRate(readerPrefs.voiceProfile),
                                    pauseMs = readerPrefs.sentencePauseMs,
                                    systemVoiceName = voiceName,
                                    previewTag = "device_voice_${voiceName.orEmpty()}"
                                )
                            },
                            activePreviewTag = audioPlaybackState.activePreviewTag,
                            sectionEnabled = true
                        )
                    }
                }
            }
            }

            // =================================================================
            // 4. ÂM THANH NỀN MẶC ĐỊNH
            // =================================================================
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(end = 3.dp, bottom = 3.dp)
                    .neoHardOffsetShadow(cornerRadius = 15.dp, offsetX = 3.dp, offsetY = 3.dp)
                    .clip(RoundedCornerShape(15.dp))
                    .background(paperBg)
                    .border(1.5.dp, borderCol, RoundedCornerShape(15.dp))
                    .padding(12.dp)
                    .testTag("studio_ambient_section"),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                val isStudioAmbientOn = readerPrefs.autoPlayAmbientWithAudio && readerPrefs.isAnyAmbientActive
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
                        Box(
                            modifier = Modifier
                                .size(28.dp)
                                .clip(CircleShape)
                                .background(IosBlue.copy(alpha = 0.14f))
                                .border(1.2.dp, borderCol, CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.MusicNote,
                                contentDescription = null,
                                tint = IosBlue,
                                modifier = Modifier.size(15.dp)
                            )
                        }
                        Text(
                            text = "Âm thanh nền khi nghe sách",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = primaryInk,
                            softWrap = true,
                            modifier = Modifier.weight(1f)
                        )
                    }

                    LiquidDropletSwitch(
                        checked = isStudioAmbientOn,
                        onCheckedChange = { enabled ->
                            onToggleAutoPlayAmbient(enabled)
                            if (!enabled && previewingAmbientKey != null) {
                                previewingAmbientKey = null
                                BookAudioPlaybackService.setAmbientPreview(context, false)
                            }
                        },
                        accentColor = IosBlue,
                        modifier = Modifier
                            .scale(0.86f)
                            .testTag("studio_ambient_autoplay_switch")
                    )
                }

                val activeAmbientKey = if (!isStudioAmbientOn) {
                    null
                } else {
                    readerPrefs.selectedCustomAmbientId?.takeIf { it.isNotBlank() }
                        ?: "builtin_${readerPrefs.ambientSound.storageKey}"
                }
                val studioBuiltinTracks = remember {
                    AmbientSoundTrack.entries.filter { it != AmbientSoundTrack.NONE }
                }
                LiquidDropletSelectionContainer(
                    selectedKey = activeAmbientKey,
                    accentColor = IosBlue,
                    cornerRadius = 11.dp,
                    modifier = Modifier.fillMaxWidth()
                ) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    studioBuiltinTracks.forEach { track ->
                        val trackKey = "builtin_${track.storageKey}"
                        val selected = isStudioAmbientOn &&
                            readerPrefs.selectedCustomAmbientId.isNullOrBlank() &&
                            readerPrefs.ambientSound == track
                        val isThisPreviewing = previewingAmbientKey == trackKey
                        val trackIcon = when (track) {
                            AmbientSoundTrack.NONE -> Icons.Rounded.VolumeOff
                            AmbientSoundTrack.EVENING_PIANO -> Icons.Rounded.MusicNote
                            AmbientSoundTrack.SOFT_PIANO -> Icons.Rounded.Favorite
                            AmbientSoundTrack.SERENE_MELODY -> Icons.Rounded.Headphones
                            AmbientSoundTrack.WARM_DREAM -> Icons.Rounded.GraphicEq
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .liquidDropletOption(trackKey)
                                .clip(RoundedCornerShape(11.dp))
                                .background(if (selected) Color.Transparent else trayBg)
                                .border(
                                    width = 1.dp,
                                    color = if (selected) borderCol.copy(alpha = 0.25f) else borderCol,
                                    shape = RoundedCornerShape(11.dp)
                                )
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null
                                ) {
                                    onSelectAmbientSound(track)
                                    if (previewingAmbientKey != null) {
                                        previewingAmbientKey = trackKey
                                        BookAudioPlaybackService.setAmbientPreview(context, true)
                                    }
                                }
                                .padding(horizontal = 10.dp, vertical = 8.dp)
                                .testTag("studio_ambient_track_${track.storageKey}"),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(24.dp)
                                        .clip(CircleShape)
                                        .background(if (selected) IosBlue else paperBg)
                                        .border(1.dp, borderCol, CircleShape),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = trackIcon,
                                        contentDescription = null,
                                        tint = if (selected) Color.White else secondaryInk,
                                        modifier = Modifier.size(13.dp)
                                    )
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = track.label,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = if (selected) IosBlue else primaryInk,
                                        softWrap = true
                                    )
                                    Text(
                                        text = track.subtitle,
                                        fontSize = 10.sp,
                                        color = secondaryInk,
                                        softWrap = true
                                    )
                                }
                            }
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                if (selected) {
                                    Icon(
                                        imageVector = Icons.Rounded.Check,
                                        contentDescription = "Đang chọn",
                                        tint = IosBlue,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                                NeoBrutalistPressBox(
                                    onClick = {
                                        if (isThisPreviewing) {
                                            previewingAmbientKey = null
                                            BookAudioPlaybackService.setAmbientPreview(context, false)
                                        } else {
                                            onSelectAmbientSound(track)
                                            previewingAmbientKey = trackKey
                                            BookAudioPlaybackService.setAmbientPreview(context, true)
                                        }
                                    },
                                    isCircle = true,
                                    shadowOffset = 2.dp,
                                    pressDepth = 1.5.dp,
                                    borderWidth = 1.2.dp,
                                    containerColor = if (isThisPreviewing) IosBlue else paperBg,
                                    borderColor = borderCol,
                                    shadowColor = shadowCol,
                                    modifier = Modifier
                                        .size(28.dp)
                                        .testTag("studio_ambient_preview_${track.storageKey}")
                                ) {
                                    Icon(
                                        imageVector = if (isThisPreviewing) Icons.Rounded.Stop else Icons.Rounded.PlayArrow,
                                        contentDescription = if (isThisPreviewing) "Dừng nghe thử ${track.label}" else "Nghe thử ${track.label}",
                                        tint = if (isThisPreviewing) Color.White else primaryInk,
                                        modifier = Modifier.size(15.dp)
                                    )
                                }
                            }
                        }
                    }

                    // Danh sách nhạc nền do người dùng tự import (.mp3 / .m4a / .wav / .ogg)
                    customAmbientTracks.forEach { customTrack ->
                        val selected = isStudioAmbientOn && readerPrefs.selectedCustomAmbientId == customTrack.id
                        val isThisPreviewing = previewingAmbientKey == customTrack.id
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .liquidDropletOption(customTrack.id)
                                .clip(RoundedCornerShape(11.dp))
                                .background(if (selected) Color.Transparent else trayBg)
                                .border(
                                    width = 1.dp,
                                    color = if (selected) borderCol.copy(alpha = 0.25f) else borderCol,
                                    shape = RoundedCornerShape(11.dp)
                                )
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null
                                ) {
                                    onSelectCustomAmbient(customTrack.id)
                                    if (previewingAmbientKey != null) {
                                        previewingAmbientKey = customTrack.id
                                        BookAudioPlaybackService.setAmbientPreview(context, true)
                                    }
                                }
                                .padding(horizontal = 10.dp, vertical = 8.dp)
                                .testTag("studio_custom_ambient_${customTrack.id}"),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(24.dp)
                                        .clip(CircleShape)
                                        .background(if (selected) IosBlue else paperBg)
                                        .border(1.dp, borderCol, CircleShape),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.AudioFile,
                                        contentDescription = null,
                                        tint = if (selected) Color.White else IosBlue,
                                        modifier = Modifier.size(13.dp)
                                    )
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = customTrack.displayName,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = if (selected) IosBlue else primaryInk,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "Nhạc nền đã import • Lặp liên tục offline",
                                        fontSize = 10.sp,
                                        color = secondaryInk,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                NeoBrutalistPressBox(
                                    onClick = {
                                        if (isThisPreviewing) {
                                            previewingAmbientKey = null
                                            BookAudioPlaybackService.setAmbientPreview(context, false)
                                        } else {
                                            onSelectCustomAmbient(customTrack.id)
                                            previewingAmbientKey = customTrack.id
                                            BookAudioPlaybackService.setAmbientPreview(context, true)
                                        }
                                    },
                                    isCircle = true,
                                    shadowOffset = 2.dp,
                                    pressDepth = 1.5.dp,
                                    borderWidth = 1.2.dp,
                                    containerColor = if (isThisPreviewing) IosBlue else paperBg,
                                    borderColor = borderCol,
                                    shadowColor = shadowCol,
                                    modifier = Modifier
                                        .size(28.dp)
                                        .testTag("studio_custom_ambient_preview_${customTrack.id}")
                                ) {
                                    Icon(
                                        imageVector = if (isThisPreviewing) Icons.Rounded.Stop else Icons.Rounded.PlayArrow,
                                        contentDescription = if (isThisPreviewing) "Dừng nghe thử nhạc nền" else "Nghe thử nhạc nền",
                                        tint = if (isThisPreviewing) Color.White else primaryInk,
                                        modifier = Modifier.size(14.dp)
                                    )
                                }

                                com.example.ui.components.TwoTapDeleteIconButton(
                                    onConfirmedDelete = {
                                        if (isThisPreviewing) {
                                            previewingAmbientKey = null
                                            BookAudioPlaybackService.setAmbientPreview(context, false)
                                        }
                                        onDeleteCustomAmbient(customTrack.id)
                                    },
                                    contentDescription = "Xóa nhạc nền ${customTrack.displayName}",
                                    key = customTrack.id,
                                    iconSize = 16.dp,
                                    borderColor = borderCol,
                                    modifier = Modifier.testTag("studio_custom_ambient_delete_${customTrack.id}")
                                )
                            }
                        }
                    }

                    // Nút Import nhạc nền từ máy (3D Neo-Brutalist)
                    NeoBrutalistPressBox(
                        onClick = {
                            if (!isImportingAmbient) {
                                onImportCustomAmbientClick()
                            }
                        },
                        enabled = !isImportingAmbient,
                        isPill = true,
                        shadowOffset = 2.5.dp,
                        pressDepth = 1.8.dp,
                        borderWidth = 1.5.dp,
                        containerColor = trayBg,
                        borderColor = borderCol,
                        shadowColor = shadowCol,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(38.dp)
                            .testTag("studio_import_ambient_button")
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.padding(horizontal = 12.dp)
                        ) {
                            if (isImportingAmbient) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(14.dp),
                                    strokeWidth = 1.8.dp,
                                    color = IosBlue
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Rounded.UploadFile,
                                    contentDescription = null,
                                    tint = IosBlue,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                            Text(
                                text = if (isImportingAmbient) "Đang import nhạc nền…" else "+ Import nhạc nền từ máy (.mp3 / .m4a / .wav)",
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = primaryInk,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
                }

                if (readerPrefs.autoPlayAmbientWithAudio && readerPrefs.isAnyAmbientActive) {
                    LiquidDropletSlider(
                        label = "Âm lượng nền",
                        value = readerPrefs.ambientVolume,
                        onValueChange = onChangeAmbientVolume,
                        valueRange = LibraryManager.MIN_AMBIENT_VOLUME..LibraryManager.MAX_AMBIENT_VOLUME,
                        stepDelta = LibraryManager.STEP_AMBIENT_VOLUME,
                        valueFormatter = { "${LibraryManager.ambientVolumeToPercent(it)}%" },
                        accentColor = IosBlue,
                        modifier = Modifier
                            .padding(top = 4.dp)
                            .testTag("studio_ambient_volume_slider")
                    )
                }
            }
        }
    }
}
