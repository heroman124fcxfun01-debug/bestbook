package com.example.audio.vieneu

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import ai.onnxruntime.TensorInfo
import android.content.Context
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.nio.FloatBuffer
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.min

import java.nio.IntBuffer

data class ClonedVoiceDraft(
    val voiceData: VieNeuVoiceData,
    val sourceFileName: String,
    val durationSec: Float,
    val preferredSteps: Int = 12,
    val denoised: Boolean = true,
    val denoiseSummary: String = "",
    val noiseReductionDb: Float = 0f
)

data class ClonedTurboVoiceDraft(
    val voiceData: VieNeuTurboVoiceData,
    val sourceFileName: String,
    val durationSec: Float,
    val denoised: Boolean = true,
    val denoiseSummary: String = "",
    val noiseReductionDb: Float = 0f
)

/**
 * On-device Instant Voice Cloner for VieNeu-TTS v3 Nano (100% ONNX Runtime CPU, torch-free).
 *
 * Implements the exact `prepare_reference` pipeline from `v3nano.py`:
 * 1. Decode imported audio -> mono float32 (up to 30s).
 * 2. Extract 192-d speaker embedding via `speaker_encoder.onnx` (CAM++ on 16 kHz 80-mel Kaldi FBank + CMN).
 * 3. Extract 24-ch codec latent from first 5.0s @ 24 kHz via `codec_encoder.onnx`.
 * 4. Normalize with `latent_mean` / `latent_std` / `latent_scale` from `config.json`,
 *    group x6 via [groupLatent], crop to `min(floor(5.0 * flow_fps), ref_max_frames)`.
 * 5. Extract `[50, 256]` style tokens via `reference_encoder.onnx`.
 *
 * Sessions are released right after cloning so they consume zero RAM during normal audiobook reading.
 */
object VieNeuVoiceCloner {

    private const val ASSET_CONFIG_PATH = "vieneu_nano/config.json"
    private const val REF_SECONDS = 5.0f
    private const val MAX_REF_SECONDS = 30.0f
    private const val SPEAKER_EMB_DIM = 192
    private const val STYLE_TOKENS_SIZE = 50 * 256

    private data class CloneConfig(
        val latentMean: FloatArray,
        val latentStd: FloatArray,
        val latentScale: Float,
        val latentDim: Int,
        val group: Int,
        val flowFps: Float,
        val refMaxFrames: Int,
        val sampleRate: Int
    )

    @Volatile
    private var cachedConfig: CloneConfig? = null

    /**
     * Exact Kotlin equivalent of `v3nano.py` `_group_latent`:
     * `[1, C, T] -> pad T to multiple of g -> reshape(1, C, T/g, g).transpose(0, 1, 3, 2).reshape(1, C*g, T/g)`.
     *
     * Input [z] is flattened channels-first `[C * T]`.
     * Returns Pair(flattened `[C*g * T_grp]`, `T_grp`).
     */
    fun groupLatent(
        z: FloatArray,
        channels: Int,
        frames: Int,
        group: Int
    ): Pair<FloatArray, Int> {
        val rem = frames % group
        val paddedFrames = if (rem == 0) frames else frames + (group - rem)
        val tGrp = paddedFrames / group
        val outChannels = channels * group
        val out = FloatArray(outChannels * tGrp)

        for (c in 0 until channels) {
            val inChannelBase = c * frames
            for (k in 0 until group) {
                val outChannel = c * group + k
                val outChannelBase = outChannel * tGrp
                for (tg in 0 until tGrp) {
                    val srcT = tg * group + k
                    out[outChannelBase + tg] = if (srcT < frames) z[inChannelBase + srcT] else 0f
                }
            }
        }
        return out to tGrp
    }

    /**
     * Crops a channels-first `[channels, frames]` buffer to `[channels, min(frames, maxFrames)]`.
     */
    fun cropChannelsFirst(
        data: FloatArray,
        channels: Int,
        frames: Int,
        maxFrames: Int
    ): Pair<FloatArray, Int> {
        val keep = min(frames, maxFrames).coerceAtLeast(1)
        if (keep == frames) return data to frames
        val out = FloatArray(channels * keep)
        for (c in 0 until channels) {
            System.arraycopy(data, c * frames, out, c * keep, keep)
        }
        return out to keep
    }

