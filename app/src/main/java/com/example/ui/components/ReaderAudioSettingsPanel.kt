package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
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
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DocumentScanner
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.LocalCafe
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Spellcheck
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material.icons.rounded.VolumeOff
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import android.net.Uri
import com.example.audio.AmbientSoundTrack
import com.example.audio.CharacterGender
import com.example.audio.DetectedCharacter
import com.example.audio.vieneu.VieNeuModelDownloadState
import com.example.audio.vieneu.VieNeuVoiceMeta
import com.example.data.BookVoiceCastingConfig
import com.example.data.CustomAmbientTrack
import com.example.data.LibraryManager
import com.example.data.ReaderPreferences
import com.example.data.ReaderVoiceProfile
import com.example.data.TtsEngineType
import com.example.service.DeviceOfflineVoice
import com.example.ui.VieNeuCloneUiState
import com.example.ui.theme.IosBlue
import com.example.ui.theme.IosOrange
import com.example.ui.theme.IosRed

private data class EngineVoiceChoice(
    val id: String,
    val label: String,
    val shortLabel: String,
    val badge: String,
    val isMale: Boolean,
    val isFemale: Boolean,
    val isCustom: Boolean = false
)

/**
 * Bảng Cài đặt nghe sách phong cách nổi khối (neo-brutalist) trong trình đọc sách:
 * 0. Khóa chặt 1 Engine duy nhất (VieNeu-TTS hoặc TTS hệ thống)
 * 1. Cài đặt giọng dẫn truyện & tham số riêng của Engine đang chọn
 * 2. Thư viện "Sửa cách đọc"
 * 3. Quét giọng nhân vật và giọng nam nữ (2 phần: Giọng Nam/Nữ mặc định + Top 7 nhân vật thoại nhiều nhất)
 * 4. Âm thanh nền offline
 */
