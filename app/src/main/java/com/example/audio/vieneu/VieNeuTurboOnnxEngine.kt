package com.example.audio.vieneu

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.content.Context
import android.util.Log
import org.json.JSONObject
import java.io.File
import java.io.FileInputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.nio.IntBuffer
import java.nio.LongBuffer
import java.util.ArrayDeque
import java.util.Random
import java.util.zip.ZipInputStream
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sqrt

// ==================== PHẦN 5: GIỌNG ĐỌC OFFLINE VIENEU-TTS (Engine ONNX, bảng âm vị G2P, trình phát & highlight) ====================

/**
 * Pure-Kotlin ONNX Runtime CPU inference engine for **VieNeu-TTS v3 Turbo (48 kHz)**,
 * faithfully ported line-by-line from `src/vieneu/_v3_turbo_engine/onnx_runtime_lite.py`,
 * `rep_history.py`, and `vieneu_utils/core_utils.py`.
 *
 * Verified ONNX graphs (loaded from `filesDir/vieneu_turbo_models/`):
 * 1. `vieneu_prefill.onnx` (+ `vieneu_backbone_shared.data`): prompt prefill -> hidden + L-layer KV cache
 * 2. `vieneu_decode_step.onnx` (+ `vieneu_backbone_shared.data`): single-frame autoregressive backbone step
 * 3. `vieneu_acoustic_cached.onnx`: L_loc-layer cached 16-RVQ acoustic head + EOS slot
 * 4. `moss_audio_tokenizer_decode_full.onnx` (+ `moss_audio_tokenizer_decode_shared.data`): 12.5 fps -> 48 kHz audio
 * 5. `vieneu_v3_heads.npz`: tied `text_emb`, `audio_emb`, and `xvec_proj` (`xvec_w`, `xvec_b`, `xvec_ln_w`, `xvec_ln_b`, `xvec_ln_eps`)
 */
class VieNeuTurboOnnxEngine(private val appContext: Context) : AutoCloseable {

    data class Config(
        val nVq: Int,
        val hiddenSize: Int,
        val numHiddenLayers: Int,
        val localNumHiddenLayers: Int,
        val localNumAttentionHeads: Int,
        val audioPadTokenId: Int,
        val textPromptStartTokenId: Int,
        val textPromptEndTokenId: Int,
        val speechGenerationStartTokenId: Int,
        val speechGenerationEndTokenId: Int,
        val audioRefSlotTokenId: Int,
        val textVocabSize: Int,
        val defaultStyleTokenId: Int,
        val useSpeakerEmbedding: Boolean,
        val speakerEmbeddingDim: Int,
        val sampleRate: Int
    ) {
        val localHeadDim: Int get() = hiddenSize / localNumAttentionHeads
    }

    internal data class NpyArray(
        val shape: IntArray,
        val data: FloatArray
    )

    internal class HeadsWeights(
        val textEmb: FloatArray,           // [Vt * H]
        val textVocab: Int,
        val audioEmb: Array<FloatArray>,   // [nVq][Va * H]
        val audioVocab: Int,
        val hiddenSize: Int,
        val xvecW: FloatArray?,            // [H * spkDim]
        val xvecB: FloatArray?,            // [H]
        val xvecLnW: FloatArray?,          // [H]
        val xvecLnB: FloatArray?,          // [H]
        val xvecLnEps: Float,
        val speakerDim: Int
    )

    /**
     * Exact Kotlin port of `rep_history.py` (`RepetitionHistory` + `_ChannelWindow`).
     * Sliding-window per-codebook token tracker to break local repetition loops without
     * over-penalizing valid repeated silence/vowel codes on long chunks.
     */
    internal class RepetitionHistory(nChannels: Int, private val window: Int = DEFAULT_REP_WINDOW) {
        private val seenCounts: Array<HashMap<Int, Int>> = Array(nChannels) { HashMap(64) }
        private val orderQueues: Array<ArrayDeque<Int>> = Array(nChannels) { ArrayDeque(window.coerceAtLeast(16)) }

        fun add(ch: Int, code: Int) {
            val map = seenCounts[ch]
            map[code] = (map[code] ?: 0) + 1
            if (window > 0) {
                val q = orderQueues[ch]
                q.addLast(code)
                if (q.size > window) {
                    val old = q.removeFirst()
                    val prevCount = map[old] ?: 0
                    if (prevCount <= 1) {
                        map.remove(old)
                    } else {
                        map[old] = prevCount - 1
                    }
                }
            }
        }

        fun seenKeys(ch: Int): Set<Int> = seenCounts[ch].keys
    }

    internal data class BabbleCheckResult(
        val suspect: Boolean,
        val syllables: Int,
        val bursts: Int,
        val nFrames: Int
    )

    private var ortEnv: OrtEnvironment? = null
    private var prefillSession: OrtSession? = null
    private var decodeStepSession: OrtSession? = null
    private var acousticSession: OrtSession? = null
    private var codecDecodeSession: OrtSession? = null
    private var config: Config? = null
    private var tokenizer: VieNeuTurboTokenizer? = null
    private var heads: HeadsWeights? = null
    private val inferenceLock = Any()

    @Volatile
    var isInitialized: Boolean = false
        private set

    fun ensureInitialized(): Result<Unit> {
        if (isInitialized) return Result.success(Unit)
        synchronized(this) {
            if (isInitialized) return Result.success(Unit)
            return runCatching {
                val modelDir = VieNeuTurboModelManager.getModelDir(appContext)
                if (!VieNeuTurboModelManager.areAllModelsReady(appContext)) {
                    throw IllegalStateException(
                        "Chưa tải đủ mô hình VieNeu-TTS v3 Turbo 48 kHz. Vui lòng tải trong Studio hoặc Cài đặt nghe."
                    )
                }

                val loadedCfg = loadConfig(appContext, modelDir)
                val loadedTok = VieNeuTurboTokenizer.load(appContext, modelDir)
                val headsFile = File(modelDir, VieNeuTurboModelManager.FILE_HEADS_NPZ)
                val loadedHeads = loadHeadsFromNpz(headsFile, loadedCfg)
                    ?: throw IllegalStateException("Không thể đọc trọng số đầu ra từ vieneu_v3_heads.npz.")

                val env = OrtEnvironment.getEnvironment()
                val cpuThreads = (Runtime.getRuntime().availableProcessors() / 2).coerceIn(2, 4)
                val opts = OrtSession.SessionOptions().apply {
                    setIntraOpNumThreads(cpuThreads)
                    setInterOpNumThreads(1)
                    setExecutionMode(OrtSession.SessionOptions.ExecutionMode.SEQUENTIAL)
                    setOptimizationLevel(OrtSession.SessionOptions.OptLevel.ALL_OPT)
                    runCatching {
                        addConfigEntry("session.intra_op.allow_spinning", "0")
                        addConfigEntry("session.inter_op.allow_spinning", "0")
                    }
                }

                val preSess = env.createSession(
                    File(modelDir, VieNeuTurboModelManager.FILE_PREFILL).absolutePath,
                    opts
                )
                val decSess = env.createSession(
                    File(modelDir, VieNeuTurboModelManager.FILE_DECODE_STEP).absolutePath,
                    opts
                )
                val acSess = env.createSession(
                    File(modelDir, VieNeuTurboModelManager.FILE_ACOUSTIC_CACHED).absolutePath,
                    opts
                )
                val codecSess = env.createSession(
                    File(modelDir, VieNeuTurboModelManager.FILE_MOSS_DECODE_FULL).absolutePath,
                    opts
                )

                ortEnv = env
                prefillSession = preSess
                decodeStepSession = decSess
                acousticSession = acSess
                codecDecodeSession = codecSess
                config = loadedCfg
                tokenizer = loadedTok
                heads = loadedHeads
                isInitialized = true
                runCatching {
                    Log.i(
                        LOG_TAG,
                        "VieNeu-TTS v3 Turbo initialized (48 kHz, L=${loadedCfg.numHiddenLayers}, L_loc=${loadedCfg.localNumHiddenLayers}, n_vq=${loadedCfg.nVq}, threads=$cpuThreads)"
                    )
                }
                Unit
            }.onFailure {
                close()
            }
        }
    }

