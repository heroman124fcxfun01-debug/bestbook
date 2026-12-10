package com.example.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.audiofx.DynamicsProcessing
import android.media.audiofx.Equalizer
import android.os.Build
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
 * Every track is voiced warm and recessed behind narration via vocal-scoop EQ
 * and smooth 300ms voice-aware Audio Ducking.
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
 * 1. Plays bundled gentle MP3 tracks from `res/raw/` or user-imported local audio files via [MediaPlayer]
 *    with seamless looping.
 * 2. Attaches Android [DynamicsProcessing] (API 28+) with [Equalizer] fallback to the player's
 *    audio session:
 *    - Cuts mid-range vocal presence (1 kHz – 3 kHz by -7.5 dB to -8 dB)
 *    - Attenuates high frequencies (4 kHz+) for a warm, tucked-behind tonal space
 * 3. Smooth Audio Ducking (300 ms cosine fade):
 *    - Voice speaking -> smoothly fades music down behind narration
 *    - Voice paused   -> smoothly fades music up gently
 */
class AmbientSoundEngine {

    companion object {
        /** Target background music level while narration voice is speaking (10%). */
        const val DUCK_VOLUME_SPEAKING = 0.10f

        /** Target background music level while narration is paused / idle (25%). */
        const val DUCK_VOLUME_PAUSED = 0.25f

        /** Smooth ducking fade duration in milliseconds. */
        const val DUCK_FADE_DURATION_MS = 300L

        private const val MIN_USER_VOLUME = 0.0225f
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
    private var currentMediaGain: Float = DUCK_VOLUME_PAUSED

    private val mediaPlayerLock = Any()
    private var activeMediaPlayer: MediaPlayer? = null

    private val fxLock = Any()
    private var dynamicsProcessing: DynamicsProcessing? = null
    private var equalizer: Equalizer? = null

    private fun computeTargetGain(): Float {
        val baseDuck = if (isVoiceSpeaking) DUCK_VOLUME_SPEAKING else DUCK_VOLUME_PAUSED
        val sliderScale = (userVolume / DEFAULT_USER_VOLUME).coerceIn(0.15f, 2.2f)
        return (baseDuck * sliderScale).coerceIn(0.015f, 0.45f)
    }

    /**
     * Smoothly fades background music over [DUCK_FADE_DURATION_MS] (300 ms):
     * - [speaking] = true  -> ducks smoothly behind voice
     * - [speaking] = false -> gently rises when paused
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
                val player = MediaPlayer().apply {
                    setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_MEDIA)
                            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                            .build()
                    )
                    setDataSource(filePath)
                    isLooping = true
                    prepare()
                    setVolume(0f, 0f)
                }
                attachVocalRecessionEffects(player.audioSessionId)
                player.start()
                activeMediaPlayer = player
                currentMediaGain = 0f
                triggerMediaPlayerVolumeFade(targetGain, DUCK_FADE_DURATION_MS)
            }.onFailure {
                activeCustomFilePath = null
                stopMediaPlayerLocked()
                releaseAudioEffects()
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
                val afd = appCtx.resources.openRawResourceFd(resId)
                    ?: throw IllegalStateException("Missing raw ambient resource for ${track.storageKey}")
                val player = try {
                    MediaPlayer().apply {
                        setAudioAttributes(
                            AudioAttributes.Builder()
                                .setUsage(AudioAttributes.USAGE_MEDIA)
                                .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                                .build()
                        )
                        setDataSource(afd.fileDescriptor, afd.startOffset, afd.length)
                        isLooping = true
                        prepare()
                        setVolume(0f, 0f)
                    }
                } finally {
                    runCatching { afd.close() }
                }
                attachVocalRecessionEffects(player.audioSessionId)
                player.start()
                activeMediaPlayer = player
                currentMediaGain = 0f
                triggerMediaPlayerVolumeFade(targetGain, DUCK_FADE_DURATION_MS)
            }.onFailure {
                activeTrack = AmbientSoundTrack.NONE
                stopMediaPlayerLocked()
                releaseAudioEffects()
            }
        }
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
        releaseAudioEffects()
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

    /**
     * Attaches a vocal-recession filter to the background music [audioSessionId]:
     * - Prefers [DynamicsProcessing] on API 28+ (6-band PreEq + soft limiter)
     * - Falls back cleanly to [Equalizer] on older APIs or restricted OEM builds
     */
    private fun attachVocalRecessionEffects(audioSessionId: Int) {
        if (audioSessionId == AudioManager.ERROR || audioSessionId == 0) return
        synchronized(fxLock) {
            releaseAudioEffectsLocked()
            var attachedDynamics = false
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                runCatching {
                    val preEq = DynamicsProcessing.Eq(true, true, 6).apply {
                        setBand(0, DynamicsProcessing.EqBand(true, 220f, 0.5f))
                        setBand(1, DynamicsProcessing.EqBand(true, 850f, -1.5f))
                        setBand(2, DynamicsProcessing.EqBand(true, 1800f, -8.0f))
                        setBand(3, DynamicsProcessing.EqBand(true, 3200f, -7.5f))
                        setBand(4, DynamicsProcessing.EqBand(true, 5500f, -6.5f))
                        setBand(5, DynamicsProcessing.EqBand(true, 16000f, -8.5f))
                    }
                    val limiter = DynamicsProcessing.Limiter(
                        true,
                        true,
                        0,
                        5.0f,
                        80.0f,
                        3.0f,
                        -2.0f,
                        0.0f
                    )
                    val config = DynamicsProcessing.Config.Builder(
                        DynamicsProcessing.VARIANT_FAVOR_FREQUENCY_RESOLUTION,
                        2,
                        true,
                        6,
                        false,
                        0,
                        false,
                        0,
                        true
                    )
                        .setPreEqAllChannelsTo(preEq)
                        .setLimiterAllChannelsTo(limiter)
                        .build()

                    val dp = DynamicsProcessing(0, audioSessionId, config)
                    dp.enabled = true
                    dynamicsProcessing = dp
                    attachedDynamics = true
                }
            }

            if (!attachedDynamics) {
                runCatching {
                    val eq = Equalizer(0, audioSessionId)
                    val range = eq.bandLevelRange
                    val minMb = range.getOrElse(0) { (-1500).toShort() }.toInt()
                    val maxMb = range.getOrElse(1) { (1500).toShort() }.toInt()
                    val numBands = eq.numberOfBands.toInt()
                    for (bandIdx in 0 until numBands) {
                        val band = bandIdx.toShort()
                        val centerHz = eq.getCenterFreq(band) / 1000
                        val targetMb = when {
                            centerHz < 300 -> 100
                            centerHz < 900 -> -150
                            centerHz <= 3200 -> -750
                            centerHz <= 5500 -> -600
                            else -> -800
                        }.coerceIn(minMb, maxMb)
                        eq.setBandLevel(band, targetMb.toShort())
                    }
                    eq.enabled = true
                    equalizer = eq
                }
            }
        }
    }

    private fun releaseAudioEffects() {
        synchronized(fxLock) {
            releaseAudioEffectsLocked()
        }
    }

    private fun releaseAudioEffectsLocked() {
        dynamicsProcessing?.let { dp ->
            runCatching { dp.enabled = false }
            runCatching { dp.release() }
        }
        dynamicsProcessing = null

        equalizer?.let { eq ->
            runCatching { eq.enabled = false }
            runCatching { eq.release() }
        }
        equalizer = null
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