    suspend fun cloneFromUri(
        context: Context,
        audioUri: Uri,
        voiceName: String,
        enableNoiseReduction: Boolean = true,
        preferredSteps: Int = VieNeuNanoOnnxEngine.DEFAULT_MOBILE_STEPS,
        onProgress: (statusText: String, progress: Float) -> Unit
    ): ClonedVoiceDraft = withContext(Dispatchers.IO) {
        val appContext = context.applicationContext
        val config = loadCloneConfig(appContext)
        val safeSteps = when {
            preferredSteps <= 8 -> 8
            preferredSteps <= 12 -> 12
            else -> 16
        }

        // 1. Ensure the 3 ONNX cloning encoders are downloaded (0.0 -> 0.48)
        if (!VieNeuNanoModelManager.areCloneModelsReady(appContext)) {
            VieNeuNanoModelManager.ensureCloneModelsDownloaded(appContext) { status, dlProg ->
                onProgress(status, (dlProg * 0.48f).coerceIn(0.02f, 0.48f))
            }
        }

        // 1b. Tự động nhận diện `denoiser.onnx` nếu đã có trong thư mục model, hoặc tải bổ sung khi bật lọc nhiễu
        val denoiserFile = VieNeuNanoModelManager.getModelFile(appContext, VieNeuNanoModelManager.FILE_DENOISER)
        val denoiserReady = if (denoiserFile.exists() && denoiserFile.isFile && denoiserFile.length() >= 16_384L) {
            true
        } else if (enableNoiseReduction) {
            VieNeuNanoModelManager.ensureDenoiserDownloadedOptional(appContext) { status, dlProg ->
                onProgress(status, (0.48f + dlProg * 0.10f).coerceIn(0.48f, 0.58f))
            }
        } else {
            false
        }

        // 2. Decode imported audio to mono float32 (up to 30s)
        onProgress("Đang giải mã tệp âm thanh...", 0.60f)
        val decoded = VieNeuAudioDecoder.decodeMonoAudio(appContext, audioUri, MAX_REF_SECONDS)
        if (decoded.durationSec < VieNeuAudioDecoder.MIN_CLONE_SECONDS) {
            throw IllegalArgumentException(
                "Tệp âm thanh quá ngắn (${String.format(java.util.Locale.US, "%.1f", decoded.durationSec)} giây). Hãy chọn đoạn ghi âm từ 3 đến 30 giây."
            )
        }
        var maxPeak = 0f
        for (s in decoded.samples) {
            val a = abs(s)
            if (a > maxPeak) maxPeak = a
        }
        if (maxPeak < 1e-4f) {
            throw IllegalArgumentException("Tệp âm thanh bị im lặng hoặc âm lượng quá nhỏ.")
        }

        val env = OrtEnvironment.getEnvironment()
        val sessionOpts = OrtSession.SessionOptions().apply {
            setIntraOpNumThreads(Runtime.getRuntime().availableProcessors().coerceIn(2, 4))
            setInterOpNumThreads(1)
            setOptimizationLevel(OrtSession.SessionOptions.OptLevel.ALL_OPT)
        }

        try {
            // 2a. Tự động lọc nhiễu bằng `denoiser.onnx` (nếu có trong thư mục model) trước khi qua codec_encoder & reference_encoder
            var workingSamples = decoded.samples
            var workingSr = decoded.sampleRate
            var usedNeuralDenoiser = false
            if (denoiserReady) {
                onProgress("Đang khử nhiễu âm thanh mẫu bằng denoiser.onnx (44.1 kHz)...", 0.65f)
                val denoiserPath = denoiserFile.absolutePath
                val denoisedPair = runCatching {
                    VieNeuOnnxDenoiser.denoise(
                        samples = workingSamples,
                        sampleRate = workingSr,
                        modelPath = denoiserPath,
                        env = env,
                        opts = sessionOpts
                    )
                }.getOrNull()
                if (denoisedPair != null && denoisedPair.first.isNotEmpty()) {
                    workingSamples = denoisedPair.first
                    workingSr = denoisedPair.second
                    usedNeuralDenoiser = true
                }
            }

            // 2b. Pre-clean reference audio (with real 90 Hz HPF + STFT Wiener noise suppression when ON,
            // or untouched raw audio normalization when OFF)
            onProgress(
                if (enableNoiseReduction) {
                    "Đang lọc ồn phổ tần (Wiener DSP) & cân bằng âm lượng..."
                } else {
                    "Đang giữ nguyên âm sắc gốc & cân bằng âm lượng..."
                },
                0.70f
            )
            val precleanRes = VieNeuAudioDecoder.precleanReferenceAudioWithStats(
                samples = workingSamples,
                sampleRate = workingSr,
                enableNoiseReduction = enableNoiseReduction
            )
            val cleanedSamples = precleanRes.samples

            // 3. Extract 192-d speaker embedding via CAM++ (speaker_encoder.onnx)
            // Quality tiers based on selected cloning steps (8 / 12 / 16):
            // - 8 steps: 1 fast window (4.5s)
            // - 12 steps: 2-window averaged & L2-normalized embedding (5.5s) for smoother stability
            // - 16 steps: 3-window averaged & L2-normalized embedding (6.5s) for richest speaker fidelity
            val speakerWindowCount = when (safeSteps) {
                8 -> 1
                12 -> 2
                else -> 3
            }
            val styleWindowSec = when (safeSteps) {
                8 -> 4.5f
                12 -> 5.5f
                else -> 6.5f
            }
            val styleWindowCount = if (safeSteps >= 16) 2 else 1

            onProgress("Đang trích xuất đặc trưng giọng nói ($safeSteps bước • ${speakerWindowCount} phân đoạn)...", 0.76f)
            val wav16k = VieNeuAudioDecoder.resample(
                cleanedSamples,
                workingSr,
                VieNeuAudioDecoder.CAMPLUS_SAMPLE_RATE
            )
            val speakerWindows16k = VieNeuAudioDecoder.extractTopSpeechWindows(
                samples = wav16k,
                sampleRate = VieNeuAudioDecoder.CAMPLUS_SAMPLE_RATE,
                windowSec = styleWindowSec,
                maxWindows = speakerWindowCount
            )
            val speakerEmb = averageNormalizedVectors(
                speakerWindows16k.map { win -> runSpeakerEncoder(appContext, env, sessionOpts, win) },
                SPEAKER_EMB_DIM
            )

            // 4. Resample cleaned speech to 24 kHz, extract top speech window(s) & run codec_encoder + reference_encoder
            onProgress("Đang phân tích ngữ điệu & âm sắc 24 kHz ($safeSteps bước)...", 0.84f)
            val wav24kFull = VieNeuAudioDecoder.resample(
                cleanedSamples,
                workingSr,
                config.sampleRate
            )
            val styleWindows24k = VieNeuAudioDecoder.extractTopSpeechWindows(
                samples = wav24kFull,
                sampleRate = config.sampleRate,
                windowSec = styleWindowSec,
                maxWindows = styleWindowCount
            )

            val styleTokenList = ArrayList<FloatArray>(styleWindows24k.size)
            val maxCropFrames = min(floor(styleWindowSec * config.flowFps).toInt(), config.refMaxFrames)
            val groupedChannels = config.latentDim * config.group

            styleWindows24k.forEachIndexed { idx, wav24k ->
                if (idx == 0) {
                    onProgress("Đang tổng hợp token phong cách giọng đọc ($safeSteps bước)...", 0.90f)
                } else {
                    onProgress("Đang tinh chỉnh chi tiết ngữ điệu nâng cao (16 bước)...", 0.95f)
                }
                val (muFlat, muFrames) = runCodecEncoder(appContext, env, sessionOpts, wav24k, config.latentDim)
                val normalized = FloatArray(muFlat.size)
                for (c in 0 until config.latentDim) {
                    val mean = config.latentMean[c]
                    val std = config.latentStd[c].takeIf { abs(it) > 1e-6f } ?: 1f
                    val scale = config.latentScale
                    val base = c * muFrames
                    for (t in 0 until muFrames) {
                        normalized[base + t] = ((muFlat[base + t] - mean) / std) * scale
                    }
                }

                val (grouped, groupedFrames) = groupLatent(
                    z = normalized,
                    channels = config.latentDim,
                    frames = muFrames,
                    group = config.group
                )
                val (refCropped, refFrames) = cropChannelsFirst(
                    data = grouped,
                    channels = groupedChannels,
                    frames = groupedFrames,
                    maxFrames = maxCropFrames
                )
                styleTokenList.add(
                    runReferenceEncoder(
                        context = appContext,
                        env = env,
                        opts = sessionOpts,
                        refData = refCropped,
                        refChannels = groupedChannels,
                        refFrames = refFrames
                    )
                )
            }
            val styleTokens = averageFloatArrays(styleTokenList, STYLE_TOKENS_SIZE)

            val dbLabel = String.format(java.util.Locale.US, "%.1f", precleanRes.estimatedNoiseReductionDb)
            val denoiseSummary = when {
                enableNoiseReduction && usedNeuralDenoiser -> "Lọc ồn AI + DSP (-${dbLabel} dB nhiễu)"
                enableNoiseReduction -> "Lọc ồn phổ tần DSP (-${dbLabel} dB nhiễu)"
                else -> "Giữ âm thanh gốc (tắt lọc ồn)"
            }

            val cleanName = voiceName.trim().ifBlank {
                decoded.displayName.substringBeforeLast('.').ifBlank { "Giọng tự tạo" }
            }
            val voiceMeta = VieNeuVoiceMeta(
                name = cleanName,
                description = "Giọng tự tạo • ${safeSteps} bước • $denoiseSummary",
                gender = "custom",
                refSeconds = decoded.durationSec,
                isDefault = false,
                isCustom = true,
                preferredSteps = safeSteps,
                denoised = enableNoiseReduction
            )
            onProgress("Hoàn tất tạo giọng ($safeSteps bước • $denoiseSummary)!", 1.0f)

            ClonedVoiceDraft(
                voiceData = VieNeuVoiceData(
                    meta = voiceMeta,
                    speakerEmb = speakerEmb,
                    styleTokens = styleTokens
                ),
                sourceFileName = decoded.displayName,
                durationSec = decoded.durationSec,
                preferredSteps = safeSteps,
                denoised = enableNoiseReduction,
                denoiseSummary = denoiseSummary,
                noiseReductionDb = precleanRes.estimatedNoiseReductionDb
            )
        } finally {
            runCatching { sessionOpts.close() }
        }
    }