    /**
     * Synthesizes a normalized Vietnamese/English text chunk into 48 kHz Mono PCM16.
     * Reuses the upgraded `VieNeuTextNormalizer` + `VieNeuPhonemizer` (with dental `-t` coda `t̪`
     * and fronted-adjunct phrasing fixes).
     */
    fun synthesizeTextChunkPcm16(
        rawChunkText: String,
        voice: VieNeuTurboVoiceData,
        speed: Float = 1.0f,
        temperature: Float = DEFAULT_TEMPERATURE,
        topK: Int = DEFAULT_TOP_K,
        topP: Float = DEFAULT_TOP_P,
        repetitionPenalty: Float = DEFAULT_REPETITION_PENALTY,
        repetitionWindow: Int = DEFAULT_REP_WINDOW,
        maxNewFrames: Int = DEFAULT_MAX_NEW_FRAMES,
        seed: Long = 42L,
        alreadyNormalized: Boolean = false,
        isCancelled: () -> Boolean = { false }
    ): ShortArray {
        val cleanText = if (alreadyNormalized) {
            rawChunkText.trim()
        } else {
            VieNeuTextNormalizer.normalize(rawChunkText, appContext)
        }
        if (cleanText.isBlank()) return ShortArray(0)
        val phonemes = VieNeuPhonemizer.phonemize(
            normalizedText = cleanText,
            emotionTags = emptyMap(),
            context = appContext
        )
        if (phonemes.isBlank()) return ShortArray(0)

        // Quét riêng 2 từ "sách" / "cách" qua thư viện chỉnh ngọng VieNeuAntiLispLibrary:
        // khi cụm có 1 trong 2 từ này, siết mẫu giải mã AR sắc nét để giữ nguyên phụ âm đầu (s / k)
        // và vần mở -ách (aːɜc), chống ngọng thành "séc"/"cec" trong câu dài.
        // Mọi cụm khác giữ nguyên 100% thông số gốc.
        val needsPrecisionSachCach = VieNeuAntiLispLibrary.containsTargetWord(cleanText)
        val effTemp = if (needsPrecisionSachCach) min(temperature, VieNeuAntiLispLibrary.SAMPLING_TEMPERATURE) else temperature
        val effTopK = if (needsPrecisionSachCach) min(topK, VieNeuAntiLispLibrary.SAMPLING_TOP_K) else topK
        val effTopP = if (needsPrecisionSachCach) min(topP, VieNeuAntiLispLibrary.SAMPLING_TOP_P) else topP
        val effRepPen = if (needsPrecisionSachCach) min(repetitionPenalty, VieNeuAntiLispLibrary.SAMPLING_REP_PENALTY) else repetitionPenalty
        val effRepWin = if (needsPrecisionSachCach) min(repetitionWindow, VieNeuAntiLispLibrary.SAMPLING_REP_WINDOW) else repetitionWindow

        return synthesizePhonemesPcm16(
            phonemes = phonemes,
            voice = voice,
            speed = speed,
            temperature = effTemp,
            topK = effTopK,
            topP = effTopP,
            repetitionPenalty = effRepPen,
            repetitionWindow = effRepWin,
            maxNewFrames = maxNewFrames,
            seed = seed,
            isCancelled = isCancelled
        )
    }

    /**
     * Exact Kotlin implementation of `OnnxV3LiteEngine.infer(...)`:
     * 1. Speaker anchor projection (`xvec_proj`: Linear + LayerNorm).
     * 2. Build 2D prompt rows `[style_id, tps, ...phone_ids, tpe]` + `[ref_slot, ref_codes[r]]`.
     * 3. Embed prompt rows + anchor -> `vieneu_prefill.onnx`.
     * 4. Autoregressive frame loop: `vieneu_acoustic_cached.onnx` (16 RVQ channels + EOS)
     *    -> `vieneu_decode_step.onnx` (with zero-copy KV-cache handoff).
     * 5. Decode codes via `moss_audio_tokenizer_decode_full.onnx` (48 kHz mono float32).
     * 6. Babble guard (`babbleSuspect` + up to `BABBLE_MAX_RETRIES = 2` retries on short chunks).
     * 7. Optional pitch-preserving WSOLA time-scale when `speed != 1.0f`, then clean PCM16.
     */
    fun synthesizePhonemesPcm16(
        phonemes: String,
        voice: VieNeuTurboVoiceData,
        speed: Float = 1.0f,
        temperature: Float = DEFAULT_TEMPERATURE,
        topK: Int = DEFAULT_TOP_K,
        topP: Float = DEFAULT_TOP_P,
        repetitionPenalty: Float = DEFAULT_REPETITION_PENALTY,
        repetitionWindow: Int = DEFAULT_REP_WINDOW,
        maxNewFrames: Int = DEFAULT_MAX_NEW_FRAMES,
        seed: Long = 42L,
        isCancelled: () -> Boolean = { false }
    ): ShortArray {
        val env = ortEnv ?: error("VieNeuTurboOnnxEngine chưa được khởi tạo.")
        val cfg = config ?: error("Thiếu config.json của VieNeu v3 Turbo.")
        val tok = tokenizer ?: error("Thiếu tokenizer.json của VieNeu v3 Turbo.")
        val w = heads ?: error("Thiếu vieneu_v3_heads.npz của VieNeu v3 Turbo.")
        val preSess = prefillSession ?: error("Thiếu vieneu_prefill.onnx.")
        val decSess = decodeStepSession ?: error("Thiếu vieneu_decode_step.onnx.")
        val acSess = acousticSession ?: error("Thiếu vieneu_acoustic_cached.onnx.")
        val codecSess = codecDecodeSession ?: error("Thiếu moss_audio_tokenizer_decode_full.onnx.")

        if (isCancelled()) return ShortArray(0)

        val effectiveMaxFrames = min(maxNewFrames, maxExpectedFrames(phonemes)).coerceAtLeast(1)
        val anchor = computeSpeakerAnchor(voice.speakerEmb, cfg, w)
        val phoneIds = tok.encode(phonemes)
        if (phoneIds.isEmpty()) return ShortArray(0)

        val (cleanRefCodes, cleanRefFrames) = VieNeuTurboVoiceRepository.stripEncoderPadFrame(
            voice.refCodes,
            voice.refFrames,
            cfg.nVq
        )
        val (promptEmbeds, promptLen) = buildAndEmbedPrompt(
            phoneIds = phoneIds,
            refCodes = cleanRefCodes,
            refFrames = cleanRefFrames,
            anchor = anchor,
            cfg = cfg,
            w = w
        )

        var bestFrames = generateCodesOnce(
            env = env,
            preSess = preSess,
            decSess = decSess,
            acSess = acSess,
            promptEmbeds = promptEmbeds,
            promptLen = promptLen,
            anchor = anchor,
            cfg = cfg,
            w = w,
            maxFrames = effectiveMaxFrames,
            temperature = temperature,
            topK = topK,
            topP = topP,
            repetitionPenalty = repetitionPenalty,
            repetitionWindow = repetitionWindow,
            rng = Random(seed),
            isCancelled = isCancelled
        )
        if (bestFrames.isEmpty() || isCancelled()) return ShortArray(0)

        var bestWav = decodeCodesToMono48k(env, codecSess, bestFrames, cfg.nVq)
        if (bestWav.isEmpty() || isCancelled()) return ShortArray(0)

        // Exact babble guard from OnnxV3LiteEngine.infer (up to BABBLE_MAX_RETRIES = 2)
        var bestCheck = babbleSuspect(bestWav, cfg.sampleRate, phonemes, effectiveMaxFrames, bestFrames.size)
        var tries = 0
        while (bestCheck.suspect && tries < BABBLE_MAX_RETRIES && !isCancelled()) {
            tries++
            val f2 = generateCodesOnce(
                env = env,
                preSess = preSess,
                decSess = decSess,
                acSess = acSess,
                promptEmbeds = promptEmbeds,
                promptLen = promptLen,
                anchor = anchor,
                cfg = cfg,
                w = w,
                maxFrames = effectiveMaxFrames,
                temperature = temperature,
                topK = topK,
                topP = topP,
                repetitionPenalty = repetitionPenalty,
                repetitionWindow = repetitionWindow,
                rng = Random(seed + tries * 1009L),
                isCancelled = isCancelled
            )
            if (f2.isEmpty() || isCancelled()) continue
            val w2 = decodeCodesToMono48k(env, codecSess, f2, cfg.nVq)
            if (w2.isEmpty()) continue
            val candCheck = babbleSuspect(w2, cfg.sampleRate, phonemes, effectiveMaxFrames, f2.size)
            if (babblePrefer(candCheck, bestCheck)) {
                bestFrames = f2
                bestWav = w2
                bestCheck = candCheck
            }
        }

        val clampedSpeed = speed.coerceIn(0.70f, 1.80f)
        val finalWav = if (abs(clampedSpeed - 1.0f) > 0.03f) {
            timeScaleWsola(bestWav, clampedSpeed, cfg.sampleRate)
        } else {
            bestWav
        }
        return postProcessTurboWavToPcm16(finalWav, cfg.sampleRate)
    }

