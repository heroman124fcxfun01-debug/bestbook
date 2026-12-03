package com.example.audio.vieneu

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.content.Context
import android.util.JsonReader
import android.util.Log
import org.json.JSONObject
import java.io.File
import java.io.InputStreamReader
import java.nio.FloatBuffer
import java.nio.LongBuffer
import java.util.Random
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

// ==================== PHẦN 5: GIỌNG ĐỌC OFFLINE VIENEU-TTS (Engine ONNX, bảng âm vị G2P, trình phát & highlight) ====================

/**
 * Pure-ONNX inference engine for VieNeu-TTS v3 Nano (48M flow-matching TTS, 24 kHz mono),
 * faithful port of `OnnxV3NanoEngine` in `v3nano.py`.
 *
 * Pipeline per chunk:
 * 1. `text_encoder.onnx` (`ids` [1, L], `style` [1, 50, 256]) -> `ctx` [1, L, D]
 * 2. `duration_predictor.onnx` (`ctx`, `ctx_mask` [1, L], `spk` [1, 192]) -> `log_s` -> `T` frames @ 15.625 fps
 * 3. `vector_estimator.onnx` Euler ODE sampling loop (`steps` steps, optional CFG + sway schedule) -> latent `x` [1, 144, T]
 * 4. `codec_decoder.onnx` (`x` [1, 144, T]) -> 24 kHz waveform -> clip + edge trim & fade -> PCM 16-bit
 */
class VieNeuNanoOnnxEngine(private val appContext: Context) : AutoCloseable {

    data class Config(
        val vocab: Map<String, Int>,
        val bosId: Int,
        val eosId: Int,
        val padId: Int,
        val flowFps: Float,
        val sampleRate: Int,
        val cfgDefault: Float,
        val stepsDefault: Int,
        val emotionTags: Map<String, String>
    )

    private var ortEnv: OrtEnvironment? = null
    private var textEncoder: OrtSession? = null
    private var durationPredictor: OrtSession? = null
    private var vectorEstimator: OrtSession? = null
    private var codecDecoder: OrtSession? = null

    private var config: Config? = null
    private var nullSpk: FloatArray? = null        // [192]
    private var nullStyle: FloatArray? = null      // [50 * 256]
    private var nullCtx: FloatArray? = null        // [1 * 2 * D]
    private var nullCtxShape: LongArray? = null    // [1, 2, D]
    private var nullMask: Array<BooleanArray>? = null // [1, 2]

    @Volatile
    private var initialized: Boolean = false

    val isInitialized: Boolean
        get() = initialized

    val sampleRate: Int
        get() = config?.sampleRate ?: DEFAULT_SAMPLE_RATE

    @Synchronized
    fun ensureInitialized(): Result<Unit> {
        if (initialized) return Result.success(Unit)
        return runCatching {
            val modelDir = VieNeuNanoModelManager.getModelDir(appContext)
            if (!VieNeuNanoModelManager.areAllModelsReady(appContext)) {
                throw IllegalStateException("Chưa tải đủ 4 tệp mô hình VieNeu-TTS v3 Nano.")
            }

            val loadedConfig = loadConfigFromAssets(appContext)
            val (loadedNullSpk, loadedNullStyle) = loadConstantsFromAssets(appContext)
            VieNeuPhonemizer.ensureLoaded(appContext)
            VieNeuPhonemizer.auditAndLogSample(
                sampleText = VieNeuPhonemizer.DIAGNOSTIC_SAMPLE_TEXT,
                vocab = loadedConfig.vocab,
                emotionTags = loadedConfig.emotionTags,
                context = appContext,
                bosId = loadedConfig.bosId,
                eosId = loadedConfig.eosId
            )

            val env = OrtEnvironment.getEnvironment()
            val cores = Runtime.getRuntime().availableProcessors()
            val intraThreads = (cores / 2).coerceIn(2, 4)

            fun buildOptions(): OrtSession.SessionOptions {
                return OrtSession.SessionOptions().apply {
                    setOptimizationLevel(OrtSession.SessionOptions.OptLevel.ALL_OPT)
                    setInterOpNumThreads(1)
                    setIntraOpNumThreads(intraThreads)
                    runCatching { addConfigEntry("session.intra_op.allow_spinning", "0") }
                }
            }

            val teSession = buildOptions().use { opts ->
                env.createSession(File(modelDir, VieNeuNanoModelManager.FILE_TEXT_ENCODER).absolutePath, opts)
            }
            val dpSession = buildOptions().use { opts ->
                env.createSession(File(modelDir, VieNeuNanoModelManager.FILE_DURATION_PREDICTOR).absolutePath, opts)
            }
            val veSession = buildOptions().use { opts ->
                env.createSession(File(modelDir, VieNeuNanoModelManager.FILE_VECTOR_ESTIMATOR).absolutePath, opts)
            }
            val cdSession = buildOptions().use { opts ->
                env.createSession(File(modelDir, VieNeuNanoModelManager.FILE_CODEC_DECODER).absolutePath, opts)
            }

            // Precompute unconditional text context `_null_ctx` for CFG once (matching v3nano.py lines 124-127)
            val nullIds = longArrayOf(loadedConfig.bosId.toLong(), loadedConfig.eosId.toLong())
            val (computedNullCtx, computedNullCtxShape) = runTextEncoder(
                env = env,
                session = teSession,
                ids = nullIds,
                style = loadedNullStyle
            )

            ortEnv = env
            textEncoder = teSession
            durationPredictor = dpSession
            vectorEstimator = veSession
            codecDecoder = cdSession
            config = loadedConfig
            nullSpk = loadedNullSpk
            nullStyle = loadedNullStyle
            nullCtx = computedNullCtx
            nullCtxShape = computedNullCtxShape
            nullMask = arrayOf(BooleanArray(2) { true })
            initialized = true
        }.onFailure {
            close()
        }
    }