    /**
     * Exact Kotlin port of `OnnxV3LiteEngine.prepare_reference` + `_encode_ref_wav` for **VieNeu-TTS v3 Turbo (48 kHz)**:
     * 1. Ensure `speaker_encoder.onnx` + `moss_audio_tokenizer_encode.onnx` (+ `.data`) are downloaded.
     * 2. Decode imported audio -> mono float32 (up to 8.0s per `_MAX_REF_SECONDS = 8.0`).
     * 3. Optional `denoiser.onnx` + Wiener DSP pre-clean.
     * 4. Extract 192-d speaker embedding via `speaker_encoder.onnx` (16 kHz CAM++).
     * 5. Resample to 48 kHz, zero-pad to whole MOSS frames (`3840` samples/frame),
     *    encode stereo `[1, 2, N]` via `moss_audio_tokenizer_encode.onnx`, slice `[:n_frames]`,
     *    and strip trailing encoder pad frame (`code[0] == 455`).
     */
    suspend fun cloneTurboFromUri(
        context: Context,
        audioUri: Uri,
        voiceName: String,
        enableNoiseReduction: Boolean = true,
        onProgress: (statusText: String, progress: Float) -> Unit
    ): ClonedTurboVoiceDraft = withContext(Dispatchers.IO) {
        val appContext = context.applicationContext
        if (!VieNeuTurboModelManager.areCloneModelsReady(appContext)) {
            VieNeuTurboModelManager.ensureCloneModelsDownloaded(appContext) { status, dlProg ->
                onProgress(status, (dlProg * 0.48f).coerceIn(0.02f, 0.48f))
            }
        }

        val denoiserFile = VieNeuNanoModelManager.getModelFile(appContext, VieNeuNanoModelManager.FILE_DENOISER)
        val denoiserReady = if (denoiserFile.exists() && denoiserFile.isFile && denoiserFile.length() >= 16_384L) {
            true
        } else if (enableNoiseReduction) {
            VieNeuNanoModelManager.ensureDenoiserDownloadedOptional(appContext) { status, dlProg ->
                onProgress(status, (0.48f + dlProg * 0.10f).coerceIn(0.48f, 0.58f))
            }
        } else {
            false
        }

        onProgress("Đang giải mã tệp âm thanh mẫu (tối đa 8 giây)...", 0.62f)
        val decoded = VieNeuAudioDecoder.decodeMonoAudio(appContext, audioUri, 8.0f)
        if (decoded.durationSec < VieNeuAudioDecoder.MIN_CLONE_SECONDS) {
            throw IllegalArgumentException(
                "Tệp âm thanh quá ngắn (${String.format(java.util.Locale.US, "%.1f", decoded.durationSec)} giây). Hãy chọn đoạn ghi âm từ 3 đến 8 giây."
            )
        }
        var maxPeak = 0f
        for (s in decoded.samples) {
            val a = abs(s)
            if (a > maxPeak) maxPeak = a
        }
        if (maxPeak < 1e-4f) {
            throw IllegalArgumentException("Tệp âm thanh bị im lặng hoặc âm lượng quá nhỏ.")
        }

        val env = OrtEnvironment.getEnvironment()
        val sessionOpts = OrtSession.SessionOptions().apply {
            setIntraOpNumThreads(Runtime.getRuntime().availableProcessors().coerceIn(2, 4))
            setInterOpNumThreads(1)
            setOptimizationLevel(OrtSession.SessionOptions.OptLevel.ALL_OPT)
        }

        try {
            var workingSamples = decoded.samples
            var workingSr = decoded.sampleRate
            var usedNeuralDenoiser = false
            if (denoiserReady) {
                onProgress("Đang khử nhiễu âm thanh mẫu bằng denoiser.onnx...", 0.68f)
                val denoisedPair = runCatching {
                    VieNeuOnnxDenoiser.denoise(
                        samples = workingSamples,
                        sampleRate = workingSr,
                        modelPath = denoiserFile.absolutePath,
                        env = env,
                        opts = sessionOpts
                    )
                }.getOrNull()
                if (denoisedPair != null && denoisedPair.first.isNotEmpty()) {
                    workingSamples = denoisedPair.first
                    workingSr = denoisedPair.second
                    usedNeuralDenoiser = true
                }
            }

            onProgress(
                if (enableNoiseReduction) "Đang lọc ồn & cân bằng âm lượng..." else "Đang cân bằng âm lượng gốc...",
                0.74f
            )
            val precleanRes = VieNeuAudioDecoder.precleanReferenceAudioWithStats(
                samples = workingSamples,
                sampleRate = workingSr,
                enableNoiseReduction = enableNoiseReduction
            )
            val cleanedSamples = precleanRes.samples

            onProgress("Đang trích xuất đặc trưng giọng nói 192-d...", 0.80f)
            val wav16k = VieNeuAudioDecoder.resample(
                cleanedSamples,
                workingSr,
                VieNeuAudioDecoder.CAMPLUS_SAMPLE_RATE
            )
            val spkPath = VieNeuTurboModelManager.resolveSpeakerEncoderFile(appContext).absolutePath
            val speakerEmb = runSpeakerEncoderFromPath(spkPath, env, sessionOpts, wav16k)

            onProgress("Đang mã hóa âm sắc 48 kHz (MOSS Audio Codec)...", 0.90f)
            val wav48kRaw = VieNeuAudioDecoder.resample(
                cleanedSamples,
                workingSr,
                VieNeuTurboOnnxEngine.SAMPLE_RATE
            )
            val wav48kPadded = VieNeuTurboOnnxEngine.padToCodecFrame(wav48kRaw, VieNeuTurboOnnxEngine.SAMPLE_RATE)
            val nFrames = wav48kPadded.size / VieNeuTurboOnnxEngine.CODEC_SAMPLES_PER_FRAME
            val mossEncPath = VieNeuTurboModelManager.getModelFile(
                appContext,
                VieNeuTurboModelManager.FILE_MOSS_ENCODE
            ).absolutePath
            val (rawCodes, actualFrames) = runMossCodecEncoder(
                modelPath = mossEncPath,
                env = env,
                opts = sessionOpts,
                wav48kPadded = wav48kPadded,
                targetFrames = nFrames
            )
            val (cleanCodes, cleanFrames) = VieNeuTurboVoiceRepository.stripEncoderPadFrame(
                rawCodes,
                actualFrames,
                VieNeuTurboVoiceData.DEFAULT_N_VQ
            )

            val dbLabel = String.format(java.util.Locale.US, "%.1f", precleanRes.estimatedNoiseReductionDb)
            val denoiseSummary = when {
                enableNoiseReduction && usedNeuralDenoiser -> "Lọc ồn AI + DSP (-${dbLabel} dB)"
                enableNoiseReduction -> "Lọc ồn DSP (-${dbLabel} dB)"
                else -> "Âm thanh gốc"
            }
            val cleanName = voiceName.trim().ifBlank {
                decoded.displayName.substringBeforeLast('.').ifBlank { "Giọng Turbo" }
            }
            val meta = VieNeuVoiceMeta(
                name = cleanName,
                description = "Giọng Turbo 48kHz • $denoiseSummary",
                gender = "custom",
                refSeconds = decoded.durationSec,
                isDefault = false,
                isCustom = true,
                denoised = enableNoiseReduction
            )
            onProgress("Hoàn tất nhân bản giọng Turbo 48 kHz!", 1.0f)
            ClonedTurboVoiceDraft(
                voiceData = VieNeuTurboVoiceData(
                    meta = meta,
                    speakerEmb = speakerEmb,
                    refCodes = cleanCodes,
                    refFrames = cleanFrames,
                    nVq = VieNeuTurboVoiceData.DEFAULT_N_VQ
                ),
                sourceFileName = decoded.displayName,
                durationSec = decoded.durationSec,
                denoised = enableNoiseReduction,
                denoiseSummary = denoiseSummary,
                noiseReductionDb = precleanRes.estimatedNoiseReductionDb
            )
        } finally {
            runCatching { sessionOpts.close() }
        }
    }