    private fun generateCodesOnce(
        env: OrtEnvironment,
        preSess: OrtSession,
        decSess: OrtSession,
        acSess: OrtSession,
        promptEmbeds: FloatArray,
        promptLen: Int,
        anchor: FloatArray?,
        cfg: Config,
        w: HeadsWeights,
        maxFrames: Int,
        temperature: Float,
        topK: Int,
        topP: Float,
        repetitionPenalty: Float,
        repetitionWindow: Int,
        rng: Random,
        isCancelled: () -> Boolean
    ): List<IntArray> = synchronized(inferenceLock) {
        val hDim = cfg.hiddenSize
        val numLayers = cfg.numHiddenLayers
        val nVq = cfg.nVq
        val frames = ArrayList<IntArray>(min(maxFrames, 128))
        val hist = if (abs(repetitionPenalty - 1.0f) > 1e-5f) {
            RepetitionHistory(nVq, repetitionWindow)
        } else {
            null
        }

        // Reusable scratch buffers to eliminate per-frame GC churn & reduce CPU heat
        val slotRow = IntArray(nVq + 1)
        val stepEmbed = FloatArray(hDim)
        val hiddenBuf = FloatArray(hDim)
        val posIdsArr = LongArray(1)
        val acInitTok = FloatArray(2 * hDim)
        val acInitPos = longArrayOf(0L, 1L)
        val acStepPos = LongArray(1)
        val acSlot0Buf = FloatArray(hDim)
        val acVecBuf = FloatArray(hDim)
        val acStepEmbBuf = FloatArray(hDim)
        val audioLogitsScratch = FloatArray(w.audioVocab)
        val textLogitsScratch = FloatArray(w.textVocab)
        val emptyAcPastData = FloatArray(0)
        val sampleK = if (topK in 1 until w.audioVocab) topK else w.audioVocab
        val topIndicesScratch = IntArray(sampleK)
        val topValuesScratch = FloatArray(sampleK)
        val probsScratch = DoubleArray(sampleK)

        val lLoc = cfg.localNumHiddenLayers
        val decPastKKeys = Array(numLayers) { "past_k_$it" }
        val decPastVKeys = Array(numLayers) { "past_v_$it" }
        val acPastKKeys = Array(lLoc) { "past_k_$it" }
        val acPastVKeys = Array(lLoc) { "past_v_$it" }
        val decFeed = HashMap<String, OnnxTensor>(2 + 2 * numLayers)
        val acInitFeed = HashMap<String, OnnxTensor>(2 + 2 * lLoc)
        val acStepFeed = HashMap<String, OnnxTensor>(2 + 2 * lLoc)

        var currentBackboneRes: OrtSession.Result? = null
        try {
            // 1. Prefill: inputs_embeds (1, T_prompt, H)
            val preInTensor = OnnxTensor.createTensor(
                env,
                FloatBuffer.wrap(promptEmbeds),
                longArrayOf(1L, promptLen.toLong(), hDim.toLong())
            )
            currentBackboneRes = try {
                preSess.run(mapOf("inputs_embeds" to preInTensor))
            } finally {
                preInTensor.close()
            }

            // Extract last prompt hidden state h = pre[0][:, -1]
            extractLastHiddenRowInto(currentBackboneRes[0] as OnnxTensor, promptLen, hDim, hiddenBuf)

            // Reusable empty past tensor for acoustic frame init: (1, nH_loc, 0, hd_loc)
            val emptyAcPastTensor = OnnxTensor.createTensor(
                env,
                FloatBuffer.wrap(emptyAcPastData),
                longArrayOf(1L, cfg.localNumAttentionHeads.toLong(), 0L, cfg.localHeadDim.toLong())
            )
            for (i in 0 until lLoc) {
                acInitFeed[acPastKKeys[i]] = emptyAcPastTensor
                acInitFeed[acPastVKeys[i]] = emptyAcPastTensor
            }

            try {
                for (t in 0 until maxFrames) {
                    if (isCancelled()) break

                    // 2. Acoustic frame: 16 RVQ channels + EOS prediction
                    val (codes, eos) = runAcousticFrame(
                        env = env,
                        acSess = acSess,
                        h = hiddenBuf,
                        cfg = cfg,
                        w = w,
                        initFeed = acInitFeed,
                        stepFeed = acStepFeed,
                        acPastKKeys = acPastKKeys,
                        acPastVKeys = acPastVKeys,
                        initTokBuf = acInitTok,
                        initPosBuf = acInitPos,
                        stepPosBuf = acStepPos,
                        slot0Buf = acSlot0Buf,
                        vecBuf = acVecBuf,
                        stepEmbBuf = acStepEmbBuf,
                        audioLogitsBuf = audioLogitsScratch,
                        textLogitsBuf = textLogitsScratch,
                        topIndicesBuf = topIndicesScratch,
                        topValuesBuf = topValuesScratch,
                        probsBuf = probsScratch,
                        temperature = temperature,
                        topK = topK,
                        topP = topP,
                        repPen = repetitionPenalty,
                        hist = hist,
                        rng = rng
                    )
                    frames.add(codes)
                    if (eos || t == maxFrames - 1) {
                        break
                    }

                    // 3. Backbone decode step: embed [sgs, codes[0..nVq-1]] + anchor
                    slotRow[0] = cfg.speechGenerationStartTokenId
                    for (ch in 0 until nVq) {
                        slotRow[ch + 1] = codes[ch]
                    }
                    embedSingleRow(slotRow, anchor, cfg, w, stepEmbed)

                    posIdsArr[0] = (promptLen + t).toLong()
                    val stepEmbedTensor = OnnxTensor.createTensor(
                        env,
                        FloatBuffer.wrap(stepEmbed),
                        longArrayOf(1L, 1L, hDim.toLong())
                    )
                    val stepPosTensor = OnnxTensor.createTensor(
                        env,
                        LongBuffer.wrap(posIdsArr),
                        longArrayOf(1L, 1L)
                    )

                    val prevRes = currentBackboneRes!!
                    decFeed["inputs_embeds"] = stepEmbedTensor
                    decFeed["position_ids"] = stepPosTensor
                    for (i in 0 until numLayers) {
                        decFeed[decPastKKeys[i]] = prevRes[1 + i] as OnnxTensor
                        decFeed[decPastVKeys[i]] = prevRes[1 + numLayers + i] as OnnxTensor
                    }

                    val nextRes = try {
                        decSess.run(decFeed)
                    } finally {
                        stepEmbedTensor.close()
                        stepPosTensor.close()
                    }
                    // Free previous step's KV-cache immediately after handoff
                    prevRes.close()
                    currentBackboneRes = nextRes
                    extractFirstHiddenRowInto(nextRes[0] as OnnxTensor, hDim, hiddenBuf)
                }
            } finally {
                acInitFeed.clear()
                acStepFeed.clear()
                decFeed.clear()
                emptyAcPastTensor.close()
            }
        } finally {
            runCatching { currentBackboneRes?.close() }
        }
        frames
    }