    /**
     * Synthesizes a single text chunk (<= 140 chars) into 24 kHz mono PCM 16-bit samples.
     * Supports cooperative cancellation via [isCancelled] checked between Euler ODE steps.
     */
    fun synthesizeTextChunkPcm16(
        rawChunkText: String,
        voice: VieNeuVoiceData,
        steps: Int = DEFAULT_MOBILE_STEPS,
        cfg: Float = DEFAULT_CFG,
        sway: Float = DEFAULT_SWAY,
        speed: Float = 1.0f,
        seed: Long = 42L,
        clarityBoost: Boolean = true,
        noiseScale: Float = DEFAULT_NOISE_SCALE,
        isCancelled: () -> Boolean = { false }
    ): ShortArray {
        val cfgObj = config ?: error("VieNeuNanoOnnxEngine chưa được khởi tạo.")
        val normalized = VieNeuTextNormalizer.puncNorm(
            VieNeuTextNormalizer.normalize(rawChunkText, appContext)
        )
        if (normalized.isBlank()) return ShortArray(0)

        val phonemes = VieNeuPhonemizer.phonemize(normalized, cfgObj.emotionTags, appContext)
        if (phonemes.isBlank()) return ShortArray(0)
        runCatching {
            val unknown = phonemes.filter { it.toString() !in cfgObj.vocab }
            if (unknown.isNotEmpty()) {
                Log.w(VieNeuPhonemizer.LOG_TAG, "Chunk contains unknown symbols '$unknown' in phonemes=\"$phonemes\"")
            } else {
                Log.d(VieNeuPhonemizer.LOG_TAG, "Chunk G2P OK (${phonemes.length} sym): \"$phonemes\"")
            }
        }

        return synthesizePhonemesPcm16(
            phonemes = phonemes,
            voice = voice,
            steps = steps,
            cfg = cfg,
            sway = sway,
            speed = speed,
            seed = seed,
            clarityBoost = clarityBoost,
            noiseScale = noiseScale,
            isCancelled = isCancelled
        )
    }