    private fun runMossCodecEncoder(
        modelPath: String,
        env: OrtEnvironment,
        opts: OrtSession.SessionOptions,
        wav48kPadded: FloatArray,
        targetFrames: Int
    ): Pair<IntArray, Int> {
        val nSamples = wav48kPadded.size
        // Exact mirror of onnx_runtime_lite.py: stereo = np.stack([wav, wav])[None] -> (1, 2, n)
        val stereo = FloatArray(2 * nSamples)
        System.arraycopy(wav48kPadded, 0, stereo, 0, nSamples)
        System.arraycopy(wav48kPadded, 0, stereo, nSamples, nSamples)

        env.createSession(modelPath, opts).use { session ->
            val wavTensor = OnnxTensor.createTensor(
                env,
                FloatBuffer.wrap(stereo),
                longArrayOf(1L, 2L, nSamples.toLong())
            )
            val lenTensor = OnnxTensor.createTensor(
                env,
                IntBuffer.wrap(intArrayOf(nSamples)),
                longArrayOf(1L)
            )
            wavTensor.use { wt ->
                lenTensor.use { lt ->
                    session.run(mapOf("waveform" to wt, "input_lengths" to lt)).use { result ->
                        val outTensor = result[0] as OnnxTensor
                        val outShape = outTensor.info.shape
                        val nVq = if (outShape.size >= 3) outShape[2].toInt() else VieNeuTurboVoiceData.DEFAULT_N_VQ
                        val returnedFrames = if (outShape.size >= 3) outShape[1].toInt() else targetFrames
                        val keepFrames = min(targetFrames, returnedFrames).coerceAtLeast(1)
                        val count = keepFrames * nVq
                        val codes = IntArray(count)
                        when (outTensor.info.type) {
                            ai.onnxruntime.OnnxJavaType.INT64 -> {
                                val lb = outTensor.longBuffer
                                lb.rewind()
                                for (i in 0 until min(count, lb.remaining())) {
                                    codes[i] = lb.get().toInt()
                                }
                            }
                            ai.onnxruntime.OnnxJavaType.INT32 -> {
                                val ib = outTensor.intBuffer
                                ib.rewind()
                                ib.get(codes, 0, min(count, ib.remaining()))
                            }
                            else -> {
                                val fb = outTensor.floatBuffer
                                fb.rewind()
                                for (i in 0 until min(count, fb.remaining())) {
                                    codes[i] = fb.get().toInt()
                                }
                            }
                        }
                        return codes to keepFrames
                    }
                }
            }
        }
    }