    private fun runAcousticFrame(
        env: OrtEnvironment,
        acSess: OrtSession,
        h: FloatArray,
        cfg: Config,
        w: HeadsWeights,
        initFeed: HashMap<String, OnnxTensor>,
        stepFeed: HashMap<String, OnnxTensor>,
        acPastKKeys: Array<String>,
        acPastVKeys: Array<String>,
        initTokBuf: FloatArray,
        initPosBuf: LongArray,
        stepPosBuf: LongArray,
        slot0Buf: FloatArray,
        vecBuf: FloatArray,
        stepEmbBuf: FloatArray,
        audioLogitsBuf: FloatArray,
        textLogitsBuf: FloatArray,
        topIndicesBuf: IntArray,
        topValuesBuf: FloatArray,
        probsBuf: DoubleArray,
        temperature: Float,
        topK: Int,
        topP: Float,
        repPen: Float,
        hist: RepetitionHistory?,
        rng: Random
    ): Pair<IntArray, Boolean> {
        val hDim = cfg.hiddenSize
        val lLoc = cfg.localNumHiddenLayers
        val nVq = cfg.nVq

        // tok = stack([h, text_emb[sgs]]) -> (1, 2, H)
        System.arraycopy(h, 0, initTokBuf, 0, hDim)
        System.arraycopy(w.textEmb, cfg.speechGenerationStartTokenId * hDim, initTokBuf, hDim, hDim)

        val initTokTensor = OnnxTensor.createTensor(
            env,
            FloatBuffer.wrap(initTokBuf),
            longArrayOf(1L, 2L, hDim.toLong())
        )
        val initPosTensor = OnnxTensor.createTensor(
            env,
            LongBuffer.wrap(initPosBuf),
            longArrayOf(1L, 2L)
        )
        initFeed["token_emb"] = initTokTensor
        initFeed["position_ids"] = initPosTensor

        var acRes: OrtSession.Result? = try {
            acSess.run(initFeed)
        } finally {
            initTokTensor.close()
            initPosTensor.close()
        }

        val codes = IntArray(nVq)

        try {
            val initHiddenFb = (acRes!![0] as OnnxTensor).floatBuffer
            initHiddenFb.rewind()
            initHiddenFb.get(slot0Buf, 0, hDim) // hidden[0, 0] -> EOS slot
            initHiddenFb.get(vecBuf, 0, hDim)   // hidden[0, 1] -> codebook 0

            codes[0] = sampleCodebook(
                vec = vecBuf,
                ch = 0,
                w = w,
                logitsBuf = audioLogitsBuf,
                topIndicesBuf = topIndicesBuf,
                topValuesBuf = topValuesBuf,
                probsBuf = probsBuf,
                temperature = temperature,
                topK = topK,
                topP = topP,
                repPen = repPen,
                hist = hist,
                rng = rng
            )

            for (ch in 1 until nVq) {
                val prevCode = codes[ch - 1].coerceIn(0, w.audioVocab - 1)
                System.arraycopy(w.audioEmb[ch - 1], prevCode * hDim, stepEmbBuf, 0, hDim)
                stepPosBuf[0] = (ch + 1).toLong()

                val stepTokTensor = OnnxTensor.createTensor(
                    env,
                    FloatBuffer.wrap(stepEmbBuf),
                    longArrayOf(1L, 1L, hDim.toLong())
                )
                val stepPosTensor = OnnxTensor.createTensor(
                    env,
                    LongBuffer.wrap(stepPosBuf),
                    longArrayOf(1L, 1L)
                )

                val prevAcRes = acRes!!
                stepFeed["token_emb"] = stepTokTensor
                stepFeed["position_ids"] = stepPosTensor
                for (i in 0 until lLoc) {
                    stepFeed[acPastKKeys[i]] = prevAcRes[1 + i] as OnnxTensor
                    stepFeed[acPastVKeys[i]] = prevAcRes[1 + lLoc + i] as OnnxTensor
                }

                val nextAcRes = try {
                    acSess.run(stepFeed)
                } finally {
                    stepTokTensor.close()
                    stepPosTensor.close()
                }
                prevAcRes.close()
                acRes = nextAcRes

                val stepHiddenFb = (nextAcRes[0] as OnnxTensor).floatBuffer
                stepHiddenFb.rewind()
                stepHiddenFb.get(vecBuf, 0, hDim)

                codes[ch] = sampleCodebook(
                    vec = vecBuf,
                    ch = ch,
                    w = w,
                    logitsBuf = audioLogitsBuf,
                    topIndicesBuf = topIndicesBuf,
                    topValuesBuf = topValuesBuf,
                    probsBuf = probsBuf,
                    temperature = temperature,
                    topK = topK,
                    topP = topP,
                    repPen = repPen,
                    hist = hist,
                    rng = rng
                )
            }
        } finally {
            runCatching { acRes?.close() }
        }

        // EOS check: argmax(slot0 @ text_emb.T) == eos_speech
        matVecTranspose(slot0Buf, w.textEmb, w.textVocab, hDim, textLogitsBuf)
        var bestIdx = 0
        var bestVal = textLogitsBuf[0]
        for (i in 1 until w.textVocab) {
            if (textLogitsBuf[i] > bestVal) {
                bestVal = textLogitsBuf[i]
                bestIdx = i
            }
        }
        val eos = bestIdx == cfg.speechGenerationEndTokenId
        return codes to eos
    }

    private fun sampleCodebook(
        vec: FloatArray,
        ch: Int,
        w: HeadsWeights,
        logitsBuf: FloatArray,
        topIndicesBuf: IntArray,
        topValuesBuf: FloatArray,
        probsBuf: DoubleArray,
        temperature: Float,
        topK: Int,
        topP: Float,
        repPen: Float,
        hist: RepetitionHistory?,
        rng: Random
    ): Int {
        matVecTranspose(vec, w.audioEmb[ch], w.audioVocab, w.hiddenSize, logitsBuf)
        val prev = hist?.seenKeys(ch)
        val code = sampleLogits(
            logits = logitsBuf,
            vocabSize = w.audioVocab,
            temperature = temperature,
            topK = topK,
            topP = topP,
            repPen = repPen,
            prev = prev,
            rng = rng,
            topIndicesScratch = topIndicesBuf,
            topValuesScratch = topValuesBuf,
            probsScratch = probsBuf
        )
        hist?.add(ch, code)
        return code
    }

