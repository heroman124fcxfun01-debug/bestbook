package com.example.audio.vieneu

import android.content.Context
import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.concurrent.TimeUnit
import java.util.zip.ZipInputStream

// ==================== PHẦN 5: GIỌNG ĐỌC OFFLINE VIENEU-TTS (Engine ONNX, bảng âm vị G2P, trình phát & highlight) ====================

/**
 * Manages downloading, verifying, and removing the **VieNeu-TTS v3 Turbo (48 kHz)** ONNX weights
 * + MOSS-Audio-Tokenizer-Nano-ONNX decoder weights as declared verbatim in
 * `src/vieneu/_v3_turbo_engine/onnx_runtime_lite.py`:
 *
 * - From `pnnbao-ump/VieNeu-TTS-v3-Turbo` (`onnx_update/` — FP32 full quality, safe on all ARM64 CPUs):
 *   `vieneu_prefill.onnx`, `vieneu_decode_step.onnx`, `vieneu_acoustic_cached.onnx`,
 *   `vieneu_backbone_shared.data`, `vieneu_v3_heads.npz`, `config.json`, `tokenizer.json`
 * - From `OpenMOSS-Team/MOSS-Audio-Tokenizer-Nano-ONNX` (repo root):
 *   `moss_audio_tokenizer_decode_full.onnx`, `moss_audio_tokenizer_decode_shared.data`
 * - Lazy voice cloning artifacts (only downloaded when user clones a voice in Turbo mode):
 *   `pnnbao-ump/VieNeu-TTS-v3-Turbo/speaker_encoder.onnx`,
 *   `OpenMOSS-Team/MOSS-Audio-Tokenizer-Nano-ONNX/moss_audio_tokenizer_encode.onnx`,
 *   `OpenMOSS-Team/MOSS-Audio-Tokenizer-Nano-ONNX/moss_audio_tokenizer_encode.data`
 */
object VieNeuTurboModelManager {

    private const val LOG_TAG = "VieNeuTurboModelMgr"

    const val HF_TURBO_REPO_ID = "pnnbao-ump/VieNeu-TTS-v3-Turbo"
    const val HF_CODEC_REPO_ID = "OpenMOSS-Team/MOSS-Audio-Tokenizer-Nano-ONNX"
    const val ONNX_SUBFOLDER = "onnx_update"

    private const val HF_TURBO_SUBFOLDER_URL = "https://huggingface.co/$HF_TURBO_REPO_ID/resolve/main/$ONNX_SUBFOLDER"
    private const val HF_TURBO_ROOT_URL = "https://huggingface.co/$HF_TURBO_REPO_ID/resolve/main"
    private const val HF_CODEC_ROOT_URL = "https://huggingface.co/$HF_CODEC_REPO_ID/resolve/main"

    private const val MODELS_DIR_NAME = "vieneu_turbo_models"
    private const val MIN_VALID_ONNX_BYTES = 8_192L
    private const val MIN_VALID_DATA_BYTES = 65_536L
    private const val MIN_VALID_NPZ_BYTES = 16_384L
    private const val MIN_VALID_JSON_BYTES = 128L

    // Turbo backbone + acoustic ONNX artifacts (`onnx_update`)
    const val FILE_PREFILL = "vieneu_prefill.onnx"
    const val FILE_DECODE_STEP = "vieneu_decode_step.onnx"
    const val FILE_ACOUSTIC_CACHED = "vieneu_acoustic_cached.onnx"
    const val FILE_BACKBONE_SHARED_DATA = "vieneu_backbone_shared.data"
    const val FILE_HEADS_NPZ = "vieneu_v3_heads.npz"
    const val FILE_CONFIG_JSON = "config.json"
    const val FILE_TOKENIZER_JSON = "tokenizer.json"

    // MOSS-Audio-Tokenizer-Nano-ONNX 48 kHz decoder
    const val FILE_MOSS_DECODE_FULL = "moss_audio_tokenizer_decode_full.onnx"
    const val FILE_MOSS_DECODE_SHARED_DATA = "moss_audio_tokenizer_decode_shared.data"

    // Lazy voice-cloning artifacts
    const val FILE_SPEAKER_ENCODER = "speaker_encoder.onnx"
    const val FILE_MOSS_ENCODE = "moss_audio_tokenizer_encode.onnx"
    const val FILE_MOSS_ENCODE_DATA = "moss_audio_tokenizer_encode.data"

    // Optional synced preset voices
    const val FILE_VOICES_JSON = "voices_v3_turbo.json"

    data class RemoteArtifact(
        val fileName: String,
        val url: String
    )