    private fun averageNormalizedVectors(vectors: List<FloatArray>, dim: Int): FloatArray {
        if (vectors.isEmpty()) return FloatArray(dim)
        if (vectors.size == 1) return vectors[0].copyOf(dim)
        val out = FloatArray(dim)
        var normBeforeAvg = 0.0
        for (v in vectors) {
            var n2 = 0.0
            for (i in 0 until min(dim, v.size)) n2 += v[i].toDouble() * v[i].toDouble()
            normBeforeAvg += kotlin.math.sqrt(n2)
            for (i in 0 until min(dim, v.size)) {
                out[i] += v[i]
            }
        }
        val avgNorm = (normBeforeAvg / vectors.size.toDouble()).coerceAtLeast(1e-6)
        var outNormSq = 0.0
        for (i in 0 until dim) {
            out[i] /= vectors.size.toFloat()
            outNormSq += out[i].toDouble() * out[i].toDouble()
        }
        val outNorm = kotlin.math.sqrt(outNormSq)
        if (outNorm > 1e-6) {
            val scale = (avgNorm / outNorm).toFloat()
            for (i in 0 until dim) out[i] *= scale
        }
        return out
    }

    private fun averageFloatArrays(arrays: List<FloatArray>, size: Int): FloatArray {
        if (arrays.isEmpty()) return FloatArray(size)
        if (arrays.size == 1) return arrays[0].copyOf(size)
        val out = FloatArray(size)
        val inv = 1f / arrays.size.toFloat()
        for (arr in arrays) {
            val limit = min(size, arr.size)
            for (i in 0 until limit) {
                out[i] += arr[i] * inv
            }
        }
        return out
    }

