package com.example.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.drawable.Icon
import android.media.AudioAttributes
import android.media.MediaMetadata
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.audio.AmbientSoundEngine
import com.example.audio.AmbientSoundTrack
import com.example.audio.AttributedVoiceSegment
import com.example.audio.BilingualContextDetector
import com.example.audio.CharacterGender
import com.example.audio.DetectedCharacter
import com.example.audio.DetectedLanguage
import com.example.audio.DialogueConversationTracker
import com.example.audio.StoryCharacterScanner
import com.example.audio.TtsWordHighlightTracker
import com.example.audio.VietnameseTtsTextNormalizer
import com.example.audio.vieneu.PhrasePauseTier
import com.example.audio.vieneu.PronunciationDictionaryManager
import com.example.audio.vieneu.VieNeuNanoStreamPlayer
import com.example.audio.vieneu.VieNeuTurboModelManager
import com.example.audio.vieneu.VieNeuTurboVoiceRepository
import com.example.audio.vieneu.VietnameseSemanticPhraser
import com.example.data.BookVoiceCastingConfig
import com.example.data.LibraryChapterMeta
import com.example.data.LibraryManager
import com.example.data.ReaderPreferences
import com.example.data.ReaderTranslationMode
import com.example.data.ReaderVoiceProfile
import com.example.data.TtsEngineType
import com.example.translation.BookTranslationLogic
import com.example.translation.BookTranslationManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.abs

// ==================== PHẦN 5: GIỌNG ĐỌC OFFLINE VIENEU-TTS (Engine ONNX, bảng âm vị G2P, trình phát & highlight) ====================

private const val AUDIO_CHANNEL_ID = "epub_clean_book_audio_media_v2"
private const val AUDIO_NOTIFICATION_ID = 4208

/**
 * Dịch vụ đọc sách nói 100% Offline chạy nền (`foregroundServiceType="mediaPlayback"`).
 *
 * Kiến trúc nâng cấp trên Android TextToSpeech gốc:
 * 1. Quét `tts.voices`, chỉ giữ giọng tiếng Việt (`locale.language == "vi"`) hoàn toàn offline
 *    (`!isNetworkConnectionRequired`) và sắp xếp ưu tiên giọng chất lượng cao (`quality >= QUALITY_HIGH`) lên đầu.
 * 2. Tiền xử lý văn bản tiếng Việt bằng [VietnameseTtsTextNormalizer] trước khi đọc (mở rộng từ viết tắt,
 *    xóa ký tự rác *, #, [2], đổi gạch ngang đối thoại thành dấu phẩy, tách câu thông minh).
 * 3. Đẩy các câu vào hàng đợi bằng `TextToSpeech.QUEUE_ADD` xen kẽ `playSilentUtterance(sentencePauseMs)`
 *    để tạo nhịp thở tự nhiên giữa các câu, không bị đọc liến thoắng hay hụt tiếng.
 * 4. Hỗ trợ cả 6 hồ sơ giọng mẫu (3 Nam / 3 Nữ, tự fallback giọng nữ hạ pitch nếu máy thiếu giọng nam gốc)
 *    lẫn chế độ "Tùy chỉnh nâng cao" (Pitch, Speech Rate, Sentence Pause) và chọn giọng gốc trên thiết bị.
 */