    private fun decodeCodesToMono48k(
        env: OrtEnvironment,
        codecSess: OrtSession,
        frames: List<IntArray>,
        nVq: Int
    ): FloatArray = synchronized(inferenceLock) {
        val tFrames = frames.size
        if (tFrames == 0) return FloatArray(0)
        val flatCodes = IntArray(tFrames * nVq)
        for (t in 0 until tFrames) {
            val row = frames[t]
            System.arraycopy(row, 0, flatCodes, t * nVq, min(row.size, nVq))
        }
        val codesTensor = OnnxTensor.createTensor(
            env,
            IntBuffer.wrap(flatCodes),
            longArrayOf(1L, tFrames.toLong(), nVq.toLong())
        )
        val lensTensor = OnnxTensor.createTensor(
            env,
            IntBuffer.wrap(intArrayOf(tFrames)),
            longArrayOf(1L)
        )
        try {
            codecSess.run(
                mapOf(
                    "audio_codes" to codesTensor,
                    "audio_code_lengths" to lensTensor
                )
            ).use { res ->
                val outTensor = res[0] as OnnxTensor
                val shape = outTensor.info.shape
                val fb = outTensor.floatBuffer
                fb.rewind()
                val total = fb.remaining()
                if (total <= 0) return FloatArray(0)

                // Exact mirror of `out[0][0].mean(0)` where out[0] has shape (1, C, N)
                if (shape.size == 3 && shape[1] > 1L) {
                    val channels = shape[1].toInt()
                    val samples = shape[2].toInt()
                    val mono = FloatArray(samples)
                    val chBuf = FloatArray(samples)
                    val invC = 1f / channels.toFloat()
                    for (c in 0 until channels) {
                        fb.get(chBuf, 0, samples)
                        for (i in 0 until samples) {
                            mono[i] += chBuf[i] * invC
                        }
                    }
                    mono
                } else {
                    FloatArray(total).also { fb.get(it) }
                }
            }
        } finally {
            codesTensor.close()
            lensTensor.close()
        }
    }

    override fun close() {
        synchronized(this) {
            isInitialized = false
            runCatching { prefillSession?.close() }
            runCatching { decodeStepSession?.close() }
            runCatching { acousticSession?.close() }
            runCatching { codecDecodeSession?.close() }
            prefillSession = null
            decodeStepSession = null
            acousticSession = null
            codecDecodeSession = null
            config = null
            tokenizer = null
            heads = null
        }
    }