    private fun runSpeakerEncoder(
        context: Context,
        env: OrtEnvironment,
        opts: OrtSession.SessionOptions,
        wav16k: FloatArray
    ): FloatArray {
        val modelPath = VieNeuNanoModelManager.getModelFile(context, VieNeuNanoModelManager.FILE_SPEAKER_ENCODER).absolutePath
        return runSpeakerEncoderFromPath(modelPath, env, opts, wav16k)
    }

    private fun runSpeakerEncoderFromPath(
        modelPath: String,
        env: OrtEnvironment,
        opts: OrtSession.SessionOptions,
        wav16k: FloatArray
    ): FloatArray {
        env.createSession(modelPath, opts).use { session ->
            val inputName = session.inputNames.first()
            val tensorInfo = session.inputInfo[inputName]?.info as? TensorInfo
            val shape = tensorInfo?.shape

            val inputTensor = if (shape != null && shape.size == 2) {
                // Direct waveform encoder [1, N]
                OnnxTensor.createTensor(
                    env,
                    FloatBuffer.wrap(wav16k),
                    longArrayOf(1L, wav16k.size.toLong())
                )
            } else {
                // Standard CAM++ 80-mel Kaldi FBank with utterance CMN
                val (fbank, numFrames) = VieNeuAudioDecoder.computeKaldi80MelFbank(wav16k)
                val isChannelsFirst = shape != null && shape.size == 3 && shape[1] == 80L && shape[2] != 80L
                if (isChannelsFirst) {
                    val transposed = FloatArray(80 * numFrames)
                    for (t in 0 until numFrames) {
                        for (m in 0 until 80) {
                            transposed[m * numFrames + t] = fbank[t * 80 + m]
                        }
                    }
                    OnnxTensor.createTensor(
                        env,
                        FloatBuffer.wrap(transposed),
                        longArrayOf(1L, 80L, numFrames.toLong())
                    )
                } else {
                    OnnxTensor.createTensor(
                        env,
                        FloatBuffer.wrap(fbank),
                        longArrayOf(1L, numFrames.toLong(), 80L)
                    )
                }
            }

            inputTensor.use { tensor ->
                session.run(mapOf(inputName to tensor)).use { result ->
                    val outTensor = result[0] as OnnxTensor
                    val raw = extractFloatArray(outTensor)
                    if (raw.size < SPEAKER_EMB_DIM) {
                        throw IllegalStateException("speaker_encoder.onnx trả về vector kích thước không hợp lệ (${raw.size}).")
                    }
                    return raw.copyOf(SPEAKER_EMB_DIM)
                }
            }
        }
    }

