package com.example.audio

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.media.MediaPlayer
import android.media.audiofx.DynamicsProcessing
import android.media.audiofx.Equalizer
import android.os.Build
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
import kotlin.math.exp
import kotlin.math.sin
import kotlin.math.tanh
import kotlin.random.Random

/**
 * 100% Offline background music tracks synthesized in real time on-device,
 * plus support for custom user-imported looping audio files.
 * Every track is voiced warm and recessed behind narration via vocal-scoop EQ
 * and smooth 300ms voice-aware Audio Ducking.
 */
enum class AmbientSoundTrack(
    val storageKey: String,
    val label: String,
    val subtitle: String
) {
    NONE(
        storageKey = "none",
        label = "Tắt",
        subtitle = "Chỉ phát giọng đọc"
    ),
    ANCIENT_CLASSICAL(
        storageKey = "ancient_classical",
        label = "Cổ trang",
        subtitle = "Giai điệu cổ phong đàn tranh & tiêu sáo trầm"
    ),
    EMOTIONAL(
        storageKey = "emotional",
        label = "Cảm xúc",
        subtitle = "Piano trầm ấm và hòa âm dây sâu lắng"
    ),
    LOFI_CHILL(
        storageKey = "lofi_chill",
        label = "Nhạc lofi chill",
        subtitle = "Hợp âm ấm áp, nhịp êm dịu thư giãn"
    ),
    AFTERNOON_TEA(
        storageKey = "afternoon_tea",
        label = "Nhạc trà chiều",
        subtitle = "Giai điệu acoustic nhẹ nhàng, thư thái"
    ),
    MORNING_BELL(
        storageKey = "morning_bell",
        label = "Nhạc chuông sớm",
        subtitle = "Tiếng chuông ban mai thanh tịnh, an yên"
    ),
    HEROIC_EPIC(
        storageKey = "heroic_epic",
        label = "Nhạc hào hùng",
        subtitle = "Hòa âm khí thế trang nghiêm, lùi ấm dưới giọng"
    );

    companion object {
        fun fromKey(key: String?): AmbientSoundTrack {
            return entries.firstOrNull { it.storageKey == key } ?: NONE
        }
    }
}

/**
 * Upgraded Background Music Player designed to sit smoothly underneath TTS / Audio narration:
 * 1. Attaches Android [DynamicsProcessing] (API 28+) with [Equalizer] fallback to the player's
 *    [AudioTrack.getAudioSessionId] / [MediaPlayer.getAudioSessionId]:
 *    - Cuts mid-range vocal presence (1 kHz – 3 kHz by -6 dB to -9 dB)
 *    - Attenuates high frequencies (4 kHz+) for a warm, tucked-behind tonal space
 * 2. Smooth Audio Ducking (300 ms cosine fade):
 *    - Voice speaking -> smoothly fades music down to 10% ([DUCK_VOLUME_SPEAKING])
 *    - Voice paused   -> smoothly fades music up to 25% ([DUCK_VOLUME_PAUSED])
 */
class AmbientSoundEngine {