    val CORE_ARTIFACTS: List<RemoteArtifact> = listOf(
        RemoteArtifact(FILE_CONFIG_JSON, "$HF_TURBO_SUBFOLDER_URL/$FILE_CONFIG_JSON"),
        RemoteArtifact(FILE_TOKENIZER_JSON, "$HF_TURBO_SUBFOLDER_URL/$FILE_TOKENIZER_JSON"),
        RemoteArtifact(FILE_PREFILL, "$HF_TURBO_SUBFOLDER_URL/$FILE_PREFILL"),
        RemoteArtifact(FILE_DECODE_STEP, "$HF_TURBO_SUBFOLDER_URL/$FILE_DECODE_STEP"),
        RemoteArtifact(FILE_ACOUSTIC_CACHED, "$HF_TURBO_SUBFOLDER_URL/$FILE_ACOUSTIC_CACHED"),
        RemoteArtifact(FILE_BACKBONE_SHARED_DATA, "$HF_TURBO_SUBFOLDER_URL/$FILE_BACKBONE_SHARED_DATA"),
        RemoteArtifact(FILE_HEADS_NPZ, "$HF_TURBO_SUBFOLDER_URL/$FILE_HEADS_NPZ"),
        RemoteArtifact(FILE_MOSS_DECODE_FULL, "$HF_CODEC_ROOT_URL/$FILE_MOSS_DECODE_FULL"),
        RemoteArtifact(FILE_MOSS_DECODE_SHARED_DATA, "$HF_CODEC_ROOT_URL/$FILE_MOSS_DECODE_SHARED_DATA")
    )

    val CLONE_ARTIFACTS: List<RemoteArtifact> = listOf(
        RemoteArtifact(FILE_SPEAKER_ENCODER, "$HF_TURBO_ROOT_URL/$FILE_SPEAKER_ENCODER"),
        RemoteArtifact(FILE_MOSS_ENCODE, "$HF_CODEC_ROOT_URL/$FILE_MOSS_ENCODE"),
        RemoteArtifact(FILE_MOSS_ENCODE_DATA, "$HF_CODEC_ROOT_URL/$FILE_MOSS_ENCODE_DATA")
    )

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val httpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .followRedirects(true)
            .followSslRedirects(true)
            .connectTimeout(25, TimeUnit.SECONDS)
            .readTimeout(120, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .build()
    }

    private val _state = MutableStateFlow<VieNeuModelDownloadState>(
        VieNeuModelDownloadState.NotDownloaded(totalCount = CORE_ARTIFACTS.size)
    )
    val state: StateFlow<VieNeuModelDownloadState> = _state.asStateFlow()

    @Volatile
    private var downloadJob: Job? = null

    fun getModelDir(context: Context): File {
        return File(context.applicationContext.filesDir, MODELS_DIR_NAME)
    }

    fun getModelFile(context: Context, fileName: String): File {
        return File(getModelDir(context), fileName)
    }

    internal fun minValidBytesFor(fileName: String): Long = when {
        fileName.endsWith(".json", ignoreCase = true) -> MIN_VALID_JSON_BYTES
        fileName.endsWith(".npz", ignoreCase = true) -> MIN_VALID_NPZ_BYTES
        fileName.endsWith(".data", ignoreCase = true) -> MIN_VALID_DATA_BYTES
        else -> MIN_VALID_ONNX_BYTES
    }

    private fun isValidLocalFile(file: File, fileName: String): Boolean {
        return file.exists() && file.isFile && file.length() >= minValidBytesFor(fileName)
    }

    fun areAllModelsReady(context: Context): Boolean {
        val dir = getModelDir(context)
        return CORE_ARTIFACTS.all { art -> isValidLocalFile(File(dir, art.fileName), art.fileName) }
    }

    fun areCloneModelsReady(context: Context): Boolean {
        val dir = getModelDir(context)
        val spkReady = isValidLocalFile(File(dir, FILE_SPEAKER_ENCODER), FILE_SPEAKER_ENCODER) ||
            isValidLocalFile(
                VieNeuNanoModelManager.getModelFile(context, VieNeuNanoModelManager.FILE_SPEAKER_ENCODER),
                FILE_SPEAKER_ENCODER
            )
        val encReady = isValidLocalFile(File(dir, FILE_MOSS_ENCODE), FILE_MOSS_ENCODE) &&
            isValidLocalFile(File(dir, FILE_MOSS_ENCODE_DATA), FILE_MOSS_ENCODE_DATA)
        return spkReady && encReady
    }