class BookAudioPlaybackService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val mainHandler = Handler(Looper.getMainLooper())
    private lateinit var libraryManager: LibraryManager
    private val ambientEngine = AmbientSoundEngine()

    private var ttsEngine: TextToSpeech? = null
    private var isTtsReady = false
    private lateinit var vieNeuPlayer: VieNeuNanoStreamPlayer
    private var isSynthesizingAi = false

    // Danh sách giọng tiếng Việt & tiếng Anh offline đã sắp xếp ưu tiên QUALITY_HIGH lên đầu
    private var cachedOfflineViVoices: List<Voice> = emptyList()
    private var cachedOfflineEnVoices: List<Voice> = emptyList()
    private var cachedDeviceVoiceModels: List<DeviceOfflineVoice> = emptyList()

    // Bộ nhớ đệm 1 chương tại một thời điểm (tối ưu RAM 4GB)
    private var activeBookId: String? = null
    private var activeBookTitle: String = ""
    private var activeBookCoverPath: String? = null
    private var cachedCoverPath: String? = null
    private var cachedCoverBitmap: Bitmap? = null
    private var mediaSession: MediaSession? = null
    private var activeToc: List<LibraryChapterMeta> = emptyList()
    private var activeChapterIndex: Int = 0
    private var activeChapterTitle: String = ""
    private var activeParagraphs: List<String> = emptyList()
    private var activeScannedCharacters: List<DetectedCharacter> = emptyList()
    private var activeCastingConfig: BookVoiceCastingConfig = BookVoiceCastingConfig()
    private var activePrefs: ReaderPreferences = ReaderPreferences()

    // Trạng thái theo dõi hàng đợi câu & đoạn đang đọc (hỗ trợ tô sáng từng chữ & chạm từ bất kỳ)
    private var speakingParagraphIndex = -1
    private var currentParagraphSentences: List<String> = emptyList()
    private var speakingSentenceIndex = -1
    private var speakingSentenceText = ""
    private var speakingWordStartInParagraph = -1
    private var speakingWordEndInParagraph = -1
    private var speakingWordText = ""
    private var lastKnownWordStartInParagraph = 0
    private var lastPeriodicWordPersistAtMs = 0L
    private var speakingWordIndex = -1
    private var speakingPhraseStartWordIndex = -1
    private var speakingPhraseEndWordIndex = -1
    private var speakingInBreathPause = false
    private var activeSpokenParagraphTexts: Map<Int, String> = emptyMap()
    private val utteranceSentenceMap = ConcurrentHashMap<String, UtteranceWordMeta>()
    private var systemWordTickerJob: Job? = null
    @Volatile
    private var systemRangeStartReceivedForUtterance: String? = null

    // Bộ nhớ đệm vị trí cụm chữ của chunk đang phát để tìm từ tiến tịnh tiến (không nhảy ngược lại từ trùng lặp)
    private var lastVieNeuChunkCacheKey = ""
    private var lastVieNeuChunkSpans: List<TtsWordHighlightTracker.WordSpan> = emptyList()
    private var vieNeuSearchCursorParaIdx = -1
    private var vieNeuSearchCursorOffset = 0

    private var activeSpeakerName: String? = null
    private var paragraphFinalUtteranceId = ""
    private var activeParagraphGeneration = 0L
    private var isPlaying = false
    private var isForegroundActive = false
    private var isPreviewingAmbient = false
    private var isSessionPausedWithAmbient = false

    // Trạng thái nghe thử dạng công tắc (bấm 1 lần nghe, bấm lần 2 tắt ngay)
    private var isPreviewingVoice = false
    private var activePreviewTag: String? = null
    private var previewFinalUtteranceId = ""
    private var lastPlaybackNotice: String? = null

    // Yêu cầu phát chờ TTS khởi tạo xong
    private var pendingStartRequest: PendingStartRequest? = null
    private var pendingPreviewRequest: PendingPreviewRequest? = null

    // Theo dõi thông số giọng & chế độ dịch đã áp dụng để chuyển nguồn văn bản tức thì không ngắt quãng thừa
    private var lastAppliedVoiceName = ""
    private var lastAppliedPitch = -1f
    private var lastAppliedRate = -1f
    private var lastSpokenPrefs: ReaderPreferences? = null
    private var translationPrepareJob: Job? = null
    private var translationPrefetchJob: Job? = null

    // Hẹn giờ tự tắt nghe sách (Sleep Timer)
    private var sleepTimerEndAtMillis = 0L
    private var sleepTimerEndOfChapter = false
    private val sleepTimerHandler = Handler(Looper.getMainLooper())
    private val sleepTimerTickRunnable = object : Runnable {
        override fun run() {
            if (sleepTimerEndAtMillis <= 0L) return
            val remainingMs = sleepTimerEndAtMillis - System.currentTimeMillis()
            if (remainingMs <= 0L) {
                clearSleepTimerInternal(publish = false)
                pausePlayback()
            } else {
                publishState()
                val nextDelay = remainingMs.coerceAtMost(15_000L)
                sleepTimerHandler.postDelayed(this, nextDelay)
            }
        }
    }

    private data class UtteranceWordMeta(
        val sentenceIndex: Int,
        val sentenceText: String,
        val sentenceStartInParagraph: Int,
        val startWordIndex: Int,
        val endWordIndex: Int,
        val wordSpans: List<TtsWordHighlightTracker.WordSpan>,
        val speechRate: Float,
        val speakerName: String? = null
    )

    private data class ResolvedSystemVoiceSegment(
        val startCharOffset: Int,
        val endCharOffset: Int,
        val profile: ReaderVoiceProfile,
        val speakerName: String?,
        val isCharacterOverride: Boolean
    )

    private data class ResolvedVieNeuVoiceSegment(
        val startCharOffset: Int,
        val endCharOffset: Int,
        val voiceName: String,
        val speakerLabel: String?
    )

    private data class PendingStartRequest(
        val bookId: String,
        val chapterIndex: Int,
        val paragraphIndex: Int,
        val charOffset: Int = 0
    )

    private data class PendingPreviewRequest(
        val profile: ReaderVoiceProfile,
        val pitchOverride: Float?,
        val rateOverride: Float?,
        val pauseMsOverride: Int?,
        val systemVoiceOverride: String?,
        val previewTag: String?
    )

    override fun onCreate() {
        super.onCreate()
        runCatching {
            libraryManager = LibraryManager(applicationContext)
            vieNeuPlayer = VieNeuNanoStreamPlayer(applicationContext)
            activePrefs = libraryManager.getReaderPreferences()
            createNotificationChannel()
            ensureMediaSessionInitialized()
            // Khóa chặt Engine: CHỈ khởi tạo Android TextToSpeech khi đang dùng TTS Hệ thống
            if (!activePrefs.ttsEngineType.isVieNeu) {
                ensureSystemTtsEngineInitialized()
            }
            // Nạp trước bộ từ điển phiên âm eng_us.txt & nhận diện ngữ cảnh song ngữ Anh–Việt ở nền
            serviceScope.launch {
                runCatching { BilingualContextDetector.ensureLoaded(applicationContext) }
            }
        }.onFailure { t ->
            android.util.Log.e("BookAudioService", "onCreate failed safely", t)
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        try {
            if (!::libraryManager.isInitialized) {
                libraryManager = LibraryManager(applicationContext)
            }
            if (!::vieNeuPlayer.isInitialized) {
                vieNeuPlayer = VieNeuNanoStreamPlayer(applicationContext)
            }
            activePrefs = libraryManager.getReaderPreferences()
            when (intent?.action) {
                ACTION_PLAY_AT -> {
                    runCatching { com.example.audio.ExternalAudiobookPlayer.stopSilently() }
                    val bookId = intent.getStringExtra(EXTRA_BOOK_ID)
                    if (bookId == null) {
                        ensureForegroundNotification(
                            title = "Sách nói ngoại tuyến",
                            subtitle = "Đang sẵn sàng",
                            playing = false
                        )
                        stopForegroundAndSelf()
                        return START_NOT_STICKY
                    }
                    val chapIdx = intent.getIntExtra(EXTRA_CHAPTER_INDEX, 0)
                    val paraIdx = intent.getIntExtra(EXTRA_PARAGRAPH_INDEX, 0)
                    val charOffset = intent.getIntExtra(EXTRA_CHAR_OFFSET, 0).coerceAtLeast(0)
                    ensureForegroundNotification(
                        title = activeBookTitle.ifBlank { "Đang chuẩn bị giọng đọc…" },
                        subtitle = "Sách nói ngoại tuyến",
                        playing = true
                    )
                    startOrJumpPlayback(bookId, chapIdx, paraIdx, charOffset)
                }

                ACTION_TOGGLE_PLAY_PAUSE -> {
                    val requestedBookId = intent.getStringExtra(EXTRA_BOOK_ID)
                    val extState = com.example.audio.ExternalAudiobookPlayer.state.value
                    if (requestedBookId == null && extState.activeId != null && !isPlaying) {
                        com.example.audio.ExternalAudiobookPlayer.toggleCurrent(applicationContext)
                        return START_NOT_STICKY
                    }
                    if (isPlaying) {
                        pausePlayback()
                    } else {
                        val bookId = requestedBookId ?: activeBookId
                        if (bookId != null) {
                            runCatching { com.example.audio.ExternalAudiobookPlayer.stopSilently() }
                            val hasExplicitPos = intent.hasExtra(EXTRA_CHAPTER_INDEX) ||
                                intent.hasExtra(EXTRA_PARAGRAPH_INDEX) ||
                                intent.hasExtra(EXTRA_CHAR_OFFSET)
                            if (bookId == activeBookId && !hasExplicitPos && speakingParagraphIndex >= 0) {
                                val resumeChar = currentExactAudioCharOffset()
                                ensureForegroundNotification(
                                    title = activeBookTitle.ifBlank { "Đang phát sách nói" },
                                    subtitle = activeChapterTitle.ifBlank { "Chương ${activeChapterIndex + 1}" },
                                    playing = true
                                )
                                startOrJumpPlayback(
                                    bookId = bookId,
                                    chapterIndex = activeChapterIndex,
                                    paragraphIndex = speakingParagraphIndex.coerceAtLeast(0),
                                    charOffset = resumeChar
                                )
                            } else if (hasExplicitPos) {
                                val chapIdx = if (intent.hasExtra(EXTRA_CHAPTER_INDEX)) {
                                    intent.getIntExtra(EXTRA_CHAPTER_INDEX, activeChapterIndex)
                                } else {
                                    activeChapterIndex
                                }
                                val paraIdx = if (intent.hasExtra(EXTRA_PARAGRAPH_INDEX)) {
                                    intent.getIntExtra(EXTRA_PARAGRAPH_INDEX, speakingParagraphIndex.coerceAtLeast(0))
                                } else {
                                    speakingParagraphIndex.coerceAtLeast(0)
                                }
                                val charOff = if (intent.hasExtra(EXTRA_CHAR_OFFSET)) {
                                    intent.getIntExtra(EXTRA_CHAR_OFFSET, 0).coerceAtLeast(0)
                                } else if (bookId == activeBookId && chapIdx == activeChapterIndex && paraIdx == speakingParagraphIndex) {
                                    currentExactAudioCharOffset()
                                } else {
                                    0
                                }
                                ensureForegroundNotification(
                                    title = activeBookTitle.ifBlank { "Đang phát sách nói" },
                                    subtitle = activeChapterTitle.ifBlank { "Chương ${chapIdx + 1}" },
                                    playing = true
                                )
                                startOrJumpPlayback(bookId, chapIdx, paraIdx, charOff)
                            } else {
                                // Khôi phục đúng chương, đoạn và đúng chữ đã dừng lần trước từ bộ nhớ lưu trữ
                                ensureForegroundNotification(
                                    title = activeBookTitle.ifBlank { "Đang phát sách nói" },
                                    subtitle = "Đang khôi phục vị trí nghe…",
                                    playing = true
                                )
                                serviceScope.launch {
                                    val savedBook = runCatching { libraryManager.getBookById(bookId) }.getOrNull()
                                    val savedChap = if (savedBook != null && savedBook.lastAudioChapterIndex >= 0) {
                                        savedBook.lastAudioChapterIndex
                                    } else {
                                        savedBook?.lastChapterIndex ?: activeChapterIndex
                                    }
                                    val savedPara = if (savedBook != null && savedBook.lastAudioChapterIndex >= 0) {
                                        savedBook.lastAudioParagraphIndex
                                    } else {
                                        savedBook?.lastParagraphIndex ?: 0
                                    }
                                    val savedChar = if (savedBook != null && savedBook.lastAudioChapterIndex >= 0) {
                                        savedBook.lastAudioCharOffset
                                    } else {
                                        savedBook?.lastCharOffset ?: 0
                                    }
                                    withContext(Dispatchers.Main) {
                                        startOrJumpPlayback(
                                            bookId = bookId,
                                            chapterIndex = savedChap.coerceAtLeast(0),
                                            paragraphIndex = savedPara.coerceAtLeast(0),
                                            charOffset = savedChar.coerceAtLeast(0)
                                        )
                                    }
                                }
                            }
                        } else {
                            // Tránh ForegroundServiceDidNotStartInTimeException trên Android 12–16
                            ensureForegroundNotification(
                                title = "Sách nói ngoại tuyến",
                                subtitle = "Không có sách đang mở",
                                playing = false
                            )
                            stopForegroundAndSelf()
                        }
                    }
                }

                ACTION_PAUSE -> pausePlayback()
                ACTION_PREV_PARAGRAPH -> stepParagraph(-1)
                ACTION_NEXT_PARAGRAPH -> stepParagraph(+1)
                ACTION_SYNC_SETTINGS -> reloadSettingsAndRefreshActiveAudio()

            ACTION_REFRESH_VOICES -> {
                // Khóa chặt Engine: không chạm tới Android TextToSpeech khi đang dùng VieNeu-TTS
                if (!activePrefs.ttsEngineType.isVieNeu) {
                    ensureSystemTtsEngineInitialized()
                    val engine = ttsEngine
                    if (engine != null && isTtsReady) {
                        refreshAvailableOfflineVoices(engine)
                        publishState()
                    }
                }
            }

            ACTION_PREVIEW_VOICE -> {
                // Khóa chặt Engine: chặn gọi System TTS khi Studio đang chọn VieNeu-TTS
                if (activePrefs.ttsEngineType.isVieNeu) {
                    return START_NOT_STICKY
                }
                ensureSystemTtsEngineInitialized()
                val previewTag = intent.getStringExtra(EXTRA_PREVIEW_TAG)
                // Bấm lại đúng nút đang nghe thử -> dừng ngay lập tức
                if (isPreviewingVoice && (previewTag == null || activePreviewTag == previewTag)) {
                    stopVoicePreviewInternal(publish = true)
                    return START_NOT_STICKY
                }
                val profileKey = intent.getStringExtra(EXTRA_VOICE_KEY)
                val profile = ReaderVoiceProfile.fromKey(profileKey)
                val pitchOverride = if (intent.hasExtra(EXTRA_VOICE_PITCH)) {
                    intent.getFloatExtra(EXTRA_VOICE_PITCH, 1.0f)
                } else null
                val rateOverride = if (intent.hasExtra(EXTRA_VOICE_RATE)) {
                    intent.getFloatExtra(EXTRA_VOICE_RATE, 1.0f)
                } else null
                val pauseOverride = if (intent.hasExtra(EXTRA_SENTENCE_PAUSE_MS)) {
                    intent.getIntExtra(EXTRA_SENTENCE_PAUSE_MS, activePrefs.sentencePauseMs)
                } else null
                val systemVoiceOverride = intent.getStringExtra(EXTRA_SYSTEM_VOICE_NAME)
                previewVoiceSample(
                    profile = profile,
                    pitchOverride = pitchOverride,
                    rateOverride = rateOverride,
                    pauseMsOverride = pauseOverride,
                    systemVoiceOverride = systemVoiceOverride,
                    previewTag = previewTag
                )
            }

            ACTION_PREVIEW_VIENEU_VOICE -> {
                // Khóa chặt Engine: chặn gọi VieNeu khi Studio đang chọn TTS Hệ thống
                if (!activePrefs.ttsEngineType.isVieNeu) {
                    return START_NOT_STICKY
                }
                val previewTag = intent.getStringExtra(EXTRA_PREVIEW_TAG) ?: "vieneu_preview"
                if (isPreviewingVoice && activePreviewTag == previewTag) {
                    stopVoicePreviewInternal(publish = true)
                    return START_NOT_STICKY
                }
                val voiceName = intent.getStringExtra(EXTRA_VIENEU_VOICE_NAME)
                    ?.takeIf { it.isNotBlank() } ?: activePrefs.activeVieNeuVoiceName
                val steps = intent.getIntExtra(EXTRA_VIENEU_STEPS, activePrefs.vieNeuSteps)
                val speed = intent.getFloatExtra(EXTRA_VOICE_RATE, activePrefs.speechRate)
                previewVieNeuVoiceSample(
                    voiceName = voiceName,
                    steps = steps,
                    speed = speed,
                    previewTag = previewTag
                )
            }

            ACTION_PREVIEW_PRONUNCIATION_PHRASE -> {
                val previewTag = intent.getStringExtra(EXTRA_PREVIEW_TAG) ?: PRONUNCIATION_PREVIEW_TAG
                if (isPreviewingVoice && activePreviewTag == previewTag) {
                    stopVoicePreviewInternal(publish = true)
                    return START_NOT_STICKY
                }
                val phraseText = intent.getStringExtra(EXTRA_PREVIEW_TEXT).orEmpty().trim()
                if (phraseText.isNotEmpty()) {
                    previewPronunciationPhraseSample(
                        phraseText = phraseText,
                        previewTag = previewTag
                    )
                }
            }

            ACTION_RELEASE_VIENEU_ENGINE -> {
                if (::vieNeuPlayer.isInitialized) {
                    vieNeuPlayer.releaseEngine()
                }
                if (activePrefs.ttsEngineType.isVieNeu && isPlaying) {
                    pausePlayback()
                }
            }

            ACTION_STOP_PREVIEW -> {
                stopVoicePreviewInternal(publish = true)
            }

            ACTION_PREVIEW_AMBIENT -> {
                val active = intent.getBooleanExtra(EXTRA_AMBIENT_PREVIEW_ACTIVE, false)
                activePrefs = libraryManager.getReaderPreferences()
                isPreviewingAmbient = active
                syncAmbientPlayback()
                if (!active && !isPlaying && !AudioPlaybackStateHolder.state.value.hasActiveSession) {
                    stopForegroundAndSelf()
                }
            }

            ACTION_SET_SLEEP_TIMER -> {
                val minutes = intent.getIntExtra(EXTRA_SLEEP_TIMER_MINUTES, 0)
                applySleepTimer(minutes)
            }

            ACTION_SYNC_EXTERNAL_AUDIOBOOK -> {
                val extTitle = intent.getStringExtra(EXTRA_EXT_AUDIO_TITLE).orEmpty().ifBlank { "Sách nói" }
                val extAuthor = intent.getStringExtra(EXTRA_EXT_AUDIO_AUTHOR).orEmpty().ifBlank { "Sách nói ngoại tuyến" }
                val extPlaying = intent.getBooleanExtra(EXTRA_EXT_AUDIO_PLAYING, false)
                val extActive = intent.getBooleanExtra(EXTRA_EXT_AUDIO_ACTIVE, false)
                if (extActive) {
                    ensureForegroundNotification(
                        title = extTitle,
                        subtitle = if (extPlaying) extAuthor else "$extAuthor · Đã tạm dừng",
                        playing = extPlaying
                    )
                } else if (!isPlaying && !AudioPlaybackStateHolder.state.value.hasActiveSession) {
                    stopForegroundAndSelf()
                }
            }

            ACTION_STOP_TTS_FOR_AUDIOBOOK -> {
                if (isPlaying || isPreviewingAmbient || isPreviewingVoice) {
                    pausePlayback()
                }
                runCatching { com.example.wde.WdeLiveReaderEngine.stopSpeaking() }
            }

                ACTION_STOP -> {
                    val keepWdeLiveReader = intent.getBooleanExtra(EXTRA_KEEP_WDE_LIVE_READER, false)
                    stopPlaybackAndService(stopWdeLiveReader = !keepWdeLiveReader)
                }
            }
        } catch (t: Throwable) {
            android.util.Log.e("BookAudioService", "onStartCommand error", t)
            lastPlaybackNotice = "Lỗi điều khiển âm thanh: ${t.message ?: t.javaClass.simpleName}"
            runCatching { publishState() }
        }
        return START_NOT_STICKY
    }

    // -------------------------------------------------------------------------
    // 1. Khởi tạo Android TTS & Quét / Xếp hạng giọng tiếng Việt Offline chất lượng cao
    // -------------------------------------------------------------------------

    private fun ensureSystemTtsEngineInitialized() {
        if (activePrefs.ttsEngineType.isVieNeu) return
        if (ttsEngine != null) return
        initTtsEngine()
    }

    private fun shutdownSystemTtsEngine() {
        pendingStartRequest = null
        pendingPreviewRequest = null
        systemWordTickerJob?.cancel()
        systemRangeStartReceivedForUtterance = null
        utteranceSentenceMap.clear()
        val old = ttsEngine
        ttsEngine = null
        isTtsReady = false
        lastAppliedVoiceName = ""
        if (old != null) {
            runCatching { old.stop() }
            runCatching { old.shutdown() }
        }
    }

    private fun loadSanitizedCastingForBook(bookId: String): Pair<List<DetectedCharacter>, BookVoiceCastingConfig> {
        val scanned = libraryManager.loadScannedCharacters(bookId)
        val vieNeuCatalog = if (activePrefs.ttsEngineType.isVieNeu) {
            runCatching { VieNeuTurboVoiceRepository.loadVoiceCatalog(applicationContext) }
                .getOrDefault(emptyList())
        } else {
            emptyList()
        }
        val config = libraryManager.loadBookVoiceCastingConfig(
            bookId = bookId,
            activeEngine = activePrefs.ttsEngineType,
            vieNeuVoices = vieNeuCatalog,
            globalMaleDefault = activePrefs.defaultMaleVoiceId,
            globalFemaleDefault = activePrefs.defaultFemaleVoiceId
        )
        return scanned to config
    }

    private fun initTtsEngine() {
        if (activePrefs.ttsEngineType.isVieNeu) return
        var localTts: TextToSpeech? = null
        localTts = runCatching {
            TextToSpeech(applicationContext) { status ->
            if (status == TextToSpeech.SUCCESS) {
                if (activePrefs.ttsEngineType.isVieNeu) {
                    runCatching { localTts?.shutdown() }
                    return@TextToSpeech
                }
                val engine = localTts ?: return@TextToSpeech
                runCatching {
                    engine.setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_MEDIA)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                            .build()
                    )
                }
                val viLocale = Locale("vi", "VN")
                val langRes = runCatching { engine.setLanguage(viLocale) }
                    .getOrDefault(TextToSpeech.LANG_NOT_SUPPORTED)
                if (langRes == TextToSpeech.LANG_MISSING_DATA || langRes == TextToSpeech.LANG_NOT_SUPPORTED) {
                    runCatching { engine.language = Locale.getDefault() }
                }

                // Quét và sắp xếp giọng tiếng Việt offline (ưu tiên Voice.QUALITY_HIGH trở lên)
                refreshAvailableOfflineVoices(engine)

                applyVoiceConfiguration(
                    engine = engine,
                    profile = activePrefs.voiceProfile,
                    isCharacterOverride = false,
                    force = true
                )

                engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) {
                        val uttId = utteranceId ?: return
                        val meta = utteranceSentenceMap[uttId] ?: return
                        val capturedGen = activeParagraphGeneration
                        systemRangeStartReceivedForUtterance = null
                        mainHandler.post {
                            if (!isPlaying || capturedGen != activeParagraphGeneration) return@post
                            speakingSentenceIndex = meta.sentenceIndex
                            speakingSentenceText = meta.sentenceText
                            speakingPhraseStartWordIndex = meta.startWordIndex
                            speakingPhraseEndWordIndex = meta.endWordIndex
                            speakingInBreathPause = false
                            activeSpeakerName = meta.speakerName
                            val firstSpan = meta.wordSpans.firstOrNull()
                            if (firstSpan != null) {
                                speakingWordIndex = meta.startWordIndex
                                speakingWordStartInParagraph = firstSpan.startInParagraph
                                speakingWordEndInParagraph = firstSpan.endInParagraph
                                speakingWordText = firstSpan.text
                                lastKnownWordStartInParagraph = firstSpan.startInParagraph.coerceAtLeast(0)
                            } else {
                                speakingWordIndex = -1
                                speakingWordStartInParagraph = -1
                                speakingWordEndInParagraph = -1
                                speakingWordText = ""
                            }
                            publishState()
                            startSystemWordFallbackTicker(uttId, meta, capturedGen)
                        }
                    }

                    override fun onRangeStart(utteranceId: String?, start: Int, end: Int, frame: Int) {
                        val uttId = utteranceId ?: return
                        val meta = utteranceSentenceMap[uttId] ?: return
                        val capturedGen = activeParagraphGeneration
                        systemRangeStartReceivedForUtterance = uttId
                        val span = TtsWordHighlightTracker.resolveWordSpanByRelativeCharIndex(
                            spans = meta.wordSpans,
                            sentenceStartInParagraph = meta.sentenceStartInParagraph,
                            relativeCharStart = start
                        ) ?: return
                        val localIdx = meta.wordSpans.indexOfFirst {
                            it.startInParagraph == span.startInParagraph && it.endInParagraph == span.endInParagraph
                        }.coerceAtLeast(0)
                        val resolvedGlobalWordIdx = if (meta.startWordIndex >= 0) meta.startWordIndex + localIdx else -1
                        mainHandler.post {
                            if (!isPlaying || capturedGen != activeParagraphGeneration) return@post
                            systemWordTickerJob?.cancel()
                            if (speakingWordStartInParagraph != span.startInParagraph ||
                                speakingWordEndInParagraph != span.endInParagraph ||
                                speakingWordIndex != resolvedGlobalWordIdx ||
                                speakingInBreathPause
                            ) {
                                speakingWordIndex = resolvedGlobalWordIdx
                                speakingPhraseStartWordIndex = meta.startWordIndex
                                speakingPhraseEndWordIndex = meta.endWordIndex
                                speakingInBreathPause = false
                                speakingWordStartInParagraph = span.startInParagraph
                                speakingWordEndInParagraph = span.endInParagraph
                                speakingWordText = span.text
                                lastKnownWordStartInParagraph = span.startInParagraph.coerceAtLeast(0)
                                publishState()
                                maybePersistWordProgressPeriodically(
                                    activeBookId,
                                    activeChapterIndex,
                                    speakingParagraphIndex.coerceAtLeast(0),
                                    lastKnownWordStartInParagraph
                                )
                            }
                        }
                    }

                    override fun onDone(utteranceId: String?) {
                        if (utteranceId == null) return
                        if (utteranceId == previewFinalUtteranceId) {
                            mainHandler.post {
                                if (previewFinalUtteranceId == utteranceId) {
                                    previewFinalUtteranceId = ""
                                    isPreviewingVoice = false
                                    activePreviewTag = null
                                    publishState()
                                }
                            }
                            return
                        }
                        val doneMeta = utteranceSentenceMap[utteranceId]
                        if (doneMeta != null && utteranceId != paragraphFinalUtteranceId) {
                            val capturedGen = activeParagraphGeneration
                            val lastSpan = doneMeta.wordSpans.lastOrNull()
                            mainHandler.post {
                                if (!isPlaying || capturedGen != activeParagraphGeneration) return@post
                                systemWordTickerJob?.cancel()
                                if (lastSpan != null) {
                                    speakingWordIndex = doneMeta.endWordIndex
                                    speakingWordStartInParagraph = lastSpan.startInParagraph
                                    speakingWordEndInParagraph = lastSpan.endInParagraph
                                    speakingWordText = lastSpan.text
                                    lastKnownWordStartInParagraph = lastSpan.startInParagraph.coerceAtLeast(0)
                                }
                                speakingInBreathPause = true
                                publishState()
                            }
                            return
                        }
                        // Chỉ chuyển đoạn khi cụm CUỐI CÙNG của đoạn hiện tại vừa hoàn tất (nghỉ 680ms chuyển đoạn)
                        if (utteranceId != paragraphFinalUtteranceId) return
                        val capturedGen = activeParagraphGeneration
                        val interParagraphPause = PhrasePauseTier.PARAGRAPH_END.pauseMs.toLong()
                        mainHandler.post {
                            if (!isPlaying || capturedGen != activeParagraphGeneration) return@post
                            systemWordTickerJob?.cancel()
                            speakingInBreathPause = true
                            publishState()
                        }
                        mainHandler.postDelayed({
                            if (!isPlaying || capturedGen != activeParagraphGeneration) return@postDelayed
                            systemWordTickerJob?.cancel()
                            speakingInBreathPause = false
                            advanceToNextParagraphOrChapter()
                        }, interParagraphPause)
                    }

                    @Deprecated("Deprecated in Java")
                    override fun onError(utteranceId: String?) {
                        handleUtteranceError(utteranceId)
                    }

                    override fun onError(utteranceId: String?, errorCode: Int) {
                        handleUtteranceError(utteranceId)
                    }
                })

                mainHandler.post {
                    isTtsReady = true
                    publishState()

                    val pendingPlay = pendingStartRequest
                    pendingStartRequest = null
                    if (pendingPlay != null) {
                        startOrJumpPlayback(
                            pendingPlay.bookId,
                            pendingPlay.chapterIndex,
                            pendingPlay.paragraphIndex,
                            pendingPlay.charOffset
                        )
                    } else {
                        val pendingPreview = pendingPreviewRequest
                        pendingPreviewRequest = null
                        if (pendingPreview != null) {
                            previewVoiceSample(
                                profile = pendingPreview.profile,
                                pitchOverride = pendingPreview.pitchOverride,
                                rateOverride = pendingPreview.rateOverride,
                                pauseMsOverride = pendingPreview.pauseMsOverride,
                                systemVoiceOverride = pendingPreview.systemVoiceOverride,
                                previewTag = pendingPreview.previewTag
                            )
                        }
                    }
                }
            }
        }
        }.getOrNull()
        ttsEngine = localTts
    }

    /**
     * Quét `tts.voices`, lọc chỉ lấy giọng tiếng Việt (`locale.language == "vi"`)
     * và KHÔNG yêu cầu mạng (`!voice.isNetworkConnectionRequired`, đã cài sẵn trên máy).
     * Sắp xếp ưu tiên giọng `quality >= Voice.QUALITY_HIGH` lên đầu.
     */
    private fun refreshAvailableOfflineVoices(engine: TextToSpeech) {
        val sortedVoices = runCatching {
            engine.voices
                ?.filter { voice ->
                    val isVietnamese = voice.locale?.language.equals("vi", ignoreCase = true)
                    val isOffline = !voice.isNetworkConnectionRequired
                    val isInstalled = voice.features?.contains(
                        TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED
                    ) != true
                    isVietnamese && isOffline && isInstalled
                }
                ?.sortedWith(
                    compareByDescending<Voice> { it.quality >= Voice.QUALITY_HIGH }
                        .thenByDescending { it.quality }
                        .thenBy { it.name.lowercase(Locale.ROOT) }
                )
                .orEmpty()
        }.getOrDefault(emptyList())

        cachedOfflineViVoices = sortedVoices

        // Quét đồng thời giọng tiếng Anh offline (ưu tiên en-US chất lượng cao) để đọc cụm tiếng Anh chuẩn
        cachedOfflineEnVoices = runCatching {
            engine.voices
                ?.filter { voice ->
                    val isEnglish = voice.locale?.language.equals("en", ignoreCase = true)
                    val isOffline = !voice.isNetworkConnectionRequired
                    val isInstalled = voice.features?.contains(
                        TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED
                    ) != true
                    isEnglish && isOffline && isInstalled
                }
                ?.sortedWith(
                    compareByDescending<Voice> { it.locale?.country.equals("US", ignoreCase = true) }
                        .thenByDescending { it.quality >= Voice.QUALITY_HIGH }
                        .thenByDescending { it.quality }
                        .thenBy { it.name.lowercase(Locale.ROOT) }
                )
                .orEmpty()
        }.getOrDefault(emptyList())
        cachedDeviceVoiceModels = sortedVoices.mapIndexed { idx, voice ->
            val gender = inferGenderLabel(voice.name)
            val qualityText = formatVoiceQualityLabel(voice.quality)
            val isHigh = voice.quality >= Voice.QUALITY_HIGH
            val shortCode = voice.name
                .substringAfterLast('-')
                .substringBefore('_')
                .uppercase(Locale.ROOT)
                .take(6)
            val friendlyName = buildString {
                append("Giọng Việt #${idx + 1}")
                if (gender != "Mặc định") append(" • $gender")
                if (shortCode.isNotBlank() && shortCode != "LOCAL") append(" ($shortCode)")
            }
            DeviceOfflineVoice(
                voiceName = voice.name,
                displayLabel = friendlyName,
                quality = voice.quality,
                qualityLabel = qualityText,
                isHighQuality = isHigh,
                genderHint = gender
            )
        }
    }

    private fun handleUtteranceError(utteranceId: String?) {
        val capturedGen = activeParagraphGeneration
        mainHandler.post {
            if (utteranceId != null && utteranceId == previewFinalUtteranceId) {
                previewFinalUtteranceId = ""
                isPreviewingVoice = false
                activePreviewTag = null
                publishState()
                return@post
            }
            if (!isPlaying || capturedGen != activeParagraphGeneration) return@post
            if (utteranceId == paragraphFinalUtteranceId) {
                advanceToNextParagraphOrChapter()
            }
        }
    }

    private fun advanceToNextParagraphOrChapter() {
        val nextPara = speakingParagraphIndex + 1
        if (nextPara < activeParagraphs.size) {
            speakParagraphAt(nextPara)
        } else if (sleepTimerEndOfChapter) {
            // Hẹn giờ tự tắt khi hết chương hiện tại
            clearSleepTimerInternal(publish = false)
            pausePlayback()
        } else if (activeChapterIndex + 1 < activeToc.size && activeBookId != null) {
            loadChapterAndSpeak(activeBookId!!, activeChapterIndex + 1, 0)
        } else {
            // Đã đọc hết chương cuối của sách
            pausePlayback()
        }
    }

    private fun applySleepTimer(minutes: Int) {
        sleepTimerHandler.removeCallbacks(sleepTimerTickRunnable)
        when {
            minutes == SLEEP_TIMER_END_OF_CHAPTER -> {
                sleepTimerEndAtMillis = 0L
                sleepTimerEndOfChapter = true
            }
            minutes > 0 -> {
                sleepTimerEndOfChapter = false
                sleepTimerEndAtMillis = System.currentTimeMillis() + minutes * 60_000L
                sleepTimerHandler.postDelayed(sleepTimerTickRunnable, 15_000L)
            }
            else -> {
                sleepTimerEndAtMillis = 0L
                sleepTimerEndOfChapter = false
            }
        }
        publishState()
    }

    private fun clearSleepTimerInternal(publish: Boolean) {
        sleepTimerHandler.removeCallbacks(sleepTimerTickRunnable)
        sleepTimerEndAtMillis = 0L
        sleepTimerEndOfChapter = false
        if (publish) publishState()
    }

    // -------------------------------------------------------------------------
    // 2. Điều phối đọc đoạn văn bằng QUEUE_ADD + playSilentUtterance (nhịp thở tự nhiên)
    // -------------------------------------------------------------------------

    private fun startOrJumpPlayback(
        bookId: String,
        chapterIndex: Int,
        paragraphIndex: Int,
        charOffset: Int = 0
    ) {
        val safeCharOffset = charOffset.coerceAtLeast(0)
        if (activePrefs.ttsEngineType == TtsEngineType.SYSTEM_TTS) {
            ensureSystemTtsEngineInitialized()
            if (!isTtsReady) {
                pendingStartRequest = PendingStartRequest(bookId, chapterIndex, paragraphIndex, safeCharOffset)
                return
            }
        } else {
            // Đang dùng VieNeu-TTS: đảm bảo tắt hẳn Android TTS nếu còn mở từ trước
            if (ttsEngine != null) {
                shutdownSystemTtsEngine()
            }
        }
        val needReload = activeBookId != bookId ||
            activeChapterIndex != chapterIndex ||
            activeParagraphs.isEmpty()

        if (needReload) {
            loadChapterAndSpeak(bookId, chapterIndex, paragraphIndex, safeCharOffset)
        } else {
            serviceScope.launch {
                val (scannedChars, castingCfg) = loadSanitizedCastingForBook(bookId)
                withContext(Dispatchers.Main) {
                    activeScannedCharacters = scannedChars
                    activeCastingConfig = castingCfg
                    speakParagraphAt(paragraphIndex, startSentenceIndex = 0, startCharOffset = safeCharOffset)
                }
            }
        }
    }

    private fun loadChapterAndSpeak(
        bookId: String,
        chapterIndex: Int,
        paragraphIndex: Int,
        charOffset: Int = 0
    ) {
        serviceScope.launch {
            val (books, _) = libraryManager.loadLibraryIndex()
            val book = books.firstOrNull { it.id == bookId }
            val toc = libraryManager.loadBookToc(bookId)
            if (toc.isEmpty()) {
                withContext(Dispatchers.Main) { pausePlayback() }
                return@launch
            }
            val safeChap = chapterIndex.coerceIn(0, toc.lastIndex)
            val content = libraryManager.loadChapterContent(bookId, toc[safeChap])
            val (scannedChars, castingCfg) = loadSanitizedCastingForBook(bookId)
            val safePara = paragraphIndex.coerceIn(0, (content.paragraphs.size - 1).coerceAtLeast(0))
            val coverPath = book?.coverPath
            val decodedCover = decodeCoverBitmapIfNeeded(coverPath)

            withContext(Dispatchers.Main) {
                activeBookId = bookId
                activeBookTitle = book?.title ?: activeBookTitle.ifBlank { "Sách đang nghe" }
                activeBookCoverPath = coverPath
                if (coverPath != cachedCoverPath) {
                    cachedCoverPath = coverPath
                    cachedCoverBitmap = decodedCover
                }
                activeToc = toc
                activeChapterIndex = safeChap
                activeChapterTitle = content.title
                activeParagraphs = content.paragraphs
                activeScannedCharacters = scannedChars
                activeCastingConfig = castingCfg
                speakParagraphAt(safePara, startSentenceIndex = 0, startCharOffset = charOffset.coerceAtLeast(0))
            }
        }
    }

    private fun speakParagraphAt(
        startIndex: Int,
        startSentenceIndex: Int = 0,
        startCharOffset: Int = 0
    ) {
        if (activeParagraphs.isEmpty()) return
        val useVieNeu = activePrefs.ttsEngineType.isVieNeu
        val engine = ttsEngine
        if (!useVieNeu && (!isTtsReady || engine == null)) return

        mainHandler.removeCallbacksAndMessages(null)
        translationPrepareJob?.cancel()
        translationPrefetchJob?.cancel()
        systemWordTickerJob?.cancel()
        systemRangeStartReceivedForUtterance = null
        stopVoicePreviewInternal(publish = false)
        if (::vieNeuPlayer.isInitialized) {
            vieNeuPlayer.stop()
        }
        if (!useVieNeu) {
            runCatching { ttsEngine?.stop() }
        }
        utteranceSentenceMap.clear()
        lastVieNeuChunkCacheKey = ""
        lastVieNeuChunkSpans = emptyList()
        vieNeuSearchCursorParaIdx = -1
        vieNeuSearchCursorOffset = 0
        lastPlaybackNotice = null
        isSynthesizingAi = false

        val translationMode = activePrefs.translationMode
        val bookId = activeBookId
        if (translationMode.isActive && bookId != null) {
            // Chế độ Dịch đè / Dịch song ngữ: lấy bản dịch tiếng Việt từ bộ nhớ đệm (hoặc dịch tức thì trên máy)
            // và chỉ đọc phần tiếng Việt (bỏ qua đoạn ngoại ngữ gốc trong chế độ song ngữ).
            activeParagraphGeneration += 1L
            val generation = activeParagraphGeneration
            val chapterIdx = activeChapterIndex
            val paragraphsSnapshot = activeParagraphs
            isPlaying = true
            isSynthesizingAi = useVieNeu
            speakingParagraphIndex = startIndex.coerceIn(0, paragraphsSnapshot.lastIndex)
            speakingWordStartInParagraph = -1
            speakingWordEndInParagraph = -1
            speakingWordText = ""
            speakingWordIndex = -1
            speakingPhraseStartWordIndex = -1
            speakingPhraseEndWordIndex = -1
            speakingInBreathPause = false
            publishState()

            translationPrepareJob = serviceScope.launch {
                var targetIdx = startIndex.coerceIn(0, paragraphsSnapshot.lastIndex)
                while (targetIdx < paragraphsSnapshot.size) {
                    val raw = paragraphsSnapshot[targetIdx].trim()
                    if (raw.isNotEmpty() && !com.example.data.ReaderMediaToken.isImageParagraph(raw)) {
                        break
                    }
                    targetIdx++
                }
                if (targetIdx >= paragraphsSnapshot.size) {
                    withContext(Dispatchers.Main) {
                        if (!isPlaying || generation != activeParagraphGeneration) return@withContext
                        if (chapterIdx + 1 < activeToc.size) {
                            loadChapterAndSpeak(bookId, chapterIdx + 1, 0)
                        } else {
                            pausePlayback()
                        }
                    }
                    return@launch
                }

                val batchEndIdx = if (useVieNeu) {
                    (targetIdx + 9).coerceAtMost(paragraphsSnapshot.lastIndex)
                } else {
                    targetIdx
                }
                val translatedBatch = BookTranslationManager.resolveBatchForTts(
                    context = applicationContext,
                    bookId = bookId,
                    chapterIndex = chapterIdx,
                    paragraphs = paragraphsSnapshot,
                    indices = targetIdx..batchEndIdx
                )

                // Dịch trước các đoạn kế tiếp ở nền để đọc liên tục không bị khựng giữa các lô/đoạn
                val prefetchStart = batchEndIdx + 1
                if (prefetchStart < paragraphsSnapshot.size) {
                    val prefetchEnd = (prefetchStart + 14).coerceAtMost(paragraphsSnapshot.lastIndex)
                    translationPrefetchJob = serviceScope.launch {
                        runCatching {
                            BookTranslationManager.resolveBatchForTts(
                                context = applicationContext,
                                bookId = bookId,
                                chapterIndex = chapterIdx,
                                paragraphs = paragraphsSnapshot,
                                indices = prefetchStart..prefetchEnd
                            )
                        }
                    }
                }

                withContext(Dispatchers.Main) {
                    if (!isPlaying || generation != activeParagraphGeneration) return@withContext
                    startResolvedParagraphPlayback(
                        startIndex = targetIdx,
                        startSentenceIndex = startSentenceIndex,
                        startCharOffset = if (targetIdx == startIndex) startCharOffset else 0,
                        translatedMap = translatedBatch,
                        vieNeuBatchEndExclusive = if (useVieNeu) (batchEndIdx + 1) else null,
                        reuseGeneration = generation
                    )
                }
            }
            return
        }

        startResolvedParagraphPlayback(
            startIndex = startIndex,
            startSentenceIndex = startSentenceIndex,
            startCharOffset = startCharOffset,
            translatedMap = emptyMap(),
            vieNeuBatchEndExclusive = null,
            reuseGeneration = null
        )
    }

    private fun startResolvedParagraphPlayback(
        startIndex: Int,
        startSentenceIndex: Int,
        startCharOffset: Int = 0,
        translatedMap: Map<Int, String>,
        vieNeuBatchEndExclusive: Int?,
        reuseGeneration: Long?
    ) {
        if (activeParagraphs.isEmpty()) return
        val useVieNeu = activePrefs.ttsEngineType.isVieNeu
        val engine = ttsEngine
        if (!useVieNeu && (!isTtsReady || engine == null)) return

        val translationMode = activePrefs.translationMode
        fun resolveSpokenParagraph(idx: Int): String {
            return BookTranslationLogic.resolveTtsTextForMode(
                originalParagraph = activeParagraphs[idx],
                translatedParagraph = translatedMap[idx],
                mode = translationMode
            )
        }

        // Tìm đoạn kế tiếp có nội dung đọc được sau khi chuẩn hóa tiếng Việt (bỏ qua khối hình ảnh)
        var targetIdx = startIndex.coerceIn(0, activeParagraphs.lastIndex)
        var sentences: List<String> = emptyList()
        var effectiveStartCharOffset = 0
        var targetFullDisplayText = ""
        while (targetIdx < activeParagraphs.size) {
            val spokenPara = resolveSpokenParagraph(targetIdx)
            if (spokenPara.isNotEmpty()) {
                val sliced = if (targetIdx == startIndex && startCharOffset > 0) {
                    TtsWordHighlightTracker.extractSuffixFromTappedCharOffset(spokenPara, startCharOffset)
                } else {
                    TtsWordHighlightTracker.TappedSliceResult(0, spokenPara)
                }
                val textToSplit = sliced.remainingText.ifBlank { spokenPara }
                effectiveStartCharOffset = if (sliced.remainingText.isNotBlank()) sliced.snappedCharOffset else 0
                targetFullDisplayText = spokenPara
                sentences = VietnameseSemanticPhraser.planParagraph(
                    fullParagraphText = spokenPara,
                    startCharOffset = effectiveStartCharOffset
                ).sentenceTexts
                if (sentences.isNotEmpty()) break
            }
            targetIdx++
        }

        if (sentences.isEmpty()) {
            val bookId = activeBookId
            if (bookId != null && activeChapterIndex + 1 < activeToc.size) {
                loadChapterAndSpeak(bookId, activeChapterIndex + 1, 0)
            } else {
                pausePlayback()
            }
            return
        }

        lastSpokenPrefs = activePrefs
        val safeSentenceStart = startSentenceIndex.coerceIn(0, sentences.lastIndex)
        val remainingSentences = sentences.subList(safeSentenceStart, sentences.size)

        // =====================================================================
        // CHẾ ĐỘ VIENEU-TTS V3 TURBO (48 KHZ) — KHÓA CHẶT 1 ENGINE DUY NHẤT
        // =====================================================================
        if (useVieNeu) {
            val modelsReady = VieNeuTurboModelManager.areAllModelsReady(applicationContext)
            if (!modelsReady) {
                isPlaying = false
                isSynthesizingAi = false
                lastPlaybackNotice = "Chưa tải mô hình VieNeu v3 Turbo (48 kHz). Mở Studio hoặc Cài đặt nghe để tải."
                publishState()
                return
            }

            val validVieNeuNames = runCatching {
                VieNeuTurboVoiceRepository.loadVoiceCatalog(applicationContext).map { it.name }.toSet()
            }.getOrDefault(emptySet())

            val queueUpperBound = (vieNeuBatchEndExclusive ?: activeParagraphs.size)
                .coerceIn(targetIdx + 1, activeParagraphs.size)
            val chapterQueue = ArrayList<VieNeuNanoStreamPlayer.ChapterParagraphItem>(
                (queueUpperBound - targetIdx).coerceAtLeast(1)
            )
            val resolvedParagraphMap = HashMap<Int, String>((queueUpperBound - targetIdx).coerceAtLeast(1))
            val baseVieNeuSpeed = (if (activePrefs.advancedCustomEnabled) {
                activePrefs.customSpeechRate
            } else {
                activePrefs.speechRate
            }).coerceIn(0.70f, 1.80f)

            val narratorVieNeuVoice = activePrefs.activeVieNeuVoiceName
            val conversationTracker = StoryCharacterScanner.buildConversationTrackerUpTo(
                paragraphs = activeParagraphs,
                targetParaIndex = targetIdx,
                characters = activeScannedCharacters
            )
            for (paraIdx in targetIdx until queueUpperBound) {
                val spokenPara = resolveSpokenParagraph(paraIdx)
                if (spokenPara.isEmpty()) continue
                resolvedParagraphMap[paraIdx] = spokenPara
                val paraCharOffset = if (paraIdx == targetIdx) effectiveStartCharOffset else 0
                val paraPlan = VietnameseSemanticPhraser.planParagraph(
                    fullParagraphText = spokenPara,
                    startCharOffset = paraCharOffset
                )
                val paraSentences = paraPlan.sentenceTexts
                if (paraSentences.isEmpty() || paraPlan.phrases.isEmpty()) continue

                val attributedSegments = StoryCharacterScanner.attributeParagraphSegments(
                    paragraph = spokenPara,
                    previousParagraph = activeParagraphs.getOrNull(paraIdx - 1),
                    characters = activeScannedCharacters,
                    conversationTracker = conversationTracker
                )

                // Ánh xạ từng phân khúc thoại/dẫn truyện sang giọng VieNeu và gộp các khúc liền kề cùng giọng
                val collapsedSegments = ArrayList<ResolvedVieNeuVoiceSegment>(attributedSegments.size)
                for (seg in attributedSegments) {
                    val (segVoice, segSpeaker) = resolveVieNeuVoiceForSegment(
                        segment = seg,
                        narratorVoice = narratorVieNeuVoice,
                        validVieNeuNames = validVieNeuNames
                    )
                    val prev = collapsedSegments.lastOrNull()
                    if (prev != null &&
                        prev.voiceName == segVoice &&
                        prev.speakerLabel == segSpeaker &&
                        prev.endCharOffset == seg.startCharOffset
                    ) {
                        collapsedSegments[collapsedSegments.lastIndex] = prev.copy(endCharOffset = seg.endCharOffset)
                    } else {
                        collapsedSegments.add(
                            ResolvedVieNeuVoiceSegment(
                                startCharOffset = seg.startCharOffset,
                                endCharOffset = seg.endCharOffset,
                                voiceName = segVoice,
                                speakerLabel = segSpeaker
                            )
                        )
                    }
                }

                val hasMultipleVoiceSegments = collapsedSegments.size > 1 &&
                    collapsedSegments.any { it.voiceName != narratorVieNeuVoice }

                if (hasMultipleVoiceSegments) {
                    val activeSegments = collapsedSegments.filter { it.endCharOffset > paraCharOffset }
                    activeSegments.forEachIndexed { segIdx, seg ->
                        val segStart = seg.startCharOffset.coerceAtLeast(paraCharOffset)
                        val segEnd = seg.endCharOffset.coerceAtMost(spokenPara.length)
                        if (segEnd <= segStart) return@forEachIndexed
                        val segPlan = VietnameseSemanticPhraser.planParagraph(
                            fullParagraphText = spokenPara.substring(0, segEnd),
                            startCharOffset = segStart
                        )
                        if (segPlan.sentenceTexts.isEmpty() || segPlan.phrases.isEmpty()) return@forEachIndexed
                        chapterQueue.add(
                            VieNeuNanoStreamPlayer.ChapterParagraphItem(
                                paragraphIndex = paraIdx,
                                sentences = segPlan.sentenceTexts,
                                startSentenceIndex = 0,
                                paragraphCharOffset = segStart,
                                segmentEndCharOffset = segEnd,
                                isFinalSegmentOfParagraph = (segIdx == activeSegments.lastIndex),
                                voiceName = seg.voiceName,
                                speakerLabel = seg.speakerLabel ?: seg.voiceName,
                                speed = baseVieNeuSpeed,
                                fullParagraphText = spokenPara
                            )
                        )
                    }
                } else {
                    val singleSeg = collapsedSegments.firstOrNull()
                    val singleVoice = singleSeg?.voiceName ?: narratorVieNeuVoice
                    val singleLabel = singleSeg?.speakerLabel ?: singleVoice
                    chapterQueue.add(
                        VieNeuNanoStreamPlayer.ChapterParagraphItem(
                            paragraphIndex = paraIdx,
                            sentences = paraSentences,
                            startSentenceIndex = if (paraIdx == targetIdx) {
                                safeSentenceStart.coerceIn(0, paraSentences.lastIndex)
                            } else {
                                0
                            },
                            paragraphCharOffset = paraCharOffset,
                            segmentEndCharOffset = -1,
                            isFinalSegmentOfParagraph = true,
                            voiceName = singleVoice,
                            speakerLabel = singleLabel,
                            speed = baseVieNeuSpeed,
                            fullParagraphText = spokenPara
                        )
                    )
                }
            }

            if (chapterQueue.isEmpty()) {
                if (queueUpperBound < activeParagraphs.size) {
                    speakParagraphAt(queueUpperBound, 0)
                } else {
                    advanceToNextParagraphOrChapter()
                }
                return
            }

            activeSpokenParagraphTexts = resolvedParagraphMap
            val firstItem = chapterQueue.first()
            val generation = reuseGeneration ?: run {
                activeParagraphGeneration += 1L
                activeParagraphGeneration
            }
            speakingParagraphIndex = firstItem.paragraphIndex
            currentParagraphSentences = firstItem.sentences
            speakingSentenceIndex = firstItem.startSentenceIndex
            speakingSentenceText = firstItem.sentences[firstItem.startSentenceIndex]
            activeSpeakerName = firstItem.speakerLabel
            isPlaying = true
            isSynthesizingAi = true
            paragraphFinalUtteranceId = ""
            val initialPlan = VietnameseSemanticPhraser.planParagraph(
                fullParagraphText = firstItem.fullParagraphText,
                startCharOffset = firstItem.paragraphCharOffset
            )
            val initialPhrase = initialPlan.phrases.firstOrNull { it.sentenceIndex >= firstItem.startSentenceIndex }
                ?: initialPlan.phrases.firstOrNull()
            val initialWord = initialPhrase?.wordSpans?.firstOrNull()
            speakingWordIndex = initialPhrase?.startWordIndex ?: -1
            speakingPhraseStartWordIndex = initialPhrase?.startWordIndex ?: -1
            speakingPhraseEndWordIndex = initialPhrase?.endWordIndex ?: -1
            speakingInBreathPause = false
            speakingWordStartInParagraph = initialWord?.startInParagraph ?: firstItem.paragraphCharOffset.coerceAtLeast(0)
            speakingWordEndInParagraph = initialWord?.endInParagraph ?: -1
            speakingWordText = initialWord?.text.orEmpty()
            lastKnownWordStartInParagraph = speakingWordStartInParagraph.coerceAtLeast(0)

            publishState()
            syncAmbientPlayback()
            persistProgressAsync(
                activeBookId,
                activeChapterIndex,
                firstItem.paragraphIndex,
                lastKnownWordStartInParagraph
            )

            val subtitle = buildString {
                append(activeChapterTitle.ifBlank { "Chương ${activeChapterIndex + 1}" })
                append(" • VieNeu · ")
                append(firstItem.speakerLabel)
            }
            ensureForegroundNotification(
                title = activeBookTitle.ifBlank { "Đang đọc sách" },
                subtitle = subtitle,
                playing = true
            )

            vieNeuPlayer.playChapterQueue(
                items = chapterQueue,
                bookId = activeBookId,
                sentencePauseMs = PhrasePauseTier.SENTENCE_END.pauseMs,
                interParagraphPauseMs = PhrasePauseTier.PARAGRAPH_END.pauseMs,
                onSynthesizingChanged = { synthesizing ->
                    mainHandler.post {
                        if (!isPlaying || generation != activeParagraphGeneration) return@post
                        if (isSynthesizingAi != synthesizing) {
                            isSynthesizingAi = synthesizing
                            publishState()
                        }
                    }
                },
                onItemStarted = { paraIdx, paraSentences, sentIdx, sentText, speakerLabel ->
                    mainHandler.post {
                        if (!isPlaying || generation != activeParagraphGeneration) return@post
                        val paraChanged = speakingParagraphIndex != paraIdx
                        val speakerChanged = activeSpeakerName != speakerLabel
                        speakingParagraphIndex = paraIdx
                        currentParagraphSentences = paraSentences
                        speakingSentenceIndex = sentIdx
                        speakingSentenceText = sentText
                        activeSpeakerName = speakerLabel
                        isSynthesizingAi = false
                        publishState()
                        if (paraChanged) {
                            lastKnownWordStartInParagraph = 0
                            persistProgressAsync(activeBookId, activeChapterIndex, paraIdx, 0)
                        }
                        if (speakerChanged && isForegroundActive) {
                            val updatedSubtitle = buildString {
                                append(activeChapterTitle.ifBlank { "Chương ${activeChapterIndex + 1}" })
                                append(" • VieNeu · ")
                                append(speakerLabel)
                            }
                            updateNotification(
                                title = activeBookTitle.ifBlank { "Đang đọc sách" },
                                subtitle = updatedSubtitle,
                                playing = true
                            )
                        }
                    }
                },
                onWordHighlightSync = { paraIdx, sentIdx, sentText, wordIdxInPara, phraseStartIdx, phraseEndIdx, wordSpan, inBreathPause ->
                    mainHandler.post {
                        if (!isPlaying || generation != activeParagraphGeneration) return@post
                        if (speakingParagraphIndex != paraIdx ||
                            speakingSentenceIndex != sentIdx ||
                            speakingWordIndex != wordIdxInPara ||
                            speakingWordStartInParagraph != wordSpan.startInParagraph ||
                            speakingWordEndInParagraph != wordSpan.endInParagraph ||
                            speakingInBreathPause != inBreathPause
                        ) {
                            speakingParagraphIndex = paraIdx
                            speakingSentenceIndex = sentIdx
                            speakingSentenceText = sentText
                            speakingWordIndex = wordIdxInPara
                            speakingPhraseStartWordIndex = phraseStartIdx
                            speakingPhraseEndWordIndex = phraseEndIdx
                            speakingInBreathPause = inBreathPause
                            speakingWordStartInParagraph = wordSpan.startInParagraph
                            speakingWordEndInParagraph = wordSpan.endInParagraph
                            speakingWordText = wordSpan.text
                            lastKnownWordStartInParagraph = wordSpan.startInParagraph.coerceAtLeast(0)
                            publishState()
                            maybePersistWordProgressPeriodically(
                                activeBookId,
                                activeChapterIndex,
                                paraIdx,
                                lastKnownWordStartInParagraph
                            )
                        }
                    }
                },
                onChunkPlaybackProgress = { paraIdx, paraCharOffset, sentIdx, sentText, displayChunkText, progressFraction ->
                    mainHandler.post {
                        if (!isPlaying || generation != activeParagraphGeneration) return@post
                        val fullPara = activeSpokenParagraphTexts[paraIdx]
                            ?: activeParagraphs.getOrNull(paraIdx)
                            ?: return@post
                        val chunkCacheKey = "$generation:$paraIdx:$sentIdx:$displayChunkText"
                        val spans = if (chunkCacheKey == lastVieNeuChunkCacheKey) {
                            lastVieNeuChunkSpans
                        } else {
                            if (vieNeuSearchCursorParaIdx != paraIdx) {
                                vieNeuSearchCursorParaIdx = paraIdx
                                vieNeuSearchCursorOffset = paraCharOffset.coerceIn(0, fullPara.length)
                            }
                            val range = TtsWordHighlightTracker.locateClauseInParagraph(
                                paragraph = fullPara,
                                clauseOrSentence = displayChunkText.ifBlank { sentText },
                                searchFromOffset = vieNeuSearchCursorOffset
                            ) ?: TtsWordHighlightTracker.locateClauseInParagraph(
                                paragraph = fullPara,
                                clauseOrSentence = sentText,
                                searchFromOffset = vieNeuSearchCursorOffset
                            )
                            val resolvedSpans = if (range != null) {
                                vieNeuSearchCursorOffset = (range.last + 1).coerceIn(0, fullPara.length)
                                TtsWordHighlightTracker.extractWordSpans(
                                    paragraph = fullPara,
                                    startIndex = range.first,
                                    endExclusive = range.last + 1
                                )
                            } else {
                                emptyList()
                            }
                            lastVieNeuChunkCacheKey = chunkCacheKey
                            lastVieNeuChunkSpans = resolvedSpans
                            resolvedSpans
                        }
                        val activeWord = TtsWordHighlightTracker.resolveWordSpanAtProgress(
                            spans = spans,
                            progressFraction = progressFraction
                        ) ?: return@post
                        if (speakingParagraphIndex != paraIdx ||
                            speakingWordStartInParagraph != activeWord.startInParagraph ||
                            speakingWordEndInParagraph != activeWord.endInParagraph
                        ) {
                            speakingParagraphIndex = paraIdx
                            speakingSentenceIndex = sentIdx
                            speakingSentenceText = sentText
                            speakingWordStartInParagraph = activeWord.startInParagraph
                            speakingWordEndInParagraph = activeWord.endInParagraph
                            speakingWordText = activeWord.text
                            lastKnownWordStartInParagraph = activeWord.startInParagraph.coerceAtLeast(0)
                            publishState()
                            maybePersistWordProgressPeriodically(
                                activeBookId,
                                activeChapterIndex,
                                paraIdx,
                                lastKnownWordStartInParagraph
                            )
                        }
                    }
                },
                onChapterCompleted = {
                    mainHandler.post {
                        if (!isPlaying || generation != activeParagraphGeneration) return@post
                        if (queueUpperBound < activeParagraphs.size) {
                            // Tiếp nối liền mạch lô đoạn đã dịch tiếp theo trong cùng chương
                            speakParagraphAt(queueUpperBound, 0)
                        } else if (sleepTimerEndOfChapter) {
                            clearSleepTimerInternal(publish = false)
                            pausePlayback()
                        } else if (activeChapterIndex + 1 < activeToc.size && activeBookId != null) {
                            loadChapterAndSpeak(activeBookId!!, activeChapterIndex + 1, 0)
                        } else {
                            pausePlayback()
                        }
                    }
                },
                onError = { errMsg ->
                    mainHandler.post {
                        if (generation != activeParagraphGeneration) return@post
                        isPlaying = false
                        isSynthesizingAi = false
                        lastPlaybackNotice = errMsg
                        syncAmbientPlayback()
                        publishState()
                    }
                }
            )
            return
        }

        // =====================================================================
        // CHẾ ĐỘ GIỌNG HỆ THỐNG (ANDROID TTS OFFLINE) — KHÓA CHẶT 1 ENGINE DUY NHẤT
        // =====================================================================
        val sysEngine = engine ?: return
        val sysConversationTracker = StoryCharacterScanner.buildConversationTrackerUpTo(
            paragraphs = activeParagraphs,
            targetParaIndex = targetIdx,
            characters = activeScannedCharacters
        )
        val sysAttributedSegments = StoryCharacterScanner.attributeParagraphSegments(
            paragraph = targetFullDisplayText,
            previousParagraph = activeParagraphs.getOrNull(targetIdx - 1),
            characters = activeScannedCharacters,
            conversationTracker = sysConversationTracker
        )
        val sysResolvedSegments = ArrayList<ResolvedSystemVoiceSegment>(sysAttributedSegments.size)
        for (seg in sysAttributedSegments) {
            val (segProfile, segSpeaker) = resolveSystemVoiceForSegment(seg)
            val segIsChar = segSpeaker != null
            val prev = sysResolvedSegments.lastOrNull()
            if (prev != null &&
                prev.profile == segProfile &&
                prev.isCharacterOverride == segIsChar &&
                prev.speakerName == segSpeaker &&
                prev.endCharOffset == seg.startCharOffset
            ) {
                sysResolvedSegments[sysResolvedSegments.lastIndex] = prev.copy(endCharOffset = seg.endCharOffset)
            } else {
                sysResolvedSegments.add(
                    ResolvedSystemVoiceSegment(
                        startCharOffset = seg.startCharOffset,
                        endCharOffset = seg.endCharOffset,
                        profile = segProfile,
                        speakerName = segSpeaker,
                        isCharacterOverride = segIsChar
                    )
                )
            }
        }
        val activeSysSegments = sysResolvedSegments.filter { it.endCharOffset > effectiveStartCharOffset }
        val firstSysSegment = activeSysSegments.firstOrNull()
        val targetProfile = firstSysSegment?.profile ?: activePrefs.voiceProfile
        val speakerName = firstSysSegment?.speakerName
        val isCharacterOverride = firstSysSegment?.isCharacterOverride == true

        val generation = reuseGeneration ?: run {
            activeParagraphGeneration += 1L
            activeParagraphGeneration
        }
        activeSpokenParagraphTexts = mapOf(targetIdx to targetFullDisplayText)
        speakingParagraphIndex = targetIdx
        currentParagraphSentences = sentences
        speakingSentenceIndex = safeSentenceStart
        speakingSentenceText = sentences[safeSentenceStart]
        activeSpeakerName = speakerName
        isPlaying = true

        val initialSysWord = seedInitialWordSpan(
            paragraphText = targetFullDisplayText,
            searchFromOffset = effectiveStartCharOffset,
            sentenceText = speakingSentenceText
        )
        speakingWordStartInParagraph = initialSysWord?.startInParagraph ?: effectiveStartCharOffset.coerceAtLeast(0)
        speakingWordEndInParagraph = initialSysWord?.endInParagraph ?: -1
        speakingWordText = initialSysWord?.text.orEmpty()
        lastKnownWordStartInParagraph = speakingWordStartInParagraph.coerceAtLeast(0)

        applyVoiceConfiguration(
            engine = sysEngine,
            profile = targetProfile,
            isCharacterOverride = isCharacterOverride,
            pitchOverride = null
        )

        publishState()
        syncAmbientPlayback()
        persistProgressAsync(activeBookId, activeChapterIndex, targetIdx, lastKnownWordStartInParagraph)

        val subtitle = buildString {
            append(activeChapterTitle.ifBlank { "Chương ${activeChapterIndex + 1}" })
            if (!activeSpeakerName.isNullOrBlank()) {
                append(" • ")
                append(activeSpeakerName)
            }
        }
        ensureForegroundNotification(
            title = activeBookTitle.ifBlank { "Đang đọc sách" },
            subtitle = subtitle,
            playing = true
        )

        enqueueSentencesWithNaturalPauses(
            engine = sysEngine,
            sentences = remainingSentences,
            sentenceIndexOffset = safeSentenceStart,
            displayParagraphText = targetFullDisplayText,
            initialSearchCharOffset = effectiveStartCharOffset,
            pauseMs = activePrefs.sentencePauseMs.toLong(),
            idPrefix = "para_${generation}_${activeChapterIndex}_$targetIdx",
            fallbackProfile = targetProfile,
            isCharacterOverride = isCharacterOverride,
            voiceSegments = activeSysSegments
        )
    }



    /**
     * Đẩy toàn bộ danh sách câu đã tách thông minh vào hàng đợi Android TTS:
     * - Câu đầu dùng `QUEUE_FLUSH` để xóa hàng đợi cũ và phát ngay lập tức.
     * - Giữa mỗi câu chèn khoảng lặng tự nhiên bằng `playSilentUtterance(pauseMs, QUEUE_ADD, ...)`.
     * - Các câu kế tiếp dùng `QUEUE_ADD` để đọc nối tiếp mượt mà, không bị giật cục hay hụt tiếng.
     */
    private fun seedInitialWordSpan(
        paragraphText: String,
        searchFromOffset: Int,
        sentenceText: String
    ): TtsWordHighlightTracker.WordSpan? {
        if (paragraphText.isEmpty()) return null
        val range = TtsWordHighlightTracker.locateClauseInParagraph(
            paragraph = paragraphText,
            clauseOrSentence = sentenceText,
            searchFromOffset = searchFromOffset
        ) ?: return TtsWordHighlightTracker.extractWordSpans(
            paragraph = paragraphText,
            startIndex = searchFromOffset.coerceIn(0, paragraphText.length),
            endExclusive = paragraphText.length
        ).firstOrNull()
        return TtsWordHighlightTracker.extractWordSpans(
            paragraph = paragraphText,
            startIndex = range.first,
            endExclusive = range.last + 1
        ).firstOrNull()
    }

    private fun startSystemWordFallbackTicker(
        utteranceId: String,
        meta: UtteranceWordMeta,
        generation: Long
    ) {
        systemWordTickerJob?.cancel()
        if (meta.wordSpans.size <= 1) return
        val totalDurationMs = TtsWordHighlightTracker.estimateUtteranceDurationMs(
            spans = meta.wordSpans,
            speechRate = meta.speechRate
        )
        val startedAtMs = System.currentTimeMillis()
        systemWordTickerJob = serviceScope.launch(Dispatchers.Default) {
            while (isActive) {
                delay(30L)
                if (systemRangeStartReceivedForUtterance == utteranceId) break
                val elapsed = (System.currentTimeMillis() - startedAtMs).coerceAtLeast(0L)
                val progress = (elapsed.toFloat() / totalDurationMs.toFloat()).coerceIn(0f, 1f)
                val localIdx = TtsWordHighlightTracker.resolveWordIndexAtProgress(
                    spans = meta.wordSpans,
                    progressFraction = progress
                )
                val span = meta.wordSpans.getOrNull(localIdx) ?: break
                val globalIdx = if (meta.startWordIndex >= 0) meta.startWordIndex + localIdx else -1
                mainHandler.post {
                    if (!isPlaying || generation != activeParagraphGeneration) return@post
                    if (systemRangeStartReceivedForUtterance == utteranceId) return@post
                    if (speakingWordStartInParagraph != span.startInParagraph ||
                        speakingWordEndInParagraph != span.endInParagraph ||
                        speakingWordIndex != globalIdx
                    ) {
                        speakingWordIndex = globalIdx
                        speakingPhraseStartWordIndex = meta.startWordIndex
                        speakingPhraseEndWordIndex = meta.endWordIndex
                        speakingInBreathPause = false
                        speakingWordStartInParagraph = span.startInParagraph
                        speakingWordEndInParagraph = span.endInParagraph
                        speakingWordText = span.text
                        lastKnownWordStartInParagraph = span.startInParagraph.coerceAtLeast(0)
                        publishState()
                        maybePersistWordProgressPeriodically(
                            activeBookId,
                            activeChapterIndex,
                            speakingParagraphIndex.coerceAtLeast(0),
                            lastKnownWordStartInParagraph
                        )
                    }
                }
                if (progress >= 0.995f) break
            }
        }
    }

    private fun enqueueSentencesWithNaturalPauses(
        engine: TextToSpeech,
        sentences: List<String>,
        sentenceIndexOffset: Int = 0,
        displayParagraphText: String = "",
        initialSearchCharOffset: Int = 0,
        pauseMs: Long,
        idPrefix: String,
        fallbackProfile: ReaderVoiceProfile,
        isCharacterOverride: Boolean,
        applyPronunciationRules: Boolean = true,
        voiceSegments: List<ResolvedSystemVoiceSegment> = emptyList()
    ) {
        if (sentences.isEmpty()) return
        val params = Bundle().apply {
            putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME, 1.0f)
        }

        val pronunciationWindow = if (applyPronunciationRules) {
            PronunciationDictionaryManager.createWindowForBook(applicationContext, activeBookId)
        } else {
            null
        }
        val sourceText = displayParagraphText.ifBlank { sentences.joinToString(" ") }
        val hasMultiVoiceSegments = voiceSegments.size > 1 &&
            displayParagraphText.isNotBlank() &&
            voiceSegments.any { it.isCharacterOverride }

        val segmentsToRun: List<ResolvedSystemVoiceSegment> = if (hasMultiVoiceSegments) {
            voiceSegments
        } else {
            val singleSpeaker = voiceSegments.firstOrNull()?.speakerName
                ?: if (isCharacterOverride) activeSpeakerName else null
            listOf(
                ResolvedSystemVoiceSegment(
                    startCharOffset = if (displayParagraphText.isNotBlank()) initialSearchCharOffset else 0,
                    endCharOffset = sourceText.length,
                    profile = fallbackProfile,
                    speakerName = singleSpeaker,
                    isCharacterOverride = isCharacterOverride
                )
            )
        }

        var lastUttId = ""
        var enqueuedFirstUtterance = false
        var currentVoiceIsEnglish = false
        var lastActiveViVoice: Voice? = null

        try {
            var phraseCounter = 0
            segmentsToRun.forEachIndexed { segIdx, seg ->
                val segStart = if (hasMultiVoiceSegments) {
                    seg.startCharOffset.coerceAtLeast(initialSearchCharOffset)
                } else {
                    seg.startCharOffset.coerceAtLeast(0)
                }
                val segEnd = seg.endCharOffset.coerceAtMost(sourceText.length)
                if (segEnd <= segStart) return@forEachIndexed

                val requestedSystemVoice = if (!seg.isCharacterOverride) activePrefs.selectedSystemVoiceName else null
                val activeViVoice = pickBestOfflineVietnameseVoice(
                    voices = cachedOfflineViVoices,
                    profile = seg.profile,
                    preferredSystemVoiceName = requestedSystemVoice
                )
                val matchedEnVoice = pickBestOfflineEnglishVoice(
                    voices = cachedOfflineEnVoices,
                    profile = seg.profile
                )
                val activeSpeechRate = activePrefs.resolvePlaybackRate(seg.profile, seg.isCharacterOverride)
                lastActiveViVoice = activeViVoice

                if (hasMultiVoiceSegments) {
                    applyVoiceConfiguration(
                        engine = engine,
                        profile = seg.profile,
                        isCharacterOverride = seg.isCharacterOverride,
                        pitchOverride = null,
                        force = true
                    )
                    currentVoiceIsEnglish = false
                }

                val semanticPlan = VietnameseSemanticPhraser.planParagraph(
                    fullParagraphText = if (hasMultiVoiceSegments) sourceText.substring(0, segEnd) else sourceText,
                    startCharOffset = segStart
                )
                val phrasesToQueue = if (semanticPlan.phrases.isNotEmpty()) {
                    if (hasMultiVoiceSegments) {
                        semanticPlan.phrases
                    } else {
                        semanticPlan.phrases.filter { it.sentenceIndex >= sentenceIndexOffset }
                            .ifEmpty { semanticPlan.phrases }
                    }
                } else {
                    emptyList()
                }
                if (phrasesToQueue.isEmpty()) return@forEachIndexed

                val phrasesBySentence = phrasesToQueue.groupBy { it.sentenceIndex }
                val sentenceKeys = phrasesBySentence.keys.sorted()

                for (sentIdx in sentenceKeys) {
                    val sentencePhrases = phrasesBySentence[sentIdx].orEmpty()
                    if (sentencePhrases.isEmpty()) continue

                    val resolvedWholeSentence = pronunciationWindow?.consumeWithLookahead(
                        paragraphIndex = speakingParagraphIndex,
                        sentences = semanticPlan.sentenceTexts,
                        sentenceIndex = sentIdx
                    )

                    sentencePhrases.forEachIndexed { subIdx, phrase ->
                        val spokenPhrase = when {
                            pronunciationWindow == null || !pronunciationWindow.hasRules -> phrase.displayText
                            sentencePhrases.size == 1 && !resolvedWholeSentence.isNullOrBlank() -> resolvedWholeSentence
                            else -> pronunciationWindow.applyToSentence(phrase.displayText)
                        }
                        if (spokenPhrase.isBlank()) return@forEachIndexed

                        val ttsSpoken = VietnameseSemanticPhraser.applyInternalPitchDropHintForTts(
                            normalizedTtsText = VietnameseTtsTextNormalizer.normalizeForTts(spokenPhrase, applicationContext),
                            pauseTier = phrase.pauseTier
                        ).ifBlank { spokenPhrase }

                        val uttMeta = UtteranceWordMeta(
                            sentenceIndex = sentIdx,
                            sentenceText = phrase.sentenceDisplayText,
                            sentenceStartInParagraph = phrase.startCharInParagraph,
                            startWordIndex = phrase.startWordIndex,
                            endWordIndex = phrase.endWordIndex,
                            wordSpans = phrase.wordSpans,
                            speechRate = activeSpeechRate,
                            speakerName = seg.speakerName
                        )

                        val spans = BilingualContextDetector.segmentForSystemTts(ttsSpoken, applicationContext)
                        val hasEnglishSpan = spans.any { it.language == DetectedLanguage.EN }
                        val idxTag = if (hasMultiVoiceSegments) "g${segIdx}_${sentIdx}_$subIdx" else "${sentIdx}_$subIdx"

                        if (!hasEnglishSpan) {
                            if (currentVoiceIsEnglish) {
                                restoreVietnameseVoice(engine, activeViVoice)
                                currentVoiceIsEnglish = false
                            }
                            val queueMode = if (!enqueuedFirstUtterance) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD
                            val uttId = "${idPrefix}_s$idxTag"
                            lastUttId = uttId
                            utteranceSentenceMap[uttId] = uttMeta
                            val cleanSentence = spans.firstOrNull()?.text ?: ttsSpoken
                            val status = runCatching {
                                engine.speak(cleanSentence, queueMode, params, uttId)
                            }.getOrDefault(TextToSpeech.ERROR)
                            enqueuedFirstUtterance = true

                            if (status != TextToSpeech.SUCCESS && phraseCounter == 0) {
                                runCatching {
                                    val langRes = engine.setLanguage(Locale("vi", "VN"))
                                    if (langRes == TextToSpeech.LANG_MISSING_DATA || langRes == TextToSpeech.LANG_NOT_SUPPORTED) {
                                        engine.language = Locale.getDefault()
                                    }
                                    engine.setPitch(activePrefs.resolvePlaybackPitch(seg.profile, seg.isCharacterOverride))
                                    engine.setSpeechRate(activePrefs.resolvePlaybackRate(seg.profile, seg.isCharacterOverride))
                                    engine.speak(cleanSentence, TextToSpeech.QUEUE_FLUSH, params, uttId)
                                }
                            }
                        } else if (matchedEnVoice != null) {
                            spans.forEachIndexed { spanIdx, span ->
                                val wantEnglish = span.language == DetectedLanguage.EN
                                if (wantEnglish && !currentVoiceIsEnglish) {
                                    runCatching { engine.voice = matchedEnVoice }
                                    currentVoiceIsEnglish = true
                                } else if (!wantEnglish && currentVoiceIsEnglish) {
                                    restoreVietnameseVoice(engine, activeViVoice)
                                    currentVoiceIsEnglish = false
                                }
                                val queueMode = if (!enqueuedFirstUtterance) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD
                                val uttId = "${idPrefix}_s${idxTag}_p$spanIdx"
                                lastUttId = uttId
                                utteranceSentenceMap[uttId] = uttMeta
                                runCatching {
                                    engine.speak(span.text, queueMode, params, uttId)
                                }
                                enqueuedFirstUtterance = true
                            }
                        } else {
                            if (currentVoiceIsEnglish) {
                                restoreVietnameseVoice(engine, activeViVoice)
                                currentVoiceIsEnglish = false
                            }
                            val adaptedSentence = spans.joinToString(" ") { span ->
                                if (span.language == DetectedLanguage.EN) {
                                    BilingualContextDetector.transliterateEnglishSpanToVietnamese(span.text, applicationContext)
                                } else {
                                    span.text
                                }
                            }.replace(Regex("\\s+([,.!?;:])"), "$1").trim()

                            val queueMode = if (!enqueuedFirstUtterance) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD
                            val uttId = "${idPrefix}_s$idxTag"
                            lastUttId = uttId
                            utteranceSentenceMap[uttId] = uttMeta
                            runCatching {
                                engine.speak(adaptedSentence.ifBlank { ttsSpoken }, queueMode, params, uttId)
                            }
                            enqueuedFirstUtterance = true
                        }

                        // Chèn khoảng lặng phân tầng sau mỗi cụm (trừ cụm cuối cùng của toàn đoạn)
                        val isLastInSeg = sentIdx == sentenceKeys.last() && subIdx == sentencePhrases.lastIndex
                        val isLastOverall = segIdx == segmentsToRun.lastIndex && isLastInSeg
                        if (!isLastOverall) {
                            val silenceMs = if (isLastInSeg && hasMultiVoiceSegments) {
                                PhrasePauseTier.CLAUSE_PAUSE.pauseMs.toLong()
                            } else {
                                phrase.pauseAfterMs.toLong()
                            }
                            if (silenceMs > 0L) {
                                val silenceId = "${idPrefix}_pause_$idxTag"
                                runCatching {
                                    engine.playSilentUtterance(silenceMs, TextToSpeech.QUEUE_ADD, silenceId)
                                }
                            }
                        }
                        phraseCounter++
                    }
                }
            }
        } finally {
            pronunciationWindow?.clear()
        }

        if (currentVoiceIsEnglish) {
            restoreVietnameseVoice(engine, lastActiveViVoice)
        }
        paragraphFinalUtteranceId = lastUttId
    }

    private fun restoreVietnameseVoice(engine: TextToSpeech, activeViVoice: Voice?) {
        runCatching {
            if (activeViVoice != null) {
                engine.voice = activeViVoice
            } else {
                engine.setLanguage(Locale("vi", "VN"))
            }
        }
    }

    private fun pausePlayback(keepAmbientOnPause: Boolean = false) {
        mainHandler.removeCallbacksAndMessages(null)
        translationPrepareJob?.cancel()
        translationPrefetchJob?.cancel()
        systemWordTickerJob?.cancel()
        activeParagraphGeneration += 1L
        isPlaying = false
        isSynthesizingAi = false
        isPreviewingAmbient = false
        isSessionPausedWithAmbient = false
        paragraphFinalUtteranceId = ""
        runCatching { ttsEngine?.stop() }
        if (::vieNeuPlayer.isInitialized) {
            vieNeuPlayer.stop()
        }
        ambientEngine.stop()
        syncAmbientPlayback()
        publishState()
        persistProgressAsync(
            activeBookId,
            activeChapterIndex,
            speakingParagraphIndex.coerceAtLeast(0),
            currentExactAudioCharOffset()
        )

        if (isForegroundActive && activeBookId != null) {
            updateNotification(
                title = activeBookTitle.ifBlank { "Sách nói đã tạm dừng" },
                subtitle = "${activeChapterTitle.ifBlank { "Chương ${activeChapterIndex + 1}" }} • Đã tạm dừng",
                playing = false
            )
        }
    }

    private fun stepParagraph(delta: Int) {
        val bookId = activeBookId ?: return
        val basePara = speakingParagraphIndex.coerceAtLeast(0)
        // Lùi / Tiến từng câu trong đoạn hiện tại trước khi nhảy sang đoạn liền kề
        if (currentParagraphSentences.size > 1 && speakingSentenceIndex in currentParagraphSentences.indices) {
            val targetSentence = speakingSentenceIndex + delta
            if (targetSentence in currentParagraphSentences.indices) {
                speakParagraphAt(basePara, startSentenceIndex = targetSentence)
                return
            }
        }

        val nextIdx = basePara + delta
        when {
            nextIdx in activeParagraphs.indices -> speakParagraphAt(nextIdx, startSentenceIndex = 0)
            delta > 0 && activeChapterIndex + 1 < activeToc.size -> {
                loadChapterAndSpeak(bookId, activeChapterIndex + 1, 0)
            }
            delta < 0 && activeChapterIndex > 0 -> {
                loadChapterAndSpeak(bookId, activeChapterIndex - 1, 0)
            }
        }
    }

    private fun reloadSettingsAndRefreshActiveAudio() {
        val prevSpokenPrefs = lastSpokenPrefs
        activePrefs = libraryManager.getReaderPreferences()

        // Đồng bộ chặt 1 Engine duy nhất khi đổi qua lại giữa VieNeu-TTS và TTS Hệ thống
        if (activePrefs.ttsEngineType.isVieNeu) {
            if (ttsEngine != null) {
                shutdownSystemTtsEngine()
            }
        } else {
            if (::vieNeuPlayer.isInitialized) {
                vieNeuPlayer.stop()
            }
            ensureSystemTtsEngineInitialized()
        }

        val bookId = activeBookId
        if (bookId != null) {
            serviceScope.launch {
                val (scannedChars, castingCfg) = loadSanitizedCastingForBook(bookId)
                withContext(Dispatchers.Main) {
                    activeScannedCharacters = scannedChars
                    activeCastingConfig = castingCfg
                    syncAmbientPlayback()
                    publishState()
                    if (!activePrefs.ttsEngineType.isVieNeu) {
                        val engine = ttsEngine
                        if (engine != null && isTtsReady) {
                            applyVoiceConfiguration(
                                engine = engine,
                                profile = activePrefs.voiceProfile,
                                isCharacterOverride = false,
                                force = true
                            )
                        }
                    }
                    if (isPlaying && speakingParagraphIndex >= 0) {
                        val switchedTranslationSource = prevSpokenPrefs != null &&
                            prevSpokenPrefs.translationMode.isActive != activePrefs.translationMode.isActive
                        val onlySwitchedBetweenBilingualAndReplace = prevSpokenPrefs != null &&
                            prevSpokenPrefs.translationMode.isActive &&
                            activePrefs.translationMode.isActive &&
                            prevSpokenPrefs.copy(translationMode = activePrefs.translationMode) == activePrefs

                        if (!onlySwitchedBetweenBilingualAndReplace) {
                            val resumeCharOffset = if (switchedTranslationSource) {
                                0
                            } else {
                                currentExactAudioCharOffset()
                            }
                            if (!activePrefs.ttsEngineType.isVieNeu && !isTtsReady) {
                                pendingStartRequest = PendingStartRequest(
                                    bookId = bookId,
                                    chapterIndex = activeChapterIndex,
                                    paragraphIndex = speakingParagraphIndex,
                                    charOffset = resumeCharOffset
                                )
                            } else {
                                speakParagraphAt(
                                    startIndex = speakingParagraphIndex,
                                    startSentenceIndex = 0,
                                    startCharOffset = resumeCharOffset
                                )
                            }
                        } else {
                            lastSpokenPrefs = activePrefs
                        }
                    }
                }
            }
        } else {
            if (!activePrefs.ttsEngineType.isVieNeu) {
                val engine = ttsEngine
                if (engine != null && isTtsReady) {
                    applyVoiceConfiguration(
                        engine = engine,
                        profile = activePrefs.voiceProfile,
                        isCharacterOverride = false,
                        force = true
                    )
                }
            }
            syncAmbientPlayback()
            publishState()
        }
    }

    private fun stopVoicePreviewInternal(publish: Boolean) {
        previewFinalUtteranceId = ""
        if (isPreviewingVoice || activePreviewTag != null) {
            isPreviewingVoice = false
            activePreviewTag = null
            isSynthesizingAi = false
            if (!isPlaying) {
                runCatching { ttsEngine?.stop() }
                if (::vieNeuPlayer.isInitialized) {
                    vieNeuPlayer.stop()
                }
            }
            ambientEngine.setVoiceDucking(isPlaying || isPreviewingVoice)
            if (publish) publishState()
        }
    }

    private fun previewVieNeuVoiceSample(
        voiceName: String,
        steps: Int,
        speed: Float,
        previewTag: String
    ) {
        val modelsReady = VieNeuTurboModelManager.areAllModelsReady(applicationContext)
        if (!modelsReady) {
            lastPlaybackNotice = "Vui lòng tải bộ mô hình VieNeu v3 Turbo (48 kHz) trước khi nghe thử giọng AI."
            publishState()
            return
        }
        if (isPlaying) {
            pausePlayback()
        }
        stopVoicePreviewInternal(publish = false)
        activeParagraphGeneration += 1L
        paragraphFinalUtteranceId = ""
        lastPlaybackNotice = null
        isPreviewingVoice = true
        activePreviewTag = previewTag
        isSynthesizingAi = true
        publishState()

        vieNeuPlayer.previewVoice(
            voiceName = voiceName,
            speed = speed.coerceIn(0.70f, 1.80f),
            onSynthesizingChanged = { synth ->
                mainHandler.post {
                    if (activePreviewTag == previewTag) {
                        isSynthesizingAi = synth
                        publishState()
                    }
                }
            },
            onCompleted = {
                mainHandler.post {
                    if (activePreviewTag == previewTag) {
                        isPreviewingVoice = false
                        activePreviewTag = null
                        isSynthesizingAi = false
                        publishState()
                    }
                }
            },
            onError = { errMsg ->
                mainHandler.post {
                    if (activePreviewTag == previewTag) {
                        isPreviewingVoice = false
                        activePreviewTag = null
                        isSynthesizingAi = false
                        lastPlaybackNotice = errMsg
                        publishState()
                    }
                }
            }
        )
    }

    /**
     * Nghe thử trực tiếp cụm từ thay thế trong bảng "Sửa cách đọc".
     * Khóa chặt 1 Engine duy nhất đang chọn trong Studio:
     * - Khi chọn VieNeu-TTS: chỉ dùng VieNeu-TTS (tuyệt đối không gọi Android TextToSpeech).
     * - Khi chọn TTS Hệ thống: chỉ dùng Android TextToSpeech.
     */
    private fun previewPronunciationPhraseSample(
        phraseText: String,
        previewTag: String
    ) {
        val cleanPhrase = phraseText.trim()
        if (cleanPhrase.isEmpty()) return

        if (activePrefs.ttsEngineType.isVieNeu) {
            val canUseTurbo = VieNeuTurboModelManager.areAllModelsReady(applicationContext)
            if (!canUseTurbo) {
                lastPlaybackNotice = "Vui lòng tải bộ mô hình VieNeu v3 Turbo (48 kHz) trước khi nghe thử cụm từ."
                publishState()
                return
            }
            if (isPlaying) {
                pausePlayback()
            }
            stopVoicePreviewInternal(publish = false)
            activeParagraphGeneration += 1L
            paragraphFinalUtteranceId = ""
            lastPlaybackNotice = null
            isPreviewingVoice = true
            activePreviewTag = previewTag
            isSynthesizingAi = true
            publishState()

            vieNeuPlayer.previewCustomText(
                text = cleanPhrase,
                voiceName = activePrefs.vieNeuTurboVoiceName,
                speed = activePrefs.speechRate.coerceIn(0.70f, 1.80f),
                onSynthesizingChanged = { synth ->
                    mainHandler.post {
                        if (activePreviewTag == previewTag) {
                            isSynthesizingAi = synth
                            publishState()
                        }
                    }
                },
                onCompleted = {
                    mainHandler.post {
                        if (activePreviewTag == previewTag) {
                            isPreviewingVoice = false
                            activePreviewTag = null
                            isSynthesizingAi = false
                            publishState()
                        }
                    }
                },
                onError = { errMsg ->
                    mainHandler.post {
                        if (activePreviewTag == previewTag) {
                            isPreviewingVoice = false
                            activePreviewTag = null
                            isSynthesizingAi = false
                            lastPlaybackNotice = errMsg
                            publishState()
                        }
                    }
                }
            )
            return
        }

        ensureSystemTtsEngineInitialized()
        val engine = ttsEngine
        if (engine == null || !isTtsReady) {
            lastPlaybackNotice = "Bộ đọc giọng hệ thống đang khởi tạo, vui lòng thử lại."
            publishState()
            return
        }

        if (isPlaying) {
            pausePlayback()
        }
        stopVoicePreviewInternal(publish = false)
        activeParagraphGeneration += 1L
        paragraphFinalUtteranceId = ""
        lastPlaybackNotice = null

        val profile = activePrefs.voiceProfile
        applyVoiceConfiguration(
            engine = engine,
            profile = profile,
            isCharacterOverride = false,
            pitchOverride = activePrefs.resolvePlaybackPitch(profile),
            rateOverride = activePrefs.resolvePlaybackRate(profile),
            systemVoiceOverride = activePrefs.selectedSystemVoiceName,
            force = true
        )
        enqueueSentencesWithNaturalPauses(
            engine = engine,
            sentences = listOf(cleanPhrase),
            pauseMs = activePrefs.sentencePauseMs.toLong(),
            idPrefix = "pron_preview_${System.nanoTime()}",
            fallbackProfile = profile,
            isCharacterOverride = false,
            applyPronunciationRules = false
        )
        previewFinalUtteranceId = paragraphFinalUtteranceId
        paragraphFinalUtteranceId = ""
        isPreviewingVoice = true
        activePreviewTag = previewTag
        publishState()
    }

    /**
     * Đọc mẫu giọng Hệ thống. Bấm lần 1 -> phát, bấm lần 2 -> tắt ngay.
     */
    private fun previewVoiceSample(
        profile: ReaderVoiceProfile,
        pitchOverride: Float? = null,
        rateOverride: Float? = null,
        pauseMsOverride: Int? = null,
        systemVoiceOverride: String? = null,
        previewTag: String? = null
    ) {

        val engine = ttsEngine
        if (engine == null || !isTtsReady) {
            pendingPreviewRequest = PendingPreviewRequest(
                profile = profile,
                pitchOverride = pitchOverride,
                rateOverride = rateOverride,
                pauseMsOverride = pauseMsOverride,
                systemVoiceOverride = systemVoiceOverride,
                previewTag = previewTag
            )
            return
        }
        if (isPlaying) {
            pausePlayback()
        }
        stopVoicePreviewInternal(publish = false)

        activeParagraphGeneration += 1L
        paragraphFinalUtteranceId = ""
        lastPlaybackNotice = null

        applyVoiceConfiguration(
            engine = engine,
            profile = profile,
            isCharacterOverride = false,
            pitchOverride = pitchOverride,
            rateOverride = rateOverride,
            systemVoiceOverride = systemVoiceOverride,
            force = true
        )

        val previewSentences = VietnameseTtsTextNormalizer.splitIntoSmartSentences(
            "Xin chào, đây là giọng đọc thử của sách nói ngoại tuyến. " +
                "Bạn có thể chỉnh độ cao, tốc độ và nhịp nghỉ giữa các câu sao cho êm tai nhất."
        )
        val pauseMs = (pauseMsOverride ?: activePrefs.sentencePauseMs).toLong()
        enqueueSentencesWithNaturalPauses(
            engine = engine,
            sentences = previewSentences,
            pauseMs = pauseMs,
            idPrefix = "preview_${System.nanoTime()}",
            fallbackProfile = profile,
            isCharacterOverride = false,
            applyPronunciationRules = false
        )
        // Chuyển final utterance sang previewFinalUtteranceId để tự tắt trạng thái nút nghe thử khi đọc xong
        previewFinalUtteranceId = paragraphFinalUtteranceId
        paragraphFinalUtteranceId = ""
        isPreviewingVoice = true
        activePreviewTag = previewTag ?: "system_preview"
        publishState()
    }



    private fun syncAmbientPlayback() {
        val customId = activePrefs.selectedCustomAmbientId
        val customPath = if (!customId.isNullOrBlank()) {
            libraryManager.findCustomAmbientFilePath(customId)
        } else {
            null
        }
        val track = activePrefs.ambientSound
        val volume = activePrefs.ambientVolume
        if (isPlaying) {
            isSessionPausedWithAmbient = false
        }
        val voiceSpeaking = isPlaying || isPreviewingVoice
        val shouldPlayForBook = isPlaying && activePrefs.autoPlayAmbientWithAudio
        if (shouldPlayForBook || isPreviewingAmbient) {
            when {
                !customPath.isNullOrBlank() -> {
                    ambientEngine.startCustomFile(customPath, volume, voiceSpeaking = voiceSpeaking)
                }
                track != AmbientSoundTrack.NONE -> {
                    ambientEngine.start(applicationContext, track, volume, voiceSpeaking = voiceSpeaking)
                }
                else -> {
                    isSessionPausedWithAmbient = false
                    ambientEngine.stop()
                }
            }
        } else {
            isSessionPausedWithAmbient = false
            ambientEngine.stop()
        }
    }

    // -------------------------------------------------------------------------
    // 3. Chọn giọng gốc trên thiết bị & Fallback thông minh cho 6 hồ sơ Nam/Nữ
    // -------------------------------------------------------------------------

    /**
     * Phân vai cho Engine VieNeu-TTS: chỉ sử dụng danh sách giọng VieNeu (có sẵn + tự tạo).
     * Quy tắc Phần 1 & Phần 2 độc lập:
     * - Tắt cả Phần 1 & Phần 2 (hoặc tắt công tắc tổng): toàn bộ đọc bằng giọng dẫn truyện.
     * - Bật Phần 1, tắt Phần 2: thoại nhân vật nam nói giọng nam, thoại nhân vật nữ nói giọng nữ.
     * - Tắt Phần 1, bật Phần 2: bình thường giọng dẫn truyện, chỉ đến lời nhân vật đã cài đặt giọng mới đổi giọng nhân vật đó.
     * - Bật cả Phần 1 & Phần 2: ưu tiên giọng riêng nhân vật (Phần 2), chưa cài thì rơi về giọng Nam/Nữ mặc định (Phần 1).
     * - Mọi phân khúc `isDialogue = false` (dẫn truyện) TUYỆT ĐỐI giữ giọng dẫn truyện chính.
     */
    private fun resolveVieNeuVoiceForSegment(
        segment: AttributedVoiceSegment,
        narratorVoice: String,
        validVieNeuNames: Set<String>
    ): Pair<String, String?> {
        if (!segment.isDialogue) return narratorVoice to null
        val part1Enabled = activeCastingConfig.part1GenderVoicesEnabled
        val part2Enabled = activeCastingConfig.part2CharacterVoicesEnabled
        if (!activePrefs.characterVoicesEnabled || (!part1Enabled && !part2Enabled)) {
            return narratorVoice to null
        }

        fun pickValidVieNeu(candidate: String?): String? {
            if (candidate.isNullOrBlank()) return null
            if (validVieNeuNames.isEmpty()) {
                return if (ReaderVoiceProfile.entries.none { it.storageKey == candidate }) candidate else null
            }
            return candidate.takeIf { it in validVieNeuNames }
        }

        val maleDefault = pickValidVieNeu(activeCastingConfig.defaultMaleVoiceId)
            ?: pickValidVieNeu(activePrefs.defaultMaleVoiceId)
            ?: narratorVoice
        val femaleDefault = pickValidVieNeu(activeCastingConfig.defaultFemaleVoiceId)
            ?: pickValidVieNeu(activePrefs.defaultFemaleVoiceId)
            ?: narratorVoice

        val charName = segment.characterName
        if (charName != null) {
            if (part2Enabled) {
                val explicitVoice = pickValidVieNeu(activeCastingConfig.characterVoiceIds[charName])
                if (explicitVoice != null) {
                    return explicitVoice to charName
                }
            }
            if (part1Enabled) {
                return when (segment.gender) {
                    CharacterGender.MALE -> maleDefault to charName
                    CharacterGender.FEMALE -> femaleDefault to charName
                    CharacterGender.UNKNOWN -> narratorVoice to null
                }
            }
            return narratorVoice to null
        }

        if (part1Enabled) {
            return when (segment.gender) {
                CharacterGender.MALE -> maleDefault to "Thoại Nam"
                CharacterGender.FEMALE -> femaleDefault to "Thoại Nữ"
                CharacterGender.UNKNOWN -> narratorVoice to null
            }
        }
        return narratorVoice to null
    }

    /**
     * Ánh xạ một phân khúc [AttributedVoiceSegment] sang hồ sơ giọng Hệ thống:
     * - Mọi phân khúc `isDialogue = false` (dẫn truyện) TUYỆT ĐỐI giữ giọng dẫn truyện chính.
     */
    private fun resolveSystemVoiceForSegment(
        segment: AttributedVoiceSegment
    ): Pair<ReaderVoiceProfile, String?> {
        if (!segment.isDialogue) return activePrefs.voiceProfile to null
        val part1Enabled = activeCastingConfig.part1GenderVoicesEnabled
        val part2Enabled = activeCastingConfig.part2CharacterVoicesEnabled
        if (!activePrefs.characterVoicesEnabled || (!part1Enabled && !part2Enabled)) {
            return activePrefs.voiceProfile to null
        }

        val maleDefault = ReaderVoiceProfile.fromKey(
            activeCastingConfig.defaultMaleVoiceId.ifBlank {
                activePrefs.defaultMaleVoiceId.ifBlank { ReaderVoiceProfile.MALE_1.storageKey }
            }
        )
        val femaleDefault = ReaderVoiceProfile.fromKey(
            activeCastingConfig.defaultFemaleVoiceId.ifBlank {
                activePrefs.defaultFemaleVoiceId.ifBlank { ReaderVoiceProfile.FEMALE_1.storageKey }
            }
        )

        val charName = segment.characterName
        if (charName != null) {
            if (part2Enabled) {
                val explicitKey = activeCastingConfig.characterVoiceIds[charName]
                if (!explicitKey.isNullOrBlank() && ReaderVoiceProfile.entries.any { it.storageKey == explicitKey }) {
                    return ReaderVoiceProfile.fromKey(explicitKey) to charName
                }
            }
            if (part1Enabled) {
                return when (segment.gender) {
                    CharacterGender.MALE -> maleDefault to charName
                    CharacterGender.FEMALE -> femaleDefault to charName
                    CharacterGender.UNKNOWN -> activePrefs.voiceProfile to null
                }
            }
            return activePrefs.voiceProfile to null
        }

        if (part1Enabled) {
            return when (segment.gender) {
                CharacterGender.MALE -> maleDefault to "Thoại Nam"
                CharacterGender.FEMALE -> femaleDefault to "Thoại Nữ"
                CharacterGender.UNKNOWN -> activePrefs.voiceProfile to null
            }
        }
        return activePrefs.voiceProfile to null
    }

    private fun resolveVieNeuVoiceForParagraph(
        paragraphs: List<String>,
        paraIndex: Int,
        validVieNeuNames: Set<String>
    ): Pair<String, String?> {
        val narratorVoice = activePrefs.activeVieNeuVoiceName
        if (paraIndex !in paragraphs.indices) return narratorVoice to null
        val segs = StoryCharacterScanner.attributeParagraphSegments(
            paragraph = paragraphs[paraIndex],
            previousParagraph = paragraphs.getOrNull(paraIndex - 1),
            characters = activeScannedCharacters
        )
        val firstDial = segs.firstOrNull { it.isDialogue } ?: return narratorVoice to null
        return resolveVieNeuVoiceForSegment(firstDial, narratorVoice, validVieNeuNames)
    }

    private fun resolveSystemVoiceForParagraph(
        paragraphs: List<String>,
        paraIndex: Int
    ): Pair<ReaderVoiceProfile, String?> {
        if (paraIndex !in paragraphs.indices) return activePrefs.voiceProfile to null
        val segs = StoryCharacterScanner.attributeParagraphSegments(
            paragraph = paragraphs[paraIndex],
            previousParagraph = paragraphs.getOrNull(paraIndex - 1),
            characters = activeScannedCharacters
        )
        val firstDial = segs.firstOrNull { it.isDialogue } ?: return activePrefs.voiceProfile to null
        return resolveSystemVoiceForSegment(firstDial)
    }

    private fun applyVoiceConfiguration(
        engine: TextToSpeech,
        profile: ReaderVoiceProfile,
        isCharacterOverride: Boolean,
        pitchOverride: Float? = null,
        rateOverride: Float? = null,
        systemVoiceOverride: String? = null,
        force: Boolean = false
    ) {
        val requestedSystemVoice = systemVoiceOverride
            ?: if (!isCharacterOverride) activePrefs.selectedSystemVoiceName else null

        val chosenVoice = pickBestOfflineVietnameseVoice(
            voices = cachedOfflineViVoices,
            profile = profile,
            preferredSystemVoiceName = requestedSystemVoice
        )

        // Nếu chọn hồ sơ giọng Nam nhưng thiết bị KHÔNG có giọng Nam gốc -> tự động dùng giọng Nữ chất lượng cao nhất + hạ nhẹ pitch
        val usedFemaleFallbackForMale = profile.isMale &&
            chosenVoice != null &&
            requestedSystemVoice.isNullOrBlank() &&
            !isLikelyMaleVoice(chosenVoice.name)

        val basePitch = pitchOverride ?: activePrefs.resolvePlaybackPitch(profile, isCharacterOverride)
        val adjustedPitch = if (usedFemaleFallbackForMale && pitchOverride == null && !activePrefs.advancedCustomEnabled) {
            (basePitch * 0.94f).coerceIn(LibraryManager.MIN_VOICE_PITCH, LibraryManager.MAX_VOICE_PITCH)
        } else {
            basePitch
        }
        val targetPitch = adjustedPitch.coerceIn(LibraryManager.MIN_VOICE_PITCH, LibraryManager.MAX_VOICE_PITCH)
        val targetRate = (rateOverride ?: activePrefs.resolvePlaybackRate(profile, isCharacterOverride))
            .coerceIn(0.65f, 2.20f)

        val resolvedVoiceName = chosenVoice?.name.orEmpty()
        val needUpdate = force ||
            lastAppliedVoiceName != resolvedVoiceName ||
            abs(lastAppliedPitch - targetPitch) > 0.01f ||
            abs(lastAppliedRate - targetRate) > 0.01f
        if (!needUpdate) return

        if (chosenVoice != null) {
            runCatching { engine.voice = chosenVoice }
        }
        runCatching {
            engine.setPitch(targetPitch)
            engine.setSpeechRate(targetRate)
        }
        lastAppliedVoiceName = resolvedVoiceName
        lastAppliedPitch = targetPitch
        lastAppliedRate = targetRate
    }

    /**
     * Chọn giọng tiếng Việt offline tối ưu từ danh sách đã sắp xếp ưu tiên `QUALITY_HIGH`:
     * 1. Nếu người dùng chọn đích danh một giọng gốc trên máy -> dùng chính giọng đó.
     * 2. Nếu ở chế độ Tự động -> chọn giọng đúng giới tính Nam/Nữ ưu tiên chất lượng cao nhất;
     *    nếu máy không có giọng Nam gốc -> tự fallback về giọng Nữ chất lượng cao nhất (sẽ hạ pitch tự nhiên).
     */
    private fun pickBestOfflineVietnameseVoice(
        voices: List<Voice>,
        profile: ReaderVoiceProfile,
        preferredSystemVoiceName: String?
    ): Voice? {
        if (voices.isEmpty()) return null

        if (!preferredSystemVoiceName.isNullOrBlank()) {
            val exact = voices.firstOrNull { it.name == preferredSystemVoiceName }
            if (exact != null) return exact
        }

        val maleCandidates = voices.filter { isLikelyMaleVoice(it.name) }
        val femaleCandidates = voices.filter { !isLikelyMaleVoice(it.name) }

        val pool = if (profile.isMale) {
            // Ưu tiên giọng Nam gốc chất lượng cao; nếu không có -> fallback giọng Nữ chất lượng cao nhất
            maleCandidates.ifEmpty { femaleCandidates.ifEmpty { voices } }
        } else {
            femaleCandidates.ifEmpty { voices }
        }
        return pool[profile.slotIndex % pool.size]
    }

    /**
     * Chọn giọng tiếng Anh offline (ưu tiên en-US chất lượng cao) khớp giới tính Nam/Nữ
     * với hồ sơ giọng đọc hiện tại để chuyển ngữ song ngữ Anh–Việt tự nhiên trên TTS hệ thống.
     */
    private fun pickBestOfflineEnglishVoice(
        voices: List<Voice>,
        profile: ReaderVoiceProfile
    ): Voice? {
        if (voices.isEmpty()) return null
        val maleCandidates = voices.filter { isLikelyMaleEnglishVoice(it.name) }
        val femaleCandidates = voices.filter { !isLikelyMaleEnglishVoice(it.name) }
        val pool = if (profile.isMale) {
            maleCandidates.ifEmpty { voices }
        } else {
            femaleCandidates.ifEmpty { voices }
        }
        return pool.firstOrNull()
    }

    private fun isLikelyMaleEnglishVoice(voiceName: String): Boolean {
        val n = voiceName.lowercase(Locale.ROOT)
        return listOf("male", "-iom-", "-iol-", "-tpd-", "-rjs-", "-gba-", "-gbd-", "_m_", "-m-").any { n.contains(it) }
    }

    private fun isLikelyMaleVoice(voiceName: String): Boolean {
        val n = voiceName.lowercase(Locale.ROOT)
        return listOf("male", "-vic-", "-vie-", "nam", "_m_", "-m-").any { n.contains(it) }
    }

    private fun inferGenderLabel(voiceName: String): String {
        val n = voiceName.lowercase(Locale.ROOT)
        return when {
            isLikelyMaleVoice(n) -> "Nam"
            listOf("female", "-gft-", "-vif-", "-vid-", "nu", "_f_", "-f-").any { n.contains(it) } -> "Nữ"
            else -> "Mặc định"
        }
    }

    private fun formatVoiceQualityLabel(quality: Int): String = when {
        quality >= Voice.QUALITY_VERY_HIGH -> "Rất cao"
        quality >= Voice.QUALITY_HIGH -> "Chất lượng cao"
        quality >= Voice.QUALITY_NORMAL -> "Tiêu chuẩn"
        else -> "Cơ bản"
    }

    private fun publishState() {
        ambientEngine.setVoiceDucking(isPlaying || isPreviewingVoice)
        val activeRate = if (activePrefs.advancedCustomEnabled) {
            activePrefs.customSpeechRate
        } else {
            activePrefs.speechRate
        }
        val remainingMins = if (sleepTimerEndAtMillis > 0L) {
            val diffMs = (sleepTimerEndAtMillis - System.currentTimeMillis()).coerceAtLeast(0L)
            ((diffMs + 59_999L) / 60_000L).toInt()
        } else 0
        AudioPlaybackStateHolder.update {
            BookAudioPlaybackState(
                bookId = activeBookId,
                bookTitle = activeBookTitle,
                chapterIndex = activeChapterIndex,
                chapterTitle = activeChapterTitle,
                totalChapters = activeToc.size,
                paragraphIndex = speakingParagraphIndex,
                activeSentenceIndex = speakingSentenceIndex,
                activeSentenceText = speakingSentenceText,
                activeWordStartInParagraph = speakingWordStartInParagraph,
                activeWordEndInParagraph = speakingWordEndInParagraph,
                activeWordText = speakingWordText,
                activeWordIndex = speakingWordIndex,
                activePhraseStartWordIndex = speakingPhraseStartWordIndex,
                activePhraseEndWordIndex = speakingPhraseEndWordIndex,
                isInBreathPause = speakingInBreathPause,
                isPlaying = isPlaying,
                isPaused = !isPlaying && activeBookId != null,
                isTtsReady = isTtsReady,
                isPreviewingVoice = isPreviewingVoice,
                activePreviewTag = activePreviewTag,
                playbackNotice = lastPlaybackNotice,
                activeSpeakerName = activeSpeakerName,
                speechRate = activeRate,
                voiceProfile = activePrefs.voiceProfile,
                activeEngineType = activePrefs.ttsEngineType,
                activeVieNeuVoiceName = activePrefs.activeVieNeuVoiceName,
                isSynthesizingAi = isSynthesizingAi,
                availableDeviceVoices = cachedDeviceVoiceModels,
                sleepTimerEndAtMillis = sleepTimerEndAtMillis,
                sleepTimerEndOfChapter = sleepTimerEndOfChapter,
                sleepTimerRemainingMinutes = remainingMins
            )
        }
    }

    private fun currentExactAudioCharOffset(): Int {
        return (if (speakingWordStartInParagraph >= 0) {
            speakingWordStartInParagraph
        } else {
            lastKnownWordStartInParagraph
        }).coerceAtLeast(0)
    }

    private fun maybePersistWordProgressPeriodically(
        bookId: String?,
        chapterIndex: Int,
        paragraphIndex: Int,
        charOffset: Int
    ) {
        if (bookId == null || paragraphIndex < 0) return
        val now = System.currentTimeMillis()
        if (now - lastPeriodicWordPersistAtMs >= 2500L) {
            lastPeriodicWordPersistAtMs = now
            persistProgressAsync(bookId, chapterIndex, paragraphIndex, charOffset)
        }
    }

    private fun persistProgressAsync(
        bookId: String?,
        chapterIndex: Int,
        paragraphIndex: Int,
        charOffset: Int = 0
    ) {
        if (bookId == null) return
        val safeChar = charOffset.coerceAtLeast(0)
        lastPeriodicWordPersistAtMs = System.currentTimeMillis()
        serviceScope.launch {
            runCatching {
                libraryManager.updateAudioProgress(
                    bookId = bookId,
                    chapterIndex = chapterIndex,
                    paragraphIndex = paragraphIndex,
                    charOffset = safeChar,
                    syncReadingPosition = true
                )
            }
        }
    }

    private fun stopPlaybackAndService(stopWdeLiveReader: Boolean = true) {
        // Lưu chính xác chương, đoạn và ĐÚNG CHỮ đang nghe TRƯỚC khi xóa trạng thái phát!
        val savedBookId = activeBookId
        val savedChap = activeChapterIndex
        val savedPara = speakingParagraphIndex
        val savedChar = currentExactAudioCharOffset()

        mainHandler.removeCallbacksAndMessages(null)
        systemWordTickerJob?.cancel()
        stopVoicePreviewInternal(publish = false)
        clearSleepTimerInternal(publish = false)
        activeParagraphGeneration += 1L
        isPlaying = false
        isPreviewingAmbient = false
        isSessionPausedWithAmbient = false
        paragraphFinalUtteranceId = ""
        speakingSentenceIndex = -1
        speakingSentenceText = ""
        speakingWordStartInParagraph = -1
        speakingWordEndInParagraph = -1
        speakingWordText = ""
        lastKnownWordStartInParagraph = 0
        activeSpokenParagraphTexts = emptyMap()
        lastVieNeuChunkCacheKey = ""
        lastVieNeuChunkSpans = emptyList()
        currentParagraphSentences = emptyList()
        utteranceSentenceMap.clear()
        runCatching { ttsEngine?.stop() }
        if (::vieNeuPlayer.isInitialized) {
            vieNeuPlayer.stop()
        }
        isSynthesizingAi = false
        ambientEngine.stop()
        if (stopWdeLiveReader) {
            runCatching { com.example.wde.WdeLiveReaderEngine.stopSpeaking() }
        }
        runCatching { com.example.audio.ExternalAudiobookPlayer.stopSilently() }
        if (savedBookId != null && savedPara >= 0) {
            runCatching {
                libraryManager.updateAudioProgress(
                    bookId = savedBookId,
                    chapterIndex = savedChap,
                    paragraphIndex = savedPara,
                    charOffset = savedChar,
                    syncReadingPosition = true
                )
            }
        }
        activeBookId = null
        activeBookCoverPath = null
        activeSpeakerName = null
        speakingParagraphIndex = -1
        deactivateMediaSession()
        AudioPlaybackStateHolder.reset()
        stopForegroundAndSelf()
    }

    private fun stopForegroundAndSelf() {
        isForegroundActive = false
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                stopForeground(STOP_FOREGROUND_REMOVE)
            } else {
                @Suppress("DEPRECATION")
                stopForeground(true)
            }
        }
        runCatching { stopSelf() }
    }

    private fun ensureMediaSessionInitialized(): MediaSession? {
        mediaSession?.let { return it }
        return runCatching {
            val openIntent = Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            val sessionActivity = PendingIntent.getActivity(
                this,
                10,
                openIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            MediaSession(this, "BookAudioPlaybackSession").apply {
                setSessionActivity(sessionActivity)
                setCallback(
                    object : MediaSession.Callback() {
                        override fun onPlay() {
                            if (!isPlaying) {
                                val bookId = activeBookId ?: return
                                ensureForegroundNotification(
                                    title = activeBookTitle.ifBlank { "Đang phát sách nói" },
                                    subtitle = activeChapterTitle.ifBlank { "Chương ${activeChapterIndex + 1}" },
                                    playing = true
                                )
                                startOrJumpPlayback(
                                    bookId = bookId,
                                    chapterIndex = activeChapterIndex,
                                    paragraphIndex = speakingParagraphIndex.coerceAtLeast(0),
                                    charOffset = currentExactAudioCharOffset()
                                )
                            }
                        }

                        override fun onPause() {
                            if (isPlaying) {
                                pausePlayback()
                            }
                        }

                        override fun onSkipToPrevious() {
                            stepParagraph(-1)
                        }

                        override fun onSkipToNext() {
                            stepParagraph(+1)
                        }

                        override fun onStop() {
                            stopPlaybackAndService()
                        }
                    },
                    mainHandler
                )
                isActive = true
                mediaSession = this
            }
        }.onFailure { t ->
            android.util.Log.w("BookAudioService", "Failed to create MediaSession", t)
        }.getOrNull()
    }

    private fun syncMediaSession(
        bookTitle: String,
        subtitle: String,
        playing: Boolean,
        coverBitmap: Bitmap?
    ): MediaSession? {
        val session = ensureMediaSessionInitialized() ?: return null
        runCatching {
            val metadataBuilder = MediaMetadata.Builder()
                .putString(MediaMetadata.METADATA_KEY_TITLE, bookTitle)
                .putString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE, bookTitle)
                .putString(MediaMetadata.METADATA_KEY_ARTIST, subtitle)
                .putString(MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE, subtitle)
                .putLong(MediaMetadata.METADATA_KEY_DURATION, -1L)
            if (coverBitmap != null && !coverBitmap.isRecycled) {
                metadataBuilder.putBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART, coverBitmap)
                metadataBuilder.putBitmap(MediaMetadata.METADATA_KEY_ART, coverBitmap)
                metadataBuilder.putBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON, coverBitmap)
            }
            session.setMetadata(metadataBuilder.build())

            val supportedActions = PlaybackState.ACTION_PLAY or
                PlaybackState.ACTION_PAUSE or
                PlaybackState.ACTION_PLAY_PAUSE or
                PlaybackState.ACTION_SKIP_TO_PREVIOUS or
                PlaybackState.ACTION_SKIP_TO_NEXT or
                PlaybackState.ACTION_STOP
            val stateCode = if (playing) PlaybackState.STATE_PLAYING else PlaybackState.STATE_PAUSED
            val playbackSpeed = if (playing) activePrefs.speechRate.coerceIn(0.5f, 2.5f) else 0f
            val playbackState = PlaybackState.Builder()
                .setActions(supportedActions)
                .setState(stateCode, PlaybackState.PLAYBACK_POSITION_UNKNOWN, playbackSpeed)
                .build()
            session.setPlaybackState(playbackState)
            session.isActive = true
        }.onFailure { t ->
            android.util.Log.w("BookAudioService", "syncMediaSession failed safely", t)
        }
        return session
    }

    private fun deactivateMediaSession() {
        runCatching {
            mediaSession?.let { session ->
                val stoppedState = PlaybackState.Builder()
                    .setActions(0L)
                    .setState(PlaybackState.STATE_STOPPED, PlaybackState.PLAYBACK_POSITION_UNKNOWN, 0f)
                    .build()
                session.setPlaybackState(stoppedState)
                session.isActive = false
            }
        }
    }

    private fun decodeCoverBitmapIfNeeded(coverPath: String?): Bitmap? {
        if (coverPath.isNullOrBlank()) return null
        if (coverPath == cachedCoverPath && cachedCoverBitmap != null && cachedCoverBitmap?.isRecycled == false) {
            return cachedCoverBitmap
        }
        return runCatching {
            val file = File(coverPath)
            if (!file.exists() || !file.isFile) return null
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.absolutePath, bounds)
            val maxDim = maxOf(bounds.outWidth, bounds.outHeight)
            var sampleSize = 1
            while (maxDim / (sampleSize * 2) >= 256) {
                sampleSize *= 2
            }
            val decodeOpts = BitmapFactory.Options().apply {
                inSampleSize = sampleSize
                inPreferredConfig = Bitmap.Config.RGB_565
            }
            BitmapFactory.decodeFile(file.absolutePath, decodeOpts)
        }.getOrNull()
    }

    private fun ensureForegroundNotification(title: String, subtitle: String, playing: Boolean) {
        val notification = buildNotification(title, subtitle, playing)
        if (!isForegroundActive) {
            runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    startForeground(
                        AUDIO_NOTIFICATION_ID,
                        notification,
                        ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
                    )
                } else {
                    startForeground(AUDIO_NOTIFICATION_ID, notification)
                }
                isForegroundActive = true
            }
        } else {
            runCatching {
                val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                manager.notify(AUDIO_NOTIFICATION_ID, notification)
            }
        }
    }

    private fun updateNotification(title: String, subtitle: String, playing: Boolean) {
        runCatching {
            val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            manager.notify(AUDIO_NOTIFICATION_ID, buildNotification(title, subtitle, playing))
        }
    }

    private fun buildNotification(title: String, subtitle: String, playing: Boolean): Notification {
        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val openPending = PendingIntent.getActivity(
            this,
            10,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        fun serviceActionPending(action: String, reqCode: Int): PendingIntent {
            val i = Intent(this, BookAudioPlaybackService::class.java).apply { this.action = action }
            return PendingIntent.getService(
                this,
                reqCode,
                i,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        }

        val appName = getString(R.string.app_name)
        val bookTitle = activeBookTitle.ifBlank { title.ifBlank { appName } }
        val displaySubtitle = subtitle.ifBlank {
            activeChapterTitle.ifBlank {
                if (playing) "Đang phát sách nói" else "Đã tạm dừng"
            }
        }
        val coverBitmap = cachedCoverBitmap?.takeUnless { it.isRecycled }
        val session = syncMediaSession(
            bookTitle = bookTitle,
            subtitle = displaySubtitle,
            playing = playing,
            coverBitmap = coverBitmap
        )

        val toggleIcon = if (playing) android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play
        val toggleLabel = if (playing) "Tạm dừng" else "Phát"

        val prevAction = Notification.Action.Builder(
            Icon.createWithResource(this, android.R.drawable.ic_media_previous),
            "Lùi lại",
            serviceActionPending(ACTION_PREV_PARAGRAPH, 11)
        ).build()
        val toggleAction = Notification.Action.Builder(
            Icon.createWithResource(this, toggleIcon),
            toggleLabel,
            serviceActionPending(ACTION_TOGGLE_PLAY_PAUSE, 12)
        ).build()
        val nextAction = Notification.Action.Builder(
            Icon.createWithResource(this, android.R.drawable.ic_media_next),
            "Chuyển tiếp",
            serviceActionPending(ACTION_NEXT_PARAGRAPH, 13)
        ).build()
        val stopAction = Notification.Action.Builder(
            Icon.createWithResource(this, android.R.drawable.ic_menu_close_clear_cancel),
            "Tắt",
            serviceActionPending(ACTION_STOP, 14)
        ).build()

        val mediaStyle = Notification.MediaStyle()
            .setShowActionsInCompactView(0, 1, 3)
            .apply {
                if (session != null) {
                    setMediaSession(session.sessionToken)
                }
            }

        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(this, AUDIO_CHANNEL_ID)
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this)
        }

        builder
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(bookTitle)
            .setContentText(displaySubtitle)
            .setContentIntent(openPending)
            .setDeleteIntent(serviceActionPending(ACTION_STOP, 15))
            .setCategory(Notification.CATEGORY_TRANSPORT)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .setOngoing(playing)
            .setOnlyAlertOnce(true)
            .setShowWhen(false)
            .addAction(prevAction)
            .addAction(toggleAction)
            .addAction(nextAction)
            .addAction(stopAction)
            .setStyle(mediaStyle)

        if (coverBitmap != null) {
            builder.setLargeIcon(coverBitmap)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            builder.setColorized(true)
        }
        return builder.build()
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                AUDIO_CHANNEL_ID,
                "Trình phát sách nói",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Hiển thị thanh điều khiển phát sách nói trên khay thông báo và màn hình khóa."
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
                setShowBadge(false)
                setSound(null, null)
                enableVibration(false)
            }
            val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            manager.createNotificationChannel(channel)
        }
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        super.onTaskRemoved(rootIntent)
        isPreviewingAmbient = false
        isSessionPausedWithAmbient = false
        val extState = com.example.audio.ExternalAudiobookPlayer.state.value
        if (!isPlaying && !extState.isPlaying) {
            stopPlaybackAndService()
        } else if (extState.isPlaying) {
            ensureForegroundNotification(
                title = extState.title.ifBlank { "Đang phát sách nói" },
                subtitle = extState.author.ifBlank { "Nhấn Tắt để dừng toàn bộ âm thanh" },
                playing = true
            )
        } else {
            // Giữ popup điều khiển trên thông báo & màn hình khóa kèm nút "Tắt" để tắt toàn bộ âm thanh
            ensureForegroundNotification(
                title = activeBookTitle.ifBlank { "Đang phát sách nói" },
                subtitle = activeChapterTitle.ifBlank { "Nhấn Tắt để dừng toàn bộ âm thanh" },
                playing = true
            )
        }
    }

    override fun onDestroy() {
        val savedBookId = activeBookId
        val savedChap = activeChapterIndex
        val savedPara = speakingParagraphIndex
        val savedChar = currentExactAudioCharOffset()
        if (savedBookId != null && savedPara >= 0 && ::libraryManager.isInitialized) {
            runCatching {
                libraryManager.updateAudioProgress(
                    bookId = savedBookId,
                    chapterIndex = savedChap,
                    paragraphIndex = savedPara,
                    charOffset = savedChar,
                    syncReadingPosition = true
                )
            }
        }
        mainHandler.removeCallbacksAndMessages(null)
        sleepTimerHandler.removeCallbacksAndMessages(null)
        deactivateMediaSession()
        runCatching { mediaSession?.release() }
        mediaSession = null
        cachedCoverBitmap = null
        cachedCoverPath = null
        ambientEngine.stop()
        runCatching { com.example.audio.ExternalAudiobookPlayer.stopSilently() }
        if (::vieNeuPlayer.isInitialized) {
            vieNeuPlayer.shutdown()
        }
        runCatching {
            ttsEngine?.stop()
            ttsEngine?.shutdown()
        }
        ttsEngine = null
        serviceScope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        const val SLEEP_TIMER_OFF = 0
        const val SLEEP_TIMER_END_OF_CHAPTER = -1

        private const val ACTION_PLAY_AT = "com.example.service.AUDIO_PLAY_AT"
        private const val ACTION_TOGGLE_PLAY_PAUSE = "com.example.service.AUDIO_TOGGLE"
        private const val ACTION_PAUSE = "com.example.service.AUDIO_PAUSE"
        private const val ACTION_PREV_PARAGRAPH = "com.example.service.AUDIO_PREV"
        private const val ACTION_NEXT_PARAGRAPH = "com.example.service.AUDIO_NEXT"
        private const val ACTION_SYNC_SETTINGS = "com.example.service.AUDIO_SYNC_SETTINGS"
        private const val ACTION_REFRESH_VOICES = "com.example.service.AUDIO_REFRESH_VOICES"
        private const val ACTION_PREVIEW_VOICE = "com.example.service.AUDIO_PREVIEW_VOICE"
        private const val ACTION_PREVIEW_VIENEU_VOICE = "com.example.service.AUDIO_PREVIEW_VIENEU_VOICE"
        private const val ACTION_PREVIEW_PRONUNCIATION_PHRASE = "com.example.service.AUDIO_PREVIEW_PRONUNCIATION_PHRASE"
        private const val ACTION_RELEASE_VIENEU_ENGINE = "com.example.service.AUDIO_RELEASE_VIENEU_ENGINE"
        private const val ACTION_STOP_PREVIEW = "com.example.service.AUDIO_STOP_PREVIEW"
        private const val ACTION_PREVIEW_AMBIENT = "com.example.service.AUDIO_PREVIEW_AMBIENT"
        private const val ACTION_SET_SLEEP_TIMER = "com.example.service.AUDIO_SET_SLEEP_TIMER"
        private const val ACTION_SYNC_EXTERNAL_AUDIOBOOK = "com.example.service.AUDIO_SYNC_EXTERNAL_AUDIOBOOK"
        private const val ACTION_STOP_TTS_FOR_AUDIOBOOK = "com.example.service.AUDIO_STOP_TTS_FOR_AUDIOBOOK"
        private const val ACTION_STOP = "com.example.service.AUDIO_STOP"

        const val PRONUNCIATION_PREVIEW_TAG = "pronunciation_phrase_preview"

        private const val EXTRA_BOOK_ID = "extra_book_id"
        private const val EXTRA_CHAPTER_INDEX = "extra_chapter_index"
        private const val EXTRA_PARAGRAPH_INDEX = "extra_paragraph_index"
        private const val EXTRA_CHAR_OFFSET = "extra_char_offset"
        private const val EXTRA_VOICE_KEY = "extra_voice_key"
        private const val EXTRA_VOICE_PITCH = "extra_voice_pitch"
        private const val EXTRA_VOICE_RATE = "extra_voice_rate"
        private const val EXTRA_SENTENCE_PAUSE_MS = "extra_sentence_pause_ms"
        private const val EXTRA_SYSTEM_VOICE_NAME = "extra_system_voice_name"
        private const val EXTRA_VIENEU_VOICE_NAME = "extra_vieneu_voice_name"
        private const val EXTRA_VIENEU_STEPS = "extra_vieneu_steps"
        private const val EXTRA_PREVIEW_TAG = "extra_preview_tag"
        private const val EXTRA_PREVIEW_TEXT = "extra_preview_text"
        private const val EXTRA_AMBIENT_PREVIEW_ACTIVE = "extra_ambient_preview_active"
        private const val EXTRA_SLEEP_TIMER_MINUTES = "extra_sleep_timer_minutes"
        private const val EXTRA_EXT_AUDIO_TITLE = "extra_ext_audio_title"
        private const val EXTRA_EXT_AUDIO_AUTHOR = "extra_ext_audio_author"
        private const val EXTRA_EXT_AUDIO_PLAYING = "extra_ext_audio_playing"
        private const val EXTRA_EXT_AUDIO_ACTIVE = "extra_ext_audio_active"
        internal const val EXTRA_KEEP_WDE_LIVE_READER = "extra_keep_wde_live_reader"

        fun playAt(
            context: Context,
            bookId: String,
            chapterIndex: Int,
            paragraphIndex: Int,
            charOffset: Int = 0
        ) {
            val intent = Intent(context.applicationContext, BookAudioPlaybackService::class.java).apply {
                action = ACTION_PLAY_AT
                putExtra(EXTRA_BOOK_ID, bookId)
                putExtra(EXTRA_CHAPTER_INDEX, chapterIndex)
                putExtra(EXTRA_PARAGRAPH_INDEX, paragraphIndex)
                putExtra(EXTRA_CHAR_OFFSET, charOffset.coerceAtLeast(0))
            }
            runCatching {
                ContextCompat.startForegroundService(context.applicationContext, intent)
            }.onFailure {
                runCatching { context.applicationContext.startService(intent) }
            }
        }

        fun togglePlayPause(
            context: Context,
            bookId: String? = null,
            chapterIndex: Int? = null,
            paragraphIndex: Int? = null,
            charOffset: Int? = null
        ) {
            val intent = Intent(context.applicationContext, BookAudioPlaybackService::class.java).apply {
                action = ACTION_TOGGLE_PLAY_PAUSE
                if (bookId != null) putExtra(EXTRA_BOOK_ID, bookId)
                if (chapterIndex != null) putExtra(EXTRA_CHAPTER_INDEX, chapterIndex)
                if (paragraphIndex != null) putExtra(EXTRA_PARAGRAPH_INDEX, paragraphIndex)
                if (charOffset != null) putExtra(EXTRA_CHAR_OFFSET, charOffset.coerceAtLeast(0))
            }
            if (AudioPlaybackStateHolder.state.value.isPlaying) {
                runCatching { context.applicationContext.startService(intent) }
            } else {
                runCatching {
                    ContextCompat.startForegroundService(context.applicationContext, intent)
                }.onFailure {
                    runCatching { context.applicationContext.startService(intent) }
                }
            }
        }

        fun pause(context: Context) {
            val intent = Intent(context.applicationContext, BookAudioPlaybackService::class.java).apply {
                action = ACTION_PAUSE
            }
            runCatching { context.applicationContext.startService(intent) }
        }

        fun prevParagraph(context: Context) {
            val intent = Intent(context.applicationContext, BookAudioPlaybackService::class.java).apply {
                action = ACTION_PREV_PARAGRAPH
            }
            runCatching { context.applicationContext.startService(intent) }
        }

        fun nextParagraph(context: Context) {
            val intent = Intent(context.applicationContext, BookAudioPlaybackService::class.java).apply {
                action = ACTION_NEXT_PARAGRAPH
            }
            runCatching { context.applicationContext.startService(intent) }
        }

        fun syncSettings(context: Context) {
            if (!AudioPlaybackStateHolder.state.value.hasActiveSession &&
                !AudioPlaybackStateHolder.state.value.isPreviewingVoice
            ) {
                return
            }
            val intent = Intent(context.applicationContext, BookAudioPlaybackService::class.java).apply {
                action = ACTION_SYNC_SETTINGS
            }
            runCatching { context.applicationContext.startService(intent) }
        }

        fun refreshDeviceVoices(context: Context) {
            val intent = Intent(context.applicationContext, BookAudioPlaybackService::class.java).apply {
                action = ACTION_REFRESH_VOICES
            }
            runCatching { context.applicationContext.startService(intent) }
        }

        fun previewVoice(
            context: Context,
            profile: ReaderVoiceProfile,
            pitch: Float,
            rate: Float? = null,
            pauseMs: Int? = null,
            systemVoiceName: String? = null,
            previewTag: String? = null
        ) {
            val intent = Intent(context.applicationContext, BookAudioPlaybackService::class.java).apply {
                action = ACTION_PREVIEW_VOICE
                putExtra(EXTRA_VOICE_KEY, profile.storageKey)
                putExtra(EXTRA_VOICE_PITCH, pitch)
                if (rate != null) putExtra(EXTRA_VOICE_RATE, rate)
                if (pauseMs != null) putExtra(EXTRA_SENTENCE_PAUSE_MS, pauseMs)
                if (systemVoiceName != null) putExtra(EXTRA_SYSTEM_VOICE_NAME, systemVoiceName)
                if (previewTag != null) putExtra(EXTRA_PREVIEW_TAG, previewTag)
            }
            runCatching { context.applicationContext.startService(intent) }
        }

        fun previewVieNeuVoice(
            context: Context,
            voiceName: String,
            steps: Int,
            speed: Float = 1.0f,
            previewTag: String = "vieneu_preview"
        ) {
            val intent = Intent(context.applicationContext, BookAudioPlaybackService::class.java).apply {
                action = ACTION_PREVIEW_VIENEU_VOICE
                putExtra(EXTRA_VIENEU_VOICE_NAME, voiceName)
                putExtra(EXTRA_VIENEU_STEPS, steps)
                putExtra(EXTRA_VOICE_RATE, speed)
                putExtra(EXTRA_PREVIEW_TAG, previewTag)
            }
            runCatching { context.applicationContext.startService(intent) }
        }

        fun previewPronunciationPhrase(
            context: Context,
            phraseText: String,
            previewTag: String = PRONUNCIATION_PREVIEW_TAG
        ) {
            val clean = phraseText.trim()
            if (clean.isEmpty()) return
            val intent = Intent(context.applicationContext, BookAudioPlaybackService::class.java).apply {
                action = ACTION_PREVIEW_PRONUNCIATION_PHRASE
                putExtra(EXTRA_PREVIEW_TEXT, clean)
                putExtra(EXTRA_PREVIEW_TAG, previewTag)
            }
            runCatching { context.applicationContext.startService(intent) }
        }

        fun releaseVieNeuEngine(context: Context) {
            val intent = Intent(context.applicationContext, BookAudioPlaybackService::class.java).apply {
                action = ACTION_RELEASE_VIENEU_ENGINE
            }
            runCatching { context.applicationContext.startService(intent) }
        }

        fun stopPreview(context: Context) {
            val intent = Intent(context.applicationContext, BookAudioPlaybackService::class.java).apply {
                action = ACTION_STOP_PREVIEW
            }
            runCatching { context.applicationContext.startService(intent) }
        }

        fun setAmbientPreview(context: Context, active: Boolean) {
            val intent = Intent(context.applicationContext, BookAudioPlaybackService::class.java).apply {
                action = ACTION_PREVIEW_AMBIENT
                putExtra(EXTRA_AMBIENT_PREVIEW_ACTIVE, active)
            }
            runCatching { context.applicationContext.startService(intent) }
        }

        fun setSleepTimer(context: Context, minutes: Int) {
            val intent = Intent(context.applicationContext, BookAudioPlaybackService::class.java).apply {
                action = ACTION_SET_SLEEP_TIMER
                putExtra(EXTRA_SLEEP_TIMER_MINUTES, minutes)
            }
            runCatching { context.applicationContext.startService(intent) }
        }

        fun syncExternalAudiobookNotification(
            context: Context,
            title: String,
            author: String,
            isPlaying: Boolean,
            isActive: Boolean
        ) {
            val intent = Intent(context.applicationContext, BookAudioPlaybackService::class.java).apply {
                action = ACTION_SYNC_EXTERNAL_AUDIOBOOK
                putExtra(EXTRA_EXT_AUDIO_TITLE, title)
                putExtra(EXTRA_EXT_AUDIO_AUTHOR, author)
                putExtra(EXTRA_EXT_AUDIO_PLAYING, isPlaying)
                putExtra(EXTRA_EXT_AUDIO_ACTIVE, isActive)
            }
            if (isActive && isPlaying) {
                runCatching {
                    ContextCompat.startForegroundService(context.applicationContext, intent)
                }.onFailure {
                    runCatching { context.applicationContext.startService(intent) }
                }
            } else {
                runCatching { context.applicationContext.startService(intent) }
            }
        }

        fun stopTtsOnlyForExternalAudiobook(context: Context) {
            val intent = Intent(context.applicationContext, BookAudioPlaybackService::class.java).apply {
                action = ACTION_STOP_TTS_FOR_AUDIOBOOK
            }
            runCatching { context.applicationContext.startService(intent) }
        }

        fun stopForWdeLiveReader(context: Context) {
            val st = AudioPlaybackStateHolder.state.value
            if (!st.hasActiveSession && !st.isPlaying && !st.isPaused && !st.isPreviewingVoice) {
                return
            }
            val intent = Intent(context.applicationContext, BookAudioPlaybackService::class.java).apply {
                action = ACTION_STOP
                putExtra(EXTRA_KEEP_WDE_LIVE_READER, true)
            }
            runCatching { context.applicationContext.startService(intent) }
        }

        fun stop(context: Context) {
            val intent = Intent(context.applicationContext, BookAudioPlaybackService::class.java).apply {
                action = ACTION_STOP
            }
            runCatching { context.applicationContext.startService(intent) }
        }
    }
}
