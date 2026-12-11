package com.example.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.util.Log
import androidx.annotation.RawRes
import com.example.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.File
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos

/**
 * 4 curated gentle, calm instrumental background tracks downloaded for comfortable audiobook
 * listening (pure soft piano & serene ambient harmony — no weather or nature sound effects),
 * plus support for custom user-imported looping audio files.
 * Every track loops seamlessly and ducks smoothly behind narration voice via 260ms cosine fade.
 */
enum class AmbientSoundTrack(
    val storageKey: String,
    val label: String,
    val subtitle: String,
    @RawRes val rawResId: Int? = null
) {
    NONE(
        storageKey = "none",
        label = "Tắt",
        subtitle = "Chỉ phát giọng đọc",
        rawResId = null
    ),
    EVENING_PIANO(
        storageKey = "evening_piano",
        label = "Piano chiều êm",
        subtitle = "Piano chậm rãi, ấm áp dễ nghe sách",
        rawResId = R.raw.ambient_evening_piano
    ),
    SOFT_PIANO(
        storageKey = "soft_piano",
        label = "Piano tĩnh lặng",
        subtitle = "Giai điệu piano nhẹ nhàng, lắng đọng",
        rawResId = R.raw.ambient_soft_piano
    ),
    SERENE_MELODY(
        storageKey = "serene_melody",
        label = "Giai điệu an yên",
        subtitle = "Hòa âm êm dịu, thư thái tập trung",
        rawResId = R.raw.ambient_serene_melody
    ),
    WARM_DREAM(
        storageKey = "warm_dream",
        label = "Không gian êm dịu",
        subtitle = "Âm hưởng mềm mại, bay bổng nhẹ nhàng",
        rawResId = R.raw.ambient_warm_dream
    );

    companion object {
        fun fromKey(key: String?): AmbientSoundTrack {
            return entries.firstOrNull { it.storageKey == key } ?: NONE
        }
    }
}

/**
 * Background Music Player designed to sit smoothly underneath TTS / Audio narration:
 * 1. Plays normalized gentle MP3 tracks from `res/raw/` or user-imported local audio files via
 *    [MediaPlayer] with seamless looping (no DynamicsProcessing/Equalizer session hijacking
 *    that can silently mute audio sessions on certain Android builds/emulators).
 * 2. Smooth Audio Ducking (260 ms cosine fade):
 *    - Voice speaking -> smoothly fades music down behind narration (~36% of user slider level)
 *    - Voice paused / Studio preview -> clearly audible warm level (~88% of user slider level)
 */
class AmbientSoundEngine {