    fun resolveSpeakerEncoderFile(context: Context): File {
        val turboFile = getModelFile(context, FILE_SPEAKER_ENCODER)
        if (isValidLocalFile(turboFile, FILE_SPEAKER_ENCODER)) return turboFile
        val nanoFile = VieNeuNanoModelManager.getModelFile(context, VieNeuNanoModelManager.FILE_SPEAKER_ENCODER)
        if (isValidLocalFile(nanoFile, FILE_SPEAKER_ENCODER)) return nanoFile
        return turboFile
    }

    fun refreshStatus(context: Context): VieNeuModelDownloadState {
        if (downloadJob?.isActive == true) {
            return _state.value
        }
        val appContext = context.applicationContext
        val dir = getModelDir(appContext)
        var readyCount = 0
        var totalBytes = 0L
        for (art in CORE_ARTIFACTS) {
            val f = File(dir, art.fileName)
            if (isValidLocalFile(f, art.fileName)) {
                readyCount++
                totalBytes += f.length()
            }
        }
        val next = if (readyCount == CORE_ARTIFACTS.size) {
            VieNeuModelDownloadState.Ready(totalSizeBytes = totalBytes)
        } else {
            VieNeuModelDownloadState.NotDownloaded(
                downloadedCount = readyCount,
                totalCount = CORE_ARTIFACTS.size,
                partialBytes = totalBytes
            )
        }
        _state.value = next
        return next
    }

    fun startDownload(context: Context) {
        val appContext = context.applicationContext
        if (downloadJob?.isActive == true) return
        if (areAllModelsReady(appContext)) {
            refreshStatus(appContext)
            return
        }

        downloadJob = scope.launch {
            val dir = getModelDir(appContext).apply { mkdirs() }
            val totalFiles = CORE_ARTIFACTS.size
            try {
                for ((index, art) in CORE_ARTIFACTS.withIndex()) {
                    if (!isActive) throw CancellationException()
                    val destFile = File(dir, art.fileName)
                    if (isValidLocalFile(destFile, art.fileName)) {
                        val doneProgress = (index + 1).toFloat() / totalFiles.toFloat()
                        _state.value = VieNeuModelDownloadState.Downloading(
                            currentFileName = art.fileName,
                            fileIndex = index + 1,
                            totalFiles = totalFiles,
                            fileBytesDownloaded = destFile.length(),
                            fileTotalBytes = destFile.length(),
                            overallProgress = doneProgress
                        )
                        continue
                    }

                    val partFile = File(dir, "${art.fileName}.part")
                    val resumable = !art.fileName.endsWith(".json", ignoreCase = true)
                    val existingBytes = if (resumable && partFile.exists()) partFile.length() else 0L
                    if (existingBytes == 0L && partFile.exists()) {
                        runCatching { partFile.delete() }
                    }

                    _state.value = VieNeuModelDownloadState.Downloading(
                        currentFileName = art.fileName,
                        fileIndex = index + 1,
                        totalFiles = totalFiles,
                        fileBytesDownloaded = existingBytes,
                        fileTotalBytes = 0L,
                        overallProgress = index.toFloat() / totalFiles.toFloat()
                    )

                    downloadSingleFile(
                        url = art.url,
                        partFile = partFile,
                        destFile = destFile,
                        existingBytes = existingBytes,
                        minValidBytes = minValidBytesFor(art.fileName),
                        validator = { candidate -> validateDownloadedFile(candidate, art.fileName) }
                    ) { downloaded, total ->
                        val frac = if (total > 0L) (downloaded.toFloat() / total.toFloat()).coerceIn(0f, 1f) else 0f
                        val overall = ((index + frac) / totalFiles.toFloat()).coerceIn(0f, 0.999f)
                        _state.value = VieNeuModelDownloadState.Downloading(
                            currentFileName = art.fileName,
                            fileIndex = index + 1,
                            totalFiles = totalFiles,
                            fileBytesDownloaded = downloaded,
                            fileTotalBytes = total,
                            overallProgress = overall
                        )
                    }
                }

                VieNeuTurboVoiceRepository.clearCache()
                if (areAllModelsReady(appContext)) {
                    val totalSize = CORE_ARTIFACTS.sumOf { File(dir, it.fileName).length() }
                    _state.value = VieNeuModelDownloadState.Ready(totalSizeBytes = totalSize)
                } else {
                    _state.value = VieNeuModelDownloadState.Error(
                        message = "Tải xuống chưa hoàn tất đầy đủ mô hình VieNeu v3 Turbo. Vui lòng thử lại.",
                        downloadedCount = countReadyFiles(dir),
                        totalCount = CORE_ARTIFACTS.size
                    )
                }
            } catch (_: CancellationException) {
                downloadJob = null
                refreshStatus(appContext)
            } catch (e: Exception) {
                runCatching { Log.e(LOG_TAG, "Turbo download failed", e) }
                val friendly = when {
                    e.message?.contains("Unable to resolve host", ignoreCase = true) == true ->
                        "Không có kết nối mạng để tải mô hình VieNeu v3 Turbo."
                    e.message?.contains("timeout", ignoreCase = true) == true ->
                        "Kết nối tải mô hình Turbo bị quá thời gian. Vui lòng bấm tải tiếp (hỗ trợ resume)."
                    else -> e.message ?: "Lỗi khi tải mô hình VieNeu v3 Turbo từ HuggingFace."
                }
                _state.value = VieNeuModelDownloadState.Error(
                    message = friendly,
                    downloadedCount = countReadyFiles(dir),
                    totalCount = CORE_ARTIFACTS.size
                )
            } finally {
                downloadJob = null
            }
        }
    }

