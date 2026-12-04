package com.example.audio.vieneu

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.content.Context
import android.util.JsonReader
import android.util.Log
import org.json.JSONObject
import java.io.File
import java.io.FileInputStream
import java.io.InputStreamReader
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.nio.LongBuffer
import java.text.Normalizer
import java.util.Random
import java.util.zip.ZipInputStream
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

            // Tự động tải đồng bộ config.json & constants.npz từ HuggingFace nếu chưa có trên máy
            if (!VieNeuNanoModelManager.areMetadataFilesSynced(appContext)) {
                VieNeuNanoModelManager.ensureMetadataSyncedBlocking(appContext)
            }

            val loadedConfig = loadConfig(appContext, modelDir)
            val (loadedNullSpk, loadedNullStyle) = loadConstants(appContext, modelDir)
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
     * Synthesizes a single natural sentence into 24 kHz mono PCM 16-bit samples.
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
        clarityBoost: Boolean = false,
        noiseScale: Float = DEFAULT_NOISE_SCALE,
        noiseScaleW: Float = DEFAULT_NOISE_SCALE_W,
        alreadyNormalized: Boolean = false,
        isCancelled: () -> Boolean = { false }
    ): ShortArray {
        val cfgObj = config ?: error("VieNeuNanoOnnxEngine chưa được khởi tạo.")
        val nfcRaw = Normalizer.normalize(rawChunkText, Normalizer.Form.NFC)
        val normalized = VieNeuTextNormalizer.puncNorm(
            if (alreadyNormalized) nfcRaw else VieNeuTextNormalizer.normalize(nfcRaw, appContext)
        )
        if (normalized.isBlank()) return ShortArray(0)

        val phonemes = VieNeuPhonemizer.phonemize(
            normalizedText = normalized,
            emotionTags = cfgObj.emotionTags,
            context = appContext,
            vocab = cfgObj.vocab
        )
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
            noiseScaleW = noiseScaleW,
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
        clarityBoost: Boolean = false,
        noiseScale: Float = DEFAULT_NOISE_SCALE,
        noiseScaleW: Float = DEFAULT_NOISE_SCALE_W,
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

        // Tham số chuẩn Flow Matching (OT-CFM) của VieNeu-TTS v3 Nano:
        // num_steps = 16 Euler steps, cfg_scale = 3.0f, initial noise x0 ~ N(0, I) (noise_scale = 1.0f),
        // sway = -0.5f để tăng độ mịn bước tích phân ở vùng t gần 0 nơi hình thành độ rõ của âm tiết.
        val safeSteps = steps.coerceIn(OPTIMAL_MIN_STEPS, OPTIMAL_MAX_STEPS)
        val safeSpeed = speed.coerceIn(0.6f, 2.0f)
        val lengthScale = 1.0f / safeSpeed
        val safeCfg = cfg.coerceIn(0f, 5f)
        val safeSway = sway.coerceIn(-1.0f, 0.5f)
        val safeNoiseScale = noiseScale.coerceIn(0.5f, 1.2f)
        val safeNoiseScaleW = noiseScaleW.coerceIn(0.2f, 1.2f)

        // 1. Text Encoder -> ctx [1, L, D]
        val (ctxData, ctxShape) = runTextEncoder(env, te, ids, voice.styleTokens)
        if (isCancelled()) return ShortArray(0)

        val ctxMaskBool = arrayOf(BooleanArray(ids.size) { true })

        // 2. Duration Predictor -> log_s -> T frames (tránh nhân lặp lengthScale nếu graph đã nhận input length_scale)
        val (logS, appliedLengthScaleInGraph) = runDurationPredictor(
            env = env,
            session = dp,
            ctxData = ctxData,
            ctxShape = ctxShape,
            ctxMask = ctxMaskBool,
            spk = voice.speakerEmb,
            lengthScale = lengthScale,
            noiseScaleW = safeNoiseScaleW
        )
        if (isCancelled()) return ShortArray(0)

        val rawSecs = if (appliedLengthScaleInGraph) {
            exp(logS.toDouble())
        } else {
            exp(logS.toDouble()) * lengthScale.toDouble()
        }
        val (phonemeWordCount, internalPunctCount) = countPhonemeWordsAndInternalPunct(phonemes)
        val baseClampedSecs = computeClampedDurationSeconds(
            rawSecs = rawSecs,
            wordCount = phonemeWordCount,
            internalPunctCount = internalPunctCount,
            speed = safeSpeed
        )

        // Sway-sampled Euler time grid matching v3nano.py / F5-TTS schedule
        val tg = FloatArray(safeSteps + 1) { i ->
            val u = i.toFloat() / safeSteps.toFloat()
            if (safeSway != 0f) {
                (u + safeSway * (cos(PI * 0.5 * u).toFloat() - 1.0f + u))
            } else {
                u
            }
        }

        var bestWav: FloatArray? = null
        var bestAnomalyScore = Float.POSITIVE_INFINITY

        // Reuse condition & null tensors across all Euler steps and any integrity retry (big speed & memory win!)
        OnnxTensor.createTensor(env, FloatBuffer.wrap(ctxData), ctxShape).use { ctxTensor ->
            OnnxTensor.createTensor(env, ctxMaskBool).use { ctxMaskTensor ->
                OnnxTensor.createTensor(env, FloatBuffer.wrap(voice.speakerEmb), SPK_SHAPE).use { spkTensor ->
                    OnnxTensor.createTensor(env, FloatBuffer.wrap(voice.styleTokens), STYLE_SHAPE).use { styleTensor ->
                        OnnxTensor.createTensor(env, FloatBuffer.wrap(nCtx), nCtxShape).use { nullCtxTensor ->
                            OnnxTensor.createTensor(env, nMask).use { nullMaskTensor ->
                                OnnxTensor.createTensor(env, FloatBuffer.wrap(nSpk), SPK_SHAPE).use { nullSpkTensor ->
                                    OnnxTensor.createTensor(env, FloatBuffer.wrap(nStyle), STYLE_SHAPE).use { nullStyleTensor ->
                                        val tArr = FloatArray(1)

                                        for (attempt in 0..MAX_INTEGRITY_RETRIES) {
                                            if (isCancelled()) return ShortArray(0)

                                            val attemptDurationScale = when (attempt) {
                                                0 -> 1.0
                                                1 -> 0.94
                                                else -> 0.89
                                            }
                                            val attemptSecs = computeClampedDurationSeconds(
                                                rawSecs = baseClampedSecs * attemptDurationScale,
                                                wordCount = phonemeWordCount,
                                                internalPunctCount = internalPunctCount,
                                                speed = safeSpeed
                                            )
                                            val frames = max(MIN_FRAMES, (attemptSecs * cfgObj.flowFps).roundToInt())
                                            val xSize = LATENT_CHANNELS * frames
                                            val x = FloatArray(xSize)
                                            val attemptSeed = if (attempt == 0) seed else seed + (attempt * 7919L)
                                            fillGaussianNoise(x, attemptSeed, safeNoiseScale)
                                            val xShape = longArrayOf(1L, LATENT_CHANNELS.toLong(), frames.toLong())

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

                                                        if (safeCfg > 1.001f) {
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

                                            if (isCancelled()) return ShortArray(0)

                                            // 4. Codec Decoder -> 24 kHz float waveform
                                            val candidateWav = OnnxTensor.createTensor(env, FloatBuffer.wrap(x), xShape).use { xTensor ->
                                                cd.run(mapOf("x" to xTensor)).use { res ->
                                                    extractFloatArray(res[0] as OnnxTensor)
                                                }
                                            }

                                            val report = analyzeWaveformIntegrity(
                                                wav = candidateWav,
                                                sr = cfgObj.sampleRate,
                                                wordCount = phonemeWordCount,
                                                internalPunctCount = internalPunctCount,
                                                speed = safeSpeed
                                            )
                                            if (report.anomalyScore < bestAnomalyScore) {
                                                bestAnomalyScore = report.anomalyScore
                                                bestWav = candidateWav
                                            }
                                            if (!report.hasAnomaly) {
                                                break
                                            }
                                            runCatching {
                                                Log.w(
                                                    "VieNeuEngine",
                                                    "Speech integrity guard flagged attempt=$attempt (${report.reason}); retrying with shifted seed"
                                                )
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
        val finalWav = bestWav ?: return ShortArray(0)
        return postProcessToPcm16(finalWav, cfgObj.sampleRate, clarityBoost = clarityBoost)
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
        spk: FloatArray,
        lengthScale: Float = 1.0f,
        noiseScaleW: Float = DEFAULT_NOISE_SCALE_W
    ): Pair<Float, Boolean> {
        val inputNames = session.inputNames
        val hasLengthScaleInput = "length_scale" in inputNames
        val extraTensors = mutableListOf<OnnxTensor>()
        return try {
            OnnxTensor.createTensor(env, FloatBuffer.wrap(ctxData), ctxShape).use { ctxTensor ->
                OnnxTensor.createTensor(env, ctxMask).use { maskTensor ->
                    OnnxTensor.createTensor(env, FloatBuffer.wrap(spk), SPK_SHAPE).use { spkTensor ->
                        val inputs = LinkedHashMap<String, OnnxTensor>(5).apply {
                            put("ctx", ctxTensor)
                            put("ctx_mask", maskTensor)
                            put("spk", spkTensor)
                            if (hasLengthScaleInput) {
                                val t = OnnxTensor.createTensor(env, FloatBuffer.wrap(floatArrayOf(lengthScale)), T_SHAPE)
                                extraTensors.add(t)
                                put("length_scale", t)
                            }
                            if ("noise_scale_w" in inputNames) {
                                val t = OnnxTensor.createTensor(env, FloatBuffer.wrap(floatArrayOf(noiseScaleW)), T_SHAPE)
                                extraTensors.add(t)
                                put("noise_scale_w", t)
                            }
                        }
                        session.run(inputs).use { res ->
                            val arr = extractFloatArray(res[0] as OnnxTensor)
                            (arr.firstOrNull() ?: 0f) to hasLengthScaleInput
                        }
                    }
                }
            }
        } finally {
            extraTensors.forEach { runCatching { it.close() } }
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
        const val DEFAULT_MOBILE_STEPS = 16
        const val OPTIMAL_MIN_STEPS = 8
        const val OPTIMAL_MAX_STEPS = 32
        const val DEFAULT_NOISE_SCALE = 1.0f
        const val DEFAULT_NOISE_SCALE_W = 0.8f
        const val PEAK_CEILING = 0.90f
        const val FADE_DURATION_MS = 10
        const val ENABLE_WARMTH_EQ = false
        const val EQ_HPF_FREQ_HZ = 75.0f
        const val EQ_HPF_Q = 0.707f
        const val EQ_LOW_SHELF_FREQ_HZ = 180.0f
        const val EQ_LOW_SHELF_Q = 0.707f
        const val EQ_LOW_SHELF_GAIN_DB = 2.5f
        const val EQ_HIGH_SHELF_FREQ_HZ = 4800.0f
        const val EQ_HIGH_SHELF_Q = 0.707f
        const val EQ_HIGH_SHELF_GAIN_DB = -3.0f
        const val DEFAULT_CFG = 3.0f
        const val DEFAULT_SWAY = -0.5f
        const val FILE_CONFIG_JSON = "config.json"
        const val FILE_CONSTANTS_NPZ = "constants.npz"
        private const val TRIM_THRESHOLD_LIN = 0.0056234133f // 10^(-45 / 20)
        private const val TAIL_TRIM_THRESHOLD_LIN = 0.0085f  // ~ -41.4 dB để cắt sạch đuôi xì nền
        private const val LATENT_CHANNELS = 144
        private const val MIN_FRAMES = 2
        private const val MAX_CHUNK_SECONDS = 26.0f
        private const val MAX_INTEGRITY_RETRIES = 2
        private const val MIN_SECS_PER_WORD = 0.155
        private const val MAX_SECS_PER_WORD = 0.31
        private const val SPEAKER_EMB_DIM = 192
        private const val STYLE_LEN = 50
        private const val STYLE_DIM = 256

        private val SPK_SHAPE = longArrayOf(1L, SPEAKER_EMB_DIM.toLong())
        private val STYLE_SHAPE = longArrayOf(1L, STYLE_LEN.toLong(), STYLE_DIM.toLong())
        private val T_SHAPE = longArrayOf(1L)

        internal data class WaveformIntegrityReport(
            val maxInternalGapMs: Int,
            val choppyGapCount: Int,
            val voicedDurationMs: Int,
            val activeSpanMs: Int,
            val anomalyScore: Float,
            val reason: String
        ) {
            val hasAnomaly: Boolean get() = anomalyScore > 0f
        }

        /**
         * Đếm số âm tiết (từ âm vị) và số dấu câu ngắt nghỉ nội bộ (không tính dấu kết câu ở cuối chuỗi).
         */
        internal fun countPhonemeWordsAndInternalPunct(phonemes: String): Pair<Int, Int> {
            val trimmed = phonemes.trim()
            if (trimmed.isEmpty()) return 0 to 0

            val words = trimmed.split(Regex("\\s+")).count { token ->
                token.any { ch ->
                    ch !in setOf(',', '.', '!', '?', '-', '①', '②', '③', '④', '⑤', '⑥', '⑦', '⑧', '⑨')
                }
            }
            val withoutTrailingPunct = trimmed.trimEnd('.', ',', '!', '?', '-')
            val internalPunct = withoutTrailingPunct.count { it in setOf(',', '.', '!', '?', '-') }
            return words to internalPunct
        }

        /**
         * Khóa biên thời lượng tỷ lệ theo số âm tiết & dấu câu nội bộ để chặn 2 lỗi của `duration_predictor.onnx`:
         * 1. Dự đoán dư thời lượng trên cụm ngắn -> ép `vector_estimator` giãn chữ, ngắt quãng từng tiếng
         *    ("ngày   hôm   qua").
         * 2. Dự đoán thiếu thời lượng trên câu dài -> làm sập/nuốt mất âm tiết giữa câu ("tạo âm [mất chữ thanh] rì rào").
         */
        internal fun computeClampedDurationSeconds(
            rawSecs: Double,
            wordCount: Int,
            internalPunctCount: Int,
            speed: Float
        ): Double {
            val safeSpeed = speed.coerceIn(0.6f, 2.0f).toDouble()
            val lengthScale = 1.0 / safeSpeed
            if (wordCount <= 0) {
                return rawSecs.coerceIn(0.25, MAX_CHUNK_SECONDS.toDouble())
            }
            val minSecs = max(
                0.32,
                (wordCount * MIN_SECS_PER_WORD + internalPunctCount * 0.08 + 0.08) * lengthScale
            )
            val maxSecs = min(
                MAX_CHUNK_SECONDS.toDouble(),
                (wordCount * MAX_SECS_PER_WORD + internalPunctCount * 0.24 + 0.30) * lengthScale
            )
            val safeUpper = max(minSecs, maxSecs)
            return rawSecs.coerceIn(minSecs, safeUpper)
        }

        /**
         * Bộ kiểm tra chất lượng sóng âm đầu ra (Speech Integrity Guard, chạy < 1 ms trên CPU):
         * Phát hiện và đánh điểm lỗi cho 3 hiện tượng bất thường của flow-matching 48M:
         * 1. Lỗ lặng bất thường giữa vế không có dấu câu (>= 300 ms) -> dấu hiệu nuốt/rơi chữ (ví dụ mất chữ "thanh").
         * 2. Đọc rời rạc từng từ có nhiều khoảng ngắt 140 ms+ trong một cụm liền không có dấu phẩy ("ngày   hôm   qua").
         * 3. Tổng thời lượng có tiếng nói quá thấp so với số âm tiết -> dấu hiệu sập cross-attention.
         */
        internal fun analyzeWaveformIntegrity(
            wav: FloatArray,
            sr: Int,
            wordCount: Int,
            internalPunctCount: Int,
            speed: Float
        ): WaveformIntegrityReport {
            if (wav.isEmpty() || sr <= 0) {
                return WaveformIntegrityReport(0, 0, 0, 0, 10_000f, "empty_signal")
            }

            var globalPeak = 0f
            for (v in wav) {
                if (v.isFinite()) {
                    val a = abs(v)
                    if (a > globalPeak) globalPeak = a
                }
            }
            if (globalPeak <= 1e-6f) {
                return WaveformIntegrityReport(0, 0, 0, 0, 10_000f, "silent_signal")
            }

            val win = max(1, sr / 100) // 10 ms per block
            val nBlocks = wav.size / win
            if (nBlocks <= 2) {
                return WaveformIntegrityReport(0, 0, nBlocks * 10, nBlocks * 10, 0f, "too_short")
            }

            val activeThresh = max(0.011f, globalPeak * 0.028f)
            val env = FloatArray(nBlocks)
            var firstActive = -1
            var lastActive = -1
            for (b in 0 until nBlocks) {
                val base = b * win
                var sumAbs = 0f
                for (k in 0 until win) {
                    val v = wav[base + k]
                    if (v.isFinite()) sumAbs += abs(v)
                }
                val mean = sumAbs / win.toFloat()
                env[b] = mean
                if (mean >= activeThresh) {
                    if (firstActive == -1) firstActive = b
                    lastActive = b
                }
            }

            if (firstActive < 0 || lastActive <= firstActive) {
                return WaveformIntegrityReport(0, 0, 0, 0, 10_000f, "no_voiced_speech")
            }

            var voicedBlocks = 0
            var currentSilentRun = 0
            var maxInternalGapMs = 0
            var choppyGapCount = 0
            var totalInternalSilentMs = 0

            for (b in firstActive..lastActive) {
                if (env[b] >= activeThresh) {
                    voicedBlocks++
                    if (currentSilentRun > 0) {
                        val runMs = currentSilentRun * 10
                        if (runMs > maxInternalGapMs) maxInternalGapMs = runMs
                        if (runMs >= 140) choppyGapCount++
                        if (runMs >= 90) totalInternalSilentMs += runMs
                        currentSilentRun = 0
                    }
                } else {
                    currentSilentRun++
                }
            }

            val activeSpanMs = (lastActive - firstActive + 1) * 10
            val voicedDurationMs = voicedBlocks * 10

            var score = 0f
            val reasons = mutableListOf<String>()

            // 1. Lỗ lặng bất thường giữa câu (dấu hiệu bỏ sót / nuốt chữ như "tạo âm [lặng] rì rào")
            val maxAllowedGapMs = if (internalPunctCount == 0) 300 else 620
            if (maxInternalGapMs >= maxAllowedGapMs) {
                score += (maxInternalGapMs - maxAllowedGapMs + 50).toFloat() * 2.0f
                reasons.add("silence_hole_${maxInternalGapMs}ms")
            }

            // 2. Ngắt quãng rời rạc kiểu đánh từng từ trong cụm liền không dấu phẩy ("ngày   hôm   qua")
            if (internalPunctCount == 0 && wordCount >= 3) {
                val maxChoppyGaps = if (wordCount <= 6) 2 else 3
                if (choppyGapCount >= maxChoppyGaps) {
                    score += (choppyGapCount * 140).toFloat()
                    reasons.add("choppy_gaps_$choppyGapCount")
                }
                if (activeSpanMs >= 500 &&
                    totalInternalSilentMs >= 260 &&
                    totalInternalSilentMs > (activeSpanMs * 0.30f)
                ) {
                    score += (totalInternalSilentMs - activeSpanMs * 0.25f)
                    reasons.add("excess_internal_silence_${totalInternalSilentMs}ms")
                }
            }

            // 3. Thời lượng có tiếng nói quá ít so với số âm tiết -> dấu hiệu sập/nuốt hàng loạt âm tiết
            if (wordCount >= 3) {
                val safeSpeed = speed.coerceIn(0.6f, 2.0f).toDouble()
                val minVoicedMs = (wordCount * 105.0 / safeSpeed).roundToInt()
                if (voicedDurationMs < minVoicedMs) {
                    score += (minVoicedMs - voicedDurationMs).toFloat() * 1.5f
                    reasons.add("under_voiced_${voicedDurationMs}ms_lt_${minVoicedMs}ms")
                }
            }

            return WaveformIntegrityReport(
                maxInternalGapMs = maxInternalGapMs,
                choppyGapCount = choppyGapCount,
                voicedDurationMs = voicedDurationMs,
                activeSpanMs = activeSpanMs,
                anomalyScore = score,
                reason = if (reasons.isEmpty()) "ok" else reasons.joinToString(",")
            )
        }

        /**
         * Xuất âm thanh gốc sạch 24000 Hz trực tiếp từ `codec_decoder.onnx` không chồng lớp bộ lọc EQ gây méo pha:
         * 1. Lọc NaN/Inf.
         * 2. Trừ lệch trục DC (`DC offset removal`).
         * 3. Cắt khoảng lặng đầu/cuối dư thừa (giữ biên 25 ms sạch không cắt cụt phụ âm cuối).
         * 4. Chuẩn hóa biên độ an toàn `Peak Normalization` ở mức `0.90f`.
         * 5. Làm mượt `10 ms` đầu/cuối (`Linear Fade-in / Fade-out`) -> `ShortArray` (PCM 16-bit).
         */
        internal fun postProcessWaveformToPcm16(
            wav: FloatArray,
            sr: Int,
            clarityBoost: Boolean = false
        ): ShortArray {
            if (wav.isEmpty()) return ShortArray(0)

            // 1. Làm sạch NaN/Infinite và tính trung bình DC trên FloatArray thô từ codec_decoder.onnx
            var dcSum = 0.0
            for (i in wav.indices) {
                val v = wav[i]
                if (v.isNaN() || v.isInfinite()) {
                    wav[i] = 0f
                } else {
                    dcSum += v.toDouble()
                }
            }

            // 2. Trừ lệch trục DC (DC offset removal) — không làm méo pha sóng âm gốc
            val dcMean = dcSum / wav.size.toDouble()
            if (abs(dcMean) > 1e-7) {
                for (i in wav.indices) {
                    wav[i] = (wav[i].toDouble() - dcMean).toFloat()
                }
            }

            // Tạm tắt chuỗi bộ lọc EQ tăng trầm/giảm bổng phức tạp để giữ nguyên âm thanh gốc sạch không méo pha
            if (ENABLE_WARMTH_EQ && clarityBoost && sr >= 16_000) {
                applyThreeBandWarmthEqInPlace(wav, sr)
            }

            // Tính biên độ lớn nhất toàn đoạn
            var globalMaxAbs = 0f
            for (v in wav) {
                val a = abs(v)
                if (a > globalMaxAbs) globalMaxAbs = a
            }
            if (globalMaxAbs <= 1e-6f) return ShortArray(0)

            // 3. Cắt khoảng lặng đầu/cuối dư thừa
            val win = max(1, sr / 100) // cửa sổ 10 ms
            val nBlocks = wav.size / win
            var start = 0
            var end = wav.size
            if (nBlocks > 0) {
                val headThreshold = TRIM_THRESHOLD_LIN
                val tailThreshold = max(TAIL_TRIM_THRESHOLD_LIN, globalMaxAbs * 0.014f)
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
                    val keepTail = (sr * 0.035f).roundToInt() // 35 ms biên đuôi tự nhiên không cắt phụ âm cuối
                    start = max(0, firstActive * win - keepHead)
                    end = min(wav.size, (lastActive + 1) * win + keepTail)
                }
            }

            val len = (end - start).coerceAtLeast(0)
            if (len == 0) return ShortArray(0)

            // 4. Chuẩn hóa biên độ an toàn Peak Normalization ở mức 0.90f
            var maxAbs = 0f
            for (i in 0 until len) {
                val a = abs(wav[start + i])
                if (a > maxAbs) maxAbs = a
            }
            val peakDivisor = if (maxAbs > PEAK_CEILING) maxAbs / PEAK_CEILING else 1.0f

            // 5. Làm mượt 10 ms đầu/cuối mỗi câu (Linear Fade-in / Fade-out) -> ShortArray (PCM 16-bit)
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
         * Chuỗi Biquad EQ 3 dải chuẩn Audio EQ Cookbook ở 24000 Hz (tạm tắt mặc định theo ENABLE_WARMTH_EQ = false).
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

        /**
         * Đọc cấu hình chuẩn trực tiếp từ `config.json` trong thư mục model (nếu có),
         * dự phòng bằng `assets/vieneu_nano/config.json`.
         */
        fun loadConfig(context: Context, modelDir: File = VieNeuNanoModelManager.getModelDir(context)): Config {
            val localConfigFile = File(modelDir, FILE_CONFIG_JSON)
            val jsonText = if (localConfigFile.exists() && localConfigFile.isFile && localConfigFile.length() > 32L) {
                runCatching { localConfigFile.readText(Charsets.UTF_8) }.getOrNull()
            } else {
                null
            } ?: context.applicationContext.assets
                .open("vieneu_nano/config.json")
                .bufferedReader(Charsets.UTF_8)
                .use { it.readText() }
            return parseConfigJson(jsonText)
        }

        fun loadConfigFromAssets(context: Context): Config = loadConfig(context)

        internal fun parseConfigJson(jsonText: String): Config {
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

            val bosId = if (root.has("bos_id")) root.getInt("bos_id") else (vocabMap["<bos>"] ?: 1)
            val eosId = if (root.has("eos_id")) root.getInt("eos_id") else (vocabMap["<eos>"] ?: 2)
            val padId = if (root.has("pad_id")) root.getInt("pad_id") else (vocabMap["<pad>"] ?: 0)

            return Config(
                vocab = vocabMap,
                bosId = bosId,
                eosId = eosId,
                padId = padId,
                flowFps = root.optDouble("flow_fps", 15.625).toFloat(),
                sampleRate = root.optInt("sample_rate", DEFAULT_SAMPLE_RATE),
                cfgDefault = root.optDouble("cfg_default", DEFAULT_CFG.toDouble()).toFloat(),
                stepsDefault = root.optInt("steps_default", DEFAULT_MOBILE_STEPS),
                emotionTags = emotionMap
            )
        }

        /**
         * Ưu tiên nạp trực tiếp `null_spk` [192] và `null_style` [50, 256] từ tệp `constants.npz`
         * trong thư mục model (nếu tồn tại), dự phòng sang `assets/vieneu_nano/constants.json`.
         */
        private fun loadConstants(context: Context, modelDir: File): Pair<FloatArray, FloatArray> {
            val npzFile = File(modelDir, FILE_CONSTANTS_NPZ)
            if (npzFile.exists() && npzFile.isFile && npzFile.length() > 64L) {
                val fromNpz = runCatching { loadConstantsFromNpzFile(npzFile) }.getOrNull()
                if (fromNpz != null) {
                    runCatching { Log.i("VieNeuEngine", "Loaded unconditional null_spk & null_style from constants.npz") }
                    return fromNpz
                }
            }
            return loadConstantsFromAssets(context)
        }

        /**
         * Trình đọc NumPy `.npz` / `.npy` thuần Kotlin (không cần thư viện ngoài):
         * hỗ trợ chuẩn `.npy` v1.0 / v2.0 / v3.0 với kiểu dữ liệu `<f4` (float32), `<f8` (float64) và `<f2` (float16).
         */
        internal fun loadConstantsFromNpzFile(npzFile: File): Pair<FloatArray, FloatArray>? {
            var spk: FloatArray? = null
            var style: FloatArray? = null
            ZipInputStream(FileInputStream(npzFile).buffered()).use { zis ->
                while (true) {
                    val entry = zis.nextEntry ?: break
                    val name = entry.name.substringAfterLast('/')
                    when (name) {
                        "null_spk.npy", "null_spk" -> {
                            val bytes = zis.readBytes()
                            val parsed = parseNpyFloatArray(bytes)
                            if (parsed != null && parsed.size >= SPEAKER_EMB_DIM) {
                                spk = parsed.copyOf(SPEAKER_EMB_DIM)
                            }
                        }
                        "null_style.npy", "null_style" -> {
                            val bytes = zis.readBytes()
                            val parsed = parseNpyFloatArray(bytes)
                            if (parsed != null && parsed.size >= STYLE_LEN * STYLE_DIM) {
                                style = parsed.copyOf(STYLE_LEN * STYLE_DIM)
                            }
                        }
                    }
                    zis.closeEntry()
                }
            }
            val loadedSpk = spk ?: return null
            val loadedStyle = style ?: return null
            return loadedSpk to loadedStyle
        }

        internal fun parseNpyFloatArray(npyBytes: ByteArray): FloatArray? {
            if (npyBytes.size < 10) return null
            // Kiểm tra magic 6 byte "\x93NUMPY"
            if (npyBytes[0] != 0x93.toByte() ||
                npyBytes[1] != 'N'.code.toByte() ||
                npyBytes[2] != 'U'.code.toByte() ||
                npyBytes[3] != 'M'.code.toByte() ||
                npyBytes[4] != 'P'.code.toByte() ||
                npyBytes[5] != 'Y'.code.toByte()
            ) {
                return null
            }
            val major = npyBytes[6].toInt() and 0xFF
            val headerLen: Int
            val headerStart: Int
            if (major == 1) {
                headerLen = (npyBytes[8].toInt() and 0xFF) or ((npyBytes[9].toInt() and 0xFF) shl 8)
                headerStart = 10
            } else {
                if (npyBytes.size < 12) return null
                headerLen = (npyBytes[8].toInt() and 0xFF) or
                    ((npyBytes[9].toInt() and 0xFF) shl 8) or
                    ((npyBytes[10].toInt() and 0xFF) shl 16) or
                    ((npyBytes[11].toInt() and 0xFF) shl 24)
                headerStart = 12
            }
            val dataOffset = headerStart + headerLen
            if (dataOffset > npyBytes.size) return null

            val headerStr = String(npyBytes, headerStart, headerLen, Charsets.UTF_8)
            val descrMatch = Regex("'descr'\\s*:\\s*'([^']+)'").find(headerStr) ?: return null
            val descr = descrMatch.groupValues[1]
            val byteOrder = if (descr.startsWith(">")) ByteOrder.BIG_ENDIAN else ByteOrder.LITTLE_ENDIAN
            val payloadBytes = npyBytes.size - dataOffset
            val bb = ByteBuffer.wrap(npyBytes, dataOffset, payloadBytes).order(byteOrder)

            return when {
                descr.endsWith("f4") -> {
                    val count = payloadBytes / 4
                    FloatArray(count) { bb.float }
                }
                descr.endsWith("f8") -> {
                    val count = payloadBytes / 8
                    FloatArray(count) { bb.double.toFloat() }
                }
                descr.endsWith("f2") -> {
                    val count = payloadBytes / 2
                    FloatArray(count) { halfBitsToFloat(bb.short.toInt() and 0xFFFF) }
                }
                else -> null
            }
        }

        private fun halfBitsToFloat(hbits: Int): Float {
            val mant = hbits and 0x03FF
            val exp = hbits and 0x7C00
            val sign = (hbits and 0x8000) shl 16
            return when (exp) {
                0x7C00 -> java.lang.Float.intBitsToFloat(sign or 0x7F800000 or (mant shl 13))
                0 -> {
                    if (mant == 0) {
                        java.lang.Float.intBitsToFloat(sign)
                    } else {
                        var m = mant
                        var e = 113
                        while ((m and 0x0400) == 0) {
                            m = m shl 1
                            e -= 1
                        }
                        m = m and 0x03FF
                        java.lang.Float.intBitsToFloat(sign or (e shl 23) or (m shl 13))
                    }
                }
                else -> java.lang.Float.intBitsToFloat(sign or ((exp + 0x1C000) shl 13) or (mant shl 13))
            }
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