    fun synthesizePhonemesPcm16(
        phonemes: String,
        voice: VieNeuVoiceData,
        steps: Int = DEFAULT_MOBILE_STEPS,
        cfg: Float = DEFAULT_CFG,
        sway: Float = DEFAULT_SWAY,
        speed: Float = 1.0f,
        seed: Long = 42L,
        clarityBoost: Boolean = true,
        noiseScale: Float = DEFAULT_NOISE_SCALE,
        isCancelled: () -> Boolean = { false }
    ): ShortArray {
        val env = ortEnv ?: error("ORT environment chưa sẵn sàng.")
        val te = textEncoder ?: error("text_encoder chưa sẵn sàng.")
        val dp = durationPredictor ?: error("duration_predictor chưa sẵn sàng.")
        val ve = vectorEstimator ?: error("vector_estimator chưa sẵn sàng.")
        val cd = codecDecoder ?: error("codec_decoder chưa sẵn sàng.")
        val cfgObj = config ?: error("config chưa sẵn sàng.")
        val nSpk = nullSpk ?: error("null_spk chưa sẵn sàng.")
        val nStyle = nullStyle ?: error("null_style chưa sẵn sàng.")
        val nCtx = nullCtx ?: error("null_ctx chưa sẵn sàng.")
        val nCtxShape = nullCtxShape ?: error("null_ctx shape chưa sẵn sàng.")
        val nMask = nullMask ?: error("null_mask chưa sẵn sàng.")

        val ids = VieNeuPhonemizer.encodeToIds(
            phonemes = phonemes,
            vocab = cfgObj.vocab,
            bosId = cfgObj.bosId,
            eosId = cfgObj.eosId
        )
        if (ids.size <= 2 || isCancelled()) return ShortArray(0)

        // Khóa số bước giải mã Flow-Matching ổn định ở mức 10–12 bước Euler và noiseScale = 0.6f
        val safeSteps = steps.coerceIn(OPTIMAL_MIN_STEPS, OPTIMAL_MAX_STEPS)
        val safeSpeed = speed.coerceIn(0.6f, 2.0f)
        val safeCfg = cfg.coerceIn(0f, 5f)
        val safeSway = sway.coerceIn(-1.0f, 0.5f)
        val safeNoiseScale = noiseScale.coerceIn(0.3f, 1.0f)

        // 1. Text Encoder -> ctx [1, L, D]
        val (ctxData, ctxShape) = runTextEncoder(env, te, ids, voice.styleTokens)
        if (isCancelled()) return ShortArray(0)

        val ctxMaskBool = arrayOf(BooleanArray(ids.size) { true })

        // 2. Duration Predictor -> log_s -> T frames
        val logS = runDurationPredictor(
            env = env,
            session = dp,
            ctxData = ctxData,
            ctxShape = ctxShape,
            ctxMask = ctxMaskBool,
            spk = voice.speakerEmb
        )
        if (isCancelled()) return ShortArray(0)

        val rawSecs = exp(logS.toDouble()) / max(safeSpeed.toDouble(), 1e-3)
        val clampedSecs = min(rawSecs, MAX_CHUNK_SECONDS.toDouble())
        val frames = max(MIN_FRAMES, (clampedSecs * cfgObj.flowFps).roundToInt())

        // 3. Initial Gaussian noise x ~ N(0, noiseScale) of shape [1, 144, T]
        val xSize = LATENT_CHANNELS * frames
        val x = FloatArray(xSize)
        fillGaussianNoise(x, seed, safeNoiseScale)
        val xShape = longArrayOf(1L, LATENT_CHANNELS.toLong(), frames.toLong())

        // Sway time grid matching v3nano.py: tg = u + sway * (cos(pi/2 * u) - 1 + u)
        val tg = FloatArray(safeSteps + 1) { i ->
            val u = i.toFloat() / safeSteps.toFloat()
            if (safeSway != 0f) {
                (u + safeSway * (cos(PI * 0.5 * u).toFloat() - 1.0f + u))
            } else {
                u
            }
        }

        // Reuse condition & null tensors across all Euler steps (big speed & memory win!)
        OnnxTensor.createTensor(env, FloatBuffer.wrap(ctxData), ctxShape).use { ctxTensor ->
            OnnxTensor.createTensor(env, ctxMaskBool).use { ctxMaskTensor ->
                OnnxTensor.createTensor(env, FloatBuffer.wrap(voice.speakerEmb), SPK_SHAPE).use { spkTensor ->
                    OnnxTensor.createTensor(env, FloatBuffer.wrap(voice.styleTokens), STYLE_SHAPE).use { styleTensor ->
                        OnnxTensor.createTensor(env, FloatBuffer.wrap(nCtx), nCtxShape).use { nullCtxTensor ->
                            OnnxTensor.createTensor(env, nMask).use { nullMaskTensor ->
                                OnnxTensor.createTensor(env, FloatBuffer.wrap(nSpk), SPK_SHAPE).use { nullSpkTensor ->
                                    OnnxTensor.createTensor(env, FloatBuffer.wrap(nStyle), STYLE_SHAPE).use { nullStyleTensor ->
                                        val tArr = FloatArray(1)
                                        val vCondBuf = FloatArray(xSize)
                                        val vUncondBuf = FloatArray(xSize)
                                        for (stepIdx in 0 until safeSteps) {
                                            if (isCancelled()) return ShortArray(0)
                                            tArr[0] = tg[stepIdx]
                                            val dt = tg[stepIdx + 1] - tg[stepIdx]

                                            OnnxTensor.createTensor(env, FloatBuffer.wrap(x), xShape).use { xTensor ->
                                                OnnxTensor.createTensor(env, FloatBuffer.wrap(tArr), T_SHAPE).use { tTensor ->
                                                    val condInputs = mapOf(
                                                        "x" to xTensor,
                                                        "t" to tTensor,
                                                        "ctx" to ctxTensor,
                                                        "ctx_mask" to ctxMaskTensor,
                                                        "spk" to spkTensor,
                                                        "style" to styleTensor
                                                    )
                                                    val condCount = ve.run(condInputs).use { res ->
                                                        copyIntoFloatArray(res[0] as OnnxTensor, vCondBuf)
                                                    }

                                                    if (safeCfg > 0f) {
                                                        if (isCancelled()) return ShortArray(0)
                                                        val uncondInputs = mapOf(
                                                            "x" to xTensor,
                                                            "t" to tTensor,
                                                            "ctx" to nullCtxTensor,
                                                            "ctx_mask" to nullMaskTensor,
                                                            "spk" to nullSpkTensor,
                                                            "style" to nullStyleTensor
                                                        )
                                                        val uncondCount = ve.run(uncondInputs).use { res ->
                                                            copyIntoFloatArray(res[0] as OnnxTensor, vUncondBuf)
                                                        }
                                                        val count = min(x.size, min(condCount, uncondCount))
                                                        for (k in 0 until count) {
                                                            val guided = vUncondBuf[k] + safeCfg * (vCondBuf[k] - vUncondBuf[k])
                                                            x[k] += dt * guided
                                                        }
                                                    } else {
                                                        val count = min(x.size, condCount)
                                                        for (k in 0 until count) {
                                                            x[k] += dt * vCondBuf[k]
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        if (isCancelled()) return ShortArray(0)

        // 4. Codec Decoder -> 24 kHz float waveform
        val wav = OnnxTensor.createTensor(env, FloatBuffer.wrap(x), xShape).use { xTensor ->
            cd.run(mapOf("x" to xTensor)).use { res ->
                extractFloatArray(res[0] as OnnxTensor)
            }
        }

        return postProcessToPcm16(wav, cfgObj.sampleRate, clarityBoost = clarityBoost)
    }

    @Synchronized
    override fun close() {
        initialized = false
        runCatching { textEncoder?.close() }
        runCatching { durationPredictor?.close() }
        runCatching { vectorEstimator?.close() }
        runCatching { codecDecoder?.close() }
        textEncoder = null
        durationPredictor = null
        vectorEstimator = null
        codecDecoder = null
        nullCtx = null
        nullCtxShape = null
        nullMask = null
    }

    // -------------------------------------------------------------------------
    // ONNX Helpers
    // -------------------------------------------------------------------------

    private fun runTextEncoder(
        env: OrtEnvironment,
        session: OrtSession,
        ids: LongArray,
        style: FloatArray
    ): Pair<FloatArray, LongArray> {
        val idsShape = longArrayOf(1L, ids.size.toLong())
        return OnnxTensor.createTensor(env, LongBuffer.wrap(ids), idsShape).use { idsTensor ->
            OnnxTensor.createTensor(env, FloatBuffer.wrap(style), STYLE_SHAPE).use { styleTensor ->
                session.run(mapOf("ids" to idsTensor, "style" to styleTensor)).use { res ->
                    val outTensor = res[0] as OnnxTensor
                    extractFloatArray(outTensor) to outTensor.info.shape
                }
            }
        }
    }

    private fun runDurationPredictor(
        env: OrtEnvironment,
        session: OrtSession,
        ctxData: FloatArray,
        ctxShape: LongArray,
        ctxMask: Array<BooleanArray>,
        spk: FloatArray
    ): Float {
        return OnnxTensor.createTensor(env, FloatBuffer.wrap(ctxData), ctxShape).use { ctxTensor ->
            OnnxTensor.createTensor(env, ctxMask).use { maskTensor ->
                OnnxTensor.createTensor(env, FloatBuffer.wrap(spk), SPK_SHAPE).use { spkTensor ->
                    session.run(
                        mapOf(
                            "ctx" to ctxTensor,
                            "ctx_mask" to maskTensor,
                            "spk" to spkTensor
                        )
                    ).use { res ->
                        val arr = extractFloatArray(res[0] as OnnxTensor)
                        arr.firstOrNull() ?: 0f
                    }
                }
            }
        }
    }

    private fun extractFloatArray(tensor: OnnxTensor): FloatArray {
        val buf = tensor.floatBuffer
        val out = FloatArray(buf.remaining())
        buf.get(out)
        return out
    }

    private fun copyIntoFloatArray(tensor: OnnxTensor, dst: FloatArray): Int {
        val buf = tensor.floatBuffer
        val count = min(buf.remaining(), dst.size)
        buf.get(dst, 0, count)
        return count
    }

    private fun fillGaussianNoise(
        target: FloatArray,
        seed: Long,
        noiseScale: Float = DEFAULT_NOISE_SCALE
    ) {
        val rng = Random(seed)
        val scale = noiseScale.toDouble()
        var i = 0
        while (i < target.size) {
            var u1 = rng.nextDouble()
            while (u1 <= 1e-12) u1 = rng.nextDouble()
            val u2 = rng.nextDouble()
            val mag = sqrt(-2.0 * ln(u1)) * scale
            val theta = 2.0 * PI * u2
            target[i] = (mag * cos(theta)).toFloat()
            if (i + 1 < target.size) {
                target[i + 1] = (mag * sin(theta)).toFloat()
            }
            i += 2
        }
    }

    /**
     * Chuỗi hậu xử lý DSP chuẩn cho giọng đọc VieNeu-TTS (24000 Hz):
     * 1. Lọc NaN/Inf trên FloatArray thô từ ONNX (không hard-clip).
     * 2. Chạy qua chuỗi Biquad EQ 3 dải nối tiếp (HPF 75 Hz -> Low-Shelf 180 Hz +2.5 dB -> High-Shelf 4800 Hz -3.0 dB).
     * 3. Cắt sạch đuôi nhiễu nền (tail static trim).
     * 4. Nén đỉnh sóng an toàn Peak Normalization (giữ biên độ tối đa <= 0.92f để dải trầm vừa tăng không vỡ tiếng).
     * 5. Làm mượt Linear Fade-in / Fade-out 15 ms ở đầu & cuối đoạn -> Chuyển sang ShortArray (PCM 16-bit).
     */
    private fun postProcessToPcm16(
        wav: FloatArray,
        sr: Int,
        clarityBoost: Boolean = true
    ): ShortArray = postProcessWaveformToPcm16(wav, sr, clarityBoost)

    /**
     * Bộ lọc cân bằng âm sắc chuẩn Audio EQ Cookbook (Robert Bristow-Johnson Biquad Filter)
     * chạy thuần trên FloatArray (Transposed Direct Form II với trạng thái Double để triệt tiêu sai số lượng tử).
     */
    internal class BiquadFilter(
        private val b0: Double,
        private val b1: Double,
        private val b2: Double,
        private val a1: Double,
        private val a2: Double
    ) {
        fun processInPlace(samples: FloatArray) {
            if (samples.isEmpty()) return
            var z1 = 0.0
            var z2 = 0.0
            for (i in samples.indices) {
                val x = samples[i].toDouble()
                val y = b0 * x + z1
                z1 = b1 * x - a1 * y + z2
                z2 = b2 * x - a2 * y
                samples[i] = y.toFloat()
            }
        }

        companion object {
            /** High-Pass Filter (HPF) chuẩn Audio EQ Cookbook. */
            fun highPass(sampleRate: Int, cutoffHz: Float, q: Float): BiquadFilter {
                val w0 = 2.0 * PI * cutoffHz.toDouble() / sampleRate.toDouble()
                val cosW0 = cos(w0)
                val sinW0 = sin(w0)
                val alpha = sinW0 / (2.0 * q.toDouble())
                val b0 = (1.0 + cosW0) * 0.5
                val b1 = -(1.0 + cosW0)
                val b2 = (1.0 + cosW0) * 0.5
                val a0 = 1.0 + alpha
                val a1 = -2.0 * cosW0
                val a2 = 1.0 - alpha
                return BiquadFilter(b0 / a0, b1 / a0, b2 / a0, a1 / a0, a2 / a0)
            }

            /** Low-Shelf Filter chuẩn Audio EQ Cookbook (dạng tham số Q). */
            fun lowShelf(sampleRate: Int, cutoffHz: Float, q: Float, gainDb: Float): BiquadFilter {
                val a = Math.pow(10.0, gainDb.toDouble() / 40.0)
                val w0 = 2.0 * PI * cutoffHz.toDouble() / sampleRate.toDouble()
                val cosW0 = cos(w0)
                val sinW0 = sin(w0)
                val alpha = sinW0 / (2.0 * q.toDouble())
                val twoSqrtAAlpha = 2.0 * sqrt(a) * alpha
                val b0 = a * ((a + 1.0) - (a - 1.0) * cosW0 + twoSqrtAAlpha)
                val b1 = 2.0 * a * ((a - 1.0) - (a + 1.0) * cosW0)
                val b2 = a * ((a + 1.0) - (a - 1.0) * cosW0 - twoSqrtAAlpha)
                val a0 = (a + 1.0) + (a - 1.0) * cosW0 + twoSqrtAAlpha
                val a1 = -2.0 * ((a - 1.0) + (a + 1.0) * cosW0)
                val a2 = (a + 1.0) + (a - 1.0) * cosW0 - twoSqrtAAlpha
                return BiquadFilter(b0 / a0, b1 / a0, b2 / a0, a1 / a0, a2 / a0)
            }

            /** High-Shelf Filter chuẩn Audio EQ Cookbook (dạng tham số Q). */
            fun highShelf(sampleRate: Int, cutoffHz: Float, q: Float, gainDb: Float): BiquadFilter {
                val a = Math.pow(10.0, gainDb.toDouble() / 40.0)
                val w0 = 2.0 * PI * cutoffHz.toDouble() / sampleRate.toDouble()
                val cosW0 = cos(w0)
                val sinW0 = sin(w0)
                val alpha = sinW0 / (2.0 * q.toDouble())
                val twoSqrtAAlpha = 2.0 * sqrt(a) * alpha
                val b0 = a * ((a + 1.0) + (a - 1.0) * cosW0 + twoSqrtAAlpha)
                val b1 = -2.0 * a * ((a - 1.0) + (a + 1.0) * cosW0)
                val b2 = a * ((a + 1.0) + (a - 1.0) * cosW0 - twoSqrtAAlpha)
                val a0 = (a + 1.0) - (a - 1.0) * cosW0 + twoSqrtAAlpha
                val a1 = 2.0 * ((a - 1.0) - (a + 1.0) * cosW0)
                val a2 = (a + 1.0) - (a - 1.0) * cosW0 - twoSqrtAAlpha
                return BiquadFilter(b0 / a0, b1 / a0, b2 / a0, a1 / a0, a2 / a0)
            }
        }
    }

    // -------------------------------------------------------------------------
    // Asset Config & Constants Loaders
    // -------------------------------------------------------------------------

    companion object {
        const val DEFAULT_SAMPLE_RATE = 24_000
        const val DEFAULT_MOBILE_STEPS = 12
        const val OPTIMAL_MIN_STEPS = 10
        const val OPTIMAL_MAX_STEPS = 12
        const val DEFAULT_NOISE_SCALE = 0.6f
        const val PEAK_CEILING = 0.92f
        const val FADE_DURATION_MS = 15
        const val EQ_HPF_FREQ_HZ = 75.0f
        const val EQ_HPF_Q = 0.707f
        const val EQ_LOW_SHELF_FREQ_HZ = 180.0f
        const val EQ_LOW_SHELF_Q = 0.707f
        const val EQ_LOW_SHELF_GAIN_DB = 2.5f
        const val EQ_HIGH_SHELF_FREQ_HZ = 4800.0f
        const val EQ_HIGH_SHELF_Q = 0.707f
        const val EQ_HIGH_SHELF_GAIN_DB = -3.0f
        const val DEFAULT_CFG = 2.5f
        const val DEFAULT_SWAY = -0.3f
        private const val TRIM_THRESHOLD_LIN = 0.0056234133f // 10^(-45 / 20)
        private const val TAIL_TRIM_THRESHOLD_LIN = 0.0085f  // ~ -41.4 dB để cắt sạch đuôi xì nền
        private const val LATENT_CHANNELS = 144
        private const val MIN_FRAMES = 2
        private const val MAX_CHUNK_SECONDS = 22.0f
        private const val SPEAKER_EMB_DIM = 192
        private const val STYLE_LEN = 50
        private const val STYLE_DIM = 256

        private val SPK_SHAPE = longArrayOf(1L, SPEAKER_EMB_DIM.toLong())
        private val STYLE_SHAPE = longArrayOf(1L, STYLE_LEN.toLong(), STYLE_DIM.toLong())
        private val T_SHAPE = longArrayOf(1L)

        internal fun postProcessWaveformToPcm16(
            wav: FloatArray,
            sr: Int,
            clarityBoost: Boolean = true
        ): ShortArray {
            if (wav.isEmpty()) return ShortArray(0)

            // 1. Làm sạch NaN/Infinite trên FloatArray thô từ ONNX — không hard-clip đỉnh trước EQ & Peak Norm
            for (i in wav.indices) {
                val v = wav[i]
                if (v.isNaN() || v.isInfinite()) {
                    wav[i] = 0f
                }
            }

            // 2. Chạy chuỗi Biquad EQ 3 dải nối tiếp trực tiếp trên FloatArray (24000 Hz)
            if (sr >= 16_000) {
                applyThreeBandWarmthEqInPlace(wav, sr)
            }

            // Tính biên độ lớn nhất toàn đoạn để đặt ngưỡng cắt đuôi nhiễu nền thích ứng
            var globalMaxAbs = 0f
            for (v in wav) {
                val a = abs(v)
                if (a > globalMaxAbs) globalMaxAbs = a
            }
            if (globalMaxAbs <= 1e-6f) return ShortArray(0)

            // 3. Cắt khoảng lặng đầu & cắt sạch đuôi nhiễu rè (static tail) sau khi kết thúc từ cuối cùng
            val win = max(1, sr / 100) // cửa sổ 10 ms
            val nBlocks = wav.size / win
            var start = 0
            var end = wav.size
            if (nBlocks > 0) {
                val headThreshold = TRIM_THRESHOLD_LIN
                val tailThreshold = max(TAIL_TRIM_THRESHOLD_LIN, globalMaxAbs * 0.016f)
                var firstActive = -1
                var lastActive = -1
                for (b in 0 until nBlocks) {
                    val base = b * win
                    var sumAbs = 0f
                    for (k in 0 until win) {
                        sumAbs += abs(wav[base + k])
                    }
                    val meanAbs = sumAbs / win.toFloat()
                    if (firstActive == -1 && meanAbs > headThreshold) {
                        firstActive = b
                    }
                    if (meanAbs > tailThreshold) {
                        lastActive = b
                    }
                }
                if (firstActive >= 0) {
                    if (lastActive < firstActive) lastActive = firstActive
                    val keepHead = (sr * 0.025f).roundToInt() // 25 ms biên đầu sạch
                    val keepTail = (sr * 0.025f).roundToInt() // 25 ms biên đuôi gọn, loại bỏ xì kéo dài
                    start = max(0, firstActive * win - keepHead)
                    end = min(wav.size, (lastActive + 1) * win + keepTail)
                }
            }

            val len = (end - start).coerceAtLeast(0)
            if (len == 0) return ShortArray(0)

            // 4. Peak Normalization: giữ biên độ tối đa <= 0.92f để phần bass +2.5 dB không làm vỡ tiếng
            var maxAbs = 0f
            for (i in 0 until len) {
                val a = abs(wav[start + i])
                if (a > maxAbs) maxAbs = a
            }
            val peakDivisor = if (maxAbs > PEAK_CEILING) maxAbs / PEAK_CEILING else 1.0f

            // 5. Linear Fade-in / Fade-out 15 ms ở đầu & cuối đoạn -> Chuyển sang ShortArray (PCM 16-bit)
            val fade = min((sr * (FADE_DURATION_MS / 1000f)).roundToInt(), len / 2)
            val pcm = ShortArray(len)
            for (i in 0 until len) {
                var sample = wav[start + i] / peakDivisor
                if (fade > 1) {
                    if (i < fade) {
                        sample *= i.toFloat() / (fade - 1).toFloat()
                    } else if (i >= len - fade) {
                        sample *= (len - 1 - i).toFloat() / (fade - 1).toFloat()
                    }
                }
                pcm[i] = (sample * 32767f).roundToInt().coerceIn(-32768, 32767).toShort()
            }
            return pcm
        }

        /**
         * Chuỗi Biquad EQ 3 dải chuẩn Audio EQ Cookbook ở 24000 Hz giúp giọng đọc ấm, dày và tự nhiên:
         * - Tầng 1: High-Pass Filter 75.0 Hz, Q = 0.707 (triệt tiêu DC offset và tiếng ù siêu trầm).
         * - Tầng 2: Low-Shelf Filter 180.0 Hz, Q = 0.707, gain = +2.5 dB (tăng độ ấm và độ dày giọng nói).
         * - Tầng 3: High-Shelf Filter 4800.0 Hz, Q = 0.707, gain = -3.0 dB (làm dịu âm gió s/x/tr, giữ rõ phụ âm cuối).
         */
        internal fun applyThreeBandWarmthEqInPlace(wav: FloatArray, sr: Int = DEFAULT_SAMPLE_RATE) {
            if (wav.size < 8 || sr < 16_000) return
            val stage1Hpf = BiquadFilter.highPass(
                sampleRate = sr,
                cutoffHz = EQ_HPF_FREQ_HZ,
                q = EQ_HPF_Q
            )
            val stage2LowShelf = BiquadFilter.lowShelf(
                sampleRate = sr,
                cutoffHz = EQ_LOW_SHELF_FREQ_HZ,
                q = EQ_LOW_SHELF_Q,
                gainDb = EQ_LOW_SHELF_GAIN_DB
            )
            val stage3HighShelf = BiquadFilter.highShelf(
                sampleRate = sr,
                cutoffHz = EQ_HIGH_SHELF_FREQ_HZ,
                q = EQ_HIGH_SHELF_Q,
                gainDb = EQ_HIGH_SHELF_GAIN_DB
            )
            stage1Hpf.processInPlace(wav)
            stage2LowShelf.processInPlace(wav)
            stage3HighShelf.processInPlace(wav)
        }

        internal fun applyVoiceClarityEqInPlace(wav: FloatArray, sr: Int) {
            applyThreeBandWarmthEqInPlace(wav, sr)
        }

        fun loadConfigFromAssets(context: Context): Config {
            val jsonText = context.applicationContext.assets
                .open("vieneu_nano/config.json")
                .bufferedReader(Charsets.UTF_8)
                .use { it.readText() }
            val root = JSONObject(jsonText)

            val vocabObj = root.getJSONObject("vocab")
            val vocabMap = LinkedHashMap<String, Int>(vocabObj.length())
            val keys = vocabObj.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                vocabMap[k] = vocabObj.getInt(k)
            }

            val emotionMap = LinkedHashMap<String, String>()
            val emoObj = root.optJSONObject("emotion_tags")
            if (emoObj != null) {
                val eKeys = emoObj.keys()
                while (eKeys.hasNext()) {
                    val k = eKeys.next()
                    emotionMap[k] = emoObj.getString(k)
                }
            }

            return Config(
                vocab = vocabMap,
                bosId = vocabMap["<bos>"] ?: 1,
                eosId = vocabMap["<eos>"] ?: 2,
                padId = vocabMap["<pad>"] ?: 0,
                flowFps = root.optDouble("flow_fps", 15.625).toFloat(),
                sampleRate = root.optInt("sample_rate", DEFAULT_SAMPLE_RATE),
                cfgDefault = root.optDouble("cfg_default", 3.0).toFloat(),
                stepsDefault = root.optInt("steps_default", 16),
                emotionTags = emotionMap
            )
        }

        private fun loadConstantsFromAssets(context: Context): Pair<FloatArray, FloatArray> {
            val spk = FloatArray(SPEAKER_EMB_DIM)
            val style = FloatArray(STYLE_LEN * STYLE_DIM)

            context.applicationContext.assets.open("vieneu_nano/constants.json").use { stream ->
                JsonReader(InputStreamReader(stream, Charsets.UTF_8)).use { reader ->
                    reader.beginObject()
                    while (reader.hasNext()) {
                        when (reader.nextName()) {
                            "null_spk" -> {
                                var idx = 0
                                reader.beginArray()
                                while (reader.hasNext()) {
                                    val v = reader.nextDouble().toFloat()
                                    if (idx < spk.size) spk[idx] = v
                                    idx++
                                }
                                reader.endArray()
                            }
                            "null_style" -> {
                                var row = 0
                                reader.beginArray()
                                while (reader.hasNext()) {
                                    var col = 0
                                    reader.beginArray()
                                    while (reader.hasNext()) {
                                        val v = reader.nextDouble().toFloat()
                                        val flat = row * STYLE_DIM + col
                                        if (flat < style.size) style[flat] = v
                                        col++
                                    }
                                    reader.endArray()
                                    row++
                                }
                                reader.endArray()
                            }
                            else -> reader.skipValue()
                        }
                    }
                    reader.endObject()
                }
            }
            return spk to style
        }
    }
}