    fun cancelDownload(context: Context) {
        downloadJob?.cancel()
        downloadJob = null
        refreshStatus(context)
    }

    fun deleteModels(context: Context) {
        downloadJob?.cancel()
        downloadJob = null
        val dir = getModelDir(context)
        if (dir.exists()) {
            dir.deleteRecursively()
        }
        VieNeuTurboVoiceRepository.clearCache()
        _state.value = VieNeuModelDownloadState.NotDownloaded(
            downloadedCount = 0,
            totalCount = CORE_ARTIFACTS.size,
            partialBytes = 0L
        )
    }

    suspend fun ensureCloneModelsDownloaded(
        context: Context,
        onProgress: (statusText: String, overallProgress: Float) -> Unit
    ) {
        val appContext = context.applicationContext
        if (areCloneModelsReady(appContext)) {
            onProgress("Đã sẵn sàng encoder nhân bản giọng Turbo 48 kHz", 1f)
            return
        }
        val dir = getModelDir(appContext).apply { mkdirs() }
        val totalFiles = CLONE_ARTIFACTS.size
        val currentCtx = kotlinx.coroutines.currentCoroutineContext()
        for ((index, art) in CLONE_ARTIFACTS.withIndex()) {
            if (!currentCtx.isActive) throw CancellationException()
            val destFile = File(dir, art.fileName)
            if (art.fileName == FILE_SPEAKER_ENCODER) {
                val existing = resolveSpeakerEncoderFile(appContext)
                if (isValidLocalFile(existing, FILE_SPEAKER_ENCODER)) {
                    onProgress("Đã có speaker_encoder (${index + 1}/$totalFiles)", (index + 1).toFloat() / totalFiles)
                    continue
                }
            } else if (isValidLocalFile(destFile, art.fileName)) {
                onProgress("Đã có ${art.fileName} (${index + 1}/$totalFiles)", (index + 1).toFloat() / totalFiles)
                continue
            }

            val partFile = File(dir, "${art.fileName}.part")
            val existingBytes = if (partFile.exists()) partFile.length() else 0L
            val label = when (art.fileName) {
                FILE_SPEAKER_ENCODER -> "encoder giọng nói"
                FILE_MOSS_ENCODE -> "MOSS codec encoder"
                FILE_MOSS_ENCODE_DATA -> "trọng số MOSS encoder"
                else -> art.fileName
            }
            onProgress("Đang tải $label (${index + 1}/$totalFiles)...", index.toFloat() / totalFiles)
            downloadSingleFile(
                url = art.url,
                partFile = partFile,
                destFile = destFile,
                existingBytes = existingBytes,
                minValidBytes = minValidBytesFor(art.fileName),
                isCancelled = { !currentCtx.isActive }
            ) { downloaded, total ->
                val frac = if (total > 0L) (downloaded.toFloat() / total.toFloat()).coerceIn(0f, 1f) else 0f
                val overall = ((index + frac) / totalFiles.toFloat()).coerceIn(0f, 0.999f)
                val sizeStr = if (total > 0L) {
                    "${VieNeuNanoModelManager.formatBytes(downloaded)}/${VieNeuNanoModelManager.formatBytes(total)}"
                } else {
                    VieNeuNanoModelManager.formatBytes(downloaded)
                }
                onProgress("Đang tải $label (${index + 1}/$totalFiles • $sizeStr)", overall)
            }
        }
        if (!areCloneModelsReady(appContext)) {
            throw IllegalStateException("Chưa tải đủ tệp encoder nhân bản giọng Turbo. Vui lòng thử lại.")
        }
        onProgress("Đã sẵn sàng encoder nhân bản giọng Turbo 48 kHz", 1f)
    }