@Composable
fun ReaderAudioSettingsSheetContent(
    readerPrefs: ReaderPreferences,
    availableDeviceVoices: List<DeviceOfflineVoice>,
    isScanningCharacters: Boolean,
    scannedCharacters: List<DetectedCharacter>,
    showCharacterVoicePicker: Boolean,
    savedCharacterAssignments: Map<String, ReaderVoiceProfile>,
    characterScanProgress: Float = 0f,
    characterScanStatusText: String = "",
    voiceCastingConfig: BookVoiceCastingConfig = BookVoiceCastingConfig(),
    activePreviewTag: String? = null,
    onSelectNarratorVoice: (ReaderVoiceProfile) -> Unit,
    onSelectSystemVoice: (String?) -> Unit,
    onRefreshDeviceVoices: () -> Unit,
    onPreviewSystemVoice: (String?) -> Unit,
    onToggleAdvancedCustom: (Boolean) -> Unit,
    onAdvancedPitchChanged: (Float) -> Unit,
    onAdvancedRateChanged: (Float) -> Unit,
    onSentencePauseChanged: (Int) -> Unit,
    onPreviewAdvanced: (pitch: Float, rate: Float, pauseMs: Int) -> Unit,
    onResetAdvancedDefaults: () -> Unit,
    onPreviewVoice: (ReaderVoiceProfile, Float) -> Unit,
    onToggleCharacterVoicesEnabled: (Boolean) -> Unit,
    onScanCharactersClick: () -> Unit,
    onToggleCharacterPickerExpanded: () -> Unit = {},
    onConfirmCharacterAssignments: (Map<String, ReaderVoiceProfile>) -> Unit,
    onUpdateVoiceCastingConfig: (BookVoiceCastingConfig, Boolean) -> Unit = { _, _ -> },
    onSelectAmbientSound: (AmbientSoundTrack) -> Unit,
    onChangeAmbientVolume: (Float) -> Unit,
    onToggleAmbientEnabled: (Boolean) -> Unit = {},
    customAmbientTracks: List<CustomAmbientTrack> = emptyList(),
    onImportCustomAmbientClick: () -> Unit = {},
    onSelectCustomAmbient: (String) -> Unit = {},
    onDeleteCustomAmbient: (String) -> Unit = {},
    vieNeuModelState: VieNeuModelDownloadState = VieNeuModelDownloadState.NotDownloaded(),
    vieNeuVoices: List<VieNeuVoiceMeta> = emptyList(),
    vieNeuCloneState: VieNeuCloneUiState = VieNeuCloneUiState(),
    isSynthesizingAi: Boolean = false,
    onSelectTtsEngine: (TtsEngineType) -> Unit = {},
    onSelectVieNeuVoice: (String) -> Unit = {},
    onDeleteCustomVieNeuVoice: (String) -> Unit = {},
    onSelectVieNeuSteps: (Int) -> Unit = {},
    onSelectVieNeuCfg: (Float) -> Unit = {},
    onToggleVieNeuClarityBoost: (Boolean) -> Unit = {},
    onDownloadVieNeuModels: () -> Unit = {},
    onCancelVieNeuDownload: () -> Unit = {},
    onDeleteVieNeuModels: () -> Unit = {},
    onPreviewVieNeuVoice: (voiceName: String, steps: Int, speed: Float) -> Unit = { _, _, _ -> },
    onPreviewVieNeuLibraryVoice: (voiceName: String, steps: Int, speed: Float, tag: String) -> Unit = { _, _, _, _ -> },
    onPreviewVieNeuCloneDraft: (steps: Int, speed: Float) -> Unit = { _, _ -> },
    onImportVieNeuCloneAudio: (Uri) -> Unit = {},
    onUpdateVieNeuCloneVoiceName: (String) -> Unit = {},
    onCreateClonedVieNeuVoice: () -> Unit = {},
    onSaveClonedVieNeuVoice: () -> Unit = {},
    pronunciationRuleCount: Int = 0,
    onOpenPronunciationDictionary: () -> Unit = {},
    onClose: () -> Unit
) {
    var narratorDropdownExpanded by remember { mutableStateOf(false) }

    // Danh sách giọng ĐỘC QUYỀN của Engine đang được chọn — tuyệt đối không pha trộn 2 Engine!
    val activeEngine = readerPrefs.ttsEngineType
    val activeEngineVoices = remember(activeEngine, vieNeuVoices) {
        if (activeEngine.isVieNeu) {
            if (vieNeuVoices.isNotEmpty()) {
                vieNeuVoices.map { voice ->
                    EngineVoiceChoice(
                        id = voice.name,
                        label = voice.name,
                        shortLabel = voice.name,
                        badge = voice.shortTag,
                        isMale = voice.isMale,
                        isFemale = voice.isFemale,
                        isCustom = voice.isCustom
                    )
                }
            } else {
                listOf(
                    EngineVoiceChoice(
                        id = BookVoiceCastingConfig.DEFAULT_VIENEU_MALE,
                        label = BookVoiceCastingConfig.DEFAULT_VIENEU_MALE,
                        shortLabel = BookVoiceCastingConfig.DEFAULT_VIENEU_MALE,
                        badge = "Nam",
                        isMale = true,
                        isFemale = false
                    ),
                    EngineVoiceChoice(
                        id = BookVoiceCastingConfig.DEFAULT_VIENEU_FEMALE,
                        label = BookVoiceCastingConfig.DEFAULT_VIENEU_FEMALE,
                        shortLabel = BookVoiceCastingConfig.DEFAULT_VIENEU_FEMALE,
                        badge = "Nữ",
                        isMale = false,
                        isFemale = true
                    )
                )
            }
        } else {
            ReaderVoiceProfile.entries.map { profile ->
                EngineVoiceChoice(
                    id = profile.storageKey,
                    label = profile.displayName,
                    shortLabel = profile.shortLabel,
                    badge = if (profile.isMale) "Nam" else "Nữ",
                    isMale = profile.isMale,
                    isFemale = !profile.isMale,
                    isCustom = false
                )
            }
        }
    }

    val effectiveCastingConfig = remember(
        voiceCastingConfig,
        activeEngine,
        vieNeuVoices,
        readerPrefs.defaultMaleVoiceId,
        readerPrefs.defaultFemaleVoiceId
    ) {
        BookVoiceCastingConfig.sanitizeForEngine(
            config = voiceCastingConfig,
            activeEngine = activeEngine,
            vieNeuVoices = vieNeuVoices,
            fallbackMaleId = readerPrefs.defaultMaleVoiceId,
            fallbackFemaleId = readerPrefs.defaultFemaleVoiceId
        )
    }

    fun voiceShortLabelForId(voiceId: String): String {
        return activeEngineVoices.firstOrNull { it.id == voiceId }?.shortLabel
            ?: voiceId.ifBlank { "Mặc định" }
    }

    fun orderedVoicesForGender(targetGender: CharacterGender): List<EngineVoiceChoice> {
        return when (targetGender) {
            CharacterGender.MALE -> activeEngineVoices.sortedWith(
                compareByDescending<EngineVoiceChoice> { it.isMale }
                    .thenByDescending { it.isCustom }
            )
            CharacterGender.FEMALE -> activeEngineVoices.sortedWith(
                compareByDescending<EngineVoiceChoice> { it.isFemale }
                    .thenByDescending { it.isCustom }
            )
            CharacterGender.UNKNOWN -> activeEngineVoices.sortedByDescending { it.isCustom }
        }
    }

    val cardBg = neoSecondaryPaperColor()
    val itemBg = neoPaperSurfaceColor()
    val borderCol = neoInkBorderColor()
    val primaryInk = MaterialTheme.colorScheme.onSurface
    val secondaryInk = MaterialTheme.colorScheme.onSurfaceVariant

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 16.dp, vertical = 4.dp)
            .testTag("reader_audio_settings_sheet")
    ) {
        // Sheet Header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .clip(CircleShape)
                        .background(IosBlue.copy(alpha = 0.14f))
                        .border(1.2.dp, borderCol, CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Headphones,
                        contentDescription = null,
                        tint = IosBlue,
                        modifier = Modifier.size(16.dp)
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Cài đặt nghe sách",
                        fontSize = 15.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = primaryInk,
                        softWrap = true
                    )
                    Text(
                        text = "Giọng dẫn truyện, tinh chỉnh TTS & âm thanh nền",
                        fontSize = 10.sp,
                        color = secondaryInk,
                        softWrap = true
                    )
                }
            }

            Ios3DCircleIconButton(
                onClick = onClose,
                size = 32.dp,
                modifier = Modifier.testTag("audio_settings_close_button")
            ) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = "Đóng cài đặt nghe",
                    tint = primaryInk,
                    modifier = Modifier.size(16.dp)
                )
            }
        }

        HorizontalDivider(thickness = 1.dp, color = MaterialTheme.colorScheme.outline)

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 520.dp)
                .verticalScroll(rememberScrollState())
                .padding(vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // =================================================================
            // 0. CHỌN BỘ MÁY ĐỌC SÁCH (TTS HỆ THỐNG / VIENEU V3 NANO AI)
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
                    activePreviewTag = activePreviewTag,
                    isSynthesizingAi = isSynthesizingAi,
                    previewTag = "reader_vieneu_preview",
                    showVoiceCloning = false,
                    onDownloadModels = onDownloadVieNeuModels,
                    onCancelDownload = onCancelVieNeuDownload,
                    onDeleteModels = onDeleteVieNeuModels,
                    onSelectVoice = onSelectVieNeuVoice,
                    onDeleteCustomVoice = onDeleteCustomVieNeuVoice,
                    onPreviewVoice = onPreviewVieNeuVoice,
                    onPreviewLibraryVoice = onPreviewVieNeuLibraryVoice,
                    onSelectCfg = onSelectVieNeuCfg,
                    onChangeSpeechRate = onAdvancedRateChanged,
                    onChangeSentencePauseMs = onSentencePauseChanged,
                    bottomContent = {
                        CollapsibleAmbientSoundDropdown(
                            readerPrefs = readerPrefs,
                            customAmbientTracks = customAmbientTracks,
                            onSelectAmbientSound = onSelectAmbientSound,
                            onSelectCustomAmbient = onSelectCustomAmbient,
                            onImportCustomAmbientClick = onImportCustomAmbientClick,
                            onDeleteCustomAmbient = onDeleteCustomAmbient,
                            onChangeAmbientVolume = onChangeAmbientVolume,
                            onToggleAmbientEnabled = onToggleAmbientEnabled,
                            embeddedInCard = true
                        )
                    }
                )
            } else {
            // =================================================================
            // 1. GIỌNG NGƯỜI DẪN TRUYỆN (HỆ THỐNG OFFLINE)
            // =================================================================
            AudioSectionBlock(
                icon = Icons.Rounded.RecordVoiceOver,
                title = "Giọng Hệ thống",
                subtitle = "Giọng đọc Offline gốc trên thiết bị Android"
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box(modifier = Modifier.weight(1f)) {
                        NeoBrutalistPressBox(
                            onClick = { narratorDropdownExpanded = true },
                            isPill = false,
                            cornerRadius = 12.dp,
                            shadowOffset = 3.dp,
                            pressDepth = 2.dp,
                            borderWidth = 1.5.dp,
                            containerColor = itemBg,
                            borderColor = borderCol,
                            shadowColor = neoHardShadowColor(),
                            contentAlignment = Alignment.CenterStart,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("narrator_voice_dropdown")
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
                                    contentDescription = "Chọn giọng dẫn truyện",
                                    tint = IosBlue,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }

                        Neo3DDropdownMenu(
                            expanded = narratorDropdownExpanded,
                            onDismissRequest = { narratorDropdownExpanded = false },
                            containerColor = itemBg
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
                                                color = if (selected) IosBlue else primaryInk,
                                                softWrap = true,
                                                modifier = Modifier.weight(1f, fill = false)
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
                                        narratorDropdownExpanded = false
                                    }
                                )
                            }
                        }
                    }

                    // Nút nghe thử dạng công tắc (bấm lần 1 phát, bấm lần 2 tắt ngay)
                    val isPreviewingNarrator = activePreviewTag == "reader_narrator_sys"
                    NeoBrutalistPressBox(
                        onClick = {
                            val pitch = readerPrefs.resolvePlaybackPitch(readerPrefs.voiceProfile)
                            onPreviewVoice(readerPrefs.voiceProfile, pitch)
                        },
                        isPill = false,
                        cornerRadius = 12.dp,
                        shadowOffset = 3.dp,
                        pressDepth = 2.dp,
                        borderWidth = 1.5.dp,
                        containerColor = if (isPreviewingNarrator) IosBlue else itemBg,
                        borderColor = borderCol,
                        shadowColor = neoHardShadowColor(),
                        modifier = Modifier.testTag("narrator_voice_preview_button")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 11.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Icon(
                                imageVector = if (isPreviewingNarrator) Icons.Rounded.Stop else Icons.Rounded.PlayArrow,
                                contentDescription = if (isPreviewingNarrator) "Dừng nghe thử" else "Nghe thử giọng dẫn truyện",
                                tint = if (isPreviewingNarrator) Color.White else IosBlue,
                                modifier = Modifier.size(15.dp)
                            )
                            Text(
                                text = if (isPreviewingNarrator) "Dừng" else "Thử",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (isPreviewingNarrator) Color.White else primaryInk
                            )
                        }
                    }
                }
            }

            // =================================================================
            // 2. TÙY CHỈNH NÂNG CAO
            // =================================================================
            AdvancedCustomVoiceSettingsSection(
                readerPrefs = readerPrefs,
                onToggleAdvancedEnabled = onToggleAdvancedCustom,
                onPitchChanged = onAdvancedPitchChanged,
                onSpeechRateChanged = onAdvancedRateChanged,
                onSentencePauseChanged = onSentencePauseChanged,
                onPreviewAdvanced = onPreviewAdvanced,
                onResetDefaults = onResetAdvancedDefaults,
                isPreviewPlaying = activePreviewTag == "reader_advanced_preview",
                sectionEnabled = true
            )

            val isSystemAmbientOn = readerPrefs.autoPlayAmbientWithAudio && readerPrefs.isAnyAmbientActive
            AudioSectionBlock(
                icon = Icons.Rounded.MusicNote,
                title = "Âm thanh nền",
                subtitle = "",
                trailingAction = {
                    LiquidDropletSwitch(
                        checked = isSystemAmbientOn,
                        onCheckedChange = onToggleAmbientEnabled,
                        accentColor = IosBlue,
                        modifier = Modifier
                            .scale(0.84f)
                            .testTag("reader_ambient_toggle_switch")
                    )
                }
            ) {
                CollapsibleAmbientSoundDropdown(
                    readerPrefs = readerPrefs,
                    customAmbientTracks = customAmbientTracks,
                    onSelectAmbientSound = onSelectAmbientSound,
                    onSelectCustomAmbient = onSelectCustomAmbient,
                    onImportCustomAmbientClick = onImportCustomAmbientClick,
                    onDeleteCustomAmbient = onDeleteCustomAmbient,
                    onChangeAmbientVolume = onChangeAmbientVolume,
                    onToggleAmbientEnabled = onToggleAmbientEnabled,
                    embeddedInCard = false
                )
            }
            }

            // =================================================================
            // 2.5 THƯ VIỆN "SỬA CÁCH ĐỌC" (Tùy chỉnh phát âm cho giọng đọc)
            // =================================================================
            AudioSectionBlock(
                icon = Icons.Rounded.Spellcheck,
                title = "Sửa cách đọc",
                subtitle = if (pronunciationRuleCount > 0) {
                    "Đang áp dụng $pronunciationRuleCount quy tắc phát âm • Chữ trên trang giữ nguyên"
                } else {
                    "Đổi cách giọng đọc phát âm từ viết tắt, tên riêng hoặc chữ tách lỗi"
                }
            ) {
                NeoBrutalistPressBox(
                    onClick = onOpenPronunciationDictionary,
                    isPill = false,
                    cornerRadius = 14.dp,
                    shadowOffset = 3.dp,
                    pressDepth = 2.dp,
                    borderWidth = 1.5.dp,
                    containerColor = itemBg,
                    borderColor = borderCol,
                    shadowColor = neoHardShadowColor(),
                    contentAlignment = Alignment.CenterStart,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("open_pronunciation_dictionary_button")
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 11.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(9.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(28.dp)
                                    .clip(CircleShape)
                                    .background(IosBlue.copy(alpha = 0.14f))
                                    .border(1.dp, borderCol, CircleShape),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Spellcheck,
                                    contentDescription = null,
                                    tint = IosBlue,
                                    modifier = Modifier.size(15.dp)
                                )
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Mở bảng Sửa cách đọc",
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = primaryInk,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = if (pronunciationRuleCount > 0) {
                                        "$pronunciationRuleCount mục đã lưu (Chỉ cuốn này & Mọi sách)"
                                    } else {
                                        "Vd. TP.HCM → thành phố Hồ Chí Minh"
                                    },
                                    fontSize = 10.sp,
                                    color = secondaryInk,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        Icon(
                            imageVector = Icons.Rounded.ChevronRight,
                            contentDescription = "Mở bảng Sửa cách đọc",
                            tint = IosBlue,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }

            // =================================================================
            // 3. QUÉT GIỌNG NHÂN VẬT VÀ GIỌNG NAM NỮ (2 phần xổ xuống, khóa theo Engine)
            // =================================================================
            val topSevenCharacters = remember(scannedCharacters) {
                scannedCharacters
                    .sortedByDescending { it.displayTurnCount }
                    .take(7)
            }
            val assignedCharacterCount = remember(effectiveCastingConfig, topSevenCharacters) {
                topSevenCharacters.count { !effectiveCastingConfig.characterVoiceIds[it.name].isNullOrBlank() }
            }
            val engineLockTitle = if (activeEngine.isVieNeu) "VieNeu-TTS" else "TTS hệ thống"

            AudioSectionBlock(
                icon = Icons.Rounded.DocumentScanner,
                title = "Quét giọng nhân vật và giọng nam nữ",
                subtitle = when {
                    isScanningCharacters -> characterScanStatusText.ifBlank {
                        "Đang phân tích hội thoại toàn sách..."
                    }
                    topSevenCharacters.isNotEmpty() -> {
                        "Đã quét ${topSevenCharacters.size} nhân vật ($assignedCharacterCount đã gán) • Khóa $engineLockTitle"
                    }
                    else -> "Phân tích thoại toàn sách & chọn giọng Nam/Nữ, 7 nhân vật chính"
                }
            ) {
                // Hàng nút hành động nổi khối: [Quét giọng nhân vật và giọng nam nữ] + [▼/▲]
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    NeoBrutalistPressBox(
                        onClick = onScanCharactersClick,
                        enabled = !isScanningCharacters,
                        isPill = false,
                        cornerRadius = 12.dp,
                        shadowOffset = 3.dp,
                        pressDepth = 2.dp,
                        borderWidth = 1.5.dp,
                        containerColor = IosBlue,
                        borderColor = borderCol,
                        shadowColor = neoHardShadowColor(),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 44.dp)
                            .testTag("audio_scan_characters_button")
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center
                        ) {
                            if (isScanningCharacters) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(14.dp),
                                    strokeWidth = 2.dp,
                                    color = Color.White
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Rounded.DocumentScanner,
                                    contentDescription = "Quét giọng nhân vật và giọng nam nữ",
                                    tint = Color.White,
                                    modifier = Modifier.size(15.dp)
                                )
                            }
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = if (isScanningCharacters) {
                                    "Đang quét hội thoại…"
                                } else {
                                    "Quét giọng nhân vật và giọng nam nữ"
                                },
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color.White,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    // Nút mũi tên xổ xuống bên cạnh nút Quét — luôn mở được bảng 2 phần (Giọng Nam/Nữ + 7 nhân vật)
                    NeoBrutalistPressBox(
                        onClick = onToggleCharacterPickerExpanded,
                        enabled = !isScanningCharacters,
                        isPill = false,
                        cornerRadius = 12.dp,
                        shadowOffset = 3.dp,
                        pressDepth = 2.dp,
                        borderWidth = 1.5.dp,
                        containerColor = if (showCharacterVoicePicker) IosBlue else itemBg,
                        borderColor = borderCol,
                        shadowColor = neoHardShadowColor(),
                        modifier = Modifier
                            .size(44.dp)
                            .alpha(if (isScanningCharacters) 0.5f else 1f)
                            .testTag("audio_characters_expand_toggle")
                    ) {
                        Icon(
                            imageVector = if (showCharacterVoicePicker) {
                                Icons.Rounded.ArrowDropUp
                            } else {
                                Icons.Rounded.ArrowDropDown
                            },
                            contentDescription = if (showCharacterVoicePicker) {
                                "Thu gọn bảng giọng nam nữ và nhân vật"
                            } else {
                                "Mở bảng giọng nam nữ và nhân vật"
                            },
                            tint = if (showCharacterVoicePicker) Color.White else primaryInk,
                            modifier = Modifier.size(24.dp)
                        )
                    }
                }

                // Thanh tiến trình gọn nhẹ khi quét chạy ngầm (không bao giờ đơ giao diện)
                AnimatedVisibility(
                    visible = isScanningCharacters,
                    enter = expandVertically() + fadeIn(),
                    exit = shrinkVertically() + fadeOut()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(end = 3.dp, bottom = 3.dp)
                            .neoHardOffsetShadow(cornerRadius = 12.dp, offsetX = 2.5.dp, offsetY = 2.5.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(itemBg)
                            .border(1.5.dp, borderCol, RoundedCornerShape(12.dp))
                            .padding(horizontal = 12.dp, vertical = 8.dp)
                            .testTag("character_scan_progress_card"),
                        verticalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = characterScanStatusText.ifBlank { "Đang phân tích hội thoại từng chương…" },
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = primaryInk,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Text(
                                text = "${(characterScanProgress.coerceIn(0f, 1f) * 100).toInt()}%",
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = IosBlue
                            )
                        }
                        LinearProgressIndicator(
                            progress = { characterScanProgress.coerceIn(0f, 1f) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .clip(CircleShape),
                            color = IosBlue,
                            trackColor = cardBg,
                            strokeCap = StrokeCap.Round
                        )
                    }
                }

                // Công tắc Bật / Tắt giọng nhân vật ngay dưới nút Quét
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(end = 3.dp, bottom = 3.dp)
                        .neoHardOffsetShadow(cornerRadius = 12.dp, offsetX = 3.dp, offsetY = 3.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(itemBg)
                        .border(1.5.dp, borderCol, RoundedCornerShape(12.dp))
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Chế độ giọng nhân vật",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = primaryInk
                        )
                        Text(
                            text = when {
                                !readerPrefs.characterVoicesEnabled ->
                                    "Đang tắt — Toàn bộ dùng giọng người dẫn truyện"
                                effectiveCastingConfig.part1GenderVoicesEnabled && effectiveCastingConfig.part2CharacterVoicesEnabled ->
                                    "Đang bật — Phần 1 (Nam/Nữ) & Phần 2 (Nhân vật) • $engineLockTitle"
                                effectiveCastingConfig.part1GenderVoicesEnabled ->
                                    "Đang bật — Chỉ Phần 1: Thoại Nam / Thoại Nữ • $engineLockTitle"
                                effectiveCastingConfig.part2CharacterVoicesEnabled ->
                                    "Đang bật — Chỉ Phần 2: Đổi giọng nhân vật đã cài • $engineLockTitle"
                                else ->
                                    "Phần 1 & Phần 2 đang tắt — Toàn bộ dùng giọng dẫn truyện"
                            },
                            fontSize = 10.sp,
                            color = secondaryInk,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    LiquidDropletSwitch(
                        checked = readerPrefs.characterVoicesEnabled,
                        onCheckedChange = onToggleCharacterVoicesEnabled,
                        accentColor = IosBlue,
                        modifier = Modifier
                            .scale(0.86f)
                            .testTag("character_voices_toggle_switch")
                    )
                }

                // Khung nổi khối xổ xuống chia đúng 2 phần:
                // - Phần 1: Giọng Nam và Giọng Nữ mặc định (2 lựa chọn)
                // - Phần 2: 7 giọng nhân vật xuất hiện nhiều nhất trong truyện
                AnimatedVisibility(
                    visible = showCharacterVoicePicker,
                    enter = expandVertically() + fadeIn(),
                    exit = shrinkVertically() + fadeOut()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(end = 3.dp, bottom = 3.dp)
                            .neoHardOffsetShadow(cornerRadius = 14.dp, offsetX = 3.dp, offsetY = 3.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(itemBg)
                            .border(1.5.dp, borderCol, RoundedCornerShape(14.dp))
                            .padding(12.dp)
                            .testTag("character_voice_picker_panel"),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        // Nhãn báo đồng bộ Engine duy nhất
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(9.dp))
                                .background(IosBlue.copy(alpha = 0.10f))
                                .border(1.dp, borderCol.copy(alpha = 0.35f), RoundedCornerShape(9.dp))
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = "Đồng bộ 1 Engine: $engineLockTitle",
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = IosBlue,
                                softWrap = true,
                                modifier = Modifier.weight(1f)
                            )
                            Text(
                                text = "${activeEngineVoices.size} giọng",
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                color = secondaryInk,
                                maxLines = 1
                            )
                        }

                        // Ghi chú cơ chế hoạt động của Phần 1 & Phần 2
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(9.dp))
                                .background(cardBg)
                                .border(1.dp, borderCol.copy(alpha = 0.30f), RoundedCornerShape(9.dp))
                                .padding(horizontal = 10.dp, vertical = 7.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(
                                text = "Nguyên tắc đổi giọng (bật/tắt độc lập Phần 1 & Phần 2):",
                                fontSize = 10.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = primaryInk
                            )
                            Text(
                                text = "• Bình thường toàn bộ truyện đọc bằng giọng dẫn truyện.\n" +
                                    "• Bật Phần 1: đến lời nhân vật nam nói giọng nam, nhân vật nữ nói giọng nữ.\n" +
                                    "• Tắt Phần 1 & bật Phần 2: giữ giọng dẫn truyện, chỉ đến lời nhân vật đã cài đặt giọng mới đổi sang giọng nhân vật đó.",
                                fontSize = 9.5.sp,
                                lineHeight = 13.5.sp,
                                color = secondaryInk
                            )
                        }

                        // ---------------------------------------------------------
                        // PHẦN 1: GIỌNG NAM VÀ GIỌNG NỮ MẶC ĐỊNH (ĐÚNG 2 LỰA CHỌN)
                        // ---------------------------------------------------------
                        val isPart1On = effectiveCastingConfig.part1GenderVoicesEnabled
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("voice_casting_part1_gender_defaults"),
                            verticalArrangement = Arrangement.spacedBy(7.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(
                                    modifier = Modifier
                                        .weight(1f)
                                        .padding(end = 8.dp),
                                    verticalArrangement = Arrangement.spacedBy(1.dp)
                                ) {
                                    Text(
                                        text = "Phần 1 • Giọng Nam và Giọng Nữ mặc định",
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = primaryInk
                                    )
                                    Text(
                                        text = if (isPart1On) {
                                            "Đang bật — Thoại nhân vật nam nói giọng nam, nữ nói giọng nữ"
                                        } else {
                                            "Đang tắt — Không tự đổi theo giới tính Nam/Nữ"
                                        },
                                        fontSize = 9.5.sp,
                                        color = if (isPart1On) IosBlue else secondaryInk
                                    )
                                }
                                LiquidDropletSwitch(
                                    checked = isPart1On,
                                    onCheckedChange = { checked ->
                                        onUpdateVoiceCastingConfig(
                                            effectiveCastingConfig.copy(
                                                engineType = activeEngine,
                                                part1GenderVoicesEnabled = checked
                                            ),
                                            false
                                        )
                                        if (checked && !readerPrefs.characterVoicesEnabled) {
                                            onToggleCharacterVoicesEnabled(true)
                                        }
                                    },
                                    accentColor = IosBlue,
                                    modifier = Modifier
                                        .scale(0.86f)
                                        .testTag("voice_casting_part1_toggle")
                                )
                            }

                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .alpha(if (isPart1On) 1f else 0.50f),
                                verticalArrangement = Arrangement.spacedBy(7.dp)
                            ) {
                                // Ô 1: Giọng Nam mặc định
                                DefaultGenderVoiceRow(
                                    genderLabel = "Giọng Nam",
                                    accentColor = IosBlue,
                                    selectedVoiceId = effectiveCastingConfig.defaultMaleVoiceId,
                                    selectedVoiceLabel = voiceShortLabelForId(effectiveCastingConfig.defaultMaleVoiceId),
                                    voices = orderedVoicesForGender(CharacterGender.MALE),
                                    cardBg = cardBg,
                                    itemBg = itemBg,
                                    borderCol = borderCol,
                                    primaryInk = primaryInk,
                                    secondaryInk = secondaryInk,
                                    testTagName = "default_male_voice_selector",
                                    onSelectVoice = { chosenId ->
                                        onUpdateVoiceCastingConfig(
                                            effectiveCastingConfig.copy(
                                                engineType = activeEngine,
                                                defaultMaleVoiceId = chosenId
                                            ),
                                            false
                                        )
                                    }
                                )

                                // Ô 2: Giọng Nữ mặc định
                                DefaultGenderVoiceRow(
                                    genderLabel = "Giọng Nữ",
                                    accentColor = IosOrange,
                                    selectedVoiceId = effectiveCastingConfig.defaultFemaleVoiceId,
                                    selectedVoiceLabel = voiceShortLabelForId(effectiveCastingConfig.defaultFemaleVoiceId),
                                    voices = orderedVoicesForGender(CharacterGender.FEMALE),
                                    cardBg = cardBg,
                                    itemBg = itemBg,
                                    borderCol = borderCol,
                                    primaryInk = primaryInk,
                                    secondaryInk = secondaryInk,
                                    testTagName = "default_female_voice_selector",
                                    onSelectVoice = { chosenId ->
                                        onUpdateVoiceCastingConfig(
                                            effectiveCastingConfig.copy(
                                                engineType = activeEngine,
                                                defaultFemaleVoiceId = chosenId
                                            ),
                                            false
                                        )
                                    }
                                )
                            }
                        }

                        HorizontalDivider(thickness = 1.dp, color = borderCol.copy(alpha = 0.25f))

                        // ---------------------------------------------------------
                        // PHẦN 2: 7 GIỌNG NHÂN VẬT XUẤT HIỆN NHIỀU NHẤT TRONG TRUYỆN
                        // ---------------------------------------------------------
                        val isPart2On = effectiveCastingConfig.part2CharacterVoicesEnabled
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("voice_casting_part2_top_characters"),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(
                                    modifier = Modifier
                                        .weight(1f)
                                        .padding(end = 8.dp),
                                    verticalArrangement = Arrangement.spacedBy(1.dp)
                                ) {
                                    Text(
                                        text = "Phần 2 • 7 giọng nhân vật xuất hiện nhiều nhất",
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = primaryInk
                                    )
                                    Text(
                                        text = when {
                                            !isPart2On ->
                                                "Đang tắt — Không dùng giọng riêng từng nhân vật"
                                            topSevenCharacters.isNotEmpty() && !isPart1On ->
                                                "Đang bật — Chỉ đổi giọng khi đến lời nhân vật đã cài đặt bên dưới"
                                            topSevenCharacters.isNotEmpty() ->
                                                "Đang bật — Ưu tiên giọng nhân vật đã cài • $engineLockTitle"
                                            else ->
                                                "Bấm \"Quét giọng nhân vật và giọng nam nữ\" để thống kê 7 nhân vật chính"
                                        },
                                        fontSize = 9.5.sp,
                                        color = if (isPart2On) IosBlue else secondaryInk
                                    )
                                }
                                LiquidDropletSwitch(
                                    checked = isPart2On,
                                    onCheckedChange = { checked ->
                                        onUpdateVoiceCastingConfig(
                                            effectiveCastingConfig.copy(
                                                engineType = activeEngine,
                                                part2CharacterVoicesEnabled = checked
                                            ),
                                            false
                                        )
                                        if (checked && !readerPrefs.characterVoicesEnabled) {
                                            onToggleCharacterVoicesEnabled(true)
                                        }
                                    },
                                    accentColor = IosBlue,
                                    modifier = Modifier
                                        .scale(0.86f)
                                        .testTag("voice_casting_part2_toggle")
                                )
                            }

                            if (topSevenCharacters.isEmpty()) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .alpha(if (isPart2On) 1f else 0.50f)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(cardBg)
                                        .border(1.dp, borderCol.copy(alpha = 0.35f), RoundedCornerShape(10.dp))
                                        .padding(horizontal = 10.dp, vertical = 10.dp)
                                ) {
                                    Text(
                                        text = "Chưa có dữ liệu nhân vật cho sách này. Hãy bấm nút \"Quét giọng nhân vật và giọng nam nữ\" phía trên để quét toàn bộ hội thoại.",
                                        fontSize = 10.5.sp,
                                        color = secondaryInk
                                    )
                                }
                            } else {
                                topSevenCharacters.forEachIndexed { idx, character ->
                                    var expandedMenu by remember(character.name, activeEngine) { mutableStateOf(false) }
                                    val assignedVoiceId = effectiveCastingConfig.characterVoiceIds[character.name]
                                        ?.takeIf { it.isNotBlank() }
                                    val fallbackGenderLabel = if (!isPart1On) {
                                        "Giọng dẫn truyện"
                                    } else {
                                        when (character.gender) {
                                            CharacterGender.MALE -> "Mặc định (Nam)"
                                            CharacterGender.FEMALE -> "Mặc định (Nữ)"
                                            CharacterGender.UNKNOWN -> "Theo Nam/Nữ"
                                        }
                                    }
                                    val buttonText = if (assignedVoiceId != null) {
                                        voiceShortLabelForId(assignedVoiceId)
                                    } else {
                                        fallbackGenderLabel
                                    }
                                    val sortedVoicesForChar = remember(character.gender, activeEngineVoices) {
                                        orderedVoicesForGender(character.gender)
                                    }

                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .alpha(if (isPart2On) 1f else 0.50f)
                                            .padding(vertical = 3.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(24.dp)
                                                .clip(CircleShape)
                                                .background(
                                                    when (character.gender) {
                                                        CharacterGender.FEMALE -> IosOrange.copy(alpha = 0.16f)
                                                        else -> IosBlue.copy(alpha = 0.14f)
                                                    }
                                                )
                                                .border(1.dp, borderCol.copy(alpha = 0.45f), CircleShape),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Text(
                                                text = "${idx + 1}",
                                                fontSize = 10.sp,
                                                fontWeight = FontWeight.ExtraBold,
                                                color = when (character.gender) {
                                                    CharacterGender.FEMALE -> IosOrange
                                                    else -> IosBlue
                                                }
                                            )
                                        }

                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = "${character.name} • ${character.displayTurnCount} lượt",
                                                fontSize = 11.5.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = primaryInk,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                text = when (character.gender) {
                                                    CharacterGender.MALE -> "Nhận diện: Thoại Nam"
                                                    CharacterGender.FEMALE -> "Nhận diện: Thoại Nữ"
                                                    CharacterGender.UNKNOWN -> "Tự nhận diện theo ngữ cảnh thoại"
                                                },
                                                fontSize = 9.sp,
                                                color = secondaryInk,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }

                                        Box {
                                            NeoBrutalistPressBox(
                                                onClick = { expandedMenu = true },
                                                isPill = true,
                                                shadowOffset = 2.dp,
                                                pressDepth = 1.5.dp,
                                                borderWidth = 1.5.dp,
                                                containerColor = if (assignedVoiceId != null) {
                                                    IosBlue.copy(alpha = 0.12f)
                                                } else {
                                                    cardBg
                                                },
                                                borderColor = borderCol,
                                                shadowColor = neoHardShadowColor(),
                                                modifier = Modifier
                                                    .widthIn(min = 104.dp, max = 148.dp)
                                                    .testTag("character_voice_selector_$idx")
                                            ) {
                                                Row(
                                                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 6.dp),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                                                ) {
                                                    Icon(
                                                        imageVector = Icons.Rounded.Person,
                                                        contentDescription = null,
                                                        tint = if (assignedVoiceId != null) IosBlue else secondaryInk,
                                                        modifier = Modifier.size(12.dp)
                                                    )
                                                    Text(
                                                        text = buttonText,
                                                        fontSize = 10.5.sp,
                                                        fontWeight = FontWeight.Bold,
                                                        color = primaryInk,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis,
                                                        modifier = Modifier.weight(1f, fill = false)
                                                    )
                                                    Icon(
                                                        imageVector = Icons.Rounded.KeyboardArrowDown,
                                                        contentDescription = "Chọn giọng cho ${character.name}",
                                                        tint = secondaryInk,
                                                        modifier = Modifier.size(14.dp)
                                                    )
                                                }
                                            }

                                            Neo3DDropdownMenu(
                                                expanded = expandedMenu,
                                                onDismissRequest = { expandedMenu = false },
                                                containerColor = itemBg
                                            ) {
                                                Column(
                                                    modifier = Modifier
                                                        .widthIn(min = 210.dp, max = 260.dp)
                                                        .heightIn(max = 280.dp)
                                                        .verticalScroll(rememberScrollState())
                                                ) {
                                                    DropdownMenuItem(
                                                        text = {
                                                            Row(
                                                                verticalAlignment = Alignment.CenterVertically,
                                                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                                                            ) {
                                                                Text(
                                                                    text = if (isPart1On) {
                                                                        "Mặc định (theo giọng Nam/Nữ)"
                                                                    } else {
                                                                        "Mặc định (Giọng dẫn truyện)"
                                                                    },
                                                                    fontSize = 11.5.sp,
                                                                    fontWeight = if (assignedVoiceId == null) FontWeight.Bold else FontWeight.Normal,
                                                                    color = if (assignedVoiceId == null) IosBlue else primaryInk,
                                                                    modifier = Modifier.weight(1f)
                                                                )
                                                                if (assignedVoiceId == null) {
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
                                                            val updatedMap = LinkedHashMap(effectiveCastingConfig.characterVoiceIds)
                                                            updatedMap.remove(character.name)
                                                            onUpdateVoiceCastingConfig(
                                                                effectiveCastingConfig.copy(
                                                                    engineType = activeEngine,
                                                                    characterVoiceIds = updatedMap
                                                                ),
                                                                false
                                                            )
                                                            expandedMenu = false
                                                        }
                                                    )

                                                    HorizontalDivider(thickness = 0.6.dp, color = borderCol.copy(alpha = 0.2f))

                                                    sortedVoicesForChar.forEach { voiceOption ->
                                                        val isSelected = assignedVoiceId == voiceOption.id
                                                        DropdownMenuItem(
                                                            text = {
                                                                Row(
                                                                    verticalAlignment = Alignment.CenterVertically,
                                                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                                                ) {
                                                                    Text(
                                                                        text = voiceOption.label,
                                                                        fontSize = 12.sp,
                                                                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                                                                        color = if (isSelected) IosBlue else primaryInk,
                                                                        maxLines = 1,
                                                                        overflow = TextOverflow.Ellipsis,
                                                                        modifier = Modifier.weight(1f)
                                                                    )
                                                                    Text(
                                                                        text = voiceOption.badge,
                                                                        fontSize = 9.5.sp,
                                                                        fontWeight = FontWeight.Bold,
                                                                        color = if (voiceOption.isCustom) IosOrange else secondaryInk
                                                                    )
                                                                    if (isSelected) {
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
                                                                val updatedMap = LinkedHashMap(effectiveCastingConfig.characterVoiceIds)
                                                                updatedMap[character.name] = voiceOption.id
                                                                onUpdateVoiceCastingConfig(
                                                                    effectiveCastingConfig.copy(
                                                                        engineType = activeEngine,
                                                                        characterVoiceIds = updatedMap
                                                                    ),
                                                                    false
                                                                )
                                                                expandedMenu = false
                                                            }
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }

                                    if (idx < topSevenCharacters.lastIndex) {
                                        HorizontalDivider(thickness = 0.5.dp, color = borderCol.copy(alpha = 0.2f))
                                    }
                                }
                            }
                        }

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 4.dp),
                            horizontalArrangement = Arrangement.End
                        ) {
                            NeoBrutalistPressBox(
                                onClick = {
                                    onUpdateVoiceCastingConfig(effectiveCastingConfig, true)
                                },
                                isPill = true,
                                shadowOffset = 3.dp,
                                pressDepth = 2.dp,
                                borderWidth = 1.5.dp,
                                containerColor = IosBlue,
                                borderColor = borderCol,
                                shadowColor = neoHardShadowColor(),
                                modifier = Modifier.testTag("character_voice_ok_button")
                            ) {
                                Text(
                                    text = "OK",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White,
                                    modifier = Modifier.padding(horizontal = 24.dp, vertical = 7.dp)
                                )
                            }
                        }
                    }
                }
            }

        }
    }
}

