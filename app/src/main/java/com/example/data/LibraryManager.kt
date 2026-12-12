package com.example.data

import android.content.Context
import android.content.SharedPreferences
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ImageDecoder
import android.graphics.Typeface
import android.graphics.pdf.PdfRenderer
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import com.example.audio.AmbientSoundTrack
import com.example.audio.CharacterGender
import com.example.audio.CharacterScanSummary
import com.example.audio.DetectedCharacter
import com.example.audio.StoryCharacterScanner
import com.example.audio.VietnameseTtsTextNormalizer
import com.example.audio.vieneu.VieNeuVoiceMeta
import com.example.pipeline.EpubMetadata
import com.example.pipeline.EpubMetadataEditor
import com.example.pipeline.EpubWorkspaceManager
import com.example.pipeline.FilePathResolver
import com.example.pipeline.InputFileType
import com.example.pipeline.MultiFormatBookConverter
import com.example.pipeline.PdfToXhtmlConverter
import com.example.pipeline.SourceFileInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import org.jsoup.Jsoup
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.UUID

/**
 * Lightweight library book metadata persisted in `filesDir/book_library/library_index.json`.
 * Chapter text is NEVER stored in the index — it is stored per-chapter on disk and loaded
 * on demand to guarantee smooth performance on 4GB RAM devices.
 */
enum class BookReadingStatus(val storageKey: String, val label: String) {
    READING("reading", "Đang đọc"),
    COMPLETED("completed", "Hoàn thành"),
    READ_LATER("read_later", "Để sau");

    companion object {
        fun fromKey(key: String?): BookReadingStatus {
            return entries.firstOrNull { it.storageKey == key } ?: READING
        }
    }
}

data class LibraryBook(
    val id: String,
    val title: String,
    val author: String,
    val sourceType: String, // "EPUB", "PDF", "TXT", "MOBI", "AZW3", "FB2", "CBZ", "CBR"
    val coverPath: String?,
    val chapterCount: Int,
    val addedAtMillis: Long,
    val lastOpenedAtMillis: Long = 0L,
    val lastChapterIndex: Int = 0,
    val lastParagraphIndex: Int = 0,
    val lastCharOffset: Int = 0,
    val lastVerticalScrollOffsetPx: Int = 0,
    val lastAudioChapterIndex: Int = -1,
    val lastAudioParagraphIndex: Int = 0,
    val lastAudioCharOffset: Int = 0,
    val readingMode: String = LibraryManager.READING_MODE_TEXT,
    val genre: String = "",
    val isWebScraped: Boolean = false,
    val lastWebScrapedAtMillis: Long = 0L,
    val readingStatus: BookReadingStatus = BookReadingStatus.READING
) {
    val isComic: Boolean
        get() = readingMode == LibraryManager.READING_MODE_COMIC_IMAGE ||
            sourceType.equals("CBZ", ignoreCase = true) ||
            sourceType.equals("CBR", ignoreCase = true)

    val isNativePdf: Boolean
        get() = readingMode == LibraryManager.READING_MODE_NATIVE_PDF
}

data class ExportableBookSpec(
    val file: File,
    val extension: String,
    val mimeType: String,
    val suggestedFileName: String
)

/**
 * User-created book collection inside Apple Books style Library.
 */
data class BookCollection(
    val id: String,
    val name: String,
    val createdAtMillis: Long,
    val bookIds: List<String> = emptyList(),
    val colorArgb: Long? = null
)

/**
 * External offline audiobook audio file imported by user into the "Sách nói" section.
 */
data class ExternalAudiobookItem(
    val id: String,
    val title: String,
    val author: String,
    val genre: String = "Sách nói",
    val coverPath: String? = null,
    val readingStatus: BookReadingStatus = BookReadingStatus.READING,
    val filePath: String,
    val durationMs: Long,
    val positionMs: Long = 0L,
    val addedAtMillis: Long
)

/**
 * Independent collection exclusively for Audiobooks ("Sách nói"), completely separate from ebook collections.
 */
data class AudiobookCollection(
    val id: String,
    val name: String,
    val createdAtMillis: Long,
    val audiobookIds: List<String> = emptyList(),
    val colorArgb: Long? = null
)

data class LibraryChapterMeta(
    val index: Int,
    val title: String,
    val fileName: String
)

data class LibraryChapterContent(
    val index: Int,
    val title: String,
    val paragraphs: List<String>
)

data class ReaderBookmarkItem(
    val id: String,
    val chapterIndex: Int,
    val chapterTitle: String,
    val paragraphIndex: Int,
    val excerpt: String,
    val createdAtMillis: Long
)

data class ReaderNoteItem(
    val id: String,
    val chapterIndex: Int,
    val chapterTitle: String,
    val paragraphIndex: Int,
    val excerpt: String,
    val noteText: String,
    val createdAtMillis: Long
)

data class BookIllustrationItem(
    val chapterIndex: Int,
    val chapterTitle: String,
    val paragraphIndex: Int,
    val absolutePath: String,
    val caption: String
)

enum class ReaderPaperTheme(val storageKey: String, val label: String) {
    CLASSIC_SAMPLE("classic_sample", "Giấy cổ chiều sâu"),
    BOOK_BROWN("book_brown", "Giấy cổ điển"),
    WARM_CREAM("warm_cream", "Giấy vàng ấm"),
    PURE_WHITE("pure_white", "Giấy ngà sáng"),
    EINK_WHITE("eink_white", "Giấy trắng"),
    DARK_NIGHT("dark_night", "Nền tối"),
    VINTAGE_FLORAL("vintage_floral", "Giấy cổ hoa văn"),
    OLD_BOOK_PAPER("old_book_paper", "Sách giấy cũ"),
    YELLOWED_BOOK_PAPER("yellowed_book_paper", "Sách ngả vàng"),
    AGED_BOOK_PAPER("aged_book_paper", "Sách tuổi"),
    MULBERRY_BOOK_PAPER("mulberry_book_paper", "Sách dâu tằm"),
    ANTIQUE_PARCHMENT("antique_parchment", "Giấy sách cổ"),
    MATCHA_CELADON("matcha_celadon", "Trà xanh ngọc"),
    SAKURA_SILK("sakura_silk", "Lụa hồng đào"),
    MIST_SLATE_BLUE("mist_slate_blue", "Sương lam mịn"),
    MIDNIGHT_INDIGO("midnight_indigo", "Đêm xanh mực"),
    CUSTOM_IMAGE("custom_image", "Ảnh nền tùy chỉnh");

    val isDarkPaper: Boolean
        get() = this == DARK_NIGHT || this == MIDNIGHT_INDIGO

    companion object {
        fun fromKey(key: String?): ReaderPaperTheme {
            if (key == "open_book") return OLD_BOOK_PAPER
            return entries.firstOrNull { it.storageKey == key } ?: CLASSIC_SAMPLE
        }
    }
}

enum class ReaderFontWeight(
    val storageKey: String,
    val label: String,
    val numericWeight: Int
) {
    LIGHT("light", "Mảnh", 300),
    REGULAR("regular", "Đậm vừa", 400),
    SEMI_BOLD("semibold", "Đậm", 600);

    companion object {
        fun fromKey(key: String?): ReaderFontWeight = when (key) {
            "light" -> LIGHT
            "regular", "medium" -> REGULAR
            "semibold", "bold" -> SEMI_BOLD
            else -> LIGHT
        }
    }
}

/**
 * Curated Offline Vietnamese TTS voice profiles (3 Female, 3 Male) supporting
 * per-voice custom pitch tuning, Narrator assignment, and Character role assignment.
 */
enum class ReaderVoiceProfile(
    val storageKey: String,
    val shortLabel: String,
    val displayName: String,
    val pitch: Float,
    val rateFactor: Float,
    val isMale: Boolean,
    val slotIndex: Int
) {
    FEMALE_1(
        storageKey = "female_1",
        shortLabel = "Nữ 1",
        displayName = "Nữ 1 • Dịu dàng",
        pitch = 1.04f,
        rateFactor = 1.00f,
        isMale = false,
        slotIndex = 0
    ),
    FEMALE_2(
        storageKey = "female_2",
        shortLabel = "Nữ 2",
        displayName = "Nữ 2 • Trong trẻo",
        pitch = 1.18f,
        rateFactor = 1.02f,
        isMale = false,
        slotIndex = 1
    ),
    FEMALE_3(
        storageKey = "female_3",
        shortLabel = "Nữ 3",
        displayName = "Nữ 3 • Trầm ấm",
        pitch = 0.90f,
        rateFactor = 0.97f,
        isMale = false,
        slotIndex = 2
    ),
    MALE_1(
        storageKey = "male_1",
        shortLabel = "Nam 1",
        displayName = "Nam 1 • Trầm ấm",
        pitch = 0.80f,
        rateFactor = 0.96f,
        isMale = true,
        slotIndex = 0
    ),
    MALE_2(
        storageKey = "male_2",
        shortLabel = "Nam 2",
        displayName = "Nam 2 • Thanh niên",
        pitch = 0.94f,
        rateFactor = 1.01f,
        isMale = true,
        slotIndex = 1
    ),
    MALE_3(
        storageKey = "male_3",
        shortLabel = "Nam 3",
        displayName = "Nam 3 • Trầm sâu",
        pitch = 0.68f,
        rateFactor = 0.93f,
        isMale = true,
        slotIndex = 2
    );

    fun next(): ReaderVoiceProfile {
        val list = entries
        return list[(ordinal + 1) % list.size]
    }

    companion object {
        fun fromKey(key: String?): ReaderVoiceProfile {
            return entries.firstOrNull { it.storageKey == key } ?: FEMALE_1
        }
    }
}

enum class ReaderScrollDirection(val storageKey: String, val label: String) {
    VERTICAL("vertical", "Cuộn dọc"),
    HORIZONTAL("horizontal", "Chạm lật trang");

    companion object {
        fun fromKey(key: String?): ReaderScrollDirection {
            return entries.firstOrNull { it.storageKey == key } ?: VERTICAL
        }
    }
}

/**
 * 6 hiệu ứng chuyển trang khi chạm lật trang trong trình đọc sách.
 */
enum class HorizontalPageEffect(
    val storageKey: String,
    val label: String,
    val subtitle: String
) {
    PAGE_CURL("page_curl", "Lật trang giấy 3D", "Cong mép giấy và đổ bóng gáy sách chân thực"),
    SLIDE("slide", "Đẩy ngang", "Trang mới đẩy trang cũ sang bên mượt mà"),
    COVER("cover", "Chồng trang", "Trang mới trượt đè lên trang cũ kèm bóng mờ"),
    FLIP_3D("flip_3d", "Gập trang 3D", "Gập đôi trang sách 3D theo trục giữa"),
    FADE("fade", "Mờ dần", "Chuyển trang hòa tan êm dịu tại chỗ"),
    NONE("none", "Không hiệu ứng", "Chuyển trang tức thì, không chuyển động");

    companion object {
        fun fromKey(key: String?): HorizontalPageEffect {
            return when (key) {
                "book_flip" -> PAGE_CURL
                "tap_fade" -> FADE
                else -> entries.firstOrNull { it.storageKey == key } ?: PAGE_CURL
            }
        }
    }
}

/**
 * Bộ máy đọc sách nói: TTS Hệ thống hoặc VieNeu-TTS v3 Turbo (AI 48 kHz).
 */
enum class TtsEngineType(
    val storageKey: String,
    val label: String,
    val subtitle: String
) {
    SYSTEM_TTS("system_tts", "TTS Hệ thống", "Giọng đọc Offline gốc trên thiết bị"),
    VIENEU_TURBO("vieneu_turbo", "VieNeu v3 Turbo", "Giọng AI cao cấp (ONNX 48 kHz)");

    val isVieNeu: Boolean
        get() = this == VIENEU_TURBO

    companion object {
        fun fromKey(key: String?): TtsEngineType {
            if (key == "vieneu_nano") return VIENEU_TURBO
            return entries.firstOrNull { it.storageKey == key } ?: SYSTEM_TTS
        }
    }
}

/**
 * Cấu hình phân vai giọng đọc khóa chặt theo đúng 1 Engine duy nhất ([TtsEngineType]):
 * - Phần 1: [defaultMaleVoiceId] và [defaultFemaleVoiceId] (giọng Nam/Nữ mặc định cho thoại phụ hoặc chưa nêu tên).
 * - Phần 2: [characterVoiceIds] (gán giọng riêng cho tối đa 7 nhân vật thoại nhiều nhất; rỗng = theo giọng Nam/Nữ).
 * Khi [engineType] == VIENEU_TURBO: mọi ID đều là tên giọng VieNeu (có sẵn hoặc tự tạo).
 * Khi [engineType] == SYSTEM_TTS: mọi ID đều là storageKey của [ReaderVoiceProfile].
 */
data class BookVoiceCastingConfig(
    val engineType: TtsEngineType = TtsEngineType.SYSTEM_TTS,
    val defaultMaleVoiceId: String = ReaderVoiceProfile.MALE_1.storageKey,
    val defaultFemaleVoiceId: String = ReaderVoiceProfile.FEMALE_1.storageKey,
    val characterVoiceIds: Map<String, String> = emptyMap(),
    val part1GenderVoicesEnabled: Boolean = true,
    val part2CharacterVoicesEnabled: Boolean = true
) {
    val hasAnyCustomAssignment: Boolean
        get() = characterVoiceIds.values.any { it.isNotBlank() }

    companion object {
        const val DEFAULT_VIENEU_MALE = "Hải Đăng"
        const val DEFAULT_VIENEU_FEMALE = "Mỹ Duyên"

        fun defaultMaleVoiceIdFor(
            engineType: TtsEngineType,
            vieNeuVoices: List<VieNeuVoiceMeta> = emptyList()
        ): String {
            return if (engineType.isVieNeu) {
                if (vieNeuVoices.isEmpty()) {
                    DEFAULT_VIENEU_MALE
                } else {
                    vieNeuVoices.firstOrNull { it.name == DEFAULT_VIENEU_MALE }?.name
                        ?: vieNeuVoices.firstOrNull { it.isMale }?.name
                        ?: vieNeuVoices.first().name
                }
            } else {
                ReaderVoiceProfile.MALE_1.storageKey
            }
        }

        fun defaultFemaleVoiceIdFor(
            engineType: TtsEngineType,
            vieNeuVoices: List<VieNeuVoiceMeta> = emptyList()
        ): String {
            return if (engineType.isVieNeu) {
                if (vieNeuVoices.isEmpty()) {
                    DEFAULT_VIENEU_FEMALE
                } else {
                    vieNeuVoices.firstOrNull { it.name == DEFAULT_VIENEU_FEMALE }?.name
                        ?: vieNeuVoices.firstOrNull { it.isFemale }?.name
                        ?: vieNeuVoices.first().name
                }
            } else {
                ReaderVoiceProfile.FEMALE_1.storageKey
            }
        }

        fun defaultForEngine(
            engineType: TtsEngineType,
            vieNeuVoices: List<VieNeuVoiceMeta> = emptyList()
        ): BookVoiceCastingConfig {
            return BookVoiceCastingConfig(
                engineType = engineType,
                defaultMaleVoiceId = defaultMaleVoiceIdFor(engineType, vieNeuVoices),
                defaultFemaleVoiceId = defaultFemaleVoiceIdFor(engineType, vieNeuVoices),
                characterVoiceIds = emptyMap()
            )
        }

        fun isVoiceIdValidForEngine(
            voiceId: String,
            engineType: TtsEngineType,
            vieNeuVoices: List<VieNeuVoiceMeta>
        ): Boolean {
            if (voiceId.isBlank()) return false
            return if (engineType.isVieNeu) {
                if (vieNeuVoices.isEmpty()) {
                    // Reject system profile storage keys when catalog hasn't finished loading yet
                    ReaderVoiceProfile.entries.none { it.storageKey == voiceId }
                } else {
                    vieNeuVoices.any { it.name == voiceId }
                }
            } else {
                ReaderVoiceProfile.entries.any { it.storageKey == voiceId }
            }
        }

        /**
         * Khóa đồng bộ cấu hình phân vai theo [activeEngine]:
         * - Nếu cấu hình lưu từ Engine khác -> tự động đặt lại giọng Nam/Nữ mặc định và xóa các ô gán nhân vật cũ.
         * - Nếu cùng Engine -> kiểm tra từng ID giọng có còn tồn tại trong danh sách hợp lệ hay không.
         */
        fun sanitizeForEngine(
            config: BookVoiceCastingConfig,
            activeEngine: TtsEngineType,
            vieNeuVoices: List<VieNeuVoiceMeta>,
            fallbackMaleId: String = "",
            fallbackFemaleId: String = ""
        ): BookVoiceCastingConfig {
            val validFallbackMale = if (isVoiceIdValidForEngine(fallbackMaleId, activeEngine, vieNeuVoices)) {
                fallbackMaleId
            } else {
                defaultMaleVoiceIdFor(activeEngine, vieNeuVoices)
            }
            val validFallbackFemale = if (isVoiceIdValidForEngine(fallbackFemaleId, activeEngine, vieNeuVoices)) {
                fallbackFemaleId
            } else {
                defaultFemaleVoiceIdFor(activeEngine, vieNeuVoices)
            }

            if (config.engineType != activeEngine) {
                return BookVoiceCastingConfig(
                    engineType = activeEngine,
                    defaultMaleVoiceId = validFallbackMale,
                    defaultFemaleVoiceId = validFallbackFemale,
                    characterVoiceIds = emptyMap(),
                    part1GenderVoicesEnabled = config.part1GenderVoicesEnabled,
                    part2CharacterVoicesEnabled = config.part2CharacterVoicesEnabled
                )
            }

            val safeMale = if (isVoiceIdValidForEngine(config.defaultMaleVoiceId, activeEngine, vieNeuVoices)) {
                config.defaultMaleVoiceId
            } else {
                validFallbackMale
            }
            val safeFemale = if (isVoiceIdValidForEngine(config.defaultFemaleVoiceId, activeEngine, vieNeuVoices)) {
                config.defaultFemaleVoiceId
            } else {
                validFallbackFemale
            }
            val safeChars = LinkedHashMap<String, String>()
            config.characterVoiceIds.forEach { (charName, voiceId) ->
                if (charName.isNotBlank() && isVoiceIdValidForEngine(voiceId, activeEngine, vieNeuVoices)) {
                    safeChars[charName] = voiceId
                }
            }
            return BookVoiceCastingConfig(
                engineType = activeEngine,
                defaultMaleVoiceId = safeMale,
                defaultFemaleVoiceId = safeFemale,
                characterVoiceIds = safeChars,
                part1GenderVoicesEnabled = config.part1GenderVoicesEnabled,
                part2CharacterVoicesEnabled = config.part2CharacterVoicesEnabled
            )
        }
    }
}

enum class ReaderTranslationMode(
    val storageKey: String,
    val label: String,
    val shortLabel: String
) {
    OFF("off", "Tắt (Văn bản gốc)", "Tắt"),
    BILINGUAL("bilingual", "Dịch song ngữ", "Song ngữ"),
    REPLACE("replace", "Dịch đè", "Dịch đè");

    val isActive: Boolean
        get() = this != OFF

    companion object {
        fun fromKey(key: String?): ReaderTranslationMode {
            return entries.firstOrNull { it.storageKey == key } ?: OFF
        }
    }
}

/**
 * Font chữ `.ttf` / `.otf` do người dùng tự nhập vào ứng dụng (lưu offline).
 */
data class CustomImportedFont(
    val id: String,
    val displayName: String,
    val filePath: String
)

/**
 * Nhạc nền âm thanh (`.mp3`, `.m4a`, `.wav`, `.ogg`, `.aac`, `.flac`) do người dùng tự import (lưu offline).
 */
data class CustomAmbientTrack(
    val id: String,
    val displayName: String,
    val filePath: String
)

data class ReaderPreferences(
    val fontSizeSp: Float = 18f,
    val fontId: String = LibraryManager.DEFAULT_FONT_ID,
    val fontWeight: ReaderFontWeight = ReaderFontWeight.LIGHT,
    val paperTheme: ReaderPaperTheme = ReaderPaperTheme.BOOK_BROWN,
    val customPaperBgPath: String? = null,
    val customPaperBgUpdatedAt: Long = 0L,
    val customPaperBgOverlayAlpha: Float = LibraryManager.DEFAULT_CUSTOM_BG_OVERLAY_ALPHA,
    val customPaperBgOverlayDark: Boolean = false,
    val scrollDirection: ReaderScrollDirection = ReaderScrollDirection.VERTICAL,
    val horizontalPageEffect: HorizontalPageEffect = HorizontalPageEffect.PAGE_CURL,
    val pageTurnSpeed: Float = LibraryManager.DEFAULT_PAGE_TURN_SPEED,
    val pageMarginDp: Float = LibraryManager.DEFAULT_PAGE_MARGIN_DP,
    val topMarginDp: Float = LibraryManager.DEFAULT_TOP_MARGIN_DP,
    val bottomMarginDp: Float = LibraryManager.DEFAULT_BOTTOM_MARGIN_DP,
    val lineHeightMultiplier: Float = LibraryManager.DEFAULT_LINE_HEIGHT_MULT,
    val paragraphSpacingDp: Float = LibraryManager.DEFAULT_PARAGRAPH_SPACING_DP,
    val letterSpacingSp: Float = 0.0f,
    val justifyText: Boolean = true,
    val speechRate: Float = 1.0f,
    val voiceProfile: ReaderVoiceProfile = ReaderVoiceProfile.FEMALE_1,
    val customVoicePitches: Map<String, Float> = emptyMap(),
    val characterVoicesEnabled: Boolean = true,
    val ttsEngineType: TtsEngineType = TtsEngineType.SYSTEM_TTS,
    val ambientSound: AmbientSoundTrack = AmbientSoundTrack.NONE,
    val selectedCustomAmbientId: String? = null,
    val ambientVolume: Float = 0.20f,
    val autoPlayAmbientWithAudio: Boolean = true,
    // Nâng cấp TTS Offline: giọng gốc trên máy + chế độ Tùy chỉnh nâng cao (Pitch, Rate, Pause)
    val selectedSystemVoiceName: String? = null,
    val advancedCustomEnabled: Boolean = false,
    val customPitch: Float = LibraryManager.DEFAULT_ADVANCED_PITCH,
    val customSpeechRate: Float = LibraryManager.DEFAULT_ADVANCED_RATE,
    val sentencePauseMs: Int = LibraryManager.DEFAULT_SENTENCE_PAUSE_MS,
    // VieNeu-TTS v3 Nano (ONNX CPU 24 kHz) & v3 Turbo (ONNX CPU 48 kHz)
    val vieNeuVoiceName: String = LibraryManager.DEFAULT_VIENEU_VOICE_NAME,
    val vieNeuTurboVoiceName: String = LibraryManager.DEFAULT_VIENEU_TURBO_VOICE_NAME,
    val vieNeuSteps: Int = LibraryManager.DEFAULT_VIENEU_STEPS,
    val vieNeuCfg: Float = LibraryManager.DEFAULT_VIENEU_CFG,
    val vieNeuClarityBoost: Boolean = LibraryManager.DEFAULT_VIENEU_CLARITY_BOOST,
    // Giọng Nam / Nữ mặc định toàn cục (đồng bộ theo ttsEngineType, tự reset khi đổi Engine)
    val defaultMaleVoiceId: String = "",
    val defaultFemaleVoiceId: String = "",
    // Dịch thuật ngoại tuyến bằng Google ML Kit (Tắt / Dịch song ngữ / Dịch đè)
    val translationMode: ReaderTranslationMode = ReaderTranslationMode.OFF
) {
    val activeVieNeuVoiceName: String
        get() = vieNeuTurboVoiceName

    val isAnyAmbientActive: Boolean
        get() = ambientSound != AmbientSoundTrack.NONE || !selectedCustomAmbientId.isNullOrBlank()
    fun effectivePitchFor(profile: ReaderVoiceProfile): Float {
        return (customVoicePitches[profile.storageKey] ?: profile.pitch)
            .coerceIn(LibraryManager.MIN_VOICE_PITCH, LibraryManager.MAX_VOICE_PITCH)
    }

    /**
     * Độ cao giọng thực tế áp dụng khi đọc:
     * - Nếu bật "Tùy chỉnh nâng cao" và đang đọc bằng giọng người dẫn truyện -> dùng [customPitch] (0.60..1.40).
     * - Nếu đọc phân vai nhân vật khác -> giữ cao độ đặc trưng của hồ sơ nhân vật đó để phân biệt vai.
     */
    fun resolvePlaybackPitch(profile: ReaderVoiceProfile, isCharacterOverride: Boolean = false): Float {
        return if (advancedCustomEnabled && !isCharacterOverride) {
            customPitch.coerceIn(LibraryManager.MIN_ADVANCED_PITCH, LibraryManager.MAX_ADVANCED_PITCH)
        } else {
            effectivePitchFor(profile)
        }
    }

    /**
     * Tốc độ đọc thực tế áp dụng khi phát:
     * - Khi bật "Tùy chỉnh nâng cao" -> dùng trực tiếp [customSpeechRate] (0.70..1.80).
     * - Khi dùng hồ sơ mẫu -> kết hợp [speechRate] * [profile.rateFactor].
     */
    fun resolvePlaybackRate(profile: ReaderVoiceProfile, isCharacterOverride: Boolean = false): Float {
        return if (advancedCustomEnabled && !isCharacterOverride) {
            customSpeechRate.coerceIn(LibraryManager.MIN_ADVANCED_RATE, LibraryManager.MAX_ADVANCED_RATE)
        } else {
            (speechRate * profile.rateFactor).coerceIn(0.65f, 2.20f)
        }
    }
}

