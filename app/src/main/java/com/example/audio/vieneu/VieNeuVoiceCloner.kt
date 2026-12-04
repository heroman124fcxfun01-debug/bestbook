package com.example.audio.vieneu

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import ai.onnxruntime.TensorInfo
import android.content.Context
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.nio.FloatBuffer
import java.nio.IntBuffer
import java.util.Locale
import kotlin.math.abs
import kotlin.math.min

// ==================== PHẦN 5: GIỌNG ĐỌC OFFLINE VIENEU-TTS (Engine ONNX, bảng âm vị G2P, trình phát & highlight) ====================

data class ClonedTurboVoiceDraft(
    val voiceData: VieNeuTurboVoiceData,
    val sourceFileName: String,
    val durationSec: Float,
    val denoised: Boolean = true,
    val denoiseSummary: String = "",
    val noiseReductionDb: Float = 0f
)

/**
 * On-device Instant Voice Cloner for **VieNeu-TTS v3 Turbo (48 kHz)** (100% ONNX Runtime CPU).
 *
 * Exact Kotlin port of `OnnxV3LiteEngine.prepare_reference` + `_encode_ref_wav`:
 * 1. Ensure `speaker_encoder.onnx` + `moss_audio_tokenizer_encode.onnx` (+ `.data`) are downloaded.
 * 2. Decode imported audio -> mono float32 (up to 8.0s per `_MAX_REF_SECONDS = 8.0`).
 * 3. Optional `denoiser.onnx` + Wiener DSP pre-clean.
 * 4. Extract 192-d speaker embedding via `speaker_encoder.onnx` (16 kHz CAM++ 80-mel Kaldi FBank + CMN).
 * 5. Resample to 48 kHz, zero-pad to whole MOSS frames (`3840` samples/frame),
 *    encode stereo `[1, 2, N]` via `moss_audio_tokenizer_encode.onnx`, slice `[:n_frames]`,
 *    and strip trailing encoder pad frame (`code[0] == 455`).
 *
 * Sessions are released immediately after cloning so they consume zero RAM during normal audiobook reading.
 */
object VieNeuVoiceCloner {

    private const val MAX_REF_SECONDS = 8.0f
    private const val SPEAKER_EMB_DIM = 192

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

        val denoiserReady = if (VieNeuTurboModelManager.isDenoiserReady(appContext)) {
            true
        } else if (enableNoiseReduction) {
            VieNeuTurboModelManager.ensureDenoiserDownloadedOptional(appContext) { status, dlProg ->
                onProgress(status, (0.48f + dlProg * 0.10f).coerceIn(0.48f, 0.58f))
            }
        } else {
            false
        }
        val denoiserFile = VieNeuTurboModelManager.resolveDenoiserFile(appContext)

        onProgress("Đang giải mã tệp âm thanh mẫu (tối đa 8 giây)...", 0.62f)
        val decoded = VieNeuAudioDecoder.decodeMonoAudio(appContext, audioUri, MAX_REF_SECONDS)
        if (decoded.durationSec < VieNeuAudioDecoder.MIN_CLONE_SECONDS) {
            throw IllegalArgumentException(
                "Tệp âm thanh quá ngắn (${String.format(Locale.US, "%.1f", decoded.durationSec)} giây). Hãy chọn đoạn ghi âm từ 3 đến 8 giây."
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
            setIntraOpNumThreads((Runtime.getRuntime().availableProcessors() / 2).coerceIn(2, 4))
            setInterOpNumThreads(1)
            setExecutionMode(OrtSession.SessionOptions.ExecutionMode.SEQUENTIAL)
            setOptimizationLevel(OrtSession.SessionOptions.OptLevel.ALL_OPT)
            runCatching {
                addConfigEntry("session.intra_op.allow_spinning", "0")
                addConfigEntry("session.inter_op.allow_spinning", "0")
            }
        }

        try {
            var workingSamples = decoded.samples
            var workingSr = decoded.sampleRate
            var usedNeuralDenoiser = false
            if (denoiserReady && denoiserFile.isFile) {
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

            val dbLabel = String.format(Locale.US, "%.1f", precleanRes.estimatedNoiseReductionDb)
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
                OnnxTensor.createTensor(
                    env,
                    FloatBuffer.wrap(wav16k),
                    longArrayOf(1L, wav16k.size.toLong())
                )
            } else {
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

    private fun extractFloatArray(tensor: OnnxTensor): FloatArray {
        val fb = tensor.floatBuffer
        if (fb != null) {
            fb.rewind()
            val arr = FloatArray(fb.remaining())
            fb.get(arr)
            return arr
        }
        val out = ArrayList<Float>(1024)
        fun flatten(v: Any?) {
            when (v) {
                is FloatArray -> for (x in v) out.add(x)
                is Array<*> -> for (item in v) flatten(item)
                is Number -> out.add(v.toFloat())
            }
        }
        flatten(tensor.value)
        return out.toFloatArray()
    }
}