@Composable
private fun CollapsibleAmbientSoundDropdown(
    readerPrefs: ReaderPreferences,
    customAmbientTracks: List<CustomAmbientTrack>,
    onSelectAmbientSound: (AmbientSoundTrack) -> Unit,
    onSelectCustomAmbient: (String) -> Unit,
    onImportCustomAmbientClick: () -> Unit,
    onDeleteCustomAmbient: (String) -> Unit,
    onChangeAmbientVolume: (Float) -> Unit,
    onToggleAmbientEnabled: (Boolean) -> Unit = {},
    embeddedInCard: Boolean,
    modifier: Modifier = Modifier
) {
    val cardBg = neoSecondaryPaperColor()
    val itemBg = neoPaperSurfaceColor()
    val borderCol = neoInkBorderColor()
    val shadowCol = neoHardShadowColor()
    val primaryInk = MaterialTheme.colorScheme.onSurface
    val secondaryInk = MaterialTheme.colorScheme.onSurfaceVariant

    var expanded by remember { mutableStateOf(false) }
    val arrowRotation by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        label = "ambient_dropdown_arrow_rotation"
    )

    val isAmbientOn = readerPrefs.autoPlayAmbientWithAudio && readerPrefs.isAnyAmbientActive
    val activeCustomTrack = remember(readerPrefs.selectedCustomAmbientId, customAmbientTracks) {
        val id = readerPrefs.selectedCustomAmbientId
        if (id.isNullOrBlank()) null else customAmbientTracks.firstOrNull { it.id == id }
    }
    val activeTitle = if (!isAmbientOn) {
        "Đang tắt"
    } else {
        activeCustomTrack?.displayName ?: readerPrefs.ambientSound.label
    }
    val activeSubtitle = if (!isAmbientOn) {
        "Bật nút gạt hoặc chạm để chọn âm thanh nền"
    } else if (activeCustomTrack != null) {
        "Nhạc nền đã import (lặp liên tục)"
    } else {
        readerPrefs.ambientSound.subtitle
    }
    val activeIcon = when {
        !isAmbientOn -> Icons.Rounded.VolumeOff
        activeCustomTrack != null -> Icons.Rounded.AudioFile
        readerPrefs.ambientSound == AmbientSoundTrack.NONE -> Icons.Rounded.VolumeOff
        readerPrefs.ambientSound == AmbientSoundTrack.EVENING_PIANO -> Icons.Rounded.MusicNote
        readerPrefs.ambientSound == AmbientSoundTrack.SOFT_PIANO -> Icons.Rounded.Favorite
        readerPrefs.ambientSound == AmbientSoundTrack.SERENE_MELODY -> Icons.Rounded.Headphones
        else -> Icons.Rounded.GraphicEq
    }

    val containerModifier = if (embeddedInCard) {
        modifier.fillMaxWidth()
    } else {
        modifier
            .fillMaxWidth()
            .padding(end = 3.dp, bottom = 3.dp)
            .neoHardOffsetShadow(cornerRadius = 14.dp, offsetX = 3.dp, offsetY = 3.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(itemBg)
            .border(1.5.dp, borderCol, RoundedCornerShape(14.dp))
            .padding(10.dp)
    }

    Column(
        modifier = containerModifier,
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        if (embeddedInCard) {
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
                        imageVector = Icons.Rounded.MusicNote,
                        contentDescription = null,
                        tint = IosBlue,
                        modifier = Modifier.size(15.dp)
                    )
                    Text(
                        text = "Âm thanh nền",
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = primaryInk
                    )
                }
                LiquidDropletSwitch(
                    checked = isAmbientOn,
                    onCheckedChange = onToggleAmbientEnabled,
                    accentColor = IosBlue,
                    modifier = Modifier
                        .scale(0.82f)
                        .testTag("reader_ambient_toggle_switch")
                )
            }
        }

        // Thanh bấm xổ danh sách âm thanh nền
        NeoBrutalistPressBox(
            onClick = { expanded = !expanded },
            isPill = false,
            cornerRadius = 12.dp,
            shadowOffset = 2.dp,
            pressDepth = 1.6.dp,
            borderWidth = 1.4.dp,
            containerColor = if (embeddedInCard) itemBg else cardBg,
            borderColor = borderCol,
            shadowColor = shadowCol,
            contentAlignment = Alignment.CenterStart,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("ambient_sound_dropdown_trigger")
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 9.dp),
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
                            .size(26.dp)
                            .clip(CircleShape)
                            .background(if (isAmbientOn) IosBlue else cardBg)
                            .border(1.dp, borderCol, CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = activeIcon,
                            contentDescription = null,
                            tint = if (isAmbientOn) Color.White else secondaryInk,
                            modifier = Modifier.size(14.dp)
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = activeTitle,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = primaryInk,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = activeSubtitle,
                            fontSize = 10.sp,
                            color = secondaryInk,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Icon(
                    imageVector = Icons.Rounded.KeyboardArrowDown,
                    contentDescription = if (expanded) "Thu gọn danh sách âm thanh nền" else "Mở danh sách âm thanh nền",
                    tint = IosBlue,
                    modifier = Modifier
                        .size(18.dp)
                        .rotate(arrowRotation)
                )
            }
        }

        // Danh sách âm thanh nền xổ ra khi ấn vào
        AnimatedVisibility(
            visible = expanded,
            enter = expandVertically() + fadeIn(),
            exit = shrinkVertically() + fadeOut()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(if (embeddedInCard) itemBg else cardBg)
                    .border(1.2.dp, borderCol.copy(alpha = 0.5f), RoundedCornerShape(12.dp))
                    .padding(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                val tracks = remember {
                    AmbientSoundTrack.entries.filter { it != AmbientSoundTrack.NONE }
                }
                val activeAmbientKey = if (!isAmbientOn) {
                    null
                } else {
                    readerPrefs.selectedCustomAmbientId?.takeIf { it.isNotBlank() }
                        ?: "builtin_${readerPrefs.ambientSound.storageKey}"
                }
                LiquidDropletSelectionContainer(
                    selectedKey = activeAmbientKey,
                    accentColor = IosBlue,
                    cornerRadius = 11.dp,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        tracks.forEach { track ->
                            val selected = isAmbientOn &&
                                readerPrefs.selectedCustomAmbientId.isNullOrBlank() &&
                                readerPrefs.ambientSound == track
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
                                    .liquidDropletOption("builtin_${track.storageKey}")
                                    .clip(RoundedCornerShape(11.dp))
                                    .background(if (selected) Color.Transparent else cardBg)
                                    .border(
                                        width = 1.dp,
                                        color = if (selected) borderCol.copy(alpha = 0.25f) else borderCol,
                                        shape = RoundedCornerShape(11.dp)
                                    )
                                    .clickable(
                                        interactionSource = remember { MutableInteractionSource() },
                                        indication = null
                                    ) { onSelectAmbientSound(track) }
                                    .padding(horizontal = 10.dp, vertical = 8.dp)
                                    .testTag("ambient_track_${track.storageKey}"),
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
                                            .size(26.dp)
                                            .clip(CircleShape)
                                            .background(if (selected) IosBlue else itemBg)
                                            .border(1.dp, borderCol, CircleShape),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = trackIcon,
                                            contentDescription = null,
                                            tint = if (selected) Color.White else secondaryInk,
                                            modifier = Modifier.size(14.dp)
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
                                if (selected) {
                                    Icon(
                                        imageVector = Icons.Rounded.Check,
                                        contentDescription = "Đang chọn",
                                        tint = IosBlue,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }
                        }

                        customAmbientTracks.forEach { customTrack ->
                            val selected = isAmbientOn && readerPrefs.selectedCustomAmbientId == customTrack.id
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .liquidDropletOption(customTrack.id)
                                    .clip(RoundedCornerShape(11.dp))
                                    .background(if (selected) Color.Transparent else cardBg)
                                    .border(
                                        width = 1.dp,
                                        color = if (selected) borderCol.copy(alpha = 0.25f) else borderCol,
                                        shape = RoundedCornerShape(11.dp)
                                    )
                                    .clickable(
                                        interactionSource = remember { MutableInteractionSource() },
                                        indication = null
                                    ) { onSelectCustomAmbient(customTrack.id) }
                                    .padding(horizontal = 10.dp, vertical = 8.dp)
                                    .testTag("ambient_custom_track_${customTrack.id}"),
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
                                            .size(26.dp)
                                            .clip(CircleShape)
                                            .background(if (selected) IosBlue else itemBg)
                                            .border(1.dp, borderCol, CircleShape),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.AudioFile,
                                            contentDescription = null,
                                            tint = if (selected) Color.White else IosBlue,
                                            modifier = Modifier.size(14.dp)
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
                                            text = "Nhạc nền đã import (lặp liên tục)",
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
                                    if (selected) {
                                        Icon(
                                            imageVector = Icons.Rounded.Check,
                                            contentDescription = "Đang chọn",
                                            tint = IosBlue,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                    TwoTapDeleteIconButton(
                                        onConfirmedDelete = { onDeleteCustomAmbient(customTrack.id) },
                                        contentDescription = "Xóa nhạc nền ${customTrack.displayName}",
                                        key = customTrack.id,
                                        iconSize = 15.dp,
                                        borderColor = borderCol,
                                        modifier = Modifier.testTag("ambient_custom_delete_${customTrack.id}")
                                    )
                                }
                            }
                        }
                    }
                }

                NeoBrutalistPressBox(
                    onClick = onImportCustomAmbientClick,
                    isPill = true,
                    shadowOffset = 2.5.dp,
                    pressDepth = 1.8.dp,
                    borderWidth = 1.5.dp,
                    containerColor = cardBg,
                    borderColor = borderCol,
                    shadowColor = shadowCol,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(36.dp)
                        .testTag("reader_import_ambient_button")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.UploadFile,
                            contentDescription = null,
                            tint = IosBlue,
                            modifier = Modifier.size(15.dp)
                        )
                        Text(
                            text = "+ Import nhạc nền (.mp3 / .m4a / .wav)",
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = primaryInk,
                            maxLines = 1,
                            softWrap = true,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                    }
                }
            }
        }

        AnimatedVisibility(visible = isAmbientOn) {
            LiquidDropletSlider(
                label = "Âm lượng nền",
                value = readerPrefs.ambientVolume,
                onValueChange = onChangeAmbientVolume,
                valueRange = LibraryManager.MIN_AMBIENT_VOLUME..LibraryManager.MAX_AMBIENT_VOLUME,
                stepDelta = LibraryManager.STEP_AMBIENT_VOLUME,
                valueFormatter = { "${LibraryManager.ambientVolumeToPercent(it)}%" },
                accentColor = IosBlue,
                modifier = Modifier
                    .padding(top = 2.dp)
                    .testTag("ambient_volume_slider")
            )
        }
    }
}