    companion object {
        /** Target background music level while narration voice is speaking (10%). */
        const val DUCK_VOLUME_SPEAKING = 0.10f

        /** Target background music level while narration is paused / idle (25%). */
        const val DUCK_VOLUME_PAUSED = 0.25f

        /** Smooth ducking fade duration in milliseconds. */
        const val DUCK_FADE_DURATION_MS = 300L

        private const val DEFAULT_USER_VOLUME = 0.20f
        private const val SAMPLE_RATE = 22050
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var playJob: Job? = null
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
    private var customMediaPlayer: MediaPlayer? = null

    private val fxLock = Any()
    private var dynamicsProcessing: DynamicsProcessing? = null
    private var equalizer: Equalizer? = null

    private fun computeTargetGain(): Float {
        val baseDuck = if (isVoiceSpeaking) DUCK_VOLUME_SPEAKING else DUCK_VOLUME_PAUSED
        val sliderScale = (userVolume / DEFAULT_USER_VOLUME).coerceIn(0.35f, 1.75f)
        return (baseDuck * sliderScale).coerceIn(0.03f, 0.45f)
    }

    /**
     * Smoothly fades background music over [DUCK_FADE_DURATION_MS] (300 ms):
     * - [speaking] = true  -> ducks down to ~10%
     * - [speaking] = false -> gently rises to ~25%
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
        userVolume = volume.coerceIn(0.05f, 0.45f)
        isVoiceSpeaking = voiceSpeaking
        val targetGain = computeTargetGain()
        val file = File(filePath)
        if (!file.exists() || !file.isFile) {
            stop()
            return
        }
        synchronized(mediaPlayerLock) {
            val currentPlayer = customMediaPlayer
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
                customMediaPlayer = player
                currentMediaGain = 0f
                triggerMediaPlayerVolumeFade(targetGain, DUCK_FADE_DURATION_MS)
            }.onFailure {
                activeCustomFilePath = null
                stopCustomMediaPlayerLocked()
                releaseAudioEffects()
            }
        }
    }

    fun start(
        track: AmbientSoundTrack,
        volume: Float = DEFAULT_USER_VOLUME,
        voiceSpeaking: Boolean = isVoiceSpeaking
    ) {
        userVolume = volume.coerceIn(0.05f, 0.45f)
        isVoiceSpeaking = voiceSpeaking
        if (track == AmbientSoundTrack.NONE) {
            stop()
            return
        }
        if (activeTrack == track && activeCustomFilePath == null && playJob?.isActive == true) {
            return
        }
        stop()
        activeTrack = track

        playJob = scope.launch {
            val minBuf = AudioTrack.getMinBufferSize(
                SAMPLE_RATE,
                AudioFormat.CHANNEL_OUT_MONO,
                AudioFormat.ENCODING_PCM_16BIT
            ).coerceAtLeast(4096)
            val bufferSamples = (minBuf / 2).coerceAtLeast(2048)

            val audioTrack = runCatching {
                AudioTrack.Builder()
                    .setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_MEDIA)
                            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                            .build()
                    )
                    .setAudioFormat(
                        AudioFormat.Builder()
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .setSampleRate(SAMPLE_RATE)
                            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                            .build()
                    )
                    .setBufferSizeInBytes(bufferSamples * 2)
                    .setTransferMode(AudioTrack.MODE_STREAM)
                    .build()
            }.getOrNull() ?: return@launch

            attachVocalRecessionEffects(audioTrack.audioSessionId)

            val pcmBuffer = ShortArray(bufferSamples)
            val rng = Random(System.nanoTime())
            val state = SynthFilterState()

            var sampleCounter = 0L
            // Smooth 300ms cosine volume ramp (used for initial fade-in AND Audio Ducking)
            val duckRampSamples = ((SAMPLE_RATE * DUCK_FADE_DURATION_MS) / 1000L).toInt().coerceAtLeast(1)
            var currentGain = 0.0
            var rampStartGain = 0.0
            var rampTargetGain = computeTargetGain().toDouble()
            var rampSamplePos = 0

            try {
                audioTrack.play()
                while (isActive && activeTrack == track) {
                    val desiredGain = computeTargetGain().toDouble()
                    if (abs(desiredGain - rampTargetGain) > 0.0005) {
                        rampStartGain = currentGain
                        rampTargetGain = desiredGain
                        rampSamplePos = 0
                    }

                    for (i in 0 until bufferSamples) {
                        val t = sampleCounter.toDouble() / SAMPLE_RATE

                        if (rampSamplePos < duckRampSamples) {
                            val progress = rampSamplePos.toDouble() / duckRampSamples.toDouble()
                            // Smooth cosine ease-in-out curve for click-free 300ms ducking
                            val eased = 0.5 - 0.5 * cos(PI * progress)
                            currentGain = rampStartGain + (rampTargetGain - rampStartGain) * eased
                            rampSamplePos++
                        } else {
                            currentGain = rampTargetGain
                        }

                        val raw = synthesizeSample(track, t, rng, state)
                        // Gentle warm low-pass softening (~3.2 kHz roll-off) + soft saturation
                        state.warmOut = state.warmOut * 0.58 + raw * 0.42
                        val warmSample = tanh(state.warmOut * 1.15)

                        val scaled = (warmSample * currentGain * Short.MAX_VALUE)
                            .toInt()
                            .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
                        pcmBuffer[i] = scaled.toShort()
                        sampleCounter++
                    }

                    val written = runCatching {
                        audioTrack.write(pcmBuffer, 0, bufferSamples)
                    }.getOrDefault(-1)
                    if (written < 0) break
                }
            } finally {
                releaseAudioEffects()
                runCatching {
                    audioTrack.pause()
                    audioTrack.flush()
                    audioTrack.stop()
                    audioTrack.release()
                }
            }
        }
    }

    fun updateVolume(volume: Float) {
        userVolume = volume.coerceIn(0.05f, 0.45f)
        triggerMediaPlayerVolumeFade(computeTargetGain(), 180L)
    }

    fun stop() {
        activeTrack = AmbientSoundTrack.NONE
        activeCustomFilePath = null
        mediaDuckFadeJob?.cancel()
        mediaDuckFadeJob = null
        playJob?.cancel()
        playJob = null
        synchronized(mediaPlayerLock) {
            stopCustomMediaPlayerLocked()
        }
        releaseAudioEffects()
    }

    private fun triggerMediaPlayerVolumeFade(targetGain: Float, durationMs: Long) {
        val hasPlayer = synchronized(mediaPlayerLock) { customMediaPlayer != null }
        if (!hasPlayer) return

        mediaDuckFadeJob?.cancel()
        val startGain = currentMediaGain
        if (abs(targetGain - startGain) < 0.002f) {
            synchronized(mediaPlayerLock) {
                runCatching { customMediaPlayer?.setVolume(targetGain, targetGain) }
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
                    val p = customMediaPlayer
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
     *
     * Frequency contour:
     * - Low warmth (< 300 Hz): slight +0.5 dB to +1.0 dB body
     * - Mid vocal band (1 kHz – 3 kHz): -7.5 dB to -8.0 dB scoop (carves space for TTS voice)
     * - High frequencies (4 kHz+): -6.0 dB to -8.5 dB roll-off (recesses music behind narration)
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
                            centerHz < 300 -> 100       // +1.0 dB warm low foundation
                            centerHz < 900 -> -150      // -1.5 dB smooth transition
                            centerHz <= 3200 -> -750    // -7.5 dB vocal presence scoop (1kHz–3kHz)
                            centerHz <= 5500 -> -600    // -6.0 dB lower highs (4kHz+)
                            else -> -800                // -8.0 dB upper high roll-off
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

    private fun stopCustomMediaPlayerLocked() {
        val player = customMediaPlayer
        customMediaPlayer = null
        if (player != null) {
            runCatching {
                if (player.isPlaying) player.stop()
            }
            runCatching { player.release() }
        }
    }

    private class SynthFilterState {
        var lp1: Double = 0.0
        var lp2: Double = 0.0
        var warmOut: Double = 0.0
    }

    // =========================================================================
    // 6 Built-in Offline Ambient Music Genres (Warm, Musical, Non-fatiguing)
    // =========================================================================

    private fun synthesizeSample(
        track: AmbientSoundTrack,
        t: Double,
        rng: Random,
        state: SynthFilterState
    ): Double {
        return when (track) {
            AmbientSoundTrack.NONE -> 0.0
            AmbientSoundTrack.ANCIENT_CLASSICAL -> synthAncientClassical(t)
            AmbientSoundTrack.EMOTIONAL -> synthEmotional(t)
            AmbientSoundTrack.LOFI_CHILL -> synthLofiChill(t, rng, state)
            AmbientSoundTrack.AFTERNOON_TEA -> synthAfternoonTea(t)
            AmbientSoundTrack.MORNING_BELL -> synthMorningBell(t, rng, state)
            AmbientSoundTrack.HEROIC_EPIC -> synthHeroicEpic(t)
        }
    }

    /**
     * 1. Cổ trang: D pentatonic plucked guzheng / đàn tranh + warm low xiao bamboo flute + gentle drone.
     */
    private fun synthAncientClassical(t: Double): Double {
        // D major pentatonic: D, E, F#, A, B (warm lower-mid register)
        val guzhengPhrase = doubleArrayOf(
            293.66, 369.99, 440.00, 587.33,
            493.88, 440.00, 369.99, 329.63,
            293.66, 329.63, 440.00, 369.99,
            329.63, 293.66, 246.94, 293.66
        )
        val flutePhrase = doubleArrayOf(293.66, 369.99, 440.00, 329.63, 293.66, 246.94)

        // Warm silk drone (D3 + A3)
        val droneSwell = 0.72 + 0.28 * sin(2.0 * PI * 0.08 * t)
        val drone = (sin(2.0 * PI * 146.83 * t) * 0.28 +
            sin(2.0 * PI * 220.00 * t) * 0.16) * droneSwell

        // Plucked đàn tranh notes every 0.90s
        val noteLen = 0.90
        val noteIdx = ((t / noteLen).toInt()) % guzhengPhrase.size
        val noteT = t % noteLen
        val pluckEnv = if (noteT < 0.018) noteT / 0.018 else exp(-noteT * 2.65)
        val fPluck = guzhengPhrase[noteIdx]
        val guzheng = (sin(2.0 * PI * fPluck * t) +
            0.32 * sin(2.0 * PI * fPluck * 2.0 * t) * exp(-noteT * 4.2) +
            0.10 * sin(2.0 * PI * fPluck * 3.0 * t) * exp(-noteT * 6.0)) * pluckEnv * 0.38

        // Expressive low bamboo flute (Tiêu) every 3.6s with subtle vibrato
        val fluteLen = 3.60
        val fluteIdx = ((t / fluteLen).toInt()) % flutePhrase.size
        val flutePhase = (t % fluteLen) / fluteLen
        val fluteEnv = sin(PI * flutePhase).let { it * it }
        val fFlute = flutePhrase[fluteIdx] * (1.0 + 0.0035 * sin(2.0 * PI * 4.4 * t))
        val flute = (sin(2.0 * PI * fFlute * t) * 0.85 +
            sin(2.0 * PI * fFlute * 2.0 * t) * 0.12) * fluteEnv * 0.24

        return (drone + guzheng + flute) * 0.92
    }

    /**
     * 2. Cảm xúc: Slow heartfelt felt-piano arpeggios over warm cello strings (Am9 -> Fmaj7 -> Cmaj9 -> G6).
     */
    private fun synthEmotional(t: Double): Double {
        val chords = arrayOf(
            doubleArrayOf(110.00, 164.81, 261.63, 329.63), // Am
            doubleArrayOf(87.31, 174.61, 261.63, 329.63),  // Fmaj7
            doubleArrayOf(130.81, 196.00, 293.66, 329.63), // Cmaj9
            doubleArrayOf(98.00, 196.00, 246.94, 329.63)   // G6
        )
        val melody = doubleArrayOf(
            329.63, 392.00, 440.00, 392.00,
            329.63, 293.66, 261.63, 293.66,
            329.63, 440.00, 493.88, 440.00,
            392.00, 329.63, 293.66, 246.94
        )

        val chordDur = 6.0
        val chordIdx = ((t / chordDur).toInt()) % chords.size
        val chordPhase = (t % chordDur) / chordDur
        val chordEnv = 0.45 + 0.55 * sin(PI * chordPhase)
        val chord = chords[chordIdx]

        var strings = 0.0
        for (i in chord.indices) {
            val f = chord[i]
            val detune = 1.0 + 0.0014 * sin(2.0 * PI * (0.19 + i * 0.06) * t)
            val weight = if (i == 0) 0.30 else 0.20 - i * 0.025
            strings += sin(2.0 * PI * f * detune * t) * weight
        }

        // Soft felt-piano notes every 1.5s
        val noteLen = 1.50
        val noteIdx = ((t / noteLen).toInt()) % melody.size
        val noteT = t % noteLen
        val pianoEnv = if (noteT < 0.03) noteT / 0.03 else exp(-noteT * 1.45)
        val fNote = melody[noteIdx]
        val piano = (sin(2.0 * PI * fNote * t) +
            0.22 * sin(2.0 * PI * fNote * 2.0 * t) * exp(-noteT * 2.8)) * pianoEnv * 0.34

        return (strings * chordEnv + piano) * 0.90
    }

    /**
     * 3. Nhạc lofi chill: Mellow Rhodes 7th chords + soft muted heartbeat beat + warm vinyl dust.
     */
    private fun synthLofiChill(t: Double, rng: Random, state: SynthFilterState): Double {
        val chords = arrayOf(
            doubleArrayOf(174.61, 220.00, 261.63, 329.63), // Fmaj7
            doubleArrayOf(164.81, 196.00, 246.94, 293.66), // Em7
            doubleArrayOf(146.83, 174.61, 220.00, 261.63), // Dm7
            doubleArrayOf(130.81, 196.00, 246.94, 329.63)  // Cmaj7
        )

        val chordDur = 4.8
        val chordIdx = ((t / chordDur).toInt()) % chords.size
        val chordT = t % chordDur
        val chordEnv = if (chordT < 0.08) {
            chordT / 0.08
        } else {
            (0.45 + 0.55 * exp(-chordT * 0.38)) * sin(PI * (chordT / chordDur)).coerceAtLeast(0.18)
        }

        // Subtle warm tape pitch wobble (lo-fi vibrato)
        val tapeWobble = 1.0 + 0.0018 * sin(2.0 * PI * 0.45 * t)
        val chord = chords[chordIdx]
        var rhodes = 0.0
        for (i in chord.indices) {
            val f = chord[i] * tapeWobble
            rhodes += (sin(2.0 * PI * f * t) + 0.14 * sin(2.0 * PI * f * 2.0 * t)) * 0.22
        }

        // Ultra-soft muffled lo-fi pulse (75 BPM -> 0.80s beat)
        val beatT = t % 0.80
        val beatCount = (t / 0.80).toInt() % 4
        val kick = if (beatCount == 0 || beatCount == 2) {
            val kickEnv = exp(-beatT * 14.0)
            val kickFreq = 46.0 + 48.0 * exp(-beatT * 26.0)
            sin(2.0 * PI * kickFreq * beatT) * kickEnv * 0.24
        } else {
            0.0
        }

        // Heavily low-passed warm vinyl floor (no high-frequency hiss)
        val white = rng.nextDouble(-1.0, 1.0)
        state.lp1 = state.lp1 * 0.96 + white * 0.04
        val warmDust = state.lp1 * 0.09

        return (rhodes * chordEnv + kick + warmDust) * 0.95
    }

    /**
     * 4. Nhạc trà chiều: Gentle acoustic nylon-string guitar arpeggio + airy café pad.
     */
    private fun synthAfternoonTea(t: Double): Double {
        val arpeggios = arrayOf(
            doubleArrayOf(130.81, 196.00, 261.63, 329.63, 293.66, 261.63, 196.00, 329.63), // Cmaj9
            doubleArrayOf(110.00, 164.81, 220.00, 261.63, 329.63, 261.63, 220.00, 164.81), // Am7
            doubleArrayOf(146.83, 220.00, 261.63, 329.63, 349.23, 329.63, 261.63, 220.00), // Dm9
            doubleArrayOf(98.00, 196.00, 246.94, 293.66, 329.63, 293.66, 246.94, 196.00)   // G6
        )

        val barDur = 5.2
        val barIdx = ((t / barDur).toInt()) % arpeggios.size
        val arp = arpeggios[barIdx]
        val stepDur = barDur / arp.size
        val stepIdx = ((t / stepDur).toInt()) % arp.size
        val stepT = t % stepDur

        val pluckEnv = if (stepT < 0.015) stepT / 0.015 else exp(-stepT * 2.9)
        val fGuitar = arp[stepIdx]
        val guitar = (sin(2.0 * PI * fGuitar * t) +
            0.28 * sin(2.0 * PI * fGuitar * 2.0 * t) * exp(-stepT * 4.5) +
            0.08 * sin(2.0 * PI * fGuitar * 3.0 * t) * exp(-stepT * 7.0)) * pluckEnv * 0.42

        // Soft warm chord pad underneath
        val barPhase = (t % barDur) / barDur
        val padEnv = 0.50 + 0.50 * sin(PI * barPhase)
        val pad = (sin(2.0 * PI * arp[0] * t) * 0.24 +
            sin(2.0 * PI * arp[1] * t) * 0.16 +
            sin(2.0 * PI * arp[3] * t) * 0.12) * padEnv

        return (guitar + pad) * 0.92
    }

    /**
     * 5. Nhạc chuông sớm: Serene dawn bronze temple bells / singing bowls + peaceful morning breeze.
     */
    private fun synthMorningBell(t: Double, rng: Random, state: SynthFilterState): Double {
        val bellNotes = doubleArrayOf(261.63, 293.66, 329.63, 392.00, 329.63, 261.63)

        // Peaceful resonant bell strike every 5.4s
        val bellCycle = 5.4
        val bellIdx = ((t / bellCycle).toInt()) % bellNotes.size
        val bellT = t % bellCycle
        val bellAttack = if (bellT < 0.045) bellT / 0.045 else 1.0
        val fBell = bellNotes[bellIdx]
        val bell = (sin(2.0 * PI * fBell * t) * exp(-bellT * 0.52) * 0.62 +
            sin(2.0 * PI * fBell * 2.0 * t) * exp(-bellT * 1.15) * 0.24 +
            sin(2.0 * PI * fBell * 2.756 * t) * exp(-bellT * 2.10) * 0.08) * bellAttack * 0.52

        // Warm serene sunrise pad (C3 + G3)
        val breathe = 0.65 + 0.35 * sin(2.0 * PI * 0.065 * t)
        val dawnPad = (sin(2.0 * PI * 130.81 * t) * 0.24 +
            sin(2.0 * PI * 196.00 * t) * 0.15) * breathe

        // Soft warm morning breeze (deeply low-passed)
        val white = rng.nextDouble(-1.0, 1.0)
        state.lp1 = state.lp1 * 0.955 + white * 0.045
        state.lp2 = state.lp2 * 0.975 + state.lp1 * 0.025
        val breezeSwell = 0.60 + 0.40 * sin(2.0 * PI * 0.11 * t)
        val breeze = state.lp2 * 0.85 * breezeSwell

        return (bell + dawnPad + breeze) * 0.92
    }

    /**
     * 6. Nhạc hào hùng: Deep noble D-minor orchestral brass & cello fifths + muffled solemn timpani.
     */
    private fun synthHeroicEpic(t: Double): Double {
        // Dm -> Bb -> C -> Dm (noble heroic cadence)
        val bassRoots = doubleArrayOf(73.42, 58.27, 65.41, 73.42)
        val hornChords = arrayOf(
            doubleArrayOf(146.83, 220.00, 293.66, 349.23), // Dm
            doubleArrayOf(116.54, 174.61, 233.08, 293.66), // Bb
            doubleArrayOf(130.81, 196.00, 261.63, 329.63), // C
            doubleArrayOf(146.83, 220.00, 293.66, 329.63)  // Dsus2/Dm
        )

        val chordDur = 5.6
        val chordIdx = ((t / chordDur).toInt()) % hornChords.size
        val chordPhase = (t % chordDur) / chordDur
        val swell = 0.55 + 0.45 * sin(PI * chordPhase)

        // Deep contrabass + cello foundation
        val fBass = bassRoots[chordIdx]
        val bass = (sin(2.0 * PI * fBass * t) * 0.34 +
            sin(2.0 * PI * fBass * 2.0 * t) * 0.18) * swell

        // Warm French-horn brass ensemble (rich low harmonics, soft highs)
        val chord = hornChords[chordIdx]
        var horns = 0.0
        for (i in chord.indices) {
            val f = chord[i]
            val detune = 1.0 + 0.0015 * sin(2.0 * PI * (0.22 + i * 0.05) * t)
            horns += (sin(2.0 * PI * f * detune * t) * 0.72 +
                sin(2.0 * PI * f * 2.0 * detune * t) * 0.22 +
                sin(2.0 * PI * f * 3.0 * detune * t) * 0.06) * (0.20 - i * 0.025)
        }

        // Dignified muffled orchestral timpani pulse every 1.4s
        val pulseT = t % 1.40
        val timpaniEnv = if (pulseT < 0.02) pulseT / 0.02 else exp(-pulseT * 5.2)
        val timpani = sin(2.0 * PI * (fBass * 1.0) * pulseT) * timpaniEnv * 0.26

        return (bass + horns * swell + timpani) * 0.88
    }
}