    private fun runCodecEncoder(
        context: Context,
        env: OrtEnvironment,
        opts: OrtSession.SessionOptions,
        wav24k: FloatArray,
        expectedChannels: Int
    ): Pair<FloatArray, Int> {
        val modelPath = VieNeuNanoModelManager.getModelFile(context, VieNeuNanoModelManager.FILE_CODEC_ENCODER).absolutePath
        env.createSession(modelPath, opts).use { session ->
            val inputName = session.inputNames.first()
            OnnxTensor.createTensor(
                env,
                FloatBuffer.wrap(wav24k),
                longArrayOf(1L, 1L, wav24k.size.toLong())
            ).use { wavTensor ->
                session.run(mapOf(inputName to wavTensor)).use { result ->
                    val outTensor = result[0] as OnnxTensor
                    val outShape = outTensor.info.shape
                    val raw = extractFloatArray(outTensor)
                    val frames = when {
                        outShape.size == 3 && outShape[1].toInt() == expectedChannels -> outShape[2].toInt()
                        outShape.size == 3 && outShape[2].toInt() == expectedChannels -> {
                            // Transpose [1, T, C] -> [1, C, T] just in case
                            val tLen = outShape[1].toInt()
                            val transposed = FloatArray(expectedChannels * tLen)
                            for (t in 0 until tLen) {
                                for (c in 0 until expectedChannels) {
                                    transposed[c * tLen + t] = raw[t * expectedChannels + c]
                                }
                            }
                            return transposed to tLen
                        }
                        else -> raw.size / expectedChannels
                    }
                    if (frames <= 0) {
                        throw IllegalStateException("codec_encoder.onnx không trả về khung latent hợp lệ.")
                    }
                    return raw.copyOf(expectedChannels * frames) to frames
                }
            }
        }
    }