    internal fun validateDownloadedFile(file: File, fileName: String): Boolean {
        if (!file.exists() || !file.isFile || file.length() < minValidBytesFor(fileName)) return false
        return when (fileName) {
            FILE_CONFIG_JSON -> runCatching {
                val root = JSONObject(file.readText(Charsets.UTF_8))
                root.optInt("n_vq", 0) > 0 && root.optInt("hidden_size", 0) > 0 && root.optInt("num_hidden_layers", 0) > 0
            }.getOrDefault(false)

            FILE_TOKENIZER_JSON -> runCatching {
                val tok = VieNeuTurboTokenizer.fromJson(file.readText(Charsets.UTF_8))
                tok.vocabSize() >= 256
            }.getOrDefault(false)

            FILE_HEADS_NPZ -> runCatching {
                var hasText = false
                var hasAudio = false
                ZipInputStream(FileInputStream(file).buffered()).use { zis ->
                    while (true) {
                        val entry = zis.nextEntry ?: break
                        val name = entry.name.substringAfterLast('/')
                        if (name == "text_emb.npy" || name == "text_emb") hasText = true
                        if (name == "audio_emb.npy" || name == "audio_emb") hasAudio = true
                        zis.closeEntry()
                    }
                }
                hasText && hasAudio
            }.getOrDefault(false)

            else -> true
        }
    }

    private fun countReadyFiles(dir: File): Int {
        return CORE_ARTIFACTS.count { art -> isValidLocalFile(File(dir, art.fileName), art.fileName) }
    }

    private fun downloadSingleFile(
        url: String,
        partFile: File,
        destFile: File,
        existingBytes: Long,
        minValidBytes: Long,
        isCancelled: () -> Boolean = { downloadJob?.isCancelled == true },
        validator: ((File) -> Boolean)? = null,
        onProgress: (downloaded: Long, total: Long) -> Unit
    ) {
        val requestBuilder = Request.Builder()
            .url(url)
            .header("User-Agent", "BookFlux-Android/2.0")
        if (existingBytes > 0L) {
            requestBuilder.header("Range", "bytes=$existingBytes-")
        }

        val call = httpClient.newCall(requestBuilder.build())
        call.execute().use { response ->
            if (!response.isSuccessful && response.code != 206) {
                if (response.code == 416 && existingBytes > 0L) {
                    partFile.delete()
                    downloadSingleFile(
                        url = url,
                        partFile = partFile,
                        destFile = destFile,
                        existingBytes = 0L,
                        minValidBytes = minValidBytes,
                        isCancelled = isCancelled,
                        validator = validator,
                        onProgress = onProgress
                    )
                    return
                }
                throw IllegalStateException("Máy chủ HuggingFace trả về mã ${response.code} khi tải ${destFile.name}.")
            }

            val body = response.body ?: throw IllegalStateException("Phản hồi rỗng khi tải ${destFile.name}.")
            val isResuming = response.code == 206 && existingBytes > 0L
            val contentLength = body.contentLength()
            val totalBytes = if (contentLength > 0L) {
                if (isResuming) existingBytes + contentLength else contentLength
            } else {
                0L
            }

            var downloaded = if (isResuming) existingBytes else 0L
            var lastEmitTime = 0L

            body.byteStream().use { input ->
                FileOutputStream(partFile, isResuming).use { output ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        if (Thread.currentThread().isInterrupted || isCancelled()) {
                            throw CancellationException()
                        }
                        val read = input.read(buffer)
                        if (read == -1) break
                        output.write(buffer, 0, read)
                        downloaded += read
                        val now = System.currentTimeMillis()
                        if (now - lastEmitTime >= 120L || (totalBytes > 0L && downloaded >= totalBytes)) {
                            lastEmitTime = now
                            onProgress(downloaded, totalBytes)
                        }
                    }
                    output.flush()
                }
            }

            if (partFile.length() < minValidBytes || (validator != null && !validator(partFile))) {
                partFile.delete()
                throw IllegalStateException("Tệp ${destFile.name} tải về bị hỏng hoặc không đúng định dạng.")
            }

            if (destFile.exists()) destFile.delete()
            if (!partFile.renameTo(destFile)) {
                partFile.copyTo(destFile, overwrite = true)
                partFile.delete()
            }
            onProgress(destFile.length(), destFile.length())
        }
    }
}