    companion object {
        private const val TAG = "AmbientSoundEngine"

        /** Gain multiplier while audiobook playback is active (always sits softly underneath voice, including breath pauses). */
        const val DUCK_SCALE_SPEAKING = 0.22f

        /** Gain multiplier while previewing ambient alone in Settings (kept gentle to match playback balance). */
        const val DUCK_SCALE_PAUSED = 0.28f

        /** Smooth ducking fade duration in milliseconds. */
        const val DUCK_FADE_DURATION_MS = 260L

        private const val MIN_USER_VOLUME = 0.0045f
        private const val MAX_USER_VOLUME = 0.45f
        private const val DEFAULT_USER_VOLUME = 0.18f
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var mediaDuckFadeJob: Job? = null

    @Volatile
    private var activeTrack: AmbientSoundTrack = AmbientSoundTrack.NONE

    @Volatile
    private var activeCustomFilePath: String? = null

    @Volatile
    private var userVolume: Float = DEFAULT_USER_VOLUME

    @Volatile
    private var isVoiceSpeaking: Boolean = false

    @Volatile
    private var currentMediaGain: Float = 0.35f

    private val mediaPlayerLock = Any()
    private var activeMediaPlayer: MediaPlayer? = null

    private fun computeTargetGain(): Float {
        val userFrac = (userVolume / MAX_USER_VOLUME).coerceIn(0.01f, 1.0f)
        return if (isVoiceSpeaking) {
            // Giữ nhạc nền luôn nhỏ êm bên dưới giọng đọc (giảm sâu hơn hẳn mức cũ, kể cả ở mức 1%–5%)
            (userFrac * DUCK_SCALE_SPEAKING).coerceIn(0.003f, 0.24f)
        } else {
            (userFrac * DUCK_SCALE_PAUSED).coerceIn(0.005f, 0.30f)
        }
    }

    /**
     * Smoothly fades background music over [DUCK_FADE_DURATION_MS] (260 ms):
     * - [speaking] = true  -> ducks smoothly behind voice
     * - [speaking] = false -> gently rises when paused / previewing
     */
    fun setVoiceDucking(speaking: Boolean) {
        val changed = (isVoiceSpeaking != speaking)
        isVoiceSpeaking = speaking
        if (changed) {
            triggerMediaPlayerVolumeFade(computeTargetGain(), DUCK_FADE_DURATION_MS)
        }
    }

    fun startCustomFile(
        filePath: String,
        volume: Float = DEFAULT_USER_VOLUME,
        voiceSpeaking: Boolean = isVoiceSpeaking
    ) {
        userVolume = volume.coerceIn(MIN_USER_VOLUME, MAX_USER_VOLUME)
        isVoiceSpeaking = voiceSpeaking
        val targetGain = computeTargetGain()
        val file = File(filePath)
        if (!file.exists() || !file.isFile) {
            stop()
            return
        }
        synchronized(mediaPlayerLock) {
            val currentPlayer = activeMediaPlayer
            if (activeCustomFilePath == filePath && currentPlayer != null) {
                runCatching {
                    if (!currentPlayer.isPlaying) currentPlayer.start()
                }
                triggerMediaPlayerVolumeFade(targetGain, DUCK_FADE_DURATION_MS)
                return
            }
        }
        stop()
        activeCustomFilePath = filePath
        synchronized(mediaPlayerLock) {
            runCatching {
                val initialGain = (targetGain * 0.65f).coerceIn(0.001f, targetGain)
                val player = MediaPlayer().apply {
                    setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_MEDIA)
                            // Dùng CONTENT_TYPE_SPEECH để hệ thống Android KHÔNG tự động duck/unduck
                            // (nhảy âm lượng lên cao) mỗi khi giọng đọc TTS nghỉ lấy hơi giữa các câu.
                            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                            .build()
                    )
                    setOnErrorListener { _, what, extra ->
                        Log.e(TAG, "Custom ambient MediaPlayer error: what=$what extra=$extra")
                        false
                    }
                    setDataSource(filePath)
                    isLooping = true
                    prepare()
                    setVolume(initialGain, initialGain)
                }
                player.start()
                activeMediaPlayer = player
                currentMediaGain = initialGain
                triggerMediaPlayerVolumeFade(targetGain, DUCK_FADE_DURATION_MS)
            }.onFailure { err ->
                Log.e(TAG, "Failed to start custom ambient file: $filePath", err)
                activeCustomFilePath = null
                stopMediaPlayerLocked()
            }
        }
    }

    fun start(
        context: Context,
        track: AmbientSoundTrack,
        volume: Float = DEFAULT_USER_VOLUME,
        voiceSpeaking: Boolean = isVoiceSpeaking
    ) {
        userVolume = volume.coerceIn(MIN_USER_VOLUME, MAX_USER_VOLUME)
        isVoiceSpeaking = voiceSpeaking
        val resId = track.rawResId
        if (track == AmbientSoundTrack.NONE || resId == null) {
            stop()
            return
        }
        val targetGain = computeTargetGain()
        synchronized(mediaPlayerLock) {
            val currentPlayer = activeMediaPlayer
            if (activeTrack == track && activeCustomFilePath == null && currentPlayer != null) {
                runCatching {
                    if (!currentPlayer.isPlaying) currentPlayer.start()
                }
                triggerMediaPlayerVolumeFade(targetGain, DUCK_FADE_DURATION_MS)
                return
            }
        }
        stop()
        activeTrack = track
        synchronized(mediaPlayerLock) {
            runCatching {
                val appCtx = context.applicationContext
                val initialGain = (targetGain * 0.65f).coerceIn(0.001f, targetGain)
                val player = createRawMediaPlayer(appCtx, resId, track.storageKey).apply {
                    isLooping = true
                    setVolume(initialGain, initialGain)
                }
                player.start()
                activeMediaPlayer = player
                currentMediaGain = initialGain
                triggerMediaPlayerVolumeFade(targetGain, DUCK_FADE_DURATION_MS)
            }.onFailure { err ->
                Log.e(TAG, "Failed to start built-in ambient track: ${track.storageKey}", err)
                activeTrack = AmbientSoundTrack.NONE
                stopMediaPlayerLocked()
            }
        }
    }

    private fun createRawMediaPlayer(appCtx: Context, @RawRes resId: Int, key: String): MediaPlayer {
        val attrs = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_MEDIA)
            // Tránh Android PlaybackActivityMonitor tự động hạ rồi bật to nhạc nền mỗi khi TTS nghỉ lấy hơi
            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
            .build()

        val afd = runCatching { appCtx.resources.openRawResourceFd(resId) }.getOrNull()
        if (afd != null) {
            return try {
                MediaPlayer().apply {
                    setAudioAttributes(attrs)
                    setOnErrorListener { _, what, extra ->
                        Log.e(TAG, "Ambient MediaPlayer error ($key): what=$what extra=$extra")
                        false
                    }
                    setDataSource(afd.fileDescriptor, afd.startOffset, afd.length)
                    prepare()
                }
            } finally {
                runCatching { afd.close() }
            }
        }

        // Fallback if resource is compressed or FD unavailable
        return MediaPlayer.create(appCtx, resId)?.apply {
            setAudioAttributes(attrs)
            setOnErrorListener { _, what, extra ->
                Log.e(TAG, "Ambient fallback MediaPlayer error ($key): what=$what extra=$extra")
                false
            }
        } ?: throw IllegalStateException("Unable to create MediaPlayer for raw ambient resource $key")
    }

    fun updateVolume(volume: Float) {
        userVolume = volume.coerceIn(MIN_USER_VOLUME, MAX_USER_VOLUME)
        triggerMediaPlayerVolumeFade(computeTargetGain(), 180L)
    }

    fun stop() {
        activeTrack = AmbientSoundTrack.NONE
        activeCustomFilePath = null
        mediaDuckFadeJob?.cancel()
        mediaDuckFadeJob = null
        synchronized(mediaPlayerLock) {
            stopMediaPlayerLocked()
        }
    }

    private fun triggerMediaPlayerVolumeFade(targetGain: Float, durationMs: Long) {
        val hasPlayer = synchronized(mediaPlayerLock) { activeMediaPlayer != null }
        if (!hasPlayer) return

        mediaDuckFadeJob?.cancel()
        val startGain = currentMediaGain
        if (abs(targetGain - startGain) < 0.002f) {
            synchronized(mediaPlayerLock) {
                runCatching { activeMediaPlayer?.setVolume(targetGain, targetGain) }
            }
            currentMediaGain = targetGain
            return
        }

        mediaDuckFadeJob = scope.launch {
            val steps = (durationMs / 15L).toInt().coerceAtLeast(1)
            val stepDelay = (durationMs / steps).coerceAtLeast(10L)
            for (step in 1..steps) {
                if (!isActive) break
                val progress = step.toDouble() / steps.toDouble()
                val eased = (0.5 - 0.5 * cos(PI * progress)).toFloat()
                val nextGain = (startGain + (targetGain - startGain) * eased).coerceIn(0f, 1f)
                currentMediaGain = nextGain
                val alive = synchronized(mediaPlayerLock) {
                    val p = activeMediaPlayer
                    if (p != null) {
                        runCatching { p.setVolume(nextGain, nextGain) }
                        true
                    } else {
                        false
                    }
                }
                if (!alive) break
                delay(stepDelay)
            }
        }
    }

    private fun stopMediaPlayerLocked() {
        val player = activeMediaPlayer
        activeMediaPlayer = null
        if (player != null) {
            runCatching {
                if (player.isPlaying) player.stop()
            }
            runCatching { player.release() }
        }
    }
}