@Composable
private fun AudioSectionBlock(
    icon: ImageVector,
    title: String,
    subtitle: String,
    trailingAction: (@Composable () -> Unit)? = null,
    content: @Composable () -> Unit
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(7.dp)
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = IosBlue,
                    modifier = Modifier.size(16.dp)
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = title,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (subtitle.isNotBlank()) {
                        Text(
                            text = subtitle,
                            fontSize = 10.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
            if (trailingAction != null) {
                Spacer(modifier = Modifier.width(8.dp))
                trailingAction()
            }
        }
        content()
    }
}

@Composable
private fun DefaultGenderVoiceRow(
    genderLabel: String,
    accentColor: Color,
    selectedVoiceId: String,
    selectedVoiceLabel: String,
    voices: List<EngineVoiceChoice>,
    cardBg: Color,
    itemBg: Color,
    borderCol: Color,
    primaryInk: Color,
    secondaryInk: Color,
    testTagName: String,
    onSelectVoice: (String) -> Unit
) {
    var expanded by remember(genderLabel, voices.size) { mutableStateOf(false) }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(11.dp))
            .background(cardBg)
            .border(1.2.dp, borderCol.copy(alpha = 0.7f), RoundedCornerShape(11.dp))
            .padding(horizontal = 10.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            modifier = Modifier.weight(1f),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(26.dp)
                    .clip(CircleShape)
                    .background(accentColor.copy(alpha = 0.16f))
                    .border(1.dp, borderCol.copy(alpha = 0.55f), CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.Person,
                    contentDescription = null,
                    tint = accentColor,
                    modifier = Modifier.size(14.dp)
                )
            }
            Text(
                text = genderLabel,
                fontSize = 12.sp,
                fontWeight = FontWeight.ExtraBold,
                color = primaryInk,
                maxLines = 1,
                softWrap = true,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
        }

        Box {
            NeoBrutalistPressBox(
                onClick = { expanded = true },
                isPill = true,
                shadowOffset = 2.dp,
                pressDepth = 1.5.dp,
                borderWidth = 1.5.dp,
                containerColor = itemBg,
                borderColor = borderCol,
                shadowColor = neoHardShadowColor(),
                modifier = Modifier
                    .widthIn(min = 120.dp, max = 165.dp)
                    .testTag(testTagName)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = selectedVoiceLabel,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = primaryInk,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    Icon(
                        imageVector = Icons.Rounded.KeyboardArrowDown,
                        contentDescription = "Chọn $genderLabel",
                        tint = accentColor,
                        modifier = Modifier.size(15.dp)
                    )
                }
            }

            Neo3DDropdownMenu(
                expanded = expanded,
                onDismissRequest = { expanded = false },
                containerColor = itemBg
            ) {
                Column(
                    modifier = Modifier
                        .widthIn(min = 200.dp, max = 250.dp)
                        .heightIn(max = 280.dp)
                        .verticalScroll(rememberScrollState())
                ) {
                    voices.forEach { voiceOption ->
                        val isSelected = voiceOption.id == selectedVoiceId
                        DropdownMenuItem(
                            text = {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(
                                        text = voiceOption.label,
                                        fontSize = 12.sp,
                                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                                        color = if (isSelected) IosBlue else primaryInk,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Text(
                                        text = voiceOption.badge,
                                        fontSize = 9.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = if (voiceOption.isCustom) IosOrange else secondaryInk
                                    )
                                    if (isSelected) {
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
                                onSelectVoice(voiceOption.id)
                                expanded = false
                            }
                        )
                    }
                }
            }
        }
    }
}