    companion object {
        private const val LOG_TAG = "VieNeuTurboEngine"
        private const val ASSET_CONFIG_PATH = "vieneu_turbo/config.json"

        const val SAMPLE_RATE = 48_000
        const val CODEC_SAMPLES_PER_FRAME = 3840
        const val FRAMES_PER_SECOND = 12.5f
        // Calmer sampling & balanced repetition penalty prevent word-substitution hallucinations
        // on repeated Vietnamese phrases (e.g. "tí tách tí tách" -> "tí tách tí toác") while keeping prosody natural.
        const val DEFAULT_TEMPERATURE = 0.65f
        const val DEFAULT_TOP_K = 20
        const val DEFAULT_TOP_P = 0.92f
        const val DEFAULT_REPETITION_PENALTY = 1.12f
        const val DEFAULT_REP_WINDOW = 32
        const val DEFAULT_MAX_NEW_FRAMES = 300
        const val BABBLE_MAX_RETRIES = 2

        // Precision decoding profile delegated to VieNeuAntiLispLibrary (ONLY for "sách" / "cách")
        internal const val PRECISION_SACH_CACH_TEMPERATURE = VieNeuAntiLispLibrary.SAMPLING_TEMPERATURE
        internal const val PRECISION_SACH_CACH_TOP_K = VieNeuAntiLispLibrary.SAMPLING_TOP_K
        internal const val PRECISION_SACH_CACH_TOP_P = VieNeuAntiLispLibrary.SAMPLING_TOP_P
        internal const val PRECISION_SACH_CACH_REP_PENALTY = VieNeuAntiLispLibrary.SAMPLING_REP_PENALTY
        internal const val PRECISION_SACH_CACH_REP_WINDOW = VieNeuAntiLispLibrary.SAMPLING_REP_WINDOW

        private const val SINGLE_WORD_MAX_FRAMES = 13
        private const val SYLLABLE_CAP_PER_EXTRA = 5
        private const val SYLLABLE_CAP_MAX_SYL = 4
        private const val SINGLE_WORD_MAX_PHONES = 24
        private const val MAX_FRAMES_PER_PHONE = 2.0
        private const val FRAME_CAP_SLACK = 24
        private const val BABBLE_MAX_SYLLABLES = 3
        private const val BURST_THRESH_DB = -18.0
        private const val BURST_MIN_GAP_MS = 60
        private const val BURST_MIN_MS = 30
        private const val PEAK_CEILING = 0.95f
        private const val FADE_DURATION_MS = 10f

        private val FRAME_MARKUP_RE = Regex("<\\|emotion_\\d+\\|>|</?en>")
        private val IPA_VOWELS: Set<Char> = "aeiouyæɐɑɒɔəɘɛɜɤɯɵøœʉʊʌɪɨɚɝᵻᵿ".toSet()

        /**
         * Exact Kotlin port of `OnnxV3LiteEngine._speaker_anchor`:
         * `v = speaker_emb @ xvec_w.T + xvec_b; LayerNorm(v, xvec_ln_w, xvec_ln_b, xvec_ln_eps)`.
         */
        internal fun computeSpeakerAnchor(
            speakerEmb: FloatArray?,
            cfg: Config,
            w: HeadsWeights
        ): FloatArray? {
            if (!cfg.useSpeakerEmbedding) return null
            val spk = speakerEmb ?: throw IllegalArgumentException("VieNeu v3 Turbo yêu cầu speaker_emb (192-d).")
            val xw = w.xvecW ?: throw IllegalStateException("vieneu_v3_heads.npz thiếu trọng số xvec_w.")
            val xb = w.xvecB ?: throw IllegalStateException("vieneu_v3_heads.npz thiếu trọng số xvec_b.")
            val lnW = w.xvecLnW ?: throw IllegalStateException("vieneu_v3_heads.npz thiếu trọng số xvec_ln_w.")
            val lnB = w.xvecLnB ?: throw IllegalStateException("vieneu_v3_heads.npz thiếu trọng số xvec_ln_b.")

            var anyNonZero = false
            for (v in spk) {
                if (v != 0f) {
                    anyNonZero = true
                    break
                }
            }
            if (!anyNonZero) throw IllegalArgumentException("speaker_emb toàn số 0 — không hợp lệ.")

            val hDim = cfg.hiddenSize
            val spkDim = min(spk.size, w.speakerDim)
            val v = FloatArray(hDim)
            var sum = 0.0
            for (h in 0 until hDim) {
                val rowBase = h * w.speakerDim
                var acc = xb[h]
                for (j in 0 until spkDim) {
                    acc += spk[j] * xw[rowBase + j]
                }
                v[h] = acc
                sum += acc
            }
            val mean = (sum / hDim.toDouble()).toFloat()
            var varSum = 0.0
            for (h in 0 until hDim) {
                val d = (v[h] - mean).toDouble()
                varSum += d * d
            }
            val invStd = (1.0 / sqrt(varSum / hDim.toDouble() + w.xvecLnEps.toDouble())).toFloat()
            for (h in 0 until hDim) {
                v[h] = ((v[h] - mean) * invStd) * lnW[h] + lnB[h]
            }
            return v
        }

        private fun buildAndEmbedPrompt(
            phoneIds: IntArray,
            refCodes: IntArray,
            refFrames: Int,
            anchor: FloatArray?,
            cfg: Config,
            w: HeadsWeights
        ): Pair<FloatArray, Int> {
            val tText = phoneIds.size + 3 // [style_id, tps, ...phone_ids, tpe]
            val tTotal = tText + refFrames
            val hDim = cfg.hiddenSize
            val nVq = cfg.nVq
            val out = FloatArray(tTotal * hDim)
            val row = IntArray(nVq + 1)
            val rowOut = FloatArray(hDim)

            // 1. Text rows
            for (t in 0 until tText) {
                row[0] = when (t) {
                    0 -> cfg.defaultStyleTokenId
                    1 -> cfg.textPromptStartTokenId
                    tText - 1 -> cfg.textPromptEndTokenId
                    else -> phoneIds[t - 2]
                }
                for (ch in 0 until nVq) row[ch + 1] = cfg.audioPadTokenId
                embedSingleRow(row, anchor, cfg, w, rowOut)
                System.arraycopy(rowOut, 0, out, t * hDim, hDim)
            }

            // 2. Reference audio code rows
            for (r in 0 until refFrames) {
                row[0] = cfg.audioRefSlotTokenId
                val srcBase = r * nVq
                for (ch in 0 until nVq) {
                    row[ch + 1] = refCodes[srcBase + ch]
                }
                embedSingleRow(row, anchor, cfg, w, rowOut)
                System.arraycopy(rowOut, 0, out, (tText + r) * hDim, hDim)
            }
            return out to tTotal
        }

        private fun embedSingleRow(
            row: IntArray,
            anchor: FloatArray?,
            cfg: Config,
            w: HeadsWeights,
            out: FloatArray
        ) {
            val hDim = cfg.hiddenSize
            val textId = row[0].coerceIn(0, w.textVocab - 1)
            System.arraycopy(w.textEmb, textId * hDim, out, 0, hDim)

            for (ch in 0 until cfg.nVq) {
                val codeId = row[ch + 1]
                if (codeId != cfg.audioPadTokenId && codeId in 0 until w.audioVocab) {
                    val embTable = w.audioEmb[ch]
                    val base = codeId * hDim
                    for (i in 0 until hDim) {
                        out[i] += embTable[base + i]
                    }
                }
            }
            if (anchor != null) {
                for (i in 0 until hDim) {
                    out[i] += anchor[i]
                }
            }
        }

        private fun extractLastHiddenRowInto(tensor: OnnxTensor, seqLen: Int, hDim: Int, out: FloatArray) {
            val fb = tensor.floatBuffer
            fb.position((seqLen - 1) * hDim)
            fb.get(out, 0, hDim)
        }

        private fun extractFirstHiddenRowInto(tensor: OnnxTensor, hDim: Int, out: FloatArray) {
            val fb = tensor.floatBuffer
            fb.rewind()
            fb.get(out, 0, hDim)
        }

        /**
         * Fast dot-product matrix-vector multiply: `out[r] = dot(vec, mat[r])` where `mat` is `[rows, cols]`.
         */
        internal fun matVecTranspose(
            vec: FloatArray,
            mat: FloatArray,
            rows: Int,
            cols: Int,
            out: FloatArray
        ) {
            val unrolledEnd = cols and 3.inv()
            for (r in 0 until rows) {
                val base = r * cols
                var s0 = 0f
                var s1 = 0f
                var s2 = 0f
                var s3 = 0f
                var j = 0
                while (j < unrolledEnd) {
                    s0 += vec[j] * mat[base + j]
                    s1 += vec[j + 1] * mat[base + j + 1]
                    s2 += vec[j + 2] * mat[base + j + 2]
                    s3 += vec[j + 3] * mat[base + j + 3]
                    j += 4
                }
                var sum = (s0 + s1) + (s2 + s3)
                while (j < cols) {
                    sum += vec[j] * mat[base + j]
                    j++
                }
                out[r] = sum
            }
        }

        /**
         * Exact Kotlin port of `OnnxV3LiteEngine._sample`:
         * repetition penalty -> temperature scaling -> top-k -> softmax -> top-p nucleus -> multinomial draw.
         */
        internal fun sampleLogits(
            logits: FloatArray,
            vocabSize: Int,
            temperature: Float,
            topK: Int,
            topP: Float,
            repPen: Float,
            prev: Set<Int>?,
            rng: Random,
            topIndicesScratch: IntArray? = null,
            topValuesScratch: FloatArray? = null,
            probsScratch: DoubleArray? = null
        ): Int {
            // Apply repetition penalty in-place (logitsBuf is scratch per step)
            if (abs(repPen - 1.0f) > 1e-5f && !prev.isNullOrEmpty()) {
                for (idx in prev) {
                    if (idx in 0 until vocabSize) {
                        val v = logits[idx]
                        logits[idx] = if (v < 0f) v * repPen else v / repPen
                    }
                }
            }

            if (temperature <= 0f) {
                var bestIdx = 0
                var bestVal = logits[0]
                for (i in 1 until vocabSize) {
                    if (logits[i] > bestVal) {
                        bestVal = logits[i]
                        bestIdx = i
                    }
                }
                return bestIdx
            }

            val invTemp = 1f / temperature
            val k = if (topK in 1 until vocabSize) topK else vocabSize

            // Select top-k indices sorted descending by logit using reusable scratch arrays
            val topIndices = if (topIndicesScratch != null && topIndicesScratch.size >= k) {
                topIndicesScratch
            } else {
                IntArray(k)
            }
            val topValues = if (topValuesScratch != null && topValuesScratch.size >= k) {
                topValuesScratch
            } else {
                FloatArray(k)
            }
            for (i in 0 until k) {
                topValues[i] = Float.NEGATIVE_INFINITY
            }
            for (i in 0 until vocabSize) {
                val scaled = logits[i] * invTemp
                if (scaled > topValues[k - 1]) {
                    var pos = k - 1
                    while (pos > 0 && scaled > topValues[pos - 1]) {
                        topValues[pos] = topValues[pos - 1]
                        topIndices[pos] = topIndices[pos - 1]
                        pos--
                    }
                    topValues[pos] = scaled
                    topIndices[pos] = i
                }
            }

            // Softmax over top-k candidates
            val maxVal = topValues[0]
            val probs = if (probsScratch != null && probsScratch.size >= k) {
                probsScratch
            } else {
                DoubleArray(k)
            }
            var probSum = 0.0
            for (i in 0 until k) {
                val e = exp((topValues[i] - maxVal).toDouble())
                probs[i] = e
                probSum += e
            }
            if (probSum <= 0.0 || !probSum.isFinite()) return topIndices[0]
            for (i in 0 until k) {
                probs[i] /= probSum
            }

            // Nucleus (top-p) filter matching `keep = (np.cumsum(p) - p) < top_p`
            var activeLen = k
            if (topP > 0f && topP < 1.0f) {
                var cum = 0.0
                var keptSum = 0.0
                activeLen = 0
                for (i in 0 until k) {
                    if (cum < topP.toDouble() || i == 0) {
                        keptSum += probs[i]
                        activeLen = i + 1
                    } else {
                        break
                    }
                    cum += probs[i]
                }
                if (keptSum > 0.0) {
                    for (i in 0 until activeLen) probs[i] /= keptSum
                }
            }

            val u = rng.nextDouble()
            var acc = 0.0
            for (i in 0 until activeLen) {
                acc += probs[i]
                if (u <= acc) return topIndices[i]
            }
            return topIndices[(activeLen - 1).coerceAtLeast(0)]
        }

        // ==================== Official core_utils.py Frame Cap & Babble Guard ====================

        internal fun isCueOnly(phonemes: String): Boolean {
            if (!phonemes.contains("<|emotion_")) return false
            val stripped = FRAME_MARKUP_RE.replace(phonemes, "")
            return stripped.none { it.isLetter() }
        }

        internal fun syllableCount(phonemes: String): Int {
            val stripped = FRAME_MARKUP_RE.replace(phonemes, "")
            var total = 0
            for (tok in stripped.split(Regex("\\s+"))) {
                if (tok.isEmpty()) continue
                var groups = 0
                var inV = false
                var consonantSeen = true
                var hasLetter = false
                for (ch in tok) {
                    if (ch.isLetter()) hasLetter = true
                    when {
                        ch in IPA_VOWELS -> {
                            if (!inV && consonantSeen) groups++
                            inV = true
                            consonantSeen = false
                        }
                        ch == 'ː' || ch == 'ˈ' || ch == 'ˌ' || ch.isDigit() -> {
                            if ((ch == 'ˈ' || ch == 'ˌ') && groups > 0) {
                                inV = false
                                consonantSeen = true
                            } else {
                                inV = false
                            }
                        }
                        else -> {
                            inV = false
                            consonantSeen = true
                        }
                    }
                }
                if (hasLetter) total += max(1, groups)
            }
            return total
        }

        internal fun maxExpectedFrames(phonemes: String): Int {
            val stripped = FRAME_MARKUP_RE.replace(phonemes, "")
            val effLen = stripped.length
            var cap = FRAME_CAP_SLACK + ceil(MAX_FRAMES_PER_PHONE * effLen).toInt()
            if (isCueOnly(phonemes)) {
                return min(cap, SINGLE_WORD_MAX_FRAMES)
            }
            if (!phonemes.contains("<|emotion_")) {
                val syl = max(1, syllableCount(phonemes))
                if (syl <= SYLLABLE_CAP_MAX_SYL && effLen <= SINGLE_WORD_MAX_PHONES * syl) {
                    cap = min(cap, SINGLE_WORD_MAX_FRAMES + SYLLABLE_CAP_PER_EXTRA * (syl - 1))
                }
            }
            return cap
        }

        internal fun countSpeechBursts(wav: FloatArray, sr: Int = SAMPLE_RATE): Int {
            val hop = max(1, (sr * 0.010).toInt())
            val n = wav.size / hop
            if (n == 0) return 0
            val env = FloatArray(n)
            var peak = 0f
            for (i in 0 until n) {
                var sumSq = 0.0
                val start = i * hop
                for (j in 0 until hop) {
                    val v = wav[start + j].toDouble()
                    sumSq += v * v
                }
                val rms = sqrt(sumSq / hop.toDouble()).toFloat()
                env[i] = rms
                if (rms > peak) peak = rms
            }
            if (peak <= 1e-6f) return 0
            val threshold = peak * 10.0.pow(BURST_THRESH_DB / 20.0).toFloat()
            val minGap = max(1, BURST_MIN_GAP_MS / 10)
            val minLen = max(1, BURST_MIN_MS / 10)

            var burstCount = 0
            var start = -1
            var lastOn = -1
            for (i in 0 until n) {
                if (env[i] > threshold) {
                    if (start < 0) {
                        start = i
                    } else if (i - lastOn > minGap) {
                        if (lastOn - start + 1 >= minLen) burstCount++
                        start = i
                    }
                    lastOn = i
                }
            }
            if (start >= 0 && lastOn - start + 1 >= minLen) {
                burstCount++
            }
            return burstCount
        }

        internal fun babbleSuspect(
            wav: FloatArray,
            sr: Int,
            phonemes: String,
            capFrames: Int,
            nFrames: Int
        ): BabbleCheckResult {
            if (isCueOnly(phonemes)) {
                return BabbleCheckResult(
                    suspect = nFrames >= capFrames - 1,
                    syllables = 0,
                    bursts = 0,
                    nFrames = nFrames
                )
            }
            val syl = syllableCount(phonemes)
            if (syl == 0 || syl > BABBLE_MAX_SYLLABLES || phonemes.contains("<|emotion_")) {
                return BabbleCheckResult(false, syl, 0, nFrames)
            }
            val bursts = countSpeechBursts(wav, sr)
            val hitCap = syl <= 2 && nFrames >= capFrames - 1
            return BabbleCheckResult(
                suspect = (bursts > syl) || hitCap,
                syllables = syl,
                bursts = bursts,
                nFrames = nFrames
            )
        }

        internal fun babblePrefer(newRes: BabbleCheckResult, oldRes: BabbleCheckResult): Boolean {
            if (newRes.suspect != oldRes.suspect) return !newRes.suspect
            return newRes.bursts < oldRes.bursts ||
                (newRes.bursts == oldRes.bursts && newRes.nFrames < oldRes.nFrames)
        }

        /**
         * Zero-pads 48 kHz mono audio to a whole multiple of `CODEC_SAMPLES_PER_FRAME = 3840`
         * before feeding `moss_audio_tokenizer_encode.onnx` (mirrors `core_utils.pad_to_codec_frame`).
         */
        fun padToCodecFrame(wav: FloatArray, sr: Int = SAMPLE_RATE): FloatArray {
            if (sr != SAMPLE_RATE || wav.size % CODEC_SAMPLES_PER_FRAME == 0) return wav
            val pad = CODEC_SAMPLES_PER_FRAME - (wav.size % CODEC_SAMPLES_PER_FRAME)
            return wav.copyOf(wav.size + pad)
        }

        /**
         * Pitch-preserving WSOLA time-scale modification at 48 kHz for playback speed `0.70x..1.80x`.
         */
        internal fun timeScaleWsola(input: FloatArray, speed: Float, sr: Int = SAMPLE_RATE): FloatArray {
            if (input.size < sr / 20 || abs(speed - 1.0f) <= 0.03f) return input
            val winSize = (sr * 0.028f).roundToInt().let { if (it % 2 == 0) it else it + 1 }
            val synHop = winSize / 2
            val anaHop = (synHop * speed).roundToInt().coerceAtLeast(1)
            val searchRadius = (sr * 0.008f).roundToInt()

            val estOutLen = ((input.size.toDouble() / speed.toDouble()).roundToInt() + winSize).coerceAtLeast(winSize)
            val output = FloatArray(estOutLen)
            val norm = FloatArray(estOutLen)
            val hann = FloatArray(winSize) { i ->
                (0.5 * (1.0 - cos(2.0 * Math.PI * i / (winSize - 1)))).toFloat()
            }

            // Copy first window directly
            val firstCopy = min(winSize, input.size)
            for (i in 0 until firstCopy) {
                val wVal = hann[i]
                output[i] += input[i] * wVal
                norm[i] += wVal
            }

            var outPos = synHop
            var prevAnaPos = 0
            var frameIndex = 1
            while (true) {
                val targetAna = frameIndex * anaHop
                if (targetAna + winSize > input.size || outPos + winSize > output.size) break

                // Reference segment = natural continuation of previous window in input
                val naturalRef = prevAnaPos + synHop
                var bestOffset = 0
                if (naturalRef + synHop <= input.size) {
                    var bestCorr = Double.NEGATIVE_INFINITY
                    val minOff = max(-searchRadius, -targetAna)
                    val maxOff = min(searchRadius, input.size - winSize - targetAna)
                    var off = minOff
                    while (off <= maxOff) {
                        val cand = targetAna + off
                        var corr = 0.0
                        // Subsample by 4 for fast cross-correlation at 48 kHz
                        var j = 0
                        while (j < synHop) {
                            corr += input[naturalRef + j].toDouble() * input[cand + j].toDouble()
                            j += 4
                        }
                        if (corr > bestCorr) {
                            bestCorr = corr
                            bestOffset = off
                        }
                        off += 2
                    }
                }

                val chosenAna = (targetAna + bestOffset).coerceIn(0, input.size - winSize)
                for (i in 0 until winSize) {
                    val wVal = hann[i]
                    output[outPos + i] += input[chosenAna + i] * wVal
                    norm[outPos + i] += wVal
                }
                prevAnaPos = chosenAna
                outPos += synHop
                frameIndex++
            }

            val actualLen = min(outPos + synHop, output.size)
            val res = FloatArray(actualLen)
            for (i in 0 until actualLen) {
                val d = norm[i]
                res[i] = if (d > 1e-4f) output[i] / d else output[i]
            }
            return res
        }

        /**
         * Clean PCM16 conversion for 48 kHz Turbo output:
         * DC-offset removal + peak safety limiter (0.95) + 10 ms edge fade-in/out.
         * Intentionally does NOT aggressively edge-trim (mirrors `core_utils.py` v3 Turbo note).
         */
        internal fun postProcessTurboWavToPcm16(wav: FloatArray, sr: Int = SAMPLE_RATE): ShortArray {
            if (wav.isEmpty()) return ShortArray(0)
            var dcSum = 0.0
            for (s in wav) dcSum += s.toDouble()
            val dc = (dcSum / wav.size.toDouble()).toFloat()

            var maxAbs = 0f
            for (s in wav) {
                val a = abs(s - dc)
                if (a > maxAbs) maxAbs = a
            }
            val peakDivisor = if (maxAbs > PEAK_CEILING) maxAbs / PEAK_CEILING else 1.0f
            val fade = min((sr * (FADE_DURATION_MS / 1000f)).roundToInt(), wav.size / 2)

            val pcm = ShortArray(wav.size)
            for (i in wav.indices) {
                var sample = (wav[i] - dc) / peakDivisor
                if (fade > 1) {
                    if (i < fade) {
                        sample *= i.toFloat() / (fade - 1).toFloat()
                    } else if (i >= wav.size - fade) {
                        sample *= (wav.size - 1 - i).toFloat() / (fade - 1).toFloat()
                    }
                }
                pcm[i] = (sample * 32767f).roundToInt().coerceIn(-32768, 32767).toShort()
            }
            return pcm
        }

        // ==================== Config & NPZ Loading ====================

        fun loadConfig(context: Context, modelDir: File = VieNeuTurboModelManager.getModelDir(context)): Config {
            val localFile = File(modelDir, VieNeuTurboModelManager.FILE_CONFIG_JSON)
            val jsonText = if (localFile.exists() && localFile.isFile && localFile.length() > 64L) {
                runCatching { localFile.readText(Charsets.UTF_8) }.getOrNull()
            } else {
                null
            } ?: context.applicationContext.assets
                .open(ASSET_CONFIG_PATH)
                .bufferedReader(Charsets.UTF_8)
                .use { it.readText() }
            return parseConfigJson(jsonText)
        }

        internal fun parseConfigJson(jsonText: String): Config {
            val c = JSONObject(jsonText)
            return Config(
                nVq = c.optInt("n_vq", 16),
                hiddenSize = c.optInt("hidden_size", 768),
                numHiddenLayers = c.optInt("num_hidden_layers", 12),
                localNumHiddenLayers = c.optInt("local_num_hidden_layers", 1),
                localNumAttentionHeads = c.optInt("local_num_attention_heads", 8),
                audioPadTokenId = c.optInt("audio_pad_token_id", 1024),
                textPromptStartTokenId = c.optInt("text_prompt_start_token_id", 3),
                textPromptEndTokenId = c.optInt("text_prompt_end_token_id", 4),
                speechGenerationStartTokenId = c.optInt("speech_generation_start_token_id", 5),
                speechGenerationEndTokenId = c.optInt("speech_generation_end_token_id", 6),
                audioRefSlotTokenId = c.optInt("audio_ref_slot_token_id", 7),
                textVocabSize = c.optInt("text_vocab_size", 419),
                defaultStyleTokenId = c.optInt("default_style_token_id", 16),
                useSpeakerEmbedding = c.optBoolean("use_speaker_embedding", true),
                speakerEmbeddingDim = c.optInt("speaker_embedding_dim", 192),
                sampleRate = c.optInt("audio_sample_rate", SAMPLE_RATE)
            )
        }

        internal fun loadHeadsFromNpz(npzFile: File, cfg: Config): HeadsWeights? {
            if (!npzFile.exists() || !npzFile.isFile) return null
            var textArr: NpyArray? = null
            var audioArr: NpyArray? = null
            var xvecW: NpyArray? = null
            var xvecB: NpyArray? = null
            var xvecLnW: NpyArray? = null
            var xvecLnB: NpyArray? = null
            var xvecLnEps: NpyArray? = null

            ZipInputStream(FileInputStream(npzFile).buffered()).use { zis ->
                while (true) {
                    val entry = zis.nextEntry ?: break
                    val name = entry.name.substringAfterLast('/')
                    when (name) {
                        "text_emb.npy", "text_emb" -> textArr = parseNpyArray(zis.readBytes())
                        "audio_emb.npy", "audio_emb" -> audioArr = parseNpyArray(zis.readBytes())
                        "xvec_w.npy", "xvec_w" -> xvecW = parseNpyArray(zis.readBytes())
                        "xvec_b.npy", "xvec_b" -> xvecB = parseNpyArray(zis.readBytes())
                        "xvec_ln_w.npy", "xvec_ln_w" -> xvecLnW = parseNpyArray(zis.readBytes())
                        "xvec_ln_b.npy", "xvec_ln_b" -> xvecLnB = parseNpyArray(zis.readBytes())
                        "xvec_ln_eps.npy", "xvec_ln_eps" -> xvecLnEps = parseNpyArray(zis.readBytes())
                    }
                    zis.closeEntry()
                }
            }

            val t = textArr ?: return null
            val a = audioArr ?: return null
            val hDim = cfg.hiddenSize
            val textVocab = if (t.shape.size >= 2) t.shape[0] else (t.data.size / hDim)
            val nVq = if (a.shape.size >= 3) a.shape[0] else cfg.nVq
            val audioVocab = if (a.shape.size >= 3) a.shape[1] else (a.data.size / (nVq * hDim))
            val perChSize = audioVocab * hDim
            val splitAudio = Array(nVq) { ch ->
                val slice = FloatArray(perChSize)
                System.arraycopy(a.data, ch * perChSize, slice, 0, perChSize)
                slice
            }

            val spkDim = if (xvecW != null && xvecW!!.shape.size >= 2) {
                xvecW!!.shape[1]
            } else {
                cfg.speakerEmbeddingDim
            }
            val eps = xvecLnEps?.data?.firstOrNull() ?: 1e-5f

            return HeadsWeights(
                textEmb = t.data,
                textVocab = textVocab,
                audioEmb = splitAudio,
                audioVocab = audioVocab,
                hiddenSize = hDim,
                xvecW = xvecW?.data,
                xvecB = xvecB?.data,
                xvecLnW = xvecLnW?.data,
                xvecLnB = xvecLnB?.data,
                xvecLnEps = eps,
                speakerDim = spkDim
            )
        }

        /**
         * Pure-Kotlin `.npy` v1/v2/v3 parser returning both exact `shape` and `FloatArray` data
         * (supports `<f4`, `>f4`, `<f8`, `>f8`, `<f2`, `>f2`).
         */
        internal fun parseNpyArray(npyBytes: ByteArray): NpyArray? {
            if (npyBytes.size < 10) return null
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
            val descr = Regex("'descr'\\s*:\\s*'([^']+)'").find(headerStr)?.groupValues?.get(1) ?: return null
            val shapeBody = Regex("'shape'\\s*:\\s*\\(([^)]*)\\)").find(headerStr)?.groupValues?.get(1).orEmpty()
            val shapeDims = shapeBody.split(',')
                .mapNotNull { it.trim().toIntOrNull() }
                .toIntArray()

            val byteOrder = if (descr.startsWith(">")) ByteOrder.BIG_ENDIAN else ByteOrder.LITTLE_ENDIAN
            val payloadBytes = npyBytes.size - dataOffset
            val bb = ByteBuffer.wrap(npyBytes, dataOffset, payloadBytes).order(byteOrder)

            val floats = when {
                descr.endsWith("f4") -> FloatArray(payloadBytes / 4) { bb.float }
                descr.endsWith("f8") -> FloatArray(payloadBytes / 8) { bb.double.toFloat() }
                descr.endsWith("f2") -> FloatArray(payloadBytes / 2) { halfToFloat(bb.short.toInt() and 0xFFFF) }
                else -> return null
            }
            return NpyArray(shape = shapeDims, data = floats)
        }

        private fun halfToFloat(bits: Int): Float {
            val sign = (bits ushr 15) and 1
            val exp = (bits ushr 10) and 0x1F
            val mant = bits and 0x3FF
            val floatBits = when (exp) {
                0 -> {
                    if (mant == 0) {
                        sign shl 31
                    } else {
                        var m = mant
                        var e = -14
                        while ((m and 0x400) == 0) {
                            m = m shl 1
                            e--
                        }
                        m = m and 0x3FF
                        (sign shl 31) or ((e + 127) shl 23) or (m shl 13)
                    }
                }
                31 -> (sign shl 31) or (0xFF shl 23) or (mant shl 13)
                else -> (sign shl 31) or ((exp - 15 + 127) shl 23) or (mant shl 13)
            }
            return java.lang.Float.intBitsToFloat(floatBits)
        }
    }
}