    private fun runReferenceEncoder(
        context: Context,
        env: OrtEnvironment,
        opts: OrtSession.SessionOptions,
        refData: FloatArray,
        refChannels: Int,
        refFrames: Int
    ): FloatArray {
        val modelPath = VieNeuNanoModelManager.getModelFile(context, VieNeuNanoModelManager.FILE_REFERENCE_ENCODER).absolutePath
        env.createSession(modelPath, opts).use { session ->
            val refTensor = OnnxTensor.createTensor(
                env,
                FloatBuffer.wrap(refData),
                longArrayOf(1L, refChannels.toLong(), refFrames.toLong())
            )
            val maskArray = arrayOf(BooleanArray(refFrames) { true })
            val maskTensor = OnnxTensor.createTensor(env, maskArray)

            refTensor.use { rt ->
                maskTensor.use { mt ->
                    session.run(mapOf("ref" to rt, "ref_mask" to mt)).use { result ->
                        val outTensor = result[0] as OnnxTensor
                        val raw = extractFloatArray(outTensor)
                        if (raw.size < STYLE_TOKENS_SIZE) {
                            throw IllegalStateException("reference_encoder.onnx trả về style kích thước không hợp lệ (${raw.size}).")
                        }
                        return raw.copyOf(STYLE_TOKENS_SIZE)
                    }
                }
            }
        }
    }

    private fun extractFloatArray(tensor: OnnxTensor): FloatArray {
        val fb = tensor.floatBuffer
        val out = FloatArray(fb.remaining())
        fb.get(out)
        return out
    }

    fun clearConfigCache() {
        cachedConfig = null
    }

    private fun loadCloneConfig(context: Context): CloneConfig {
        cachedConfig?.let { return it }
        synchronized(this) {
            cachedConfig?.let { return it }
            val syncedConfigFile = VieNeuNanoModelManager.getModelFile(
                context.applicationContext,
                VieNeuNanoModelManager.FILE_CONFIG_JSON
            )
            val jsonText = if (syncedConfigFile.exists() && syncedConfigFile.isFile && syncedConfigFile.length() > 32L) {
                runCatching { syncedConfigFile.readText(Charsets.UTF_8) }.getOrNull()
            } else {
                null
            } ?: context.applicationContext.assets
                .open(ASSET_CONFIG_PATH)
                .bufferedReader(Charsets.UTF_8)
                .use { it.readText() }
            val root = JSONObject(jsonText)
            val meanArr = root.getJSONArray("latent_mean")
            val stdArr = root.getJSONArray("latent_std")
            val mean = FloatArray(meanArr.length()) { idx -> meanArr.getDouble(idx).toFloat() }
            val std = FloatArray(stdArr.length()) { idx -> stdArr.getDouble(idx).toFloat() }
            val cfg = CloneConfig(
                latentMean = mean,
                latentStd = std,
                latentScale = root.optDouble("latent_scale", 0.25).toFloat(),
                latentDim = root.optInt("latent_dim", 24),
                group = root.optInt("group", 6),
                flowFps = root.optDouble("flow_fps", 15.625).toFloat(),
                refMaxFrames = root.optInt("ref_max_frames", 140),
                sampleRate = root.optInt("sample_rate", 24000)
            )
            cachedConfig = cfg
            return cfg
        }
    }
}