/**
 * 100% Offline Book Library & Reading Progress Manager (`filesDir/book_library/`).
 * Extracts titles, compressed mini covers, and per-chapter JSON files for instant low-RAM reading.
 */
class LibraryManager(
    private val libraryRootDir: File,
    private val prefs: SharedPreferences? = null
) {

    constructor(context: Context) : this(
        libraryRootDir = File(context.applicationContext.filesDir, LIBRARY_DIR_NAME),
        prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    )

    private val indexFile: File
        get() = File(libraryRootDir, INDEX_FILE_NAME)

    private val booksRootDir: File
        get() = File(libraryRootDir, BOOKS_SUBDIR)

    // -------------------------------------------------------------------------
    // Index Load / Save (Books + Collections)
    // -------------------------------------------------------------------------

    @Synchronized
    fun loadLibraryIndex(): Pair<List<LibraryBook>, List<BookCollection>> {
        if (!indexFile.exists()) return emptyList<LibraryBook>() to emptyList()
        return runCatching {
            val root = JSONObject(indexFile.readText(Charsets.UTF_8))
            val booksArr = root.optJSONArray("books") ?: JSONArray()
            val books = ArrayList<LibraryBook>(booksArr.length())
            for (i in 0 until booksArr.length()) {
                val obj = booksArr.optJSONObject(i) ?: continue
                val id = obj.optString("id").trim()
                if (id.isEmpty()) continue
                val rawCover = obj.optString("coverPath").takeIf { it.isNotBlank() }
                val validCover = rawCover?.takeIf { File(it).exists() }
                val sourceType = obj.optString("sourceType").ifBlank { "EPUB" }
                val defaultMode = if (sourceType.equals("CBZ", true) || sourceType.equals("CBR", true)) {
                    READING_MODE_COMIC_IMAGE
                } else {
                    READING_MODE_TEXT
                }
                books.add(
                    LibraryBook(
                        id = id,
                        title = obj.optString("title").ifBlank { "Sách chưa đặt tên" },
                        author = obj.optString("author").ifBlank { "Không rõ tác giả" },
                        sourceType = sourceType,
                        coverPath = validCover,
                        chapterCount = obj.optInt("chapterCount", 1).coerceAtLeast(1),
                        addedAtMillis = obj.optLong("addedAtMillis", 0L),
                        lastOpenedAtMillis = obj.optLong("lastOpenedAtMillis", 0L),
                        lastChapterIndex = obj.optInt("lastChapterIndex", 0).coerceAtLeast(0),
                        lastParagraphIndex = obj.optInt("lastParagraphIndex", 0).coerceAtLeast(0),
                        lastCharOffset = obj.optInt("lastCharOffset", 0).coerceAtLeast(0),
                        lastVerticalScrollOffsetPx = obj.optInt("lastVerticalScrollOffsetPx", 0).coerceAtLeast(0),
                        lastAudioChapterIndex = obj.optInt("lastAudioChapterIndex", -1),
                        lastAudioParagraphIndex = obj.optInt("lastAudioParagraphIndex", 0).coerceAtLeast(0),
                        lastAudioCharOffset = obj.optInt("lastAudioCharOffset", 0).coerceAtLeast(0),
                        readingMode = obj.optString("readingMode").ifBlank { defaultMode },
                        genre = obj.optString("genre", "").trim(),
                        isWebScraped = obj.optBoolean("isWebScraped", false),
                        lastWebScrapedAtMillis = obj.optLong("lastWebScrapedAtMillis", 0L),
                        readingStatus = BookReadingStatus.fromKey(obj.optString("readingStatus", ""))
                    )
                )
            }

            val collectionsArr = root.optJSONArray("collections") ?: JSONArray()
            val validBookIds = books.map { it.id }.toSet()
            val collections = ArrayList<BookCollection>(collectionsArr.length())
            for (i in 0 until collectionsArr.length()) {
                val obj = collectionsArr.optJSONObject(i) ?: continue
                val id = obj.optString("id").trim()
                val name = obj.optString("name").trim()
                if (id.isEmpty() || name.isEmpty()) continue
                val idsArr = obj.optJSONArray("bookIds") ?: JSONArray()
                val ids = mutableListOf<String>()
                for (j in 0 until idsArr.length()) {
                    val bid = idsArr.optString(j)
                    if (bid.isNotBlank() && bid in validBookIds && bid !in ids) {
                        ids.add(bid)
                    }
                }
                val colorVal = if (obj.has("colorArgb") && !obj.isNull("colorArgb")) {
                    obj.optLong("colorArgb", 0L).takeIf { it != 0L }
                } else {
                    null
                }
                collections.add(
                    BookCollection(
                        id = id,
                        name = name,
                        createdAtMillis = obj.optLong("createdAtMillis", 0L),
                        bookIds = ids,
                        colorArgb = colorVal
                    )
                )
            }
            sortAllBooks(books) to collections.sortedByDescending { it.createdAtMillis }
        }.getOrDefault(emptyList<LibraryBook>() to emptyList())
    }

    @Synchronized
    private fun saveLibraryIndex(
        books: List<LibraryBook>,
        collections: List<BookCollection>
    ) {
        libraryRootDir.mkdirs()
        val root = JSONObject()
        val booksArr = JSONArray()
        for (book in books) {
            booksArr.put(
                JSONObject().apply {
                    put("id", book.id)
                    put("title", book.title)
                    put("author", book.author)
                    put("sourceType", book.sourceType)
                    put("coverPath", book.coverPath.orEmpty())
                    put("chapterCount", book.chapterCount)
                    put("addedAtMillis", book.addedAtMillis)
                    put("lastOpenedAtMillis", book.lastOpenedAtMillis)
                    put("lastChapterIndex", book.lastChapterIndex)
                    put("lastParagraphIndex", book.lastParagraphIndex)
                    put("lastCharOffset", book.lastCharOffset)
                    put("lastVerticalScrollOffsetPx", book.lastVerticalScrollOffsetPx)
                    put("lastAudioChapterIndex", book.lastAudioChapterIndex)
                    put("lastAudioParagraphIndex", book.lastAudioParagraphIndex)
                    put("lastAudioCharOffset", book.lastAudioCharOffset)
                    put("readingMode", book.readingMode)
                    put("genre", book.genre)
                    put("isWebScraped", book.isWebScraped)
                    put("lastWebScrapedAtMillis", book.lastWebScrapedAtMillis)
                    put("readingStatus", book.readingStatus.storageKey)
                }
            )
        }
        val collectionsArr = JSONArray()
        for (col in collections) {
            val idsArr = JSONArray()
            col.bookIds.forEach { idsArr.put(it) }
            collectionsArr.put(
                JSONObject().apply {
                    put("id", col.id)
                    put("name", col.name)
                    put("createdAtMillis", col.createdAtMillis)
                    put("bookIds", idsArr)
                    if (col.colorArgb != null) {
                        put("colorArgb", col.colorArgb)
                    }
                }
            )
        }
        root.put("books", booksArr)
        root.put("collections", collectionsArr)

        val tmpFile = File(libraryRootDir, "$INDEX_FILE_NAME.tmp")
        tmpFile.writeText(root.toString(), Charsets.UTF_8)
        if (!tmpFile.renameTo(indexFile)) {
            indexFile.writeText(root.toString(), Charsets.UTF_8)
            tmpFile.delete()
        }
    }

    /**
     * Automatically seeds a ready-to-read 3-chapter Vietnamese sample book ("Đêm Trăng Đồi Gió")
     * once so the user can immediately test reading, horizontal page-flip, TTS, 7-character scan,
     * pitch tuning, and ambient sound right inside Thư viện sách.
     */
    @Synchronized
    fun ensureSampleBookSeeded(): Boolean {
        val alreadySeeded = prefs?.getBoolean(KEY_SAMPLE_BOOK_SEEDED_V1, false) == true
        val (existingBooks, _) = loadLibraryIndex()
        if (alreadySeeded || existingBooks.any { it.id == SampleBookSeeder.SAMPLE_BOOK_ID }) {
            return false
        }
        return runCatching {
            val bookId = SampleBookSeeder.SAMPLE_BOOK_ID
            val bookDir = File(booksRootDir, bookId).apply { mkdirs() }
            val chaptersDir = File(bookDir, CHAPTERS_SUBDIR).apply { mkdirs() }

            val coverPath = SampleBookSeeder.generateSampleCoverImage(File(bookDir, COVER_FILE_NAME))
            val tocList = mutableListOf<LibraryChapterMeta>()
            SampleBookSeeder.SAMPLE_CHAPTERS.forEachIndexed { idx, sampleChap ->
                val chapFileName = "chap_%04d.json".format(idx + 1)
                writeChapterJson(
                    file = File(chaptersDir, chapFileName),
                    title = sampleChap.title,
                    paragraphs = sampleChap.paragraphs
                )
                tocList.add(
                    LibraryChapterMeta(
                        index = idx,
                        title = sampleChap.title,
                        fileName = chapFileName
                    )
                )
            }
            writeTocJson(File(bookDir, TOC_FILE_NAME), tocList)

            val sampleBook = LibraryBook(
                id = bookId,
                title = SampleBookSeeder.SAMPLE_BOOK_TITLE,
                author = SampleBookSeeder.SAMPLE_BOOK_AUTHOR,
                sourceType = "EPUB",
                coverPath = coverPath,
                chapterCount = tocList.size,
                addedAtMillis = System.currentTimeMillis()
            )
            registerBookInIndex(sampleBook)
            prefs?.edit()?.putBoolean(KEY_SAMPLE_BOOK_SEEDED_V1, true)?.apply()
            true
        }.getOrDefault(false)
    }

    // -------------------------------------------------------------------------
    // Book Import (EPUB & PDF -> local filesDir/book_library/books/{id}/)
    // -------------------------------------------------------------------------

    suspend fun importBookFromUri(context: Context, uri: Uri): Result<LibraryBook> =
        withContext(Dispatchers.IO) {
            runCatching {
                val source = FilePathResolver.inspectSourceFile(context, uri)
                    ?: throw IllegalArgumentException(
                        "Định dạng chưa hỗ trợ. Hỗ trợ: ${InputFileType.SUPPORTED_EXTENSIONS_LABEL}."
                    )
                if (source.fileType.isComic) {
                    importComicFromUri(context, uri, source).getOrThrow()
                } else {
                    importOriginalTextBookFromUri(context, uri, source).getOrThrow()
                }
            }
        }

    /**
     * Imports a comic archive (`.cbz`, `.cbr`) directly into the Library Image Reader
     * with ZERO text cleaning and ZERO format conversion.
     */
    suspend fun importComicFromUri(
        context: Context,
        uri: Uri,
        source: SourceFileInfo
    ): Result<LibraryBook> = withContext(Dispatchers.IO) {
        runCatching {
            val tempDir = File(context.cacheDir, "lib_comic_import_${System.currentTimeMillis()}").apply {
                mkdirs()
            }
            try {
                val copiedInput = File(tempDir, "input.${source.fileType.extension}")
                FilePathResolver.copyInputToWorkFile(context, source, copiedInput)
                importComicFromFile(
                    comicFile = copiedInput,
                    fileType = source.fileType,
                    fallbackTitle = source.baseNameWithoutExt
                )
            } finally {
                tempDir.deleteRecursively()
            }
        }
    }

    /**
     * Pure-File comic importer (`.cbz`, `.cbr`), directly testable in JVM unit tests.
     */
    fun importComicFromFile(
        comicFile: File,
        fileType: InputFileType,
        fallbackTitle: String
    ): LibraryBook {
        val bookId = UUID.randomUUID().toString()
        val bookDir = File(booksRootDir, bookId).apply { mkdirs() }
        val pagesDir = File(bookDir, COMIC_PAGES_SUBDIR).apply { mkdirs() }

        try {
            val extracted = MultiFormatBookConverter.extractComicPages(
                comicFile = comicFile,
                fileType = fileType,
                outputPagesDir = pagesDir,
                fallbackTitle = fallbackTitle
            )

            // Archive original comic file untouched for Cloud Sync & MD5 identity
            runCatching {
                val archived = File(bookDir, "source.${fileType.extension}")
                if (comicFile.exists() && comicFile.canonicalPath != archived.canonicalPath) {
                    comicFile.copyTo(archived, overwrite = true)
                }
            }

            // Generate lightweight cover thumbnail from page 1
            val coverPath = extracted.coverSourcePath?.let { firstPagePath ->
                runCatching {
                    val pageBytes = File(firstPagePath).readBytes()
                    saveCompressedCoverBytes(pageBytes, File(bookDir, COVER_FILE_NAME))
                        ?: firstPagePath
                }.getOrNull()
            }

            // Save ordered comic page paths JSON
            val arr = JSONArray()
            extracted.pagePaths.forEach { arr.put(File(it).name) }
            File(bookDir, COMIC_PAGES_JSON).writeText(arr.toString(), Charsets.UTF_8)

            val comicBook = LibraryBook(
                id = bookId,
                title = extracted.title,
                author = "Truyện tranh ${fileType.label}",
                sourceType = fileType.label,
                coverPath = coverPath,
                chapterCount = extracted.pagePaths.size.coerceAtLeast(1),
                addedAtMillis = System.currentTimeMillis(),
                readingMode = READING_MODE_COMIC_IMAGE
            )
            registerBookInIndex(comicBook)
            return comicBook
        } catch (t: Throwable) {
            bookDir.deleteRecursively()
            throw t
        }
    }

    /**
     * Imports a `.pdf` keeping its exact original rendered pages (no text extraction or reflow).
     */
    suspend fun importNativePdfFromUri(
        context: Context,
        uri: Uri,
        source: SourceFileInfo
    ): Result<LibraryBook> = withContext(Dispatchers.IO) {
        runCatching {
            val tempDir = File(context.cacheDir, "lib_pdf_native_${System.currentTimeMillis()}").apply {
                mkdirs()
            }
            try {
                val copiedInput = File(tempDir, "input.pdf")
                FilePathResolver.copyInputToWorkFile(context, source, copiedInput)
                importNativePdfFromFile(copiedInput, source.baseNameWithoutExt)
            } finally {
                tempDir.deleteRecursively()
            }
        }
    }

    fun importNativePdfFromFile(
        pdfFile: File,
        fallbackTitle: String
    ): LibraryBook {
        val safeTitle = fallbackTitle.trim().ifBlank { pdfFile.nameWithoutExtension.ifBlank { "Tài liệu PDF" } }
        val bookId = UUID.randomUUID().toString()
        val bookDir = File(booksRootDir, bookId).apply { mkdirs() }

        try {
            val archivedPdf = File(bookDir, SOURCE_PDF_FILE_NAME)
            pdfFile.copyTo(archivedPdf, overwrite = true)

            val pageCount = countPdfPages(archivedPdf)
            if (pageCount <= 0) {
                throw IllegalStateException("Không thể đọc số trang của tệp PDF gốc.")
            }
            val coverPath = renderPdfFirstPageCover(archivedPdf, File(bookDir, COVER_FILE_NAME))

            val pdfBook = LibraryBook(
                id = bookId,
                title = safeTitle,
                author = "Tài liệu PDF gốc",
                sourceType = "PDF",
                coverPath = coverPath,
                chapterCount = pageCount,
                addedAtMillis = System.currentTimeMillis(),
                readingMode = READING_MODE_NATIVE_PDF
            )
            registerBookInIndex(pdfBook)
            return pdfBook
        } catch (t: Throwable) {
            bookDir.deleteRecursively()
            throw t
        }
    }

    /**
     * Handles "Không quét" -> "Giữ nguyên file đọc" (and direct `.epub` import):
     * - `.epub`: imported directly into Library
     * - `.pdf`: preserved as native original PDF pages (`READING_MODE_NATIVE_PDF`)
     * - `.txt`, `.mobi`, `.azw3`, `.fb2`: archives original format & extracts raw chapters WITHOUT cleaning or EPUB conversion.
     */
    suspend fun importOriginalTextBookFromUri(
        context: Context,
        uri: Uri,
        source: SourceFileInfo
    ): Result<LibraryBook> = withContext(Dispatchers.IO) {
        runCatching {
            val tempDir = File(context.cacheDir, "lib_orig_import_${System.currentTimeMillis()}").apply {
                mkdirs()
            }
            try {
                val copiedInput = File(tempDir, "input.${source.fileType.extension}")
                FilePathResolver.copyInputToWorkFile(context, source, copiedInput)

                when (source.fileType) {
                    InputFileType.EPUB -> importBookFromEpubFile(
                        epubFile = copiedInput,
                        fallbackTitle = source.baseNameWithoutExt,
                        tempSessionDir = File(tempDir, "work")
                    )

                    InputFileType.PDF -> importNativePdfFromFile(
                        pdfFile = copiedInput,
                        fallbackTitle = source.baseNameWithoutExt
                    )

                    InputFileType.TXT,
                    InputFileType.MOBI,
                    InputFileType.AZW3,
                    InputFileType.FB2 -> importOriginalMultiFormatTextFile(
                        context = context,
                        inputFile = copiedInput,
                        fileType = source.fileType,
                        fallbackTitle = source.baseNameWithoutExt,
                        tempSessionDir = File(tempDir, "work")
                    )

                    InputFileType.CBZ,
                    InputFileType.CBR -> importComicFromFile(
                        comicFile = copiedInput,
                        fileType = source.fileType,
                        fallbackTitle = source.baseNameWithoutExt
                    )
                }
            } finally {
                tempDir.deleteRecursively()
            }
        }
    }

    /**
     * Handles "Không quét" -> "Chuyển thành EPUB":
     * Converts non-EPUB text formats (`.pdf`, `.txt`, `.mobi`, `.azw3`, `.fb2`) into a standard
     * `.epub` WITHOUT running text-cleaning filters, then imports the resulting EPUB into Library.
     */
    suspend fun convertNonEpubToStandardEpubAndImport(
        context: Context,
        uri: Uri,
        source: SourceFileInfo,
        onProgress: (Float, String) -> Unit = { _, _ -> }
    ): Result<LibraryBook> = withContext(Dispatchers.IO) {
        runCatching {
            val tempDir = File(context.cacheDir, "lib_conv_epub_${System.currentTimeMillis()}").apply {
                mkdirs()
            }
            try {
                val copiedInput = File(tempDir, "input.${source.fileType.extension}")
                FilePathResolver.copyInputToWorkFile(context, source, copiedInput)

                if (source.fileType == InputFileType.EPUB) {
                    return@runCatching importBookFromEpubFile(
                        epubFile = copiedInput,
                        fallbackTitle = source.baseNameWithoutExt,
                        tempSessionDir = File(tempDir, "work")
                    )
                }

                val convertedEpub = File(tempDir, "${source.baseNameWithoutExt}.epub")
                MultiFormatBookConverter.convertToStandardEpubWithoutCleaning(
                    context = context,
                    inputFile = copiedInput,
                    fileType = source.fileType,
                    fallbackTitle = source.baseNameWithoutExt,
                    sessionDir = File(tempDir, "convert_session"),
                    outputEpubFile = convertedEpub,
                    onProgress = onProgress
                )
                importBookFromEpubFile(
                    epubFile = convertedEpub,
                    fallbackTitle = source.baseNameWithoutExt,
                    tempSessionDir = File(tempDir, "import_work")
                )
            } finally {
                tempDir.deleteRecursively()
            }
        }
    }

    private suspend fun importOriginalMultiFormatTextFile(
        context: Context,
        inputFile: File,
        fileType: InputFileType,
        fallbackTitle: String,
        tempSessionDir: File
    ): LibraryBook {
        val safeTitle = fallbackTitle.trim().ifBlank { inputFile.nameWithoutExtension.ifBlank { "Sách ${fileType.label}" } }
        val textDir = File(tempSessionDir, "text").apply { mkdirs() }
        val tempImagesDir = File(tempSessionDir, "images").apply { mkdirs() }

        val extracted = MultiFormatBookConverter.extractTextBookToXhtmlChapters(
            context = context,
            inputFile = inputFile,
            fileType = fileType,
            fallbackTitle = safeTitle,
            outputTextDir = textDir,
            outputImagesDir = tempImagesDir
        )

        val bookId = UUID.randomUUID().toString()
        val bookDir = File(booksRootDir, bookId).apply { mkdirs() }
        val chaptersDir = File(bookDir, CHAPTERS_SUBDIR).apply { mkdirs() }
        val bookImagesDir = File(bookDir, IMAGES_SUBDIR).apply { mkdirs() }

        val copiedImageMap = copyBookImagesToPermanentDir(tempImagesDir, bookImagesDir)

        // Archive original raw file untouched
        runCatching {
            val archived = File(bookDir, "source.${fileType.extension}")
            if (inputFile.exists() && inputFile.canonicalPath != archived.canonicalPath) {
                inputFile.copyTo(archived, overwrite = true)
            }
        }

        val coverPath = extracted.coverBytes?.let { rawBytes ->
            saveCompressedCoverBytes(rawBytes, File(bookDir, COVER_FILE_NAME))
        }

        val tocList = mutableListOf<LibraryChapterMeta>()
        extracted.chapters.forEachIndexed { idx, chap ->
            val paragraphs = extractParagraphsWithImagesFromXhtmlFile(
                file = File(chap.filePath),
                imageFileMap = copiedImageMap
            )
            val chapFileName = "chap_%04d.json".format(idx + 1)
            val chapTitle = chap.title.trim().ifBlank { "Phần ${idx + 1}" }
            writeChapterJson(
                file = File(chaptersDir, chapFileName),
                title = chapTitle,
                paragraphs = paragraphs.ifEmpty { listOf("(Chương này chưa có nội dung văn bản.)") }
            )
            tocList.add(LibraryChapterMeta(index = idx, title = chapTitle, fileName = chapFileName))
        }

        if (tocList.isEmpty()) {
            bookDir.deleteRecursively()
            throw IllegalStateException("Không trích xuất được nội dung từ tệp ${fileType.label}.")
        }

        writeTocJson(File(bookDir, TOC_FILE_NAME), tocList)

        val newBook = LibraryBook(
            id = bookId,
            title = extracted.title.ifBlank { safeTitle },
            author = extracted.author.ifBlank { "Định dạng ${fileType.label}" },
            sourceType = fileType.label,
            coverPath = coverPath,
            chapterCount = tocList.size,
            addedAtMillis = System.currentTimeMillis(),
            readingMode = READING_MODE_TEXT
        )
        registerBookInIndex(newBook)
        return newBook
    }

    fun loadComicPagePaths(bookId: String): List<String> {
        val bookDir = File(booksRootDir, bookId)
        val pagesDir = File(bookDir, COMIC_PAGES_SUBDIR)
        if (!pagesDir.exists()) return emptyList()
        val jsonFile = File(bookDir, COMIC_PAGES_JSON)
        if (jsonFile.isFile) {
            val fromJson = runCatching {
                val arr = JSONArray(jsonFile.readText(Charsets.UTF_8))
                val out = ArrayList<String>(arr.length())
                for (i in 0 until arr.length()) {
                    val name = arr.optString(i).trim()
                    if (name.isNotEmpty()) {
                        val f = File(pagesDir, name)
                        if (f.isFile) out.add(f.absolutePath)
                    }
                }
                out
            }.getOrNull()
            if (!fromJson.isNullOrEmpty()) return fromJson
        }
        return pagesDir.listFiles()
            ?.filter { it.isFile && it.length() > 0L }
            ?.sortedBy { it.name }
            ?.map { it.absolutePath }
            .orEmpty()
    }

    fun getNativePdfFile(bookId: String): File? {
        val pdfFile = File(File(booksRootDir, bookId), SOURCE_PDF_FILE_NAME)
        return pdfFile.takeIf { it.isFile && it.length() > 0L }
    }

    private fun countPdfPages(pdfFile: File): Int {
        return runCatching {
            ParcelFileDescriptor.open(pdfFile, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                PdfRenderer(pfd).use { renderer ->
                    renderer.pageCount
                }
            }
        }.getOrDefault(0)
    }

    /**
     * Imports a freshly cleaned EPUB file generated by `EpubCleanPipeline` directly into the Book Library.
     */
    suspend fun importCleanedEpubFromFile(
        context: Context,
        cleanedEpubFile: File,
        fallbackTitle: String
    ): Result<LibraryBook> = withContext(Dispatchers.IO) {
        runCatching {
            if (!cleanedEpubFile.exists() || cleanedEpubFile.length() <= 0L) {
                throw IllegalStateException("Không tìm thấy tệp EPUB đã làm sạch để thêm vào Thư viện.")
            }
            val tempDir = File(context.cacheDir, "lib_clean_import_${System.currentTimeMillis()}").apply {
                mkdirs()
            }
            try {
                importBookFromEpubFile(
                    epubFile = cleanedEpubFile,
                    fallbackTitle = fallbackTitle,
                    tempSessionDir = File(tempDir, "work")
                )
            } finally {
                tempDir.deleteRecursively()
            }
        }
    }

    /**
     * Imports an EPUB directly from the exact SAF/file URI just written to device storage
     * (via "Lưu in đè tệp cũ" or "Lưu mới") so the phone file and the app's Library copy
     * are guaranteed to be 100% identical.
     */
    suspend fun importSavedEpubFromUri(
        context: Context,
        epubUri: Uri,
        fallbackTitle: String
    ): Result<LibraryBook> = withContext(Dispatchers.IO) {
        runCatching {
            val tempDir = File(context.cacheDir, "lib_saved_uri_import_${System.currentTimeMillis()}").apply {
                mkdirs()
            }
            try {
                val stagedFile = File(tempDir, "saved_book.epub")
                val inputStream = context.contentResolver.openInputStream(epubUri)
                    ?: throw IllegalStateException("Không thể đọc lại tệp EPUB vừa lưu để đồng bộ vào Thư viện.")
                inputStream.use { input ->
                    stagedFile.outputStream().use { out ->
                        input.copyTo(out, bufferSize = 32 * 1024)
                    }
                }
                if (!stagedFile.exists() || stagedFile.length() <= 0L) {
                    throw IllegalStateException("Tệp EPUB vừa lưu bị rỗng.")
                }
                importBookFromEpubFile(
                    epubFile = stagedFile,
                    fallbackTitle = fallbackTitle,
                    tempSessionDir = File(tempDir, "work")
                )
            } finally {
                tempDir.deleteRecursively()
            }
        }
    }

    /**
     * Pure-File EPUB importer (also directly testable in JVM unit tests).
     */
    fun importBookFromEpubFile(
        epubFile: File,
        fallbackTitle: String,
        tempSessionDir: File
    ): LibraryBook {
        val safeFallback = fallbackTitle.trim().ifBlank { epubFile.nameWithoutExtension.ifBlank { "Sách EPUB" } }
        val fallbackMeta = EpubMetadata(
            title = safeFallback,
            creator = "Không rõ tác giả",
            identifier = "urn:uuid:${UUID.randomUUID()}",
            language = "vi"
        )
        val meta = runCatching {
            EpubMetadataEditor.readMetadataFromEpubFile(epubFile, fallbackMeta)
        }.getOrDefault(fallbackMeta)

        val workspace = EpubWorkspaceManager.unpackAndStageEpub(
            sourceEpubFile = epubFile,
            fallbackTitle = meta.title.ifBlank { safeFallback },
            sessionDir = tempSessionDir
        )

        val bookId = UUID.randomUUID().toString()
        val bookDir = File(booksRootDir, bookId).apply { mkdirs() }
        val chaptersDir = File(bookDir, CHAPTERS_SUBDIR).apply { mkdirs() }
        val bookImagesDir = File(bookDir, IMAGES_SUBDIR).apply { mkdirs() }

        // Preserve all embedded EPUB illustrations/charts/diagrams permanently in bookDir/images/
        val stagedImagesDir = File(workspace.stageDirPath, "OEBPS/Images")
        val copiedImageMap = copyBookImagesToPermanentDir(stagedImagesDir, bookImagesDir)

        // Archive original EPUB for Cloud Sync & MD5 identity
        runCatching {
            val archivedSource = File(bookDir, SOURCE_EPUB_FILE_NAME)
            if (epubFile.exists() && epubFile.canonicalPath != archivedSource.canonicalPath) {
                epubFile.copyTo(archivedSource, overwrite = true)
            }
        }

        val coverPath = meta.existingCoverBytes?.let { rawBytes ->
            saveCompressedCoverBytes(rawBytes, File(bookDir, COVER_FILE_NAME))
        }

        val tocList = mutableListOf<LibraryChapterMeta>()
        workspace.chapters.forEachIndexed { idx, chap ->
            val paragraphs = extractParagraphsWithImagesFromXhtmlFile(
                file = File(chap.filePath),
                imageFileMap = copiedImageMap
            )
            val chapFileName = "chap_%04d.json".format(idx + 1)
            val chapTitle = chap.title.trim().ifBlank { "Chương ${idx + 1}" }
            writeChapterJson(
                file = File(chaptersDir, chapFileName),
                title = chapTitle,
                paragraphs = paragraphs.ifEmpty { listOf("(Chương này chưa có nội dung văn bản.)") }
            )
            tocList.add(LibraryChapterMeta(index = idx, title = chapTitle, fileName = chapFileName))
        }

        if (tocList.isEmpty()) {
            bookDir.deleteRecursively()
            throw IllegalStateException("Không tìm thấy chương văn bản nào trong tệp EPUB.")
        }

        writeTocJson(File(bookDir, TOC_FILE_NAME), tocList)

        val resolvedTitle = meta.title.trim()
            .takeIf { it.isNotEmpty() && !it.equals("Sách chưa đặt tên", true) }
            ?: workspace.bookTitle.trim().ifBlank { safeFallback }
        val resolvedAuthor = meta.creator.trim().ifBlank { workspace.bookAuthor.ifBlank { "Không rõ tác giả" } }

        val newBook = LibraryBook(
            id = bookId,
            title = resolvedTitle,
            author = resolvedAuthor,
            sourceType = "EPUB",
            coverPath = coverPath,
            chapterCount = tocList.size,
            addedAtMillis = System.currentTimeMillis()
        )
        registerBookInIndex(newBook)
        return newBook
    }

    private suspend fun importBookFromPdfFile(
        context: Context,
        pdfFile: File,
        fallbackTitle: String,
        tempSessionDir: File
    ): LibraryBook {
        val safeTitle = fallbackTitle.trim().ifBlank { pdfFile.nameWithoutExtension.ifBlank { "Tài liệu PDF" } }
        val textDir = File(tempSessionDir, "pdf_text").apply { mkdirs() }
        val tempPdfImagesDir = File(tempSessionDir, "Images").apply { mkdirs() }
        val chapters = PdfToXhtmlConverter.convertToXhtmlChapters(
            context = context,
            pdfFile = pdfFile,
            bookTitle = safeTitle,
            outputTextDir = textDir,
            onPageProgress = { _, _ -> },
            outputImagesDir = tempPdfImagesDir
        )

        val bookId = UUID.randomUUID().toString()
        val bookDir = File(booksRootDir, bookId).apply { mkdirs() }
        val chaptersDir = File(bookDir, CHAPTERS_SUBDIR).apply { mkdirs() }
        val bookImagesDir = File(bookDir, IMAGES_SUBDIR).apply { mkdirs() }

        // Permanently preserve all extracted PDF illustrations, charts, and diagrams
        val copiedImageMap = copyBookImagesToPermanentDir(tempPdfImagesDir, bookImagesDir)

        // Archive original PDF for Cloud Sync & MD5 identity
        runCatching {
            val archivedSource = File(bookDir, SOURCE_PDF_FILE_NAME)
            if (pdfFile.exists() && pdfFile.canonicalPath != archivedSource.canonicalPath) {
                pdfFile.copyTo(archivedSource, overwrite = true)
            }
        }

        val coverPath = renderPdfFirstPageCover(pdfFile, File(bookDir, COVER_FILE_NAME))

        val tocList = mutableListOf<LibraryChapterMeta>()
        chapters.forEachIndexed { idx, chap ->
            val paragraphs = extractParagraphsWithImagesFromXhtmlFile(
                file = File(chap.filePath),
                imageFileMap = copiedImageMap
            )
            val chapFileName = "chap_%04d.json".format(idx + 1)
            val chapTitle = chap.title.trim().ifBlank { "Phần ${idx + 1}" }
            writeChapterJson(
                file = File(chaptersDir, chapFileName),
                title = chapTitle,
                paragraphs = paragraphs.ifEmpty { listOf("(Trang này chưa có nội dung văn bản.)") }
            )
            tocList.add(LibraryChapterMeta(index = idx, title = chapTitle, fileName = chapFileName))
        }

        if (tocList.isEmpty()) {
            bookDir.deleteRecursively()
            throw IllegalStateException("Không trích xuất được nội dung từ tệp PDF.")
        }

        writeTocJson(File(bookDir, TOC_FILE_NAME), tocList)

        val newBook = LibraryBook(
            id = bookId,
            title = safeTitle,
            author = "Tài liệu PDF",
            sourceType = "PDF",
            coverPath = coverPath,
            chapterCount = tocList.size,
            addedAtMillis = System.currentTimeMillis()
        )
        registerBookInIndex(newBook)
        return newBook
    }

    @Synchronized
    private fun registerBookInIndex(book: LibraryBook) {
        val (books, collections) = loadLibraryIndex()
        val updated = listOf(book) + books.filterNot { it.id == book.id }
        saveLibraryIndex(updated, collections)
    }

    // -------------------------------------------------------------------------
    // Chapter Loading (On-Demand 1 Chapter at a Time for 4GB RAM)
    // -------------------------------------------------------------------------

    fun loadBookToc(bookId: String): List<LibraryChapterMeta> {
        val tocFile = File(File(booksRootDir, bookId), TOC_FILE_NAME)
        if (!tocFile.exists()) return emptyList()
        return runCatching {
            val arr = JSONArray(tocFile.readText(Charsets.UTF_8))
            val list = ArrayList<LibraryChapterMeta>(arr.length())
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                list.add(
                    LibraryChapterMeta(
                        index = obj.optInt("index", i),
                        title = obj.optString("title").ifBlank { "Chương ${i + 1}" },
                        fileName = obj.optString("fileName")
                    )
                )
            }
            list
        }.getOrDefault(emptyList())
    }

    fun loadChapterContent(bookId: String, chapterMeta: LibraryChapterMeta): LibraryChapterContent {
        val chapFile = File(File(File(booksRootDir, bookId), CHAPTERS_SUBDIR), chapterMeta.fileName)
        if (!chapFile.exists()) {
            return LibraryChapterContent(
                index = chapterMeta.index,
                title = chapterMeta.title,
                paragraphs = listOf("(Không tìm thấy tệp nội dung chương này.)")
            )
        }
        val bookImagesDir = File(File(booksRootDir, bookId), IMAGES_SUBDIR)
        var lazyImageIndex: Map<String, String>? = null
        fun resolveChapterImagePath(rawPath: String): String? {
            val direct = File(rawPath)
            if (com.example.pipeline.EpubImagePathResolver.isDecodableImageFile(direct)) {
                return direct.absolutePath
            }
            if (!bookImagesDir.isDirectory) return null
            val idx = lazyImageIndex ?: buildLocalImageDirIndex(bookImagesDir).also { lazyImageIndex = it }
            val resolved = com.example.pipeline.EpubImagePathResolver.resolveFromIndex(
                rawSrc = rawPath,
                chapterRelativeDir = "OEBPS/Text",
                index = idx
            ) ?: return null
            val resolvedFile = File(resolved)
            return if (com.example.pipeline.EpubImagePathResolver.isDecodableImageFile(resolvedFile)) {
                resolvedFile.absolutePath
            } else {
                null
            }
        }
        return runCatching {
            val obj = JSONObject(chapFile.readText(Charsets.UTF_8))
            val title = ReaderMediaToken.normalizeUnicodeNfc(obj.optString("title").ifBlank { chapterMeta.title })
            val arr = obj.optJSONArray("paragraphs") ?: JSONArray()
            val paragraphs = ArrayList<String>(arr.length())
            for (i in 0 until arr.length()) {
                val raw = arr.optString(i).trim()
                if (raw.isNotEmpty()) {
                    if (ReaderMediaToken.isImageParagraph(raw)) {
                        val parsed = ReaderMediaToken.parseImageParagraph(raw)
                        if (parsed != null) {
                            val validPath = resolveChapterImagePath(parsed.absolutePath)
                            if (validPath != null) {
                                paragraphs.add(ReaderMediaToken.formatImageToken(validPath, parsed.caption))
                            }
                        }
                    } else {
                        paragraphs.add(ReaderMediaToken.normalizeUnicodeNfc(raw))
                    }
                }
            }
            LibraryChapterContent(
                index = chapterMeta.index,
                title = title,
                paragraphs = paragraphs.ifEmpty { listOf("(Chương trống.)") }
            )
        }.getOrElse {
            LibraryChapterContent(
                index = chapterMeta.index,
                title = chapterMeta.title,
                paragraphs = listOf("(Không thể đọc nội dung chương này.)")
            )
        }
    }

    // -------------------------------------------------------------------------
    // Reading Progress, Collections & Deletion
    // -------------------------------------------------------------------------

    @Synchronized
    fun markBookOpened(bookId: String, nowMillis: Long = System.currentTimeMillis()): List<LibraryBook> {
        val (books, collections) = loadLibraryIndex()
        val updated = books.map { b ->
            if (b.id == bookId) b.copy(lastOpenedAtMillis = nowMillis) else b
        }
        saveLibraryIndex(updated, collections)
        return sortAllBooks(updated)
    }

    @Synchronized
    fun getBookById(bookId: String): LibraryBook? {
        return loadLibraryIndex().first.firstOrNull { it.id == bookId }
    }

    @Synchronized
    fun updateReadingProgress(
        bookId: String,
        chapterIndex: Int,
        paragraphIndex: Int,
        nowMillis: Long = System.currentTimeMillis(),
        charOffset: Int = 0,
        verticalScrollOffsetPx: Int = 0
    ): List<LibraryBook> {
        val (books, collections) = loadLibraryIndex()
        val updated = books.map { b ->
            if (b.id == bookId) {
                b.copy(
                    lastOpenedAtMillis = nowMillis,
                    lastChapterIndex = chapterIndex.coerceIn(0, (b.chapterCount - 1).coerceAtLeast(0)),
                    lastParagraphIndex = paragraphIndex.coerceAtLeast(0),
                    lastCharOffset = charOffset.coerceAtLeast(0),
                    lastVerticalScrollOffsetPx = verticalScrollOffsetPx.coerceAtLeast(0)
                )
            } else {
                b
            }
        }
        saveLibraryIndex(updated, collections)
        return sortAllBooks(updated)
    }

    @Synchronized
    fun updateAudioProgress(
        bookId: String,
        chapterIndex: Int,
        paragraphIndex: Int,
        charOffset: Int,
        syncReadingPosition: Boolean = true,
        nowMillis: Long = System.currentTimeMillis()
    ): List<LibraryBook> {
        val (books, collections) = loadLibraryIndex()
        val updated = books.map { b ->
            if (b.id == bookId) {
                val safeChap = chapterIndex.coerceIn(0, (b.chapterCount - 1).coerceAtLeast(0))
                val safePara = paragraphIndex.coerceAtLeast(0)
                val safeChar = charOffset.coerceAtLeast(0)
                if (syncReadingPosition) {
                    b.copy(
                        lastOpenedAtMillis = nowMillis,
                        lastChapterIndex = safeChap,
                        lastParagraphIndex = safePara,
                        lastCharOffset = safeChar,
                        lastVerticalScrollOffsetPx = 0,
                        lastAudioChapterIndex = safeChap,
                        lastAudioParagraphIndex = safePara,
                        lastAudioCharOffset = safeChar
                    )
                } else {
                    b.copy(
                        lastOpenedAtMillis = nowMillis,
                        lastAudioChapterIndex = safeChap,
                        lastAudioParagraphIndex = safePara,
                        lastAudioCharOffset = safeChar
                    )
                }
            } else {
                b
            }
        }
        saveLibraryIndex(updated, collections)
        return sortAllBooks(updated)
    }

    @Synchronized
    fun deleteBook(bookId: String): Pair<List<LibraryBook>, List<BookCollection>> {
        val (books, collections) = loadLibraryIndex()
        val updatedBooks = books.filterNot { it.id == bookId }
        val updatedCollections = collections.map { col ->
            col.copy(bookIds = col.bookIds.filterNot { it == bookId })
        }
        File(booksRootDir, bookId).deleteRecursively()
        saveLibraryIndex(updatedBooks, updatedCollections)
        return sortAllBooks(updatedBooks) to updatedCollections
    }

    /**
     * Cập nhật Tên sách, Tác giả, Thể loại và/hoặc Ảnh bìa (từ mẫu Canvas tạo trực tiếp hoặc ảnh chọn từ máy).
     * Lưu ảnh bìa mới dưới tên `cover_<timestamp>.jpg` để UI Compose tải lại tức thì không bị cache ảnh cũ.
     */
    @Synchronized
    fun updateBookMetadataAndCover(
        context: Context,
        bookId: String,
        newTitle: String,
        newAuthor: String,
        newGenre: String,
        generatedCoverBitmap: Bitmap? = null,
        customCoverUri: Uri? = null,
        readingStatus: BookReadingStatus? = null
    ): Pair<List<LibraryBook>, LibraryBook?> {
        val (books, collections) = loadLibraryIndex()
        val existing = books.firstOrNull { it.id == bookId } ?: return sortAllBooks(books) to null
        val bookDir = File(booksRootDir, bookId).apply { mkdirs() }

        var resolvedCoverPath = existing.coverPath
        val newCoverFile = File(bookDir, "cover_${System.currentTimeMillis()}.jpg")

        val savedNewCover: String? = when {
            generatedCoverBitmap != null -> {
                runCatching {
                    FileOutputStream(newCoverFile).use { out ->
                        generatedCoverBitmap.compress(Bitmap.CompressFormat.JPEG, 95, out)
                    }
                    newCoverFile.takeIf { it.isFile && it.length() > 0L }?.absolutePath
                }.getOrNull()
            }
            customCoverUri != null -> {
                runCatching {
                    val rawBytes = context.contentResolver.openInputStream(customCoverUri)?.use { it.readBytes() }
                    if (rawBytes != null && rawBytes.isNotEmpty()) {
                        saveCompressedCoverBytes(rawBytes, newCoverFile)
                    } else null
                }.getOrNull()
            }
            else -> null
        }

        if (!savedNewCover.isNullOrBlank()) {
            // Dọn các tệp ảnh bìa cũ để không tốn dung lượng bộ nhớ
            bookDir.listFiles()
                ?.filter { it.isFile && it.name.startsWith("cover") && it.absolutePath != savedNewCover }
                ?.forEach { old -> runCatching { old.delete() } }
            resolvedCoverPath = savedNewCover
        }

        val updatedBook = existing.copy(
            title = newTitle.trim().ifBlank { existing.title },
            author = newAuthor.trim().ifBlank { "Không rõ tác giả" },
            genre = newGenre.trim(),
            coverPath = resolvedCoverPath,
            readingStatus = readingStatus ?: existing.readingStatus
        )

        val updatedBooks = books.map { if (it.id == bookId) updatedBook else it }
        saveLibraryIndex(updatedBooks, collections)
        return sortAllBooks(updatedBooks) to updatedBook
    }

    /**
     * Đánh dấu một cuốn sách trong Thư viện (PHẦN 1) là sách quét từ web (WDE) kèm mốc thời gian mới nhất
     * để hiển thị ưu tiên trong danh sách "Quét tiếp" gần đây.
     */
    @Synchronized
    fun markBookAsWebScraped(
        bookId: String,
        timestampMillis: Long = System.currentTimeMillis()
    ): LibraryBook? {
        val (books, collections) = loadLibraryIndex()
        var targetUpdated: LibraryBook? = null
        val updatedBooks = books.map { book ->
            if (book.id == bookId) {
                book.copy(
                    isWebScraped = true,
                    lastWebScrapedAtMillis = timestampMillis
                ).also { targetUpdated = it }
            } else {
                book
            }
        }
        if (targetUpdated != null) {
            saveLibraryIndex(updatedBooks, collections)
        }
        return targetUpdated
    }

    /**
     * PHẦN 1 + PHẦN 4: Nối thêm các chương vừa quét từ web vào cuối một cuốn sách EPUB đã có sẵn:
     * 1. Giải nén & nối trực tiếp các chương mới vào tệp `source.epub` (giữ nguyên toàn bộ chương cũ, ảnh bìa & tài nguyên,
     *    cập nhật `content.opf`, `toc.ncx`, `nav.xhtml` qua `WdeEpubBuilder.appendChaptersToEpub`).
     * 2. Ghi thêm các tệp chương mới (`chapters/chap_XXXX.json`) và cập nhật `toc.json` cho trình đọc nội bộ.
     * 3. Cập nhật `chapterCount` và `lastWebScrapedAtMillis` trong `library_index.json` đồng thời
     *    GIỮ NGUYÊN TUYỆT ĐỐI vị trí đang đọc (`lastChapterIndex`, `lastParagraphIndex`), dấu trang, ghi chú và ảnh bìa.
     */
    @Synchronized
    fun appendScrapedChaptersToExistingBook(
        bookId: String,
        newChapters: List<com.example.wde.WdeScrapedChapter>,
        nowMillis: Long = System.currentTimeMillis()
    ): Result<LibraryBook> = runCatching {
        require(newChapters.isNotEmpty()) { "Không có chương mới nào để gộp." }
        val (books, collections) = loadLibraryIndex()
        val existing = books.firstOrNull { it.id == bookId }
            ?: throw IllegalStateException("Không tìm thấy sách trong Thư viện để gộp chương.")
        if (existing.isComic || existing.isNativePdf) {
            throw IllegalStateException("Chỉ hỗ trợ nối chương cho sách chữ / EPUB.")
        }

        val bookDir = File(booksRootDir, bookId).apply { mkdirs() }
        val chaptersDir = File(bookDir, CHAPTERS_SUBDIR).apply { mkdirs() }
        val existingToc = loadBookToc(bookId).toMutableList()
        val existingFileNames = existingToc.map { it.fileName }.toMutableSet()

        // 1. Đảm bảo có tệp `source.epub` gốc, sau đó giải nén & nối chương chuẩn EPUB (PHẦN 4)
        val sourceEpub = File(bookDir, SOURCE_EPUB_FILE_NAME)
        if (!sourceEpub.isFile || sourceEpub.length() <= 0L) {
            val existingAsScraped = existingToc.map { meta ->
                val content = loadChapterContent(bookId, meta)
                com.example.wde.WdeScrapedChapter(
                    index = meta.index,
                    sourceUrl = "",
                    title = content.title,
                    paragraphs = content.paragraphs.filterNot { ReaderMediaToken.isImageParagraph(it) }
                        .ifEmpty { listOf("(Chương trống.)") }
                )
            }
            if (existingAsScraped.isNotEmpty()) {
                val coverBytes = existing.coverPath?.let { path ->
                    runCatching { File(path).takeIf { it.isFile }?.readBytes() }.getOrNull()
                }
                com.example.wde.WdeEpubBuilder.buildEpub(
                    outputFile = sourceEpub,
                    bookTitle = existing.title,
                    author = existing.author,
                    chapters = existingAsScraped,
                    genre = existing.genre,
                    coverImageBytes = coverBytes
                )
            }
        }

        if (sourceEpub.isFile && sourceEpub.length() > 0L) {
            com.example.wde.WdeEpubBuilder.appendChaptersToEpub(
                epubFile = sourceEpub,
                newChapters = newChapters
            )
        } else {
            val coverBytes = existing.coverPath?.let { path ->
                runCatching { File(path).takeIf { it.isFile }?.readBytes() }.getOrNull()
            }
            com.example.wde.WdeEpubBuilder.buildEpub(
                outputFile = sourceEpub,
                bookTitle = existing.title,
                author = existing.author,
                chapters = newChapters,
                genre = existing.genre,
                coverImageBytes = coverBytes
            )
        }

        // 2. Ghi thêm các tệp JSON chương mới vào cuối mục lục nội bộ (không đụng chương cũ!)
        val startCount = existingToc.size
        newChapters.forEachIndexed { offset, chap ->
            val newIndex = startCount + offset
            var fileNum = newIndex + 1
            var chapFileName = "chap_%04d.json".format(fileNum)
            while (chapFileName in existingFileNames || File(chaptersDir, chapFileName).exists()) {
                fileNum++
                chapFileName = "chap_%04d.json".format(fileNum)
            }
            existingFileNames.add(chapFileName)

            val safeTitle = chap.title.trim().ifBlank { "Chương ${newIndex + 1}" }
            val safeParagraphs = chap.paragraphs.filter { it.isNotBlank() }
                .ifEmpty { listOf("(Chương trống.)") }

            writeChapterJson(
                file = File(chaptersDir, chapFileName),
                title = safeTitle,
                paragraphs = safeParagraphs
            )
            existingToc.add(
                LibraryChapterMeta(
                    index = newIndex,
                    title = safeTitle,
                    fileName = chapFileName
                )
            )
        }
        writeTocJson(File(bookDir, TOC_FILE_NAME), existingToc)

        // Xóa cache MD5 cũ để đồng bộ đám mây tính lại hash mới khi cần
        runCatching { File(bookDir, BOOK_MD5_FILE_NAME).delete() }

        // 3. Cập nhật chỉ mục Thư viện (giữ nguyên 100% vị trí đang đọc, bookmark, ghi chú, ảnh bìa)
        val updatedBook = existing.copy(
            sourceType = "EPUB",
            chapterCount = existingToc.size,
            isWebScraped = true,
            lastWebScrapedAtMillis = nowMillis
        )
        val updatedBooks = books.map { if (it.id == bookId) updatedBook else it }
        saveLibraryIndex(updatedBooks, collections)
        updatedBook
    }

    /**
     * Ghi đè nội dung đã làm sạch của 1 chương tại chỗ (`chap_XXXX.json`) — giữ nguyên vị trí đọc & bookmark.
     */
    fun overwriteChapterParagraphs(
        bookId: String,
        chapterMeta: LibraryChapterMeta,
        title: String,
        paragraphs: List<String>
    ) {
        val chaptersDir = File(File(booksRootDir, bookId), CHAPTERS_SUBDIR).apply { mkdirs() }
        val chapFile = File(chaptersDir, chapterMeta.fileName)
        writeChapterJson(
            file = chapFile,
            title = title.ifBlank { chapterMeta.title },
            paragraphs = paragraphs.ifEmpty { listOf("(Chương trống.)") }
        )
    }

    /**
     * Sau khi làm sạch tại chỗ trong Thư viện, đồng bộ lại tệp nguồn lưu trữ (`source.txt` hoặc `source.epub`)
     * nếu phù hợp để khi người dùng bấm "Xuất sách" sẽ nhận được bản đã làm sạch.
     */
    fun refreshArchivedSourceAfterClean(book: LibraryBook) {
        if (book.isComic || book.isNativePdf) return
        val bookDir = File(booksRootDir, book.id)
        if (!bookDir.exists()) return
        val toc = loadBookToc(book.id)
        if (toc.isEmpty()) return

        when (book.sourceType.uppercase()) {
            "TXT" -> {
                runCatching {
                    val outTxt = File(bookDir, "source.txt")
                    val sb = StringBuilder()
                    toc.forEachIndexed { idx, meta ->
                        val content = loadChapterContent(book.id, meta)
                        if (idx > 0) sb.append("\n\n")
                        if (content.title.isNotBlank()) {
                            sb.append(content.title.trim()).append("\n\n")
                        }
                        content.paragraphs.forEach { para ->
                            if (!ReaderMediaToken.isImageParagraph(para)) {
                                sb.append(para.trim()).append("\n\n")
                            }
                        }
                    }
                    outTxt.writeText(sb.toString().trim(), Charsets.UTF_8)
                }
            }
            "EPUB" -> {
                runCatching {
                    val outEpub = File(bookDir, SOURCE_EPUB_FILE_NAME)
                    val scrapedChapters = toc.map { meta ->
                        val content = loadChapterContent(book.id, meta)
                        com.example.wde.WdeScrapedChapter(
                            index = meta.index + 1,
                            title = content.title,
                            sourceUrl = "",
                            paragraphs = content.paragraphs.filterNot { ReaderMediaToken.isImageParagraph(it) }
                                .ifEmpty { listOf("(Chương trống.)") }
                        )
                    }
                    val tmpEpub = File(bookDir, "source_cleaned.epub.tmp")
                    com.example.wde.WdeEpubBuilder.buildEpub(
                        outputFile = tmpEpub,
                        bookTitle = book.title,
                        author = book.author,
                        chapters = scrapedChapters
                    )
                    if (tmpEpub.isFile && tmpEpub.length() > 0L) {
                        if (outEpub.exists()) outEpub.delete()
                        if (!tmpEpub.renameTo(outEpub)) {
                            tmpEpub.copyTo(outEpub, overwrite = true)
                            tmpEpub.delete()
                        }
                    }
                }
            }
        }
    }

    /**
     * Xác định chính xác tệp nguồn theo đúng định dạng hiện tại của sách trong Thư viện
     * (EPUB, PDF, TXT, MOBI, AZW3, FB2, CBZ, CBR) kèm MIME type và tên tệp xuất hợp lệ cho SAF.
     */
    fun resolveExportableBookFile(book: LibraryBook): ExportableBookSpec? {
        val bookDir = File(booksRootDir, book.id)
        if (!bookDir.exists()) return null

        val matchedType = InputFileType.entries.firstOrNull {
            it.label.equals(book.sourceType, ignoreCase = true)
        }
        val preferredExt = matchedType?.extension
            ?: book.sourceType.trim().lowercase().takeIf { it.isNotBlank() }
            ?: "epub"

        // 1. Ưu tiên tuyệt đối tệp đúng định dạng gốc lưu trong thư mục sách
        val exactSource = File(bookDir, "source.$preferredExt")
        if (exactSource.isFile && exactSource.length() > 0L) {
            return buildExportSpec(book.title, exactSource, preferredExt)
        }

        // 2. Nếu sách là TXT mà chưa có `source.txt`, tổng hợp trực tiếp từ các chương đã lưu
        if (preferredExt == "txt") {
            refreshArchivedSourceAfterClean(book)
            if (exactSource.isFile && exactSource.length() > 0L) {
                return buildExportSpec(book.title, exactSource, "txt")
            }
        }

        // 3. Fallback an toàn (giữ đúng đuôi thực tế của tệp tìm thấy hoặc đóng gói EPUB)
        val syncable = getOrBuildSyncableBookFile(book) ?: return null
        val actualExt = syncable.extension.lowercase().ifBlank { preferredExt }
        return buildExportSpec(book.title, syncable, actualExt)
    }

    private fun buildExportSpec(bookTitle: String, file: File, rawExt: String): ExportableBookSpec {
        val ext = rawExt.lowercase().trimStart('.').ifBlank { "epub" }
        val mime = when (ext) {
            "epub" -> "application/epub+zip"
            "pdf" -> "application/pdf"
            "txt" -> "text/plain"
            "fb2" -> "application/x-fictionbook+xml"
            "cbz" -> "application/vnd.comicbook+zip"
            "cbr" -> "application/vnd.comicbook-rar"
            "mobi" -> "application/x-mobipocket-ebook"
            "azw3" -> "application/vnd.amazon.ebook"
            else -> "application/octet-stream"
        }
        val sanitizedBase = bookTitle
            .trim()
            .replace(Regex("[\\\\/:*?\"<>|\\r\\n]+"), "_")
            .replace(Regex("\\s+"), " ")
            .trim('.', ' ', '_')
            .take(80)
            .ifBlank { "BookFlux_Sach" }
        val fileName = if (sanitizedBase.lowercase().endsWith(".$ext")) {
            sanitizedBase
        } else {
            "$sanitizedBase.$ext"
        }
        return ExportableBookSpec(
            file = file,
            extension = ext,
            mimeType = mime,
            suggestedFileName = fileName
        )
    }

    // -------------------------------------------------------------------------
    // Cloud Sync Helpers: Source EPUB/PDF Export, MD5 Identity, Bookmarks & Import
    // -------------------------------------------------------------------------

    suspend fun importBookFromLocalFile(
        context: Context,
        localFile: File,
        fallbackTitle: String = localFile.nameWithoutExtension
    ): Result<LibraryBook> = withContext(Dispatchers.IO) {
        runCatching {
            if (!localFile.exists() || localFile.length() <= 0L) {
                throw IllegalArgumentException("Tệp sách tải về không tồn tại hoặc bị trống.")
            }
            val detectedType = InputFileType.fromFileNameOrMime(localFile.name) ?: InputFileType.EPUB
            val tempDir = File(context.cacheDir, "lib_cloud_import_${System.currentTimeMillis()}").apply {
                mkdirs()
            }
            try {
                when (detectedType) {
                    InputFileType.EPUB -> importBookFromEpubFile(
                        epubFile = localFile,
                        fallbackTitle = fallbackTitle,
                        tempSessionDir = File(tempDir, "work")
                    )
                    InputFileType.PDF -> importNativePdfFromFile(
                        pdfFile = localFile,
                        fallbackTitle = fallbackTitle
                    )
                    InputFileType.TXT,
                    InputFileType.MOBI,
                    InputFileType.AZW3,
                    InputFileType.FB2 -> importOriginalMultiFormatTextFile(
                        context = context,
                        inputFile = localFile,
                        fileType = detectedType,
                        fallbackTitle = fallbackTitle,
                        tempSessionDir = File(tempDir, "work")
                    )
                    InputFileType.CBZ,
                    InputFileType.CBR -> importComicFromFile(
                        comicFile = localFile,
                        fileType = detectedType,
                        fallbackTitle = fallbackTitle
                    )
                }
            } finally {
                tempDir.deleteRecursively()
            }
        }
    }

    /**
     * Returns the archived source file for a library book, or generates a valid
     * standalone `.epub` archive from the book's stored chapters if the book was imported previously
     * without archiving its raw binary.
     */
    fun getOrBuildSyncableBookFile(book: LibraryBook): File? {
        val bookDir = File(booksRootDir, book.id)
        if (!bookDir.exists()) return null

        val sourceExt = InputFileType.entries
            .firstOrNull { it.label.equals(book.sourceType, ignoreCase = true) }
            ?.extension
        if (sourceExt != null) {
            val exactSource = File(bookDir, "source.$sourceExt")
            if (exactSource.isFile && exactSource.length() > 0L) {
                return exactSource
            }
        }

        val expectedPdf = File(bookDir, SOURCE_PDF_FILE_NAME)
        val expectedEpub = File(bookDir, SOURCE_EPUB_FILE_NAME)
        if (book.sourceType.equals("PDF", ignoreCase = true) && expectedPdf.isFile && expectedPdf.length() > 0L) {
            return expectedPdf
        }
        if (expectedEpub.isFile && expectedEpub.length() > 0L) {
            return expectedEpub
        }
        if (expectedPdf.isFile && expectedPdf.length() > 0L) {
            return expectedPdf
        }
        if (book.isComic || book.isNativePdf) return null

        // Synthesize a clean EPUB file from stored TOC & chapter JSON files so every book can sync
        val toc = loadBookToc(book.id)
        if (toc.isEmpty()) return null
        return runCatching {
            val scrapedChapters = toc.map { meta ->
                val content = loadChapterContent(book.id, meta)
                com.example.wde.WdeScrapedChapter(
                    index = meta.index + 1,
                    title = content.title,
                    sourceUrl = "",
                    paragraphs = content.paragraphs
                )
            }
            com.example.wde.WdeEpubBuilder.buildEpub(
                outputFile = expectedEpub,
                bookTitle = book.title,
                author = book.author,
                chapters = scrapedChapters
            )
            expectedEpub.takeIf { it.isFile && it.length() > 0L }
        }.getOrNull()
    }

    /**
     * Computes a stable MD5 identifier for a library book (preferring the actual binary file MD5).
     */
    fun computeBookMd5(book: LibraryBook): String {
        val bookDir = File(booksRootDir, book.id)
        val cacheFile = File(bookDir, BOOK_MD5_FILE_NAME)
        val sourceFile = getOrBuildSyncableBookFile(book)
        if (sourceFile != null && sourceFile.isFile && sourceFile.length() > 0L) {
            val md5 = computeFileMd5(sourceFile)
            if (md5.isNotBlank()) {
                runCatching { cacheFile.writeText(md5, Charsets.UTF_8) }
                return md5
            }
        }
        if (cacheFile.isFile) {
            val cached = runCatching { cacheFile.readText(Charsets.UTF_8).trim() }.getOrDefault("")
            if (cached.length == 32) return cached
        }
        val digest = java.security.MessageDigest.getInstance("MD5")
        val seed = "${book.title.trim().lowercase()}|${book.author.trim().lowercase()}|${book.sourceType}|${book.chapterCount}"
        val computed = digest.digest(seed.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
        runCatching {
            if (bookDir.exists()) cacheFile.writeText(computed, Charsets.UTF_8)
        }
        return computed
    }

    fun computeFileMd5(file: File): String {
        if (!file.isFile) return ""
        return runCatching {
            val digest = java.security.MessageDigest.getInstance("MD5")
            val buffer = ByteArray(16 * 1024)
            file.inputStream().use { input ->
                var read = input.read(buffer)
                while (read != -1) {
                    digest.update(buffer, 0, read)
                    read = input.read(buffer)
                }
            }
            digest.digest().joinToString("") { "%02x".format(it) }
        }.getOrDefault("")
    }

    fun loadBookBookmarksJson(bookId: String): String {
        val file = File(File(booksRootDir, bookId), BOOKMARKS_FILE_NAME)
        if (!file.isFile) return "[]"
        return runCatching {
            val text = file.readText(Charsets.UTF_8).trim()
            if (text.startsWith("[")) text else "[]"
        }.getOrDefault("[]")
    }

    fun saveBookBookmarksJson(bookId: String, bookmarksJson: String) {
        val bookDir = File(booksRootDir, bookId)
        if (!bookDir.exists()) return
        val normalized = bookmarksJson.trim().takeIf { it.startsWith("[") } ?: "[]"
        runCatching {
            File(bookDir, BOOKMARKS_FILE_NAME).writeText(normalized, Charsets.UTF_8)
        }
    }

    fun loadBookBookmarks(bookId: String): List<ReaderBookmarkItem> {
        val raw = loadBookBookmarksJson(bookId)
        return runCatching {
            val arr = JSONArray(raw)
            val result = ArrayList<ReaderBookmarkItem>(arr.length())
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val id = obj.optString("id").ifBlank { UUID.randomUUID().toString() }
                result.add(
                    ReaderBookmarkItem(
                        id = id,
                        chapterIndex = obj.optInt("chapterIndex", 0).coerceAtLeast(0),
                        chapterTitle = obj.optString("chapterTitle").ifBlank { "Chương ${obj.optInt("chapterIndex", 0) + 1}" },
                        paragraphIndex = obj.optInt("paragraphIndex", 0).coerceAtLeast(0),
                        excerpt = obj.optString("excerpt"),
                        createdAtMillis = obj.optLong("createdAtMillis", 0L)
                    )
                )
            }
            result.sortedByDescending { it.createdAtMillis }
        }.getOrDefault(emptyList())
    }

    fun saveBookBookmarks(bookId: String, bookmarks: List<ReaderBookmarkItem>) {
        val arr = JSONArray()
        bookmarks.forEach { item ->
            arr.put(
                JSONObject().apply {
                    put("id", item.id)
                    put("chapterIndex", item.chapterIndex)
                    put("chapterTitle", item.chapterTitle)
                    put("paragraphIndex", item.paragraphIndex)
                    put("excerpt", item.excerpt)
                    put("createdAtMillis", item.createdAtMillis)
                }
            )
        }
        saveBookBookmarksJson(bookId, arr.toString())
    }

    fun loadBookNotes(bookId: String): List<ReaderNoteItem> {
        val file = File(File(booksRootDir, bookId), NOTES_FILE_NAME)
        if (!file.isFile) return emptyList()
        return runCatching {
            val arr = JSONArray(file.readText(Charsets.UTF_8))
            val result = ArrayList<ReaderNoteItem>(arr.length())
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val id = obj.optString("id").ifBlank { UUID.randomUUID().toString() }
                result.add(
                    ReaderNoteItem(
                        id = id,
                        chapterIndex = obj.optInt("chapterIndex", 0).coerceAtLeast(0),
                        chapterTitle = obj.optString("chapterTitle").ifBlank { "Chương ${obj.optInt("chapterIndex", 0) + 1}" },
                        paragraphIndex = obj.optInt("paragraphIndex", 0).coerceAtLeast(0),
                        excerpt = obj.optString("excerpt"),
                        noteText = obj.optString("noteText"),
                        createdAtMillis = obj.optLong("createdAtMillis", 0L)
                    )
                )
            }
            result.sortedByDescending { it.createdAtMillis }
        }.getOrDefault(emptyList())
    }

    fun saveBookNotes(bookId: String, notes: List<ReaderNoteItem>) {
        val bookDir = File(booksRootDir, bookId)
        if (!bookDir.exists()) return
        val arr = JSONArray()
        notes.forEach { item ->
            arr.put(
                JSONObject().apply {
                    put("id", item.id)
                    put("chapterIndex", item.chapterIndex)
                    put("chapterTitle", item.chapterTitle)
                    put("paragraphIndex", item.paragraphIndex)
                    put("excerpt", item.excerpt)
                    put("noteText", item.noteText)
                    put("createdAtMillis", item.createdAtMillis)
                }
            )
        }
        runCatching {
            File(bookDir, NOTES_FILE_NAME).writeText(arr.toString(), Charsets.UTF_8)
        }
    }

    /**
     * Extracts all inline illustrations across all chapters of [book] (plus cover image if present)
     * for the 4-tab Reader TOC "Hình ảnh" gallery.
     */
    fun extractBookIllustrations(
        book: LibraryBook,
        toc: List<LibraryChapterMeta>
    ): List<BookIllustrationItem> {
        val result = ArrayList<BookIllustrationItem>()
        val seenPaths = HashSet<String>()

        // Include book cover first if it exists on disk (matching gallery reference)
        val coverPath = book.coverPath
        if (!coverPath.isNullOrBlank()) {
            val coverFile = File(coverPath)
            if (coverFile.isFile && coverFile.length() > 0L && seenPaths.add(coverFile.absolutePath)) {
                val introTitle = toc.firstOrNull()?.title?.ifBlank { "Bìa sách" } ?: "Bìa sách"
                result.add(
                    BookIllustrationItem(
                        chapterIndex = 0,
                        chapterTitle = introTitle,
                        paragraphIndex = 0,
                        absolutePath = coverFile.absolutePath,
                        caption = book.title
                    )
                )
            }
        }

        // Scan every chapter for embedded [[IMG:path|caption]] tokens
        for (meta in toc) {
            val content = loadChapterContent(book.id, meta)
            content.paragraphs.forEachIndexed { paraIdx, para ->
                val img = ReaderMediaToken.parseImageParagraph(para) ?: return@forEachIndexed
                val imgFile = File(img.absolutePath)
                if (imgFile.isFile && imgFile.length() > 0L) {
                    val key = "${meta.index}|${imgFile.absolutePath}"
                    if (seenPaths.add(key)) {
                        seenPaths.add(imgFile.absolutePath)
                        result.add(
                            BookIllustrationItem(
                                chapterIndex = meta.index,
                                chapterTitle = content.title.ifBlank { meta.title },
                                paragraphIndex = paraIdx,
                                absolutePath = imgFile.absolutePath,
                                caption = img.caption
                            )
                        )
                    }
                }
            }
        }

        // Fallback: any extracted image files inside books/<id>/images not already listed
        val imagesDir = File(File(booksRootDir, book.id), IMAGES_SUBDIR)
        if (imagesDir.isDirectory) {
            imagesDir.listFiles()
                ?.filter { it.isFile && it.length() > 0L }
                ?.sortedBy { it.name.lowercase() }
                ?.forEach { file ->
                    if (seenPaths.add(file.absolutePath)) {
                        result.add(
                            BookIllustrationItem(
                                chapterIndex = 0,
                                chapterTitle = book.title,
                                paragraphIndex = 0,
                                absolutePath = file.absolutePath,
                                caption = file.nameWithoutExtension
                            )
                        )
                    }
                }
        }

        return result
    }

    /**
     * Computes display storage size in bytes for a library book (prefers original archived source file,
     * falls back to total directory size so every entry in "Kho sách — Cần xử lý" shows an accurate size).
     */
    fun getBookStorageSizeBytes(book: LibraryBook): Long {
        val bookDir = File(booksRootDir, book.id)
        if (!bookDir.exists()) return 0L
        val sourceExt = InputFileType.entries
            .firstOrNull { it.label.equals(book.sourceType, ignoreCase = true) }
            ?.extension
        if (sourceExt != null) {
            val exactSource = File(bookDir, "source.$sourceExt")
            if (exactSource.isFile && exactSource.length() > 0L) {
                return exactSource.length()
            }
        }
        val epubSource = File(bookDir, SOURCE_EPUB_FILE_NAME)
        if (epubSource.isFile && epubSource.length() > 0L) return epubSource.length()
        val pdfSource = File(bookDir, SOURCE_PDF_FILE_NAME)
        if (pdfSource.isFile && pdfSource.length() > 0L) return pdfSource.length()

        return runCatching {
            bookDir.walkTopDown().filter { it.isFile }.sumOf { it.length() }
        }.getOrDefault(0L)
    }

    @Synchronized
    fun createCollection(rawName: String, nowMillis: Long = System.currentTimeMillis()): List<BookCollection> {
        val cleanName = rawName.trim()
        val (books, collections) = loadLibraryIndex()
        if (cleanName.isEmpty()) return collections
        val created = BookCollection(
            id = UUID.randomUUID().toString(),
            name = cleanName,
            createdAtMillis = nowMillis,
            bookIds = emptyList()
        )
        val updated = listOf(created) + collections
        saveLibraryIndex(books, updated)
        return updated
    }

    @Synchronized
    fun setCollectionBooks(collectionId: String, selectedBookIds: Set<String>): List<BookCollection> {
        val (books, collections) = loadLibraryIndex()
        val validIds = books.map { it.id }.toSet()
        val filtered = selectedBookIds.filter { it in validIds }
        val updated = collections.map { col ->
            if (col.id == collectionId) col.copy(bookIds = filtered) else col
        }
        saveLibraryIndex(books, updated)
        return updated
    }

    @Synchronized
    fun addBookToCollection(collectionId: String, bookId: String): List<BookCollection> {
        val (books, collections) = loadLibraryIndex()
        val updated = collections.map { col ->
            if (col.id == collectionId && bookId !in col.bookIds) {
                col.copy(bookIds = col.bookIds + bookId)
            } else {
                col
            }
        }
        saveLibraryIndex(books, updated)
        return updated
    }

    /**
     * Thêm danh sách [bookIds] vào bộ sưu tập có tên khớp [rawName] (không phân biệt hoa/thường).
     * - Nếu đã tồn tại bộ sưu tập trùng tên: tự động gộp toàn bộ sách mới vào bộ sưu tập đó (`createdNew = false`).
     * - Nếu chưa có: tạo bộ sưu tập mới chứa toàn bộ sách đó (`createdNew = true`).
     */
    @Synchronized
    fun getOrCreateCollectionAndAddBooks(
        rawName: String,
        bookIds: Collection<String>,
        nowMillis: Long = System.currentTimeMillis()
    ): Pair<List<BookCollection>, Boolean> {
        val cleanName = rawName.trim()
        val (books, collections) = loadLibraryIndex()
        if (cleanName.isEmpty()) return collections to false

        val validBookIds = books.map { it.id }.toSet()
        val incomingIds = bookIds.filter { it in validBookIds }.distinct()
        val existing = collections.firstOrNull { it.name.trim().equals(cleanName, ignoreCase = true) }

        return if (existing != null) {
            val updated = collections.map { col ->
                if (col.id == existing.id) {
                    val mergedIds = (col.bookIds + incomingIds).distinct()
                    col.copy(bookIds = mergedIds)
                } else {
                    col
                }
            }
            saveLibraryIndex(books, updated)
            updated to false
        } else {
            val created = BookCollection(
                id = UUID.randomUUID().toString(),
                name = cleanName,
                createdAtMillis = nowMillis,
                bookIds = incomingIds
            )
            val updated = listOf(created) + collections
            saveLibraryIndex(books, updated)
            updated to true
        }
    }

    @Synchronized
    fun renameCollection(collectionId: String, rawNewName: String): List<BookCollection> {
        val cleanName = rawNewName.trim()
        val (books, collections) = loadLibraryIndex()
        if (cleanName.isEmpty()) return collections
        val updated = collections.map { col ->
            if (col.id == collectionId) col.copy(name = cleanName) else col
        }
        saveLibraryIndex(books, updated)
        return updated
    }

    @Synchronized
    fun updateCollectionColor(collectionId: String, colorArgb: Long?): List<BookCollection> {
        val (books, collections) = loadLibraryIndex()
        val updated = collections.map { col ->
            if (col.id == collectionId) col.copy(colorArgb = colorArgb) else col
        }
        saveLibraryIndex(books, updated)
        return updated
    }

    @Synchronized
    fun deleteCollection(collectionId: String): List<BookCollection> {
        val (books, collections) = loadLibraryIndex()
        val updated = collections.filterNot { it.id == collectionId }
        saveLibraryIndex(books, updated)
        return updated
    }

    // -------------------------------------------------------------------------
    // External Audiobooks ("Sách nói") Offline Storage & Import
    // -------------------------------------------------------------------------

    private val externalAudiobooksDir: File
        get() = File(libraryRootDir, "external_audiobooks")

    private val externalAudiobooksIndexFile: File
        get() = File(libraryRootDir, "external_audiobooks_index.json")

    @Synchronized
    fun loadExternalAudiobooks(): List<ExternalAudiobookItem> {
        if (!externalAudiobooksIndexFile.isFile) return emptyList()
        return runCatching {
            val arr = JSONArray(externalAudiobooksIndexFile.readText(Charsets.UTF_8))
            val out = ArrayList<ExternalAudiobookItem>(arr.length())
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val id = obj.optString("id").trim()
                val filePath = obj.optString("filePath").trim()
                if (id.isEmpty() || filePath.isEmpty() || !File(filePath).isFile) continue
                val rawCover = obj.optString("coverPath").trim().takeIf { it.isNotEmpty() && File(it).isFile }
                out.add(
                    ExternalAudiobookItem(
                        id = id,
                        title = obj.optString("title").ifBlank { "Sách nói chưa đặt tên" },
                        author = obj.optString("author").ifBlank { "Nguồn ngoài" },
                        genre = obj.optString("genre").ifBlank { "Sách nói" },
                        coverPath = rawCover,
                        readingStatus = BookReadingStatus.fromKey(obj.optString("readingStatus")),
                        filePath = filePath,
                        durationMs = obj.optLong("durationMs", 0L).coerceAtLeast(0L),
                        positionMs = obj.optLong("positionMs", 0L).coerceAtLeast(0L),
                        addedAtMillis = obj.optLong("addedAtMillis", 0L)
                    )
                )
            }
            out.sortedByDescending { it.addedAtMillis }
        }.getOrDefault(emptyList())
    }

    @Synchronized
    private fun saveExternalAudiobooks(items: List<ExternalAudiobookItem>) {
        libraryRootDir.mkdirs()
        val arr = JSONArray()
        items.forEach { item ->
            arr.put(
                JSONObject().apply {
                    put("id", item.id)
                    put("title", item.title)
                    put("author", item.author)
                    put("genre", item.genre)
                    put("coverPath", item.coverPath.orEmpty())
                    put("readingStatus", item.readingStatus.storageKey)
                    put("filePath", item.filePath)
                    put("durationMs", item.durationMs)
                    put("positionMs", item.positionMs)
                    put("addedAtMillis", item.addedAtMillis)
                }
            )
        }
        val tmp = File(libraryRootDir, "external_audiobooks_index.json.tmp")
        tmp.writeText(arr.toString(), Charsets.UTF_8)
        if (!tmp.renameTo(externalAudiobooksIndexFile)) {
            externalAudiobooksIndexFile.writeText(arr.toString(), Charsets.UTF_8)
            tmp.delete()
        }
    }

    suspend fun importExternalAudiobookFromUri(
        context: Context,
        uri: Uri
    ): Result<ExternalAudiobookItem> = withContext(Dispatchers.IO) {
        runCatching {
            val resolver = context.contentResolver
            var displayName = "Sách nói"
            resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0) {
                        displayName = cursor.getString(idx)?.trim().orEmpty().ifBlank { displayName }
                    }
                }
            }
            val rawExt = displayName.substringAfterLast('.', "").lowercase()
            val safeExt = if (rawExt in setOf("mp3", "m4a", "m4b", "wav", "ogg", "aac", "flac", "opus", "webm")) {
                rawExt
            } else {
                "mp3"
            }
            val fallbackTitle = displayName.substringBeforeLast('.').trim().ifBlank { "Sách nói mới" }
            val id = UUID.randomUUID().toString()
            externalAudiobooksDir.mkdirs()
            val destFile = File(externalAudiobooksDir, "$id.$safeExt")

            val input = resolver.openInputStream(uri)
                ?: throw IllegalStateException("Không thể đọc tệp âm thanh đã chọn.")
            input.use { src ->
                FileOutputStream(destFile).use { dst ->
                    src.copyTo(dst, bufferSize = 32 * 1024)
                }
            }
            if (!destFile.isFile || destFile.length() <= 0L) {
                destFile.delete()
                throw IllegalStateException("Tệp âm thanh rỗng hoặc không hợp lệ.")
            }

            var extractedTitle = fallbackTitle
            var extractedAuthor = "Sách nói ngoại tuyến"
            var extractedGenre = "Sách nói"
            var extractedCoverPath: String? = null
            var durationMs = 0L
            val retriever = MediaMetadataRetriever()
            try {
                retriever.setDataSource(destFile.absolutePath)
                val metaTitle = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE)?.trim()
                val metaArtist = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST)?.trim()
                    ?: retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_AUTHOR)?.trim()
                val metaGenre = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_GENRE)?.trim()
                val metaDur = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()
                if (!metaTitle.isNullOrBlank()) extractedTitle = metaTitle
                if (!metaArtist.isNullOrBlank()) extractedAuthor = metaArtist
                if (!metaGenre.isNullOrBlank()) extractedGenre = metaGenre
                if (metaDur != null && metaDur > 0L) durationMs = metaDur
                val embeddedPic = runCatching { retriever.embeddedPicture }.getOrNull()
                if (embeddedPic != null && embeddedPic.isNotEmpty()) {
                    val coverFile = File(externalAudiobooksDir, "${id}_cover_${System.currentTimeMillis()}.jpg")
                    extractedCoverPath = saveCompressedCoverBytes(embeddedPic, coverFile)
                }
            } catch (_: Throwable) {
                // Keep fallback metadata
            } finally {
                runCatching { retriever.release() }
            }

            val created = ExternalAudiobookItem(
                id = id,
                title = extractedTitle,
                author = extractedAuthor,
                genre = extractedGenre,
                coverPath = extractedCoverPath,
                readingStatus = BookReadingStatus.READING,
                filePath = destFile.absolutePath,
                durationMs = durationMs,
                positionMs = 0L,
                addedAtMillis = System.currentTimeMillis()
            )
            synchronized(this@LibraryManager) {
                val current = loadExternalAudiobooks()
                saveExternalAudiobooks(listOf(created) + current)
            }
            created
        }
    }

    @Synchronized
    fun updateExternalAudiobookProgress(id: String, positionMs: Long, durationMs: Long) {
        val current = loadExternalAudiobooks()
        var changed = false
        val updated = current.map { item ->
            if (item.id == id) {
                changed = true
                item.copy(
                    positionMs = positionMs.coerceAtLeast(0L),
                    durationMs = if (durationMs > 0L) durationMs else item.durationMs
                )
            } else item
        }
        if (changed) {
            saveExternalAudiobooks(updated)
        }
    }

    @Synchronized
    fun renameExternalAudiobook(id: String, rawNewTitle: String): List<ExternalAudiobookItem> {
        val clean = rawNewTitle.trim()
        val current = loadExternalAudiobooks()
        if (clean.isEmpty()) return current
        val updated = current.map { item ->
            if (item.id == id) item.copy(title = clean) else item
        }
        saveExternalAudiobooks(updated)
        return updated
    }

    @Synchronized
    fun updateExternalAudiobookMetadataAndCover(
        context: Context,
        id: String,
        newTitle: String,
        newAuthor: String,
        newGenre: String,
        generatedCoverBitmap: Bitmap? = null,
        customCoverUri: Uri? = null,
        readingStatus: BookReadingStatus? = null
    ): Pair<List<ExternalAudiobookItem>, ExternalAudiobookItem?> {
        val current = loadExternalAudiobooks()
        val existing = current.firstOrNull { it.id == id } ?: return current to null
        externalAudiobooksDir.mkdirs()

        var resolvedCoverPath = existing.coverPath
        val newCoverFile = File(externalAudiobooksDir, "${id}_cover_${System.currentTimeMillis()}.jpg")

        val savedNewCover: String? = when {
            generatedCoverBitmap != null -> {
                runCatching {
                    FileOutputStream(newCoverFile).use { out ->
                        generatedCoverBitmap.compress(Bitmap.CompressFormat.JPEG, 95, out)
                    }
                    newCoverFile.takeIf { it.isFile && it.length() > 0L }?.absolutePath
                }.getOrNull()
            }
            customCoverUri != null -> {
                runCatching {
                    val rawBytes = context.contentResolver.openInputStream(customCoverUri)?.use { it.readBytes() }
                    if (rawBytes != null && rawBytes.isNotEmpty()) {
                        saveCompressedCoverBytes(rawBytes, newCoverFile)
                    } else null
                }.getOrNull()
            }
            else -> null
        }

        if (!savedNewCover.isNullOrBlank()) {
            externalAudiobooksDir.listFiles()
                ?.filter { it.isFile && it.name.startsWith("${id}_cover") && it.absolutePath != savedNewCover }
                ?.forEach { old -> runCatching { old.delete() } }
            resolvedCoverPath = savedNewCover
        }

        val updatedItem = existing.copy(
            title = newTitle.trim().ifBlank { existing.title },
            author = newAuthor.trim().ifBlank { "Sách nói ngoại tuyến" },
            genre = newGenre.trim().ifBlank { "Sách nói" },
            coverPath = resolvedCoverPath,
            readingStatus = readingStatus ?: existing.readingStatus
        )
        val updatedList = current.map { if (it.id == id) updatedItem else it }
        saveExternalAudiobooks(updatedList)
        return updatedList to updatedItem
    }

    @Synchronized
    fun resetExternalAudiobookProgress(id: String): List<ExternalAudiobookItem> {
        val current = loadExternalAudiobooks()
        val updated = current.map { item ->
            if (item.id == id) item.copy(positionMs = 0L) else item
        }
        saveExternalAudiobooks(updated)
        return updated
    }

    @Synchronized
    fun deleteExternalAudiobook(id: String): List<ExternalAudiobookItem> {
        val current = loadExternalAudiobooks()
        val target = current.firstOrNull { it.id == id }
        target?.let {
            runCatching { File(it.filePath).delete() }
            if (!it.coverPath.isNullOrBlank()) {
                runCatching { File(it.coverPath).delete() }
            }
        }
        externalAudiobooksDir.listFiles()
            ?.filter { it.isFile && it.name.startsWith("${id}_cover") }
            ?.forEach { old -> runCatching { old.delete() } }
        val updated = current.filterNot { it.id == id }
        saveExternalAudiobooks(updated)
        removeAudiobookFromAllAudiobookCollections(id)
        return updated
    }

    // -------------------------------------------------------------------------
    // Independent Audiobook Collections ("Bộ sưu tập sách nói") Persistence
    // -------------------------------------------------------------------------

    private val audiobookCollectionsIndexFile: File
        get() = File(libraryRootDir, "audiobook_collections_index.json")

    @Synchronized
    fun loadAudiobookCollections(): List<AudiobookCollection> {
        if (!audiobookCollectionsIndexFile.isFile) return emptyList()
        return runCatching {
            val arr = JSONArray(audiobookCollectionsIndexFile.readText(Charsets.UTF_8))
            val out = ArrayList<AudiobookCollection>(arr.length())
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val id = obj.optString("id").trim()
                val name = obj.optString("name").trim()
                if (id.isEmpty() || name.isEmpty()) continue
                val idsArr = obj.optJSONArray("audiobookIds")
                val ids = mutableListOf<String>()
                if (idsArr != null) {
                    for (j in 0 until idsArr.length()) {
                        val aid = idsArr.optString(j).trim()
                        if (aid.isNotEmpty()) ids.add(aid)
                    }
                }
                val colorArgb = if (obj.has("colorArgb") && !obj.isNull("colorArgb")) {
                    obj.optLong("colorArgb")
                } else null
                out.add(
                    AudiobookCollection(
                        id = id,
                        name = name,
                        createdAtMillis = obj.optLong("createdAtMillis", 0L),
                        audiobookIds = ids.distinct(),
                        colorArgb = colorArgb
                    )
                )
            }
            out.sortedByDescending { it.createdAtMillis }
        }.getOrDefault(emptyList())
    }

    @Synchronized
    private fun saveAudiobookCollections(collections: List<AudiobookCollection>) {
        libraryRootDir.mkdirs()
        val arr = JSONArray()
        collections.forEach { col ->
            arr.put(
                JSONObject().apply {
                    put("id", col.id)
                    put("name", col.name)
                    put("createdAtMillis", col.createdAtMillis)
                    put("audiobookIds", JSONArray(col.audiobookIds.distinct()))
                    if (col.colorArgb != null) put("colorArgb", col.colorArgb)
                }
            )
        }
        val tmp = File(libraryRootDir, "audiobook_collections_index.json.tmp")
        tmp.writeText(arr.toString(), Charsets.UTF_8)
        if (!tmp.renameTo(audiobookCollectionsIndexFile)) {
            audiobookCollectionsIndexFile.writeText(arr.toString(), Charsets.UTF_8)
            tmp.delete()
        }
    }

    @Synchronized
    fun createAudiobookCollection(
        rawName: String,
        initialAudiobookIds: List<String> = emptyList()
    ): List<AudiobookCollection> {
        val cleanName = rawName.trim()
        val current = loadAudiobookCollections()
        if (cleanName.isEmpty()) return current
        val created = AudiobookCollection(
            id = UUID.randomUUID().toString(),
            name = cleanName,
            createdAtMillis = System.currentTimeMillis(),
            audiobookIds = initialAudiobookIds.distinct()
        )
        val updated = listOf(created) + current
        saveAudiobookCollections(updated)
        return updated
    }

    @Synchronized
    fun addAudiobooksToCollections(
        audiobookIds: List<String>,
        targetCollectionIds: Set<String>
    ): List<AudiobookCollection> {
        val current = loadAudiobookCollections()
        if (audiobookIds.isEmpty() || targetCollectionIds.isEmpty()) return current
        val updated = current.map { col ->
            if (col.id in targetCollectionIds) {
                col.copy(audiobookIds = (col.audiobookIds + audiobookIds).distinct())
            } else col
        }
        saveAudiobookCollections(updated)
        return updated
    }

    @Synchronized
    fun setCollectionsForAudiobook(
        audiobookId: String,
        selectedCollectionIds: Set<String>
    ): List<AudiobookCollection> {
        val current = loadAudiobookCollections()
        val updated = current.map { col ->
            val shouldContain = col.id in selectedCollectionIds
            val nextIds = if (shouldContain) {
                (col.audiobookIds + audiobookId).distinct()
            } else {
                col.audiobookIds.filterNot { it == audiobookId }
            }
            col.copy(audiobookIds = nextIds)
        }
        saveAudiobookCollections(updated)
        return updated
    }

    @Synchronized
    fun renameAudiobookCollection(collectionId: String, rawNewName: String): List<AudiobookCollection> {
        val clean = rawNewName.trim()
        val current = loadAudiobookCollections()
        if (clean.isEmpty()) return current
        val updated = current.map { col ->
            if (col.id == collectionId) col.copy(name = clean) else col
        }
        saveAudiobookCollections(updated)
        return updated
    }

    @Synchronized
    fun deleteAudiobookCollection(collectionId: String): List<AudiobookCollection> {
        val current = loadAudiobookCollections()
        val updated = current.filterNot { it.id == collectionId }
        saveAudiobookCollections(updated)
        return updated
    }

    @Synchronized
    private fun removeAudiobookFromAllAudiobookCollections(audiobookId: String) {
        val current = loadAudiobookCollections()
        if (current.isEmpty()) return
        var changed = false
        val updated = current.map { col ->
            if (audiobookId in col.audiobookIds) {
                changed = true
                col.copy(audiobookIds = col.audiobookIds.filterNot { it == audiobookId })
            } else col
        }
        if (changed) saveAudiobookCollections(updated)
    }

    // -------------------------------------------------------------------------
    // Offline Character Scanning & Per-Book Character Voice Assignments
    // -------------------------------------------------------------------------

    /**
     * Quét hội thoại & nhân vật theo luồng từng chương (streaming):
     * - Đọc từng chương trên IO, phân tích trên Default rồi giải phóng ngay để không ngốn RAM hay đơ UI.
     * - Báo tiến độ trực tiếp qua [onProgress].
     */
    suspend fun scanBookCharactersStreaming(
        bookId: String,
        maxCharacters: Int = 7,
        onProgress: (scannedChapters: Int, totalChapters: Int) -> Unit = { _, _ -> }
    ): CharacterScanSummary {
        val toc = withContext(Dispatchers.IO) { loadBookToc(bookId) }
        if (toc.isEmpty()) {
            return CharacterScanSummary(emptyList(), 0, 0, 0)
        }
        val total = toc.size
        onProgress(0, total)
        val accumulator = StoryCharacterScanner.StreamingCharacterAccumulator()
        val ctx = currentCoroutineContext()

        for (index in toc.indices) {
            ctx.ensureActive()
            val chap = toc[index]
            val paragraphs = withContext(Dispatchers.IO) {
                loadChapterContent(bookId, chap).paragraphs
            }
            if (paragraphs.isNotEmpty()) {
                withContext(Dispatchers.Default) {
                    accumulator.ingestChapter(paragraphs)
                }
            }
            if (index == 0 || (index + 1) % 3 == 0 || index == total - 1) {
                onProgress(index + 1, total)
            }
        }

        val summary = withContext(Dispatchers.Default) {
            accumulator.buildSummary(maxCharacters = maxCharacters)
        }
        withContext(Dispatchers.IO) {
            saveScannedCharacters(bookId, summary.characters)
        }
        return summary
    }

    fun scanTopCharactersInBook(bookId: String, maxCharacters: Int = 7): List<DetectedCharacter> {
        val toc = loadBookToc(bookId)
        if (toc.isEmpty()) return emptyList()
        val accumulator = StoryCharacterScanner.StreamingCharacterAccumulator()
        for (chap in toc) {
            accumulator.ingestChapter(loadChapterContent(bookId, chap).paragraphs)
        }
        val detected = accumulator.buildSummary(maxCharacters = maxCharacters).characters
        saveScannedCharacters(bookId, detected)
        return detected
    }

    fun loadScannedCharacters(bookId: String): List<DetectedCharacter> {
        val file = File(File(booksRootDir, bookId), SCANNED_CHARACTERS_FILE_NAME)
        if (!file.exists()) return emptyList()
        return runCatching {
            val arr = JSONArray(file.readText(Charsets.UTF_8))
            val result = ArrayList<DetectedCharacter>(arr.length())
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val name = obj.optString("name").trim()
                val count = obj.optInt("mentionCount", 1).coerceAtLeast(1)
                val dialogues = obj.optInt("dialogueCount", 0).coerceAtLeast(0)
                val gender = CharacterGender.fromKey(obj.optString("gender", null))
                if (name.isNotEmpty()) {
                    result.add(
                        DetectedCharacter(
                            name = name,
                            mentionCount = count,
                            dialogueCount = dialogues,
                            gender = gender
                        )
                    )
                }
            }
            result
        }.getOrDefault(emptyList())
    }

    fun saveScannedCharacters(bookId: String, characters: List<DetectedCharacter>) {
        val bookDir = File(booksRootDir, bookId)
        if (!bookDir.exists()) return
        val file = File(bookDir, SCANNED_CHARACTERS_FILE_NAME)
        runCatching {
            val arr = JSONArray()
            characters.forEach { c ->
                if (c.name.isNotBlank()) {
                    arr.put(
                        JSONObject().apply {
                            put("name", c.name)
                            put("mentionCount", c.mentionCount)
                            put("dialogueCount", c.dialogueCount)
                            put("gender", c.gender.storageKey)
                        }
                    )
                }
            }
            file.writeText(arr.toString(), Charsets.UTF_8)
        }
    }

    fun loadBookVoiceCastingConfig(
        bookId: String,
        activeEngine: TtsEngineType,
        vieNeuVoices: List<VieNeuVoiceMeta> = emptyList(),
        globalMaleDefault: String = "",
        globalFemaleDefault: String = ""
    ): BookVoiceCastingConfig {
        val file = File(File(booksRootDir, bookId), CHARACTER_VOICES_FILE_NAME)
        if (!file.exists()) {
            return BookVoiceCastingConfig.sanitizeForEngine(
                config = BookVoiceCastingConfig.defaultForEngine(activeEngine, vieNeuVoices),
                activeEngine = activeEngine,
                vieNeuVoices = vieNeuVoices,
                fallbackMaleId = globalMaleDefault,
                fallbackFemaleId = globalFemaleDefault
            )
        }
        val rawConfig = runCatching {
            val obj = JSONObject(file.readText(Charsets.UTF_8))
            if (obj.optBoolean("__v2__", false)) {
                val savedEngine = TtsEngineType.fromKey(obj.optString("engineType", null))
                val maleId = obj.optString("defaultMaleVoiceId", "").trim()
                val femaleId = obj.optString("defaultFemaleVoiceId", "").trim()
                val part1Enabled = obj.optBoolean("part1Enabled", true)
                val part2Enabled = obj.optBoolean("part2Enabled", true)
                val charsObj = obj.optJSONObject("characters")
                val charMap = LinkedHashMap<String, String>()
                if (charsObj != null) {
                    val keys = charsObj.keys()
                    while (keys.hasNext()) {
                        val charName = keys.next().trim()
                        val vId = charsObj.optString(charName, "").trim()
                        if (charName.isNotEmpty() && vId.isNotEmpty()) {
                            charMap[charName] = vId
                        }
                    }
                }
                BookVoiceCastingConfig(
                    engineType = savedEngine,
                    defaultMaleVoiceId = maleId,
                    defaultFemaleVoiceId = femaleId,
                    characterVoiceIds = charMap,
                    part1GenderVoicesEnabled = part1Enabled,
                    part2CharacterVoicesEnabled = part2Enabled
                )
            } else {
                // Legacy flat map (stored System TTS ReaderVoiceProfile keys)
                val charMap = LinkedHashMap<String, String>()
                val keys = obj.keys()
                while (keys.hasNext()) {
                    val name = keys.next().trim()
                    val voiceKey = obj.optString(name).trim()
                    if (name.isNotEmpty() && voiceKey.isNotEmpty()) {
                        charMap[name] = ReaderVoiceProfile.fromKey(voiceKey).storageKey
                    }
                }
                BookVoiceCastingConfig(
                    engineType = TtsEngineType.SYSTEM_TTS,
                    defaultMaleVoiceId = ReaderVoiceProfile.MALE_1.storageKey,
                    defaultFemaleVoiceId = ReaderVoiceProfile.FEMALE_1.storageKey,
                    characterVoiceIds = charMap
                )
            }
        }.getOrElse {
            BookVoiceCastingConfig.defaultForEngine(activeEngine, vieNeuVoices)
        }

        return BookVoiceCastingConfig.sanitizeForEngine(
            config = rawConfig,
            activeEngine = activeEngine,
            vieNeuVoices = vieNeuVoices,
            fallbackMaleId = globalMaleDefault,
            fallbackFemaleId = globalFemaleDefault
        )
    }

    fun saveBookVoiceCastingConfig(bookId: String, config: BookVoiceCastingConfig) {
        val bookDir = File(booksRootDir, bookId)
        if (!bookDir.exists()) return
        val file = File(bookDir, CHARACTER_VOICES_FILE_NAME)
        runCatching {
            val charsObj = JSONObject()
            config.characterVoiceIds.forEach { (charName, voiceId) ->
                if (charName.isNotBlank() && voiceId.isNotBlank()) {
                    charsObj.put(charName, voiceId)
                }
            }
            val root = JSONObject().apply {
                put("__v2__", true)
                put("engineType", config.engineType.storageKey)
                put("defaultMaleVoiceId", config.defaultMaleVoiceId)
                put("defaultFemaleVoiceId", config.defaultFemaleVoiceId)
                put("part1Enabled", config.part1GenderVoicesEnabled)
                put("part2Enabled", config.part2CharacterVoicesEnabled)
                put("characters", charsObj)
            }
            file.writeText(root.toString(), Charsets.UTF_8)
        }
    }

    fun loadCharacterVoiceAssignments(bookId: String): Map<String, ReaderVoiceProfile> {
        val cfg = loadBookVoiceCastingConfig(bookId, TtsEngineType.SYSTEM_TTS)
        val result = LinkedHashMap<String, ReaderVoiceProfile>()
        cfg.characterVoiceIds.forEach { (name, voiceKey) ->
            result[name] = ReaderVoiceProfile.fromKey(voiceKey)
        }
        return result
    }

    fun saveCharacterVoiceAssignments(bookId: String, assignments: Map<String, ReaderVoiceProfile>) {
        val current = loadBookVoiceCastingConfig(bookId, TtsEngineType.SYSTEM_TTS)
        saveBookVoiceCastingConfig(
            bookId = bookId,
            config = current.copy(
                engineType = TtsEngineType.SYSTEM_TTS,
                characterVoiceIds = assignments.mapValues { it.value.storageKey }
            )
        )
    }

    // -------------------------------------------------------------------------
    // Reader Preferences (Font 13..48sp, Paper, Scroll Direction, Margin, Line/Letter Spacing, TTS & Ambient)
    // -------------------------------------------------------------------------

    fun getReaderPreferences(): ReaderPreferences {
        val p = prefs ?: return ReaderPreferences()
        // Một lần duy nhất khi cập nhật bản mới: áp giao diện đọc mặc định mới (font, độ đậm, nền giấy, dãn dòng).
        if (p.getInt(KEY_READER_STYLE_VERSION, 0) < READER_STYLE_VERSION) {
            p.edit()
                .putString(KEY_FONT_ID, DEFAULT_FONT_ID)
                .putString(KEY_FONT_WEIGHT, ReaderFontWeight.LIGHT.storageKey)
                .putString(KEY_PAPER_THEME, ReaderPaperTheme.BOOK_BROWN.storageKey)
                .putFloat(KEY_LINE_HEIGHT_MULT, DEFAULT_LINE_HEIGHT_MULT)
                .putInt(KEY_READER_STYLE_VERSION, READER_STYLE_VERSION)
                .apply()
        }
        val pitchMap = LinkedHashMap<String, Float>()
        val pitchJson = p.getString(KEY_CUSTOM_VOICE_PITCHES, null)
        if (!pitchJson.isNullOrBlank()) {
            runCatching {
                val obj = JSONObject(pitchJson)
                val keys = obj.keys()
                while (keys.hasNext()) {
                    val key = keys.next()
                    val v = obj.optDouble(key, Double.NaN)
                    if (!v.isNaN()) {
                        pitchMap[key] = v.toFloat().coerceIn(MIN_VOICE_PITCH, MAX_VOICE_PITCH)
                    }
                }
            }
        }
            val appFilesDir = libraryRootDir.parentFile ?: libraryRootDir
            val fixedBgFile = File(appFilesDir, CUSTOM_READER_BG_FILE_NAME)
            val savedCustomBgPath = p.getString(KEY_CUSTOM_PAPER_BG_PATH, null)
                ?.takeIf { it.isNotBlank() && File(it).isFile }
                ?: fixedBgFile.takeIf { it.isFile }?.absolutePath
            val rawPaperTheme = ReaderPaperTheme.fromKey(p.getString(KEY_PAPER_THEME, null))
            val resolvedPaperTheme = if (rawPaperTheme == ReaderPaperTheme.CUSTOM_IMAGE && savedCustomBgPath == null) {
                ReaderPaperTheme.CLASSIC_SAMPLE
            } else {
                rawPaperTheme
            }
            return ReaderPreferences(
                fontSizeSp = p.getFloat(KEY_FONT_SIZE, 18f).coerceIn(MIN_FONT_SIZE_SP, MAX_FONT_SIZE_SP),
                fontId = p.getString(KEY_FONT_ID, DEFAULT_FONT_ID)?.takeIf { it.isNotBlank() } ?: DEFAULT_FONT_ID,
                fontWeight = ReaderFontWeight.fromKey(p.getString(KEY_FONT_WEIGHT, null)),
                paperTheme = resolvedPaperTheme,
                customPaperBgPath = savedCustomBgPath,
                customPaperBgUpdatedAt = p.getLong(
                    KEY_CUSTOM_PAPER_BG_UPDATED_AT,
                    savedCustomBgPath?.let { File(it).lastModified() } ?: 0L
                ),
                customPaperBgOverlayAlpha = p.getFloat(
                    KEY_CUSTOM_PAPER_BG_OVERLAY_ALPHA,
                    DEFAULT_CUSTOM_BG_OVERLAY_ALPHA
                ).coerceIn(MIN_CUSTOM_BG_OVERLAY_ALPHA, MAX_CUSTOM_BG_OVERLAY_ALPHA),
                customPaperBgOverlayDark = p.getBoolean(KEY_CUSTOM_PAPER_BG_OVERLAY_DARK, false),
                scrollDirection = ReaderScrollDirection.fromKey(p.getString(KEY_SCROLL_DIRECTION, null)),
            horizontalPageEffect = HorizontalPageEffect.fromKey(p.getString(KEY_HORIZONTAL_PAGE_EFFECT, null)),
            pageTurnSpeed = p.getFloat(KEY_PAGE_TURN_SPEED, DEFAULT_PAGE_TURN_SPEED)
                .coerceIn(MIN_PAGE_TURN_SPEED, MAX_PAGE_TURN_SPEED),
            pageMarginDp = p.getFloat(KEY_PAGE_MARGIN_DP, DEFAULT_PAGE_MARGIN_DP)
                .coerceIn(MIN_PAGE_MARGIN_DP, MAX_PAGE_MARGIN_DP),
            topMarginDp = p.getFloat(KEY_TOP_MARGIN_DP, DEFAULT_TOP_MARGIN_DP)
                .coerceIn(MIN_TOP_MARGIN_DP, MAX_TOP_MARGIN_DP),
            bottomMarginDp = p.getFloat(KEY_BOTTOM_MARGIN_DP, DEFAULT_BOTTOM_MARGIN_DP)
                .coerceIn(MIN_BOTTOM_MARGIN_DP, MAX_BOTTOM_MARGIN_DP),
            lineHeightMultiplier = p.getFloat(KEY_LINE_HEIGHT_MULT, DEFAULT_LINE_HEIGHT_MULT)
                .coerceIn(MIN_LINE_HEIGHT_MULT, MAX_LINE_HEIGHT_MULT),
            paragraphSpacingDp = p.getFloat(KEY_PARAGRAPH_SPACING_DP, DEFAULT_PARAGRAPH_SPACING_DP)
                .coerceIn(MIN_PARAGRAPH_SPACING_DP, MAX_PARAGRAPH_SPACING_DP),
            letterSpacingSp = p.getFloat(KEY_LETTER_SPACING_SP, DEFAULT_LETTER_SPACING_SP)
                .coerceIn(MIN_LETTER_SPACING_SP, MAX_LETTER_SPACING_SP),
            speechRate = p.getFloat(KEY_SPEECH_RATE, 1.0f).coerceIn(MIN_ADVANCED_RATE, MAX_ADVANCED_RATE),
            voiceProfile = ReaderVoiceProfile.fromKey(p.getString(KEY_VOICE_PROFILE, null)),
            customVoicePitches = pitchMap,
            characterVoicesEnabled = p.getBoolean(KEY_CHARACTER_VOICES_ENABLED, true),
            ttsEngineType = TtsEngineType.fromKey(p.getString(KEY_TTS_ENGINE_TYPE, null)),
            ambientSound = AmbientSoundTrack.fromKey(p.getString(KEY_AMBIENT_SOUND, null)),
            selectedCustomAmbientId = p.getString(KEY_SELECTED_CUSTOM_AMBIENT_ID, null)?.takeIf { it.isNotBlank() },
            ambientVolume = p.getFloat(KEY_AMBIENT_VOLUME, DEFAULT_AMBIENT_VOLUME)
                .coerceIn(MIN_AMBIENT_VOLUME, MAX_AMBIENT_VOLUME),
            autoPlayAmbientWithAudio = p.getBoolean(KEY_AUTO_PLAY_AMBIENT, true),
            selectedSystemVoiceName = p.getString(KEY_SELECTED_SYSTEM_VOICE, null)?.takeIf { it.isNotBlank() },
            advancedCustomEnabled = p.getBoolean(KEY_ADVANCED_CUSTOM_ENABLED, false),
            customPitch = p.getFloat(KEY_CUSTOM_PITCH, DEFAULT_ADVANCED_PITCH)
                .coerceIn(MIN_ADVANCED_PITCH, MAX_ADVANCED_PITCH),
            customSpeechRate = p.getFloat(KEY_CUSTOM_SPEECH_RATE, DEFAULT_ADVANCED_RATE)
                .coerceIn(MIN_ADVANCED_RATE, MAX_ADVANCED_RATE),
            sentencePauseMs = p.getInt(KEY_SENTENCE_PAUSE_MS, DEFAULT_SENTENCE_PAUSE_MS)
                .coerceIn(MIN_SENTENCE_PAUSE_MS, MAX_SENTENCE_PAUSE_MS),
            vieNeuVoiceName = p.getString(KEY_VIENEU_VOICE_NAME, DEFAULT_VIENEU_VOICE_NAME)
                ?.takeIf { it.isNotBlank() } ?: DEFAULT_VIENEU_VOICE_NAME,
            vieNeuTurboVoiceName = p.getString(KEY_VIENEU_TURBO_VOICE_NAME, DEFAULT_VIENEU_TURBO_VOICE_NAME)
                ?.takeIf { it.isNotBlank() } ?: DEFAULT_VIENEU_TURBO_VOICE_NAME,
            vieNeuSteps = p.getInt(KEY_VIENEU_STEPS, DEFAULT_VIENEU_STEPS)
                .coerceIn(MIN_VIENEU_STEPS, MAX_VIENEU_STEPS),
            vieNeuCfg = p.getFloat(KEY_VIENEU_CFG, DEFAULT_VIENEU_CFG)
                .coerceIn(MIN_VIENEU_CFG, MAX_VIENEU_CFG),
            vieNeuClarityBoost = p.getBoolean(KEY_VIENEU_CLARITY_BOOST, DEFAULT_VIENEU_CLARITY_BOOST),
            defaultMaleVoiceId = p.getString(KEY_DEFAULT_MALE_VOICE_ID, "")?.trim().orEmpty(),
            defaultFemaleVoiceId = p.getString(KEY_DEFAULT_FEMALE_VOICE_ID, "")?.trim().orEmpty(),
            translationMode = ReaderTranslationMode.fromKey(p.getString(KEY_TRANSLATION_MODE, null))
        )
    }

    fun saveReaderPreferences(readerPrefs: ReaderPreferences) {
        val pitchObj = JSONObject()
        readerPrefs.customVoicePitches.forEach { (k, v) ->
            pitchObj.put(k, v.coerceIn(MIN_VOICE_PITCH, MAX_VOICE_PITCH).toDouble())
        }
        prefs?.edit()
            ?.putFloat(KEY_FONT_SIZE, readerPrefs.fontSizeSp.coerceIn(MIN_FONT_SIZE_SP, MAX_FONT_SIZE_SP))
            ?.putString(KEY_FONT_ID, readerPrefs.fontId.ifBlank { DEFAULT_FONT_ID })
            ?.putString(KEY_FONT_WEIGHT, readerPrefs.fontWeight.storageKey)
            ?.putString(KEY_PAPER_THEME, readerPrefs.paperTheme.storageKey)
            ?.putString(KEY_CUSTOM_PAPER_BG_PATH, readerPrefs.customPaperBgPath ?: "")
            ?.putLong(KEY_CUSTOM_PAPER_BG_UPDATED_AT, readerPrefs.customPaperBgUpdatedAt)
            ?.putFloat(
                KEY_CUSTOM_PAPER_BG_OVERLAY_ALPHA,
                readerPrefs.customPaperBgOverlayAlpha.coerceIn(
                    MIN_CUSTOM_BG_OVERLAY_ALPHA,
                    MAX_CUSTOM_BG_OVERLAY_ALPHA
                )
            )
            ?.putBoolean(KEY_CUSTOM_PAPER_BG_OVERLAY_DARK, readerPrefs.customPaperBgOverlayDark)
            ?.putString(KEY_SCROLL_DIRECTION, readerPrefs.scrollDirection.storageKey)
            ?.putString(KEY_HORIZONTAL_PAGE_EFFECT, readerPrefs.horizontalPageEffect.storageKey)
            ?.putFloat(
                KEY_PAGE_TURN_SPEED,
                readerPrefs.pageTurnSpeed.coerceIn(MIN_PAGE_TURN_SPEED, MAX_PAGE_TURN_SPEED)
            )
            ?.putFloat(
                KEY_PAGE_MARGIN_DP,
                readerPrefs.pageMarginDp.coerceIn(MIN_PAGE_MARGIN_DP, MAX_PAGE_MARGIN_DP)
            )
            ?.putFloat(
                KEY_TOP_MARGIN_DP,
                readerPrefs.topMarginDp.coerceIn(MIN_TOP_MARGIN_DP, MAX_TOP_MARGIN_DP)
            )
            ?.putFloat(
                KEY_BOTTOM_MARGIN_DP,
                readerPrefs.bottomMarginDp.coerceIn(MIN_BOTTOM_MARGIN_DP, MAX_BOTTOM_MARGIN_DP)
            )
            ?.putFloat(
                KEY_LINE_HEIGHT_MULT,
                readerPrefs.lineHeightMultiplier.coerceIn(MIN_LINE_HEIGHT_MULT, MAX_LINE_HEIGHT_MULT)
            )
            ?.putFloat(
                KEY_PARAGRAPH_SPACING_DP,
                readerPrefs.paragraphSpacingDp.coerceIn(MIN_PARAGRAPH_SPACING_DP, MAX_PARAGRAPH_SPACING_DP)
            )
            ?.putFloat(
                KEY_LETTER_SPACING_SP,
                readerPrefs.letterSpacingSp.coerceIn(MIN_LETTER_SPACING_SP, MAX_LETTER_SPACING_SP)
            )
            ?.putFloat(
                KEY_SPEECH_RATE,
                readerPrefs.speechRate.coerceIn(MIN_ADVANCED_RATE, MAX_ADVANCED_RATE)
            )
            ?.putString(KEY_VOICE_PROFILE, readerPrefs.voiceProfile.storageKey)
            ?.putString(KEY_CUSTOM_VOICE_PITCHES, pitchObj.toString())
            ?.putBoolean(KEY_CHARACTER_VOICES_ENABLED, readerPrefs.characterVoicesEnabled)
            ?.putString(KEY_TTS_ENGINE_TYPE, readerPrefs.ttsEngineType.storageKey)
            ?.putString(KEY_AMBIENT_SOUND, readerPrefs.ambientSound.storageKey)
            ?.putString(KEY_SELECTED_CUSTOM_AMBIENT_ID, readerPrefs.selectedCustomAmbientId ?: "")
            ?.putFloat(
                KEY_AMBIENT_VOLUME,
                readerPrefs.ambientVolume.coerceIn(MIN_AMBIENT_VOLUME, MAX_AMBIENT_VOLUME)
            )
            ?.putBoolean(KEY_AUTO_PLAY_AMBIENT, readerPrefs.autoPlayAmbientWithAudio)
            ?.putString(KEY_SELECTED_SYSTEM_VOICE, readerPrefs.selectedSystemVoiceName ?: "")
            ?.putBoolean(KEY_ADVANCED_CUSTOM_ENABLED, readerPrefs.advancedCustomEnabled)
            ?.putFloat(
                KEY_CUSTOM_PITCH,
                readerPrefs.customPitch.coerceIn(MIN_ADVANCED_PITCH, MAX_ADVANCED_PITCH)
            )
            ?.putFloat(
                KEY_CUSTOM_SPEECH_RATE,
                readerPrefs.customSpeechRate.coerceIn(MIN_ADVANCED_RATE, MAX_ADVANCED_RATE)
            )
            ?.putInt(
                KEY_SENTENCE_PAUSE_MS,
                readerPrefs.sentencePauseMs.coerceIn(MIN_SENTENCE_PAUSE_MS, MAX_SENTENCE_PAUSE_MS)
            )
            ?.putString(
                KEY_VIENEU_VOICE_NAME,
                readerPrefs.vieNeuVoiceName.ifBlank { DEFAULT_VIENEU_VOICE_NAME }
            )
            ?.putString(
                KEY_VIENEU_TURBO_VOICE_NAME,
                readerPrefs.vieNeuTurboVoiceName.ifBlank { DEFAULT_VIENEU_TURBO_VOICE_NAME }
            )
            ?.putInt(
                KEY_VIENEU_STEPS,
                readerPrefs.vieNeuSteps.coerceIn(MIN_VIENEU_STEPS, MAX_VIENEU_STEPS)
            )
            ?.putFloat(
                KEY_VIENEU_CFG,
                readerPrefs.vieNeuCfg.coerceIn(MIN_VIENEU_CFG, MAX_VIENEU_CFG)
            )
            ?.putBoolean(KEY_VIENEU_CLARITY_BOOST, readerPrefs.vieNeuClarityBoost)
            ?.putString(KEY_DEFAULT_MALE_VOICE_ID, readerPrefs.defaultMaleVoiceId)
            ?.putString(KEY_DEFAULT_FEMALE_VOICE_ID, readerPrefs.defaultFemaleVoiceId)
            ?.putString(KEY_TRANSLATION_MODE, readerPrefs.translationMode.storageKey)
            ?.apply()
    }

    /**
     * Independent display preferences exclusively for WDE Web Reader mode
     * (font, weight, size, page turn mode/effect/speed, margins, spacing, paper theme & custom background)
     * — completely decoupled from the main Book Reader.
     */
    fun getWdeWebReaderPreferences(): ReaderPreferences {
        val p = prefs ?: return ReaderPreferences()
        val appFilesDir = libraryRootDir.parentFile ?: libraryRootDir
        val fixedWdeBgFile = File(appFilesDir, WDE_CUSTOM_READER_BG_FILE_NAME)
        val savedCustomBgPath = p.getString(KEY_WDE_WEB_CUSTOM_PAPER_BG_PATH, null)
            ?.takeIf { it.isNotBlank() && File(it).exists() }
            ?: fixedWdeBgFile.takeIf { it.exists() && it.length() > 0L }?.absolutePath
        val savedCustomBgUpdatedAt = p.getLong(KEY_WDE_WEB_CUSTOM_PAPER_BG_UPDATED_AT, 0L)
            .takeIf { it > 0L }
            ?: fixedWdeBgFile.takeIf { it.exists() }?.lastModified()
            ?: 0L
        val rawPaperTheme = ReaderPaperTheme.fromKey(p.getString(KEY_WDE_WEB_PAPER_THEME, null))
        val safeTheme = if (rawPaperTheme == ReaderPaperTheme.CUSTOM_IMAGE && savedCustomBgPath == null) {
            ReaderPaperTheme.CLASSIC_SAMPLE
        } else {
            rawPaperTheme
        }
        return ReaderPreferences(
            fontSizeSp = p.getFloat(KEY_WDE_WEB_FONT_SIZE, 18f)
                .coerceIn(MIN_FONT_SIZE_SP, MAX_FONT_SIZE_SP),
            fontId = p.getString(KEY_WDE_WEB_FONT_ID, DEFAULT_FONT_ID)
                ?.takeIf { it.isNotBlank() } ?: DEFAULT_FONT_ID,
            fontWeight = ReaderFontWeight.fromKey(p.getString(KEY_WDE_WEB_FONT_WEIGHT, null)),
            paperTheme = safeTheme,
            customPaperBgPath = savedCustomBgPath,
            customPaperBgUpdatedAt = savedCustomBgUpdatedAt,
            customPaperBgOverlayAlpha = p.getFloat(
                KEY_WDE_WEB_CUSTOM_PAPER_BG_OVERLAY_ALPHA,
                DEFAULT_CUSTOM_BG_OVERLAY_ALPHA
            ).coerceIn(MIN_CUSTOM_BG_OVERLAY_ALPHA, MAX_CUSTOM_BG_OVERLAY_ALPHA),
            customPaperBgOverlayDark = p.getBoolean(KEY_WDE_WEB_CUSTOM_PAPER_BG_OVERLAY_DARK, false),
            scrollDirection = ReaderScrollDirection.fromKey(p.getString(KEY_WDE_WEB_SCROLL_DIR, null)),
            horizontalPageEffect = HorizontalPageEffect.fromKey(p.getString(KEY_WDE_WEB_HORIZONTAL_EFFECT, null)),
            pageTurnSpeed = p.getFloat(KEY_WDE_WEB_PAGE_TURN_SPEED, DEFAULT_PAGE_TURN_SPEED)
                .coerceIn(MIN_PAGE_TURN_SPEED, MAX_PAGE_TURN_SPEED),
            pageMarginDp = p.getFloat(KEY_WDE_WEB_PAGE_MARGIN_DP, DEFAULT_PAGE_MARGIN_DP)
                .coerceIn(MIN_PAGE_MARGIN_DP, MAX_PAGE_MARGIN_DP),
            topMarginDp = p.getFloat(KEY_WDE_WEB_TOP_MARGIN_DP, DEFAULT_TOP_MARGIN_DP)
                .coerceIn(MIN_TOP_MARGIN_DP, MAX_TOP_MARGIN_DP),
            bottomMarginDp = p.getFloat(KEY_WDE_WEB_BOTTOM_MARGIN_DP, DEFAULT_BOTTOM_MARGIN_DP)
                .coerceIn(MIN_BOTTOM_MARGIN_DP, MAX_BOTTOM_MARGIN_DP),
            lineHeightMultiplier = p.getFloat(KEY_WDE_WEB_LINE_HEIGHT_MULT, DEFAULT_LINE_HEIGHT_MULT)
                .coerceIn(MIN_LINE_HEIGHT_MULT, MAX_LINE_HEIGHT_MULT),
            paragraphSpacingDp = p.getFloat(KEY_WDE_WEB_PARAGRAPH_SPACING_DP, DEFAULT_PARAGRAPH_SPACING_DP)
                .coerceIn(MIN_PARAGRAPH_SPACING_DP, MAX_PARAGRAPH_SPACING_DP),
            letterSpacingSp = p.getFloat(KEY_WDE_WEB_LETTER_SPACING_SP, DEFAULT_LETTER_SPACING_SP)
                .coerceIn(MIN_LETTER_SPACING_SP, MAX_LETTER_SPACING_SP),
            justifyText = p.getBoolean(KEY_WDE_WEB_JUSTIFY_TEXT, true)
        )
    }

    fun saveWdeWebReaderPreferences(wdePrefs: ReaderPreferences) {
        prefs?.edit()
            ?.putFloat(
                KEY_WDE_WEB_FONT_SIZE,
                wdePrefs.fontSizeSp.coerceIn(MIN_FONT_SIZE_SP, MAX_FONT_SIZE_SP)
            )
            ?.putString(KEY_WDE_WEB_FONT_ID, wdePrefs.fontId.ifBlank { DEFAULT_FONT_ID })
            ?.putString(KEY_WDE_WEB_FONT_WEIGHT, wdePrefs.fontWeight.storageKey)
            ?.putString(KEY_WDE_WEB_PAPER_THEME, wdePrefs.paperTheme.storageKey)
            ?.apply {
                if (wdePrefs.customPaperBgPath.isNullOrBlank()) {
                    remove(KEY_WDE_WEB_CUSTOM_PAPER_BG_PATH)
                    remove(KEY_WDE_WEB_CUSTOM_PAPER_BG_UPDATED_AT)
                } else {
                    putString(KEY_WDE_WEB_CUSTOM_PAPER_BG_PATH, wdePrefs.customPaperBgPath)
                    putLong(KEY_WDE_WEB_CUSTOM_PAPER_BG_UPDATED_AT, wdePrefs.customPaperBgUpdatedAt)
                }
            }
            ?.putFloat(
                KEY_WDE_WEB_CUSTOM_PAPER_BG_OVERLAY_ALPHA,
                wdePrefs.customPaperBgOverlayAlpha.coerceIn(MIN_CUSTOM_BG_OVERLAY_ALPHA, MAX_CUSTOM_BG_OVERLAY_ALPHA)
            )
            ?.putBoolean(KEY_WDE_WEB_CUSTOM_PAPER_BG_OVERLAY_DARK, wdePrefs.customPaperBgOverlayDark)
            ?.putString(KEY_WDE_WEB_SCROLL_DIR, wdePrefs.scrollDirection.storageKey)
            ?.putString(KEY_WDE_WEB_HORIZONTAL_EFFECT, wdePrefs.horizontalPageEffect.storageKey)
            ?.putFloat(
                KEY_WDE_WEB_PAGE_TURN_SPEED,
                wdePrefs.pageTurnSpeed.coerceIn(MIN_PAGE_TURN_SPEED, MAX_PAGE_TURN_SPEED)
            )
            ?.putFloat(
                KEY_WDE_WEB_PAGE_MARGIN_DP,
                wdePrefs.pageMarginDp.coerceIn(MIN_PAGE_MARGIN_DP, MAX_PAGE_MARGIN_DP)
            )
            ?.putFloat(
                KEY_WDE_WEB_TOP_MARGIN_DP,
                wdePrefs.topMarginDp.coerceIn(MIN_TOP_MARGIN_DP, MAX_TOP_MARGIN_DP)
            )
            ?.putFloat(
                KEY_WDE_WEB_BOTTOM_MARGIN_DP,
                wdePrefs.bottomMarginDp.coerceIn(MIN_BOTTOM_MARGIN_DP, MAX_BOTTOM_MARGIN_DP)
            )
            ?.putFloat(
                KEY_WDE_WEB_LINE_HEIGHT_MULT,
                wdePrefs.lineHeightMultiplier.coerceIn(MIN_LINE_HEIGHT_MULT, MAX_LINE_HEIGHT_MULT)
            )
            ?.putFloat(
                KEY_WDE_WEB_PARAGRAPH_SPACING_DP,
                wdePrefs.paragraphSpacingDp.coerceIn(MIN_PARAGRAPH_SPACING_DP, MAX_PARAGRAPH_SPACING_DP)
            )
            ?.putFloat(
                KEY_WDE_WEB_LETTER_SPACING_SP,
                wdePrefs.letterSpacingSp.coerceIn(MIN_LETTER_SPACING_SP, MAX_LETTER_SPACING_SP)
            )
            ?.putBoolean(KEY_WDE_WEB_JUSTIFY_TEXT, wdePrefs.justifyText)
            ?.apply()
    }

    /**
     * Sao chép & nén chuẩn ảnh nền đọc sách do người dùng chọn từ bộ nhớ máy (`PickVisualMedia` / `GetContent`):
     * - Đọc luồng URI **1 lần duy nhất** (kèm dự phòng `openAssetFileDescriptor` / `openFileDescriptor` / `file://`)
     *   ra tệp tạm cục bộ để tránh lỗi stream dùng 1 lần hoặc mất quyền URI trên Xiaomi/Samsung/Android 11–15.
     * - Giải mã bằng `ImageDecoder` (Android 9+, hỗ trợ cả HEIC/HEIF/AVIF/WebP & tự xoay EXIF) với dự phòng `BitmapFactory`.
     * - Thu nhỏ tỷ lệ về tối đa chiều dài 1920px để giữ ảnh sắc nét mà nhẹ RAM.
     * - Lưu cố định vào `File(context.filesDir, "custom_reader_bg.jpg")` kèm thời điểm cập nhật `bgUpdatedAt`.
     */
    suspend fun importCustomReaderBackgroundFromUri(
        context: Context,
        uri: Uri,
        targetFileName: String = CUSTOM_READER_BG_FILE_NAME
    ): Result<Pair<String, Long>> = withContext(Dispatchers.IO) {
        runCatching {
            val appCtx = context.applicationContext
            val maxDim = CUSTOM_READER_BG_MAX_PX
            val cacheDirSafe = (appCtx.cacheDir ?: appCtx.filesDir).apply { mkdirs() }
            val rawTempFile = File(cacheDirSafe, "custom_reader_bg_raw_${System.currentTimeMillis()}.tmp")

            try {
                // 1. Chép luồng ảnh từ URI vào tệp tạm cục bộ chỉ trong 1 lần mở duy nhất
                var copiedBytes = 0L
                val openers: List<() -> java.io.InputStream?> = listOf(
                    { runCatching { context.contentResolver.openInputStream(uri) }.getOrNull() },
                    { runCatching { appCtx.contentResolver.openInputStream(uri) }.getOrNull() },
                    { runCatching { context.contentResolver.openAssetFileDescriptor(uri, "r")?.createInputStream() }.getOrNull() },
                    {
                        runCatching {
                            val pfd = context.contentResolver.openFileDescriptor(uri, "r")
                            if (pfd != null) ParcelFileDescriptor.AutoCloseInputStream(pfd) else null
                        }.getOrNull()
                    },
                    {
                        if (uri.scheme == "file" && !uri.path.isNullOrBlank()) {
                            runCatching { FileInputStream(File(uri.path!!)) }.getOrNull()
                        } else {
                            null
                        }
                    }
                )
                for (opener in openers) {
                    val stream = opener() ?: continue
                    stream.use { input ->
                        FileOutputStream(rawTempFile).use { output ->
                            copiedBytes = input.copyTo(output, bufferSize = 32 * 1024)
                            output.flush()
                        }
                    }
                    if (copiedBytes > 0L) break
                }

                if (copiedBytes <= 0L || !rawTempFile.exists() || rawTempFile.length() <= 0L) {
                    error("Không thể đọc ảnh đã chọn từ thiết bị. Vui lòng thử chọn ảnh khác trong Thư viện.")
                }

                // 2. Giải mã từ tệp cục bộ: ưu tiên ImageDecoder (API 28+, hỗ trợ HEIC/HEIF/WebP/EXIF), dự phòng BitmapFactory
                var decoded: Bitmap? = null
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    decoded = runCatching {
                        val source = ImageDecoder.createSource(rawTempFile)
                        ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                            val srcW = info.size.width.coerceAtLeast(1)
                            val srcH = info.size.height.coerceAtLeast(1)
                            val longestSrc = maxOf(srcW, srcH)
                            if (longestSrc > maxDim) {
                                val scale = maxDim.toFloat() / longestSrc.toFloat()
                                decoder.setTargetSize(
                                    (srcW * scale).toInt().coerceAtLeast(1),
                                    (srcH * scale).toInt().coerceAtLeast(1)
                                )
                            }
                        }
                    }.getOrNull()
                }

                if (decoded == null) {
                    val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    BitmapFactory.decodeFile(rawTempFile.absolutePath, boundsOpts)
                    val srcW = boundsOpts.outWidth
                    val srcH = boundsOpts.outHeight
                    if (srcW <= 0 || srcH <= 0) {
                        error("Tệp đã chọn không phải hình ảnh hợp lệ hoặc định dạng không hỗ trợ.")
                    }
                    var sampleSize = 1
                    while ((srcW / (sampleSize * 2)) >= maxDim || (srcH / (sampleSize * 2)) >= maxDim) {
                        sampleSize *= 2
                    }
                    val decodeOpts = BitmapFactory.Options().apply {
                        inSampleSize = sampleSize
                        inPreferredConfig = Bitmap.Config.ARGB_8888
                    }
                    decoded = BitmapFactory.decodeFile(rawTempFile.absolutePath, decodeOpts)
                }

                val safeBitmap = decoded ?: error("Không thể giải mã hình ảnh đã chọn.")
                val longest = maxOf(safeBitmap.width, safeBitmap.height)
                val finalBitmap = if (longest > maxDim) {
                    val scale = maxDim.toFloat() / longest.toFloat()
                    val dstW = (safeBitmap.width * scale).toInt().coerceAtLeast(1)
                    val dstH = (safeBitmap.height * scale).toInt().coerceAtLeast(1)
                    Bitmap.createScaledBitmap(safeBitmap, dstW, dstH, true).also {
                        if (it !== safeBitmap) safeBitmap.recycle()
                    }
                } else {
                    safeBitmap
                }

                val targetDir = appCtx.filesDir.apply { mkdirs() }
                val outFile = File(targetDir, targetFileName)
                val tempFile = File(targetDir, "$targetFileName.tmp")
                try {
                    FileOutputStream(tempFile).use { fos ->
                        val ok = finalBitmap.compress(Bitmap.CompressFormat.JPEG, 90, fos)
                        fos.flush()
                        if (!ok) error("Không thể nén ảnh nền đọc sách.")
                    }
                    if (outFile.exists()) {
                        outFile.delete()
                    }
                    if (!tempFile.renameTo(outFile)) {
                        tempFile.copyTo(outFile, overwrite = true)
                        tempFile.delete()
                    }
                } finally {
                    finalBitmap.recycle()
                    if (tempFile.exists()) runCatching { tempFile.delete() }
                }

                // Dọn các tệp ảnh nền cũ (chỉ khi là ảnh nền đọc sách chính, không đụng tệp WDE)
                if (targetFileName == CUSTOM_READER_BG_FILE_NAME && libraryRootDir.isDirectory) {
                    libraryRootDir.listFiles()?.forEach { existing ->
                        if (existing.isFile && existing.name.startsWith("custom_reader_bg")) {
                            runCatching { existing.delete() }
                        }
                    }
                }

                val updatedAt = System.currentTimeMillis()
                outFile.setLastModified(updatedAt)
                outFile.absolutePath to updatedAt
            } finally {
                if (rawTempFile.exists()) runCatching { rawTempFile.delete() }
            }
        }
    }

    fun deleteCustomReaderBackgroundFile(path: String?) {
        runCatching {
            val appFilesDir = libraryRootDir.parentFile ?: libraryRootDir
            val fixedFile = File(appFilesDir, CUSTOM_READER_BG_FILE_NAME)
            if (fixedFile.exists()) {
                fixedFile.delete()
            }
            if (!path.isNullOrBlank()) {
                val file = File(path)
                val parentCanonical = file.parentFile?.canonicalPath
                if (file.exists() &&
                    (parentCanonical == appFilesDir.canonicalPath ||
                        parentCanonical == libraryRootDir.canonicalPath)
                ) {
                    file.delete()
                }
            }
            if (libraryRootDir.isDirectory) {
                libraryRootDir.listFiles()?.forEach { existing ->
                    if (existing.isFile && existing.name.startsWith("custom_reader_bg")) {
                        runCatching { existing.delete() }
                    }
                }
            }
        }
    }

    fun deleteWdeCustomReaderBackgroundFile(path: String?) {
        runCatching {
            val appFilesDir = libraryRootDir.parentFile ?: libraryRootDir
            val fixedFile = File(appFilesDir, WDE_CUSTOM_READER_BG_FILE_NAME)
            if (fixedFile.exists()) {
                fixedFile.delete()
            }
            if (!path.isNullOrBlank()) {
                val file = File(path)
                val parentCanonical = file.parentFile?.canonicalPath
                if (file.exists() && parentCanonical == appFilesDir.canonicalPath) {
                    file.delete()
                }
            }
        }
    }

    // -------------------------------------------------------------------------
    // Custom Imported Fonts (`.ttf` / `.otf` stored locally in `book_library/custom_fonts/`)
    // -------------------------------------------------------------------------

    private val customFontsDir: File
        get() = File(libraryRootDir, CUSTOM_FONTS_SUBDIR)

    private val customFontsIndexFile: File
        get() = File(customFontsDir, CUSTOM_FONTS_INDEX_FILE)

    @Synchronized
    fun loadCustomImportedFonts(): List<CustomImportedFont> {
        if (!customFontsIndexFile.exists()) return emptyList()
        return runCatching {
            val arr = JSONArray(customFontsIndexFile.readText(Charsets.UTF_8))
            val result = ArrayList<CustomImportedFont>(arr.length())
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val id = obj.optString("id").trim()
                val name = obj.optString("displayName").trim()
                val path = obj.optString("filePath").trim()
                if (id.isNotEmpty() && name.isNotEmpty() && path.isNotEmpty() && File(path).exists()) {
                    result.add(CustomImportedFont(id = id, displayName = name, filePath = path))
                }
            }
            result
        }.getOrDefault(emptyList())
    }

    @Synchronized
    private fun saveCustomImportedFonts(fonts: List<CustomImportedFont>) {
        customFontsDir.mkdirs()
        val arr = JSONArray()
        fonts.forEach { font ->
            arr.put(
                JSONObject().apply {
                    put("id", font.id)
                    put("displayName", font.displayName)
                    put("filePath", font.filePath)
                }
            )
        }
        customFontsIndexFile.writeText(arr.toString(), Charsets.UTF_8)
    }

    suspend fun importCustomFontFromUri(context: Context, uri: Uri): Result<CustomImportedFont> =
        withContext(Dispatchers.IO) {
            runCatching {
                val rawName = queryDisplayName(context, uri) ?: "CustomFont.ttf"
                val lower = rawName.lowercase()
                val ext = when {
                    lower.endsWith(".otf") -> ".otf"
                    lower.endsWith(".ttf") -> ".ttf"
                    else -> ".ttf"
                }
                val cleanDisplayName = rawName
                    .substringBeforeLast('.')
                    .replace('_', ' ')
                    .replace('-', ' ')
                    .trim()
                    .ifBlank { "Font đã nhập" }
                    .take(40)

                customFontsDir.mkdirs()
                val fontId = "custom_${UUID.randomUUID().toString().take(8)}"
                val destFile = File(customFontsDir, "$fontId$ext")

                context.contentResolver.openInputStream(uri)?.use { input ->
                    FileOutputStream(destFile).use { output ->
                        input.copyTo(output)
                    }
                } ?: error("Không thể đọc tệp font đã chọn.")

                // Xác thực tệp font hợp lệ bằng Android Typeface
                val valid = runCatching {
                    val tf = Typeface.createFromFile(destFile)
                    tf != null && tf != Typeface.DEFAULT
                }.getOrDefault(false)

                if (!valid || destFile.length() < 1024L) {
                    destFile.delete()
                    error("Tệp không phải font .ttf hoặc .otf hợp lệ.")
                }

                val imported = CustomImportedFont(
                    id = fontId,
                    displayName = cleanDisplayName,
                    filePath = destFile.absolutePath
                )
                val updated = listOf(imported) + loadCustomImportedFonts()
                saveCustomImportedFonts(updated)
                imported
            }
        }

    @Synchronized
    fun deleteCustomImportedFont(fontId: String): List<CustomImportedFont> {
        val existing = loadCustomImportedFonts()
        val target = existing.firstOrNull { it.id == fontId }
        if (target != null) {
            runCatching { File(target.filePath).delete() }
        }
        val remaining = existing.filterNot { it.id == fontId }
        saveCustomImportedFonts(remaining)
        return remaining
    }

    // -------------------------------------------------------------------------
    // Custom Imported Ambient Music (stored locally in `book_library/custom_ambient/`)
    // -------------------------------------------------------------------------

    private val customAmbientDir: File
        get() = File(libraryRootDir, CUSTOM_AMBIENT_SUBDIR)

    private val customAmbientIndexFile: File
        get() = File(customAmbientDir, CUSTOM_AMBIENT_INDEX_FILE)

    @Synchronized
    fun loadCustomAmbientTracks(): List<CustomAmbientTrack> {
        if (!customAmbientIndexFile.exists()) return emptyList()
        return runCatching {
            val arr = JSONArray(customAmbientIndexFile.readText(Charsets.UTF_8))
            val result = ArrayList<CustomAmbientTrack>(arr.length())
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val id = obj.optString("id").trim()
                val name = obj.optString("displayName").trim()
                val path = obj.optString("filePath").trim()
                if (id.isNotEmpty() && name.isNotEmpty() && path.isNotEmpty() && File(path).exists()) {
                    result.add(CustomAmbientTrack(id = id, displayName = name, filePath = path))
                }
            }
            result
        }.getOrDefault(emptyList())
    }

    @Synchronized
    fun findCustomAmbientFilePath(trackId: String?): String? {
        if (trackId.isNullOrBlank()) return null
        return loadCustomAmbientTracks()
            .firstOrNull { it.id == trackId }
            ?.filePath
            ?.takeIf { File(it).exists() }
    }

    @Synchronized
    private fun saveCustomAmbientTracks(tracks: List<CustomAmbientTrack>) {
        customAmbientDir.mkdirs()
        val arr = JSONArray()
        tracks.forEach { track ->
            arr.put(
                JSONObject().apply {
                    put("id", track.id)
                    put("displayName", track.displayName)
                    put("filePath", track.filePath)
                }
            )
        }
        customAmbientIndexFile.writeText(arr.toString(), Charsets.UTF_8)
    }

    suspend fun importCustomAmbientFromUri(context: Context, uri: Uri): Result<CustomAmbientTrack> =
        withContext(Dispatchers.IO) {
            runCatching {
                val rawName = queryDisplayName(context, uri) ?: "NhacNen.mp3"
                val lower = rawName.lowercase()
                val ext = when {
                    lower.endsWith(".mp3") -> ".mp3"
                    lower.endsWith(".m4a") -> ".m4a"
                    lower.endsWith(".wav") -> ".wav"
                    lower.endsWith(".ogg") -> ".ogg"
                    lower.endsWith(".aac") -> ".aac"
                    lower.endsWith(".flac") -> ".flac"
                    else -> ".mp3"
                }
                val cleanDisplayName = rawName
                    .substringBeforeLast('.')
                    .replace('_', ' ')
                    .replace('-', ' ')
                    .trim()
                    .ifBlank { "Nhạc nền đã nhập" }
                    .take(44)

                customAmbientDir.mkdirs()
                val trackId = "ambient_${UUID.randomUUID().toString().take(8)}"
                val destFile = File(customAmbientDir, "$trackId$ext")

                context.contentResolver.openInputStream(uri)?.use { input ->
                    FileOutputStream(destFile).use { output ->
                        input.copyTo(output, bufferSize = 32 * 1024)
                    }
                } ?: error("Không thể đọc tệp nhạc nền đã chọn.")

                if (destFile.length() < 1024L) {
                    destFile.delete()
                    error("Tệp âm thanh quá nhỏ hoặc không hợp lệ.")
                }

                // Xác thực tệp âm thanh hợp lệ bằng MediaMetadataRetriever
                val isValidAudio = runCatching {
                    val retriever = MediaMetadataRetriever()
                    try {
                        retriever.setDataSource(destFile.absolutePath)
                        val hasAudio = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_AUDIO)
                        val durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                            ?.toLongOrNull() ?: 0L
                        hasAudio == "yes" || durationMs > 0L
                    } finally {
                        runCatching { retriever.release() }
                    }
                }.getOrDefault(false)

                if (!isValidAudio) {
                    destFile.delete()
                    error("Tệp đã chọn không phải file âm thanh hợp lệ (.mp3, .m4a, .wav, .ogg).")
                }

                val imported = CustomAmbientTrack(
                    id = trackId,
                    displayName = cleanDisplayName,
                    filePath = destFile.absolutePath
                )
                val updated = listOf(imported) + loadCustomAmbientTracks()
                saveCustomAmbientTracks(updated)
                imported
            }
        }

    @Synchronized
    fun deleteCustomAmbientTrack(trackId: String): List<CustomAmbientTrack> {
        val existing = loadCustomAmbientTracks()
        val target = existing.firstOrNull { it.id == trackId }
        if (target != null) {
            runCatching { File(target.filePath).delete() }
        }
        val remaining = existing.filterNot { it.id == trackId }
        saveCustomAmbientTracks(remaining)
        return remaining
    }

    private fun queryDisplayName(context: Context, uri: Uri): String? {
        return runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        cursor.getString(0)?.takeIf { it.isNotBlank() }
                    } else null
                }
        }.getOrNull() ?: uri.lastPathSegment?.substringAfterLast('/')
    }

    // -------------------------------------------------------------------------
    // Helpers (Cover Compression, PDF Thumbnail, XHTML Paragraph Extraction)
    // -------------------------------------------------------------------------

    private fun saveCompressedCoverBytes(rawBytes: ByteArray, destFile: File): String? {
        return runCatching {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

            // Chỉ giảm tỷ lệ lũy thừa 2 khi vẫn lớn hơn gấp đôi kích thước mục tiêu để không bao giờ làm mờ bìa
            var sample = 1
            while (bounds.outWidth / (sample * 2) >= COVER_THUMB_MAX_PX &&
                bounds.outHeight / (sample * 2) >= COVER_THUMB_MAX_PX
            ) {
                sample *= 2
            }
            val decodeOpts = BitmapFactory.Options().apply {
                inSampleSize = sample
                inPreferredConfig = Bitmap.Config.ARGB_8888
                inScaled = false
            }
            val decoded = BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size, decodeOpts)
                ?: return null
            val longest = maxOf(decoded.width, decoded.height)
            val finalBmp = if (longest > COVER_THUMB_MAX_PX) {
                val scale = COVER_THUMB_MAX_PX.toFloat() / longest.toFloat()
                val dstW = (decoded.width * scale).toInt().coerceAtLeast(1)
                val dstH = (decoded.height * scale).toInt().coerceAtLeast(1)
                Bitmap.createScaledBitmap(decoded, dstW, dstH, true).also {
                    if (it !== decoded) decoded.recycle()
                }
            } else {
                decoded
            }
            try {
                destFile.parentFile?.mkdirs()
                FileOutputStream(destFile).use { out ->
                    finalBmp.compress(Bitmap.CompressFormat.JPEG, 95, out)
                }
                destFile.absolutePath
            } finally {
                finalBmp.recycle()
            }
        }.getOrNull()
    }

    /**
     * Tự động nâng cấp sắc nét một lần cho các bìa sách cũ trước đây từng bị nén nhỏ (<= 340px)
     * bằng cách trích xuất lại ảnh bìa độ phân giải cao từ tệp `source.epub` hoặc `source.pdf` gốc.
     */
    @Synchronized
    fun upgradeLegacyLowResCovers(): List<LibraryBook>? {
        val (books, collections) = loadLibraryIndex()
        var anyUpgraded = false
        val upgradedBooks = books.map { book ->
            val currentPath = book.coverPath ?: return@map book
            val currentFile = File(currentPath)
            if (!currentFile.isFile || currentFile.name != COVER_FILE_NAME) return@map book

            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(currentFile.absolutePath, bounds)
            val maxEdge = maxOf(bounds.outWidth, bounds.outHeight)
            if (maxEdge <= 0 || maxEdge > 360) return@map book

            val bookDir = File(booksRootDir, book.id)
            val newCoverFile = File(bookDir, "cover_hd_${System.currentTimeMillis()}.jpg")
            val sourceEpub = File(bookDir, SOURCE_EPUB_FILE_NAME)
            val sourcePdf = File(bookDir, SOURCE_PDF_FILE_NAME)

            val savedHdPath: String? = when {
                sourceEpub.isFile -> {
                    extractCoverBytesFromEpubArchive(sourceEpub)?.let { raw ->
                        saveCompressedCoverBytes(raw, newCoverFile)
                    }
                }
                sourcePdf.isFile -> {
                    renderPdfFirstPageCover(sourcePdf, newCoverFile)
                }
                else -> null
            }

            if (!savedHdPath.isNullOrBlank()) {
                val newBounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeFile(savedHdPath, newBounds)
                val newMaxEdge = maxOf(newBounds.outWidth, newBounds.outHeight)
                if (newMaxEdge > maxEdge + 40) {
                    runCatching { currentFile.delete() }
                    anyUpgraded = true
                    book.copy(coverPath = savedHdPath)
                } else {
                    runCatching { File(savedHdPath).delete() }
                    book
                }
            } else {
                book
            }
        }
        if (anyUpgraded) {
            saveLibraryIndex(upgradedBooks, collections)
            return sortAllBooks(upgradedBooks)
        }
        return null
    }

    private fun extractCoverBytesFromEpubArchive(epubFile: File): ByteArray? {
        return runCatching {
            java.util.zip.ZipFile(epubFile).use { zip ->
                val entries = zip.entries().toList().filter { !it.isDirectory }
                val imageEntries = entries.filter { entry ->
                    val lower = entry.name.lowercase()
                    lower.endsWith(".jpg") || lower.endsWith(".jpeg") ||
                        lower.endsWith(".png") || lower.endsWith(".webp")
                }
                if (imageEntries.isEmpty()) return@use null

                // Ưu tiên ảnh có tên chứa "cover", nếu không lấy ảnh lớn nhất trong thư mục đầu sách
                val preferred = imageEntries
                    .filter { it.name.substringAfterLast('/').lowercase().contains("cover") }
                    .maxByOrNull { it.size }
                    ?: imageEntries.firstOrNull { entry ->
                        entry.name.lowercase().contains("cover")
                    }
                    ?: imageEntries.maxByOrNull { it.size }
                    ?: return@use null

                zip.getInputStream(preferred).use { it.readBytes() }
            }
        }.getOrNull()
    }

    private fun renderPdfFirstPageCover(pdfFile: File, destFile: File): String? {
        return runCatching {
            ParcelFileDescriptor.open(pdfFile, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                PdfRenderer(pfd).use { renderer ->
                    if (renderer.pageCount <= 0) return null
                    renderer.openPage(0).use { page ->
                        val targetW = 840
                        val aspect = if (page.width > 0) page.height.toFloat() / page.width.toFloat() else 1.45f
                        val targetH = (targetW * aspect).toInt().coerceIn(880, 1280)
                        val bmp = Bitmap.createBitmap(targetW, targetH, Bitmap.Config.ARGB_8888)
                        try {
                            Canvas(bmp).drawColor(Color.WHITE)
                            page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                            destFile.parentFile?.mkdirs()
                            FileOutputStream(destFile).use { out ->
                                bmp.compress(Bitmap.CompressFormat.JPEG, 95, out)
                            }
                            destFile.absolutePath
                        } finally {
                            bmp.recycle()
                        }
                    }
                }
            }
        }.getOrNull()
    }

    private fun writeTocJson(file: File, toc: List<LibraryChapterMeta>) {
        val arr = JSONArray()
        for (item in toc) {
            arr.put(
                JSONObject().apply {
                    put("index", item.index)
                    put("title", item.title)
                    put("fileName", item.fileName)
                }
            )
        }
        file.writeText(arr.toString(), Charsets.UTF_8)
    }

    private fun writeChapterJson(file: File, title: String, paragraphs: List<String>) {
        val arr = JSONArray()
        for (p in paragraphs) arr.put(p)
        val obj = JSONObject().apply {
            put("title", title)
            put("paragraphs", arr)
        }
        file.writeText(obj.toString(), Charsets.UTF_8)
    }

    companion object {
        const val READING_MODE_TEXT = "TEXT"
        const val READING_MODE_NATIVE_PDF = "NATIVE_PDF"
        const val READING_MODE_COMIC_IMAGE = "COMIC_IMAGE"

        private const val LIBRARY_DIR_NAME = "book_library"
        private const val INDEX_FILE_NAME = "library_index.json"
        private const val BOOKS_SUBDIR = "books"
        private const val CHAPTERS_SUBDIR = "chapters"
        private const val IMAGES_SUBDIR = "images"
        private const val COMIC_PAGES_SUBDIR = "comic_pages"
        private const val COMIC_PAGES_JSON = "comic_pages.json"
        private const val TOC_FILE_NAME = "toc.json"
        private const val COVER_FILE_NAME = "cover.jpg"
        private const val SOURCE_EPUB_FILE_NAME = "source.epub"
        private const val SOURCE_PDF_FILE_NAME = "source.pdf"
        private const val BOOK_MD5_FILE_NAME = "book_md5.txt"
        private const val BOOKMARKS_FILE_NAME = "bookmarks.json"
        private const val NOTES_FILE_NAME = "notes.json"
        private const val CHARACTER_VOICES_FILE_NAME = "character_voices.json"
        private const val SCANNED_CHARACTERS_FILE_NAME = "scanned_characters.json"
        private const val CUSTOM_FONTS_SUBDIR = "custom_fonts"
        private const val CUSTOM_FONTS_INDEX_FILE = "fonts_index.json"
        private const val CUSTOM_AMBIENT_SUBDIR = "custom_ambient"
        private const val CUSTOM_AMBIENT_INDEX_FILE = "ambient_index.json"
        private const val COVER_THUMB_MAX_PX = 1080

        private const val PREFS_NAME = "epub_clean_book_reader_prefs"
        private const val KEY_FONT_SIZE = "reader_font_size_sp"
        private const val KEY_READER_STYLE_VERSION = "reader_style_version"
        private const val READER_STYLE_VERSION = 1
        private const val KEY_FONT_ID = "reader_font_id"
        private const val KEY_FONT_WEIGHT = "reader_font_weight"
        private const val KEY_PAPER_THEME = "reader_paper_theme"
        const val CUSTOM_READER_BG_FILE_NAME = "custom_reader_bg.jpg"
        const val CUSTOM_READER_BG_MAX_PX = 1920
        const val MIN_CUSTOM_BG_OVERLAY_ALPHA = 0.0f
        const val MAX_CUSTOM_BG_OVERLAY_ALPHA = 0.70f
        const val DEFAULT_CUSTOM_BG_OVERLAY_ALPHA = 0.25f

        const val KEY_CUSTOM_PAPER_BG_PATH = "reader_custom_paper_bg_path"
        const val KEY_CUSTOM_PAPER_BG_UPDATED_AT = "reader_custom_paper_bg_updated_at"
        const val KEY_CUSTOM_PAPER_BG_OVERLAY_ALPHA = "reader_custom_paper_bg_overlay_alpha"
        const val KEY_CUSTOM_PAPER_BG_OVERLAY_DARK = "reader_custom_paper_bg_overlay_dark"
        private const val KEY_SCROLL_DIRECTION = "reader_scroll_direction"
        private const val KEY_HORIZONTAL_PAGE_EFFECT = "reader_horizontal_page_effect"
        private const val KEY_PAGE_TURN_SPEED = "reader_page_turn_speed"
        private const val KEY_PAGE_MARGIN_DP = "reader_page_margin_dp"
        const val KEY_TOP_MARGIN_DP = "reader_top_margin_dp"
        const val KEY_BOTTOM_MARGIN_DP = "reader_bottom_margin_dp"
        private const val KEY_LINE_HEIGHT_MULT = "reader_line_height_mult"
        const val KEY_PARAGRAPH_SPACING_DP = "reader_paragraph_spacing_dp"
        private const val KEY_LETTER_SPACING_SP = "reader_letter_spacing_sp"
        private const val KEY_SPEECH_RATE = "reader_speech_rate"
        private const val KEY_VOICE_PROFILE = "reader_voice_profile"
        private const val KEY_CUSTOM_VOICE_PITCHES = "reader_custom_voice_pitches"
        private const val KEY_CHARACTER_VOICES_ENABLED = "reader_character_voices_enabled"
        private const val KEY_TTS_ENGINE_TYPE = "reader_tts_engine_type"
        private const val KEY_AMBIENT_SOUND = "reader_ambient_sound"
        private const val KEY_SELECTED_CUSTOM_AMBIENT_ID = "reader_selected_custom_ambient_id"
        private const val KEY_AMBIENT_VOLUME = "reader_ambient_volume"
        private const val KEY_AUTO_PLAY_AMBIENT = "reader_auto_play_ambient_with_audio"
        private const val KEY_SELECTED_SYSTEM_VOICE = "reader_selected_system_voice"
        private const val KEY_ADVANCED_CUSTOM_ENABLED = "reader_advanced_custom_enabled"
        private const val KEY_CUSTOM_PITCH = "reader_custom_pitch"
        private const val KEY_CUSTOM_SPEECH_RATE = "reader_custom_speech_rate"
        private const val KEY_SENTENCE_PAUSE_MS = "reader_sentence_pause_ms"
        private const val KEY_VIENEU_VOICE_NAME = "reader_vieneu_voice_name"
        private const val KEY_VIENEU_TURBO_VOICE_NAME = "reader_vieneu_turbo_voice_name"
        private const val KEY_VIENEU_STEPS = "reader_vieneu_steps"
        private const val KEY_VIENEU_CFG = "reader_vieneu_cfg"
        private const val KEY_VIENEU_CLARITY_BOOST = "reader_vieneu_clarity_boost"
        private const val KEY_DEFAULT_MALE_VOICE_ID = "reader_default_male_voice_id"
        private const val KEY_DEFAULT_FEMALE_VOICE_ID = "reader_default_female_voice_id"
        private const val KEY_TRANSLATION_MODE = "reader_translation_mode"
        private const val KEY_SAMPLE_BOOK_SEEDED_V1 = "library_sample_book_seeded_v1"

        // Independent WDE Web Reader display settings keys (decoupled from Book Reader)
        const val WDE_CUSTOM_READER_BG_FILE_NAME = "wde_custom_reader_bg.jpg"
        private const val KEY_WDE_WEB_FONT_SIZE = "wde_web_reader_font_size"
        private const val KEY_WDE_WEB_FONT_ID = "wde_web_reader_font_id"
        private const val KEY_WDE_WEB_FONT_WEIGHT = "wde_web_reader_font_weight"
        private const val KEY_WDE_WEB_PAPER_THEME = "wde_web_reader_paper_theme"
        private const val KEY_WDE_WEB_CUSTOM_PAPER_BG_PATH = "wde_web_reader_custom_paper_bg_path"
        private const val KEY_WDE_WEB_CUSTOM_PAPER_BG_UPDATED_AT = "wde_web_reader_custom_paper_bg_updated_at"
        private const val KEY_WDE_WEB_CUSTOM_PAPER_BG_OVERLAY_ALPHA = "wde_web_reader_custom_paper_bg_overlay_alpha"
        private const val KEY_WDE_WEB_CUSTOM_PAPER_BG_OVERLAY_DARK = "wde_web_reader_custom_paper_bg_overlay_dark"
        private const val KEY_WDE_WEB_SCROLL_DIR = "wde_web_reader_scroll_dir"
        private const val KEY_WDE_WEB_HORIZONTAL_EFFECT = "wde_web_reader_horizontal_effect"
        private const val KEY_WDE_WEB_PAGE_TURN_SPEED = "wde_web_reader_page_turn_speed"
        private const val KEY_WDE_WEB_PAGE_MARGIN_DP = "wde_web_reader_page_margin_dp"
        private const val KEY_WDE_WEB_TOP_MARGIN_DP = "wde_web_reader_top_margin_dp"
        private const val KEY_WDE_WEB_BOTTOM_MARGIN_DP = "wde_web_reader_bottom_margin_dp"
        private const val KEY_WDE_WEB_LINE_HEIGHT_MULT = "wde_web_reader_line_height_mult"
        private const val KEY_WDE_WEB_PARAGRAPH_SPACING_DP = "wde_web_reader_paragraph_spacing_dp"
        private const val KEY_WDE_WEB_LETTER_SPACING_SP = "wde_web_reader_letter_spacing_sp"
        private const val KEY_WDE_WEB_JUSTIFY_TEXT = "wde_web_reader_justify_text"

        const val DEFAULT_VIENEU_VOICE_NAME = "Minh Quân"
        const val DEFAULT_VIENEU_TURBO_VOICE_NAME = "Hải Đăng"
        const val DEFAULT_VIENEU_STEPS = 12
        const val MIN_VIENEU_STEPS = 6
        const val MAX_VIENEU_STEPS = 16
        val VIENEU_STEPS_OPTIONS = listOf(6, 8, 12, 16)

        const val DEFAULT_VIENEU_CFG = 2.5f
        const val MIN_VIENEU_CFG = 1.5f
        const val MAX_VIENEU_CFG = 3.5f
        const val DEFAULT_VIENEU_CLARITY_BOOST = true

        const val DEFAULT_FONT_ID = "literata"

        const val MIN_FONT_SIZE_SP = 13f
        const val MAX_FONT_SIZE_SP = 48f

        const val MIN_PAGE_TURN_SPEED = 0.4f
        const val MAX_PAGE_TURN_SPEED = 2.0f
        const val DEFAULT_PAGE_TURN_SPEED = 1.0f

        const val MIN_PAGE_MARGIN_DP = 8f
        const val MAX_PAGE_MARGIN_DP = 44f
        const val DEFAULT_PAGE_MARGIN_DP = 22f

        const val MIN_TOP_MARGIN_DP = 8f
        const val MAX_TOP_MARGIN_DP = 64f
        const val DEFAULT_TOP_MARGIN_DP = 20f
        const val STEP_TOP_MARGIN_DP = 4f

        const val MIN_BOTTOM_MARGIN_DP = 12f
        const val MAX_BOTTOM_MARGIN_DP = 72f
        const val DEFAULT_BOTTOM_MARGIN_DP = 24f
        const val STEP_BOTTOM_MARGIN_DP = 4f

        const val MIN_LINE_HEIGHT_MULT = 1.2f
        const val MAX_LINE_HEIGHT_MULT = 2.4f
        const val DEFAULT_LINE_HEIGHT_MULT = 1.65f

        const val MIN_PARAGRAPH_SPACING_DP = 0f
        const val MAX_PARAGRAPH_SPACING_DP = 32f
        const val DEFAULT_PARAGRAPH_SPACING_DP = 10f
        const val STEP_PARAGRAPH_SPACING_DP = 2f

        const val MIN_LETTER_SPACING_SP = 0.0f
        const val MAX_LETTER_SPACING_SP = 3.0f
        const val DEFAULT_LETTER_SPACING_SP = 0.0f

        const val MIN_VOICE_PITCH = 0.50f
        const val MAX_VOICE_PITCH = 1.60f

        // Thông số chuẩn cho chế độ "Tùy chỉnh nâng cao"
        const val MIN_ADVANCED_PITCH = 0.60f
        const val MAX_ADVANCED_PITCH = 1.40f
        const val DEFAULT_ADVANCED_PITCH = 1.00f
        const val STEP_ADVANCED_PITCH = 0.05f

        const val MIN_ADVANCED_RATE = 0.70f
        const val MAX_ADVANCED_RATE = 1.80f
        const val DEFAULT_ADVANCED_RATE = 1.00f
        const val STEP_ADVANCED_RATE = 0.05f

        const val MIN_SENTENCE_PAUSE_MS = 150
        const val MAX_SENTENCE_PAUSE_MS = 800
        const val DEFAULT_SENTENCE_PAUSE_MS = 300
        const val STEP_SENTENCE_PAUSE_MS = 50

        const val MIN_AMBIENT_VOLUME = 0.0045f
        const val MAX_AMBIENT_VOLUME = 0.45f
        const val STEP_AMBIENT_VOLUME = 0.0045f
        const val DEFAULT_AMBIENT_VOLUME = 0.18f

        fun ambientVolumeToPercent(volume: Float): Int {
            val rawPct = kotlin.math.round((volume / MAX_AMBIENT_VOLUME) * 100f).toInt()
            return rawPct.coerceIn(1, 100)
        }

        val SPEECH_RATE_STEPS = listOf(0.8f, 1.0f, 1.2f, 1.5f, 1.8f)

        const val STEP_SPEECH_RATE = 0.1f

        val SPEECH_RATE_PICKER_OPTIONS: List<Float> = (7..18).map { it / 10f }

        /**
         * Làm tròn giá trị thanh trượt theo bước nhảy (ví dụ 0.05f) và kẹp trong khoảng [min, max].
         */
        fun snapFloatStep(value: Float, step: Float, min: Float, max: Float): Float {
            val stepsFromMin = kotlin.math.round((value - min) / step)
            val snapped = min + stepsFromMin * step
            val rounded = kotlin.math.round(snapped * 100f) / 100f
            return rounded.coerceIn(min, max)
        }

        /**
         * Chuẩn hóa văn bản tiếng Việt (viết tắt, ký tự rác, gạch ngang thoại) và tách câu thông minh
         * để Android Offline TTS đọc nối tiếp mượt mà bằng QUEUE_ADD + playSilentUtterance.
         */
        fun splitParagraphIntoTtsChunks(
            rawText: String,
            maxChunkLength: Int = 320
        ): List<String> {
            return VietnameseTtsTextNormalizer.splitIntoSmartSentences(
                rawText = rawText,
                maxSentenceLength = maxChunkLength
            )
        }

        fun nextSpeechRate(current: Float): Float {
            val idx = SPEECH_RATE_STEPS.indexOfFirst { kotlin.math.abs(it - current) < 0.05f }
            return if (idx < 0) 1.0f else SPEECH_RATE_STEPS[(idx + 1) % SPEECH_RATE_STEPS.size]
        }

        fun formatSpeechRate(rate: Float): String {
            return String.format(java.util.Locale.US, "%.1fx", rate)
        }

        /**
         * "Tất cả sách": newest added books first.
         */
        fun sortAllBooks(books: List<LibraryBook>): List<LibraryBook> {
            return books.sortedByDescending { it.addedAtMillis }
        }

        /**
         * "Đọc gần đây": only books opened for reading, sorted by most recent open timestamp.
         */
        fun sortRecentlyRead(books: List<LibraryBook>): List<LibraryBook> {
            return books
                .filter { it.lastOpenedAtMillis > 0L }
                .sortedByDescending { it.lastOpenedAtMillis }
        }

        /**
         * Cleanly extracts readable paragraphs from an XHTML/HTML chapter file
         * using Step 1 inline-preserving extraction (no fake spaces across <span>/<i>/<b>/<a>).
         */
        fun extractParagraphsFromXhtmlFile(file: File): List<String> {
            if (!file.exists()) return emptyList()
            val doc = Jsoup.parse(file, "UTF-8")
            return com.example.pipeline.EpubXhtmlTextExtractor.extractParagraphs(doc)
        }

        /**
         * Extracts readable paragraphs AND preserved embedded images (`[[IMG:path|caption]]`)
         * in exact DOM order, resolving relative EPUB/PDF `src` paths (`../`, `./`, `OEBPS/Images/`, `%20`, case)
         * against [imageFileMap].
         */
        fun extractParagraphsWithImagesFromXhtmlFile(
            file: File,
            imageFileMap: Map<String, String>,
            chapterRelativeDir: String = "OEBPS/Text"
        ): List<String> {
            if (!file.exists()) return emptyList()
            val doc = Jsoup.parse(file, "UTF-8")
            if (imageFileMap.isEmpty()) {
                return com.example.pipeline.EpubXhtmlTextExtractor.extractParagraphs(doc)
            }
            return com.example.pipeline.EpubXhtmlTextExtractor.extractParagraphsWithImages(doc) { rawSrc ->
                com.example.pipeline.EpubImagePathResolver.resolveFromIndex(
                    rawSrc = rawSrc,
                    chapterRelativeDir = chapterRelativeDir,
                    index = imageFileMap
                )
            }
        }

        private fun buildLocalImageDirIndex(imagesDir: File): Map<String, String> {
            if (!imagesDir.exists() || !imagesDir.isDirectory) return emptyMap()
            val map = LinkedHashMap<String, String>()
            imagesDir.walkTopDown()
                .filter { it.isFile && it.length() > 0L }
                .forEach { file ->
                    val rel = runCatching { file.relativeTo(imagesDir).path.replace('\\', '/') }
                        .getOrDefault(file.name)
                    com.example.pipeline.EpubImagePathResolver.indexImagePath(
                        index = map,
                        relativePathFromRoot = "OEBPS/Images/$rel",
                        value = file.absolutePath,
                        opfBaseRelativeDir = "OEBPS"
                    )
                }
            return map
        }

        private fun copyBookImagesToPermanentDir(
            sourceDir: File,
            destImagesDir: File
        ): Map<String, String> {
            if (!sourceDir.exists() || !sourceDir.isDirectory) return emptyMap()
            destImagesDir.mkdirs()
            val map = LinkedHashMap<String, String>()
            val usedDestNames = HashSet<String>()
            sourceDir.walkTopDown()
                .filter { it.isFile && it.length() > 0L }
                .sortedBy { it.relativeTo(sourceDir).path }
                .forEach { src ->
                    if (!com.example.pipeline.EpubImagePathResolver.isDecodableImageFile(src)) {
                        return@forEach
                    }
                    val relPath = runCatching { src.relativeTo(sourceDir).path.replace('\\', '/') }
                        .getOrDefault(src.name)
                    var destName = src.name
                    if (!usedDestNames.add(destName.lowercase())) {
                        destName = relPath.replace('/', '_')
                        usedDestNames.add(destName.lowercase())
                    }
                    val dest = File(destImagesDir, destName)
                    runCatching {
                        src.copyTo(dest, overwrite = true)
                        com.example.pipeline.EpubImagePathResolver.indexImagePath(
                            index = map,
                            relativePathFromRoot = "OEBPS/Images/$relPath",
                            value = dest.absolutePath,
                            opfBaseRelativeDir = "OEBPS"
                        )
                    }
                }
            return map
        }
    }
}
