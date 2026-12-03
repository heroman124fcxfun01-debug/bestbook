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
import java.io.FileOutputStream
import java.util.concurrent.TimeUnit

sealed interface VieNeuModelDownloadState {
    data class NotDownloaded(
        val downloadedCount: Int = 0,
        val totalCount: Int = VieNeuNanoModelManager.MODEL_FILES.size,
        val partialBytes: Long = 0L
    ) : VieNeuModelDownloadState

    data class Downloading(
        val currentFileName: String,
        val fileIndex: Int,
        val totalFiles: Int,
        val fileBytesDownloaded: Long,
        val fileTotalBytes: Long,
        val overallProgress: Float
    ) : VieNeuModelDownloadState

    data class Ready(
        val totalSizeBytes: Long
    ) : VieNeuModelDownloadState

    data class Error(
        val message: String,
        val downloadedCount: Int,
        val totalCount: Int = VieNeuNanoModelManager.MODEL_FILES.size
    ) : VieNeuModelDownloadState
}

/**
 * Manages downloading, verifying, and removing the VieNeu-TTS v3 Nano ONNX weights
 * plus synced metadata (`config.json`, `constants.npz`, optional `voices_v3_nano.json`)
 * from HuggingFace (`pnnbao-ump/VieNeu-TTS-v3-Nano`) into internal app storage
 * (`filesDir/vieneu_nano_models/`).
 */
object VieNeuNanoModelManager {

    private const val LOG_TAG = "VieNeuModelMgr"

    const val HF_REPO_ID = "pnnbao-ump/VieNeu-TTS-v3-Nano"
    const val HF_TURBO_REPO_ID = "pnnbao-ump/VieNeu-TTS-v3-Turbo"
    private const val HF_BASE_URL = "https://huggingface.co/$HF_REPO_ID/resolve/main"
    private const val HF_TURBO_BASE_URL = "https://huggingface.co/$HF_TURBO_REPO_ID/resolve/main"
    private const val MODELS_DIR_NAME = "vieneu_nano_models"
    private const val MIN_VALID_ONNX_BYTES = 16_384L
    private const val MIN_VALID_NPZ_BYTES = 1_024L
    private const val MIN_VALID_JSON_BYTES = 128L

    const val FILE_TEXT_ENCODER = "text_encoder.onnx"
    const val FILE_DURATION_PREDICTOR = "duration_predictor.onnx"
    const val FILE_VECTOR_ESTIMATOR = "vector_estimator.onnx"
    const val FILE_CODEC_DECODER = "codec_decoder.onnx"

    // Cấu hình & hằng số CFG đồng bộ trực tiếp theo checkpoint ONNX trên HuggingFace
    const val FILE_CONFIG_JSON = "config.json"
    const val FILE_CONSTANTS_NPZ = "constants.npz"
    const val FILE_VOICES_JSON = "voices_v3_nano.json"

    // 3 bộ encoder ONNX dùng riêng cho tính năng Nhân bản giọng (Instant Voice Cloning)
    const val FILE_SPEAKER_ENCODER = "speaker_encoder.onnx"
    const val FILE_CODEC_ENCODER = "codec_encoder.onnx"
    const val FILE_REFERENCE_ENCODER = "reference_encoder.onnx"

    // Bộ khử nhiễu AI cho giọng mẫu (Resemble-Enhance ONNX — tùy chọn, tự fallback nếu không tải được)
    const val FILE_DENOISER = "denoiser.onnx"

    val CORE_ONNX_FILES: List<String> = listOf(
        FILE_TEXT_ENCODER,
        FILE_DURATION_PREDICTOR,
        FILE_VECTOR_ESTIMATOR,
        FILE_CODEC_DECODER
    )

    val METADATA_SYNC_FILES: List<String> = listOf(
        FILE_CONFIG_JSON,
        FILE_CONSTANTS_NPZ
    )

    val MODEL_FILES: List<String> = CORE_ONNX_FILES + METADATA_SYNC_FILES

    val CLONE_MODEL_FILES: List<String> = listOf(
        FILE_SPEAKER_ENCODER,
        FILE_CODEC_ENCODER,
        FILE_REFERENCE_ENCODER
    )

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val httpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .followRedirects(true)
            .followSslRedirects(true)
            .connectTimeout(25, TimeUnit.SECONDS)
            .readTimeout(90, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .build()
    }

    private val metadataHttpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .followRedirects(true)
            .followSslRedirects(true)
            .connectTimeout(8, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .writeTimeout(15, TimeUnit.SECONDS)
            .build()
    }

    private val _state = MutableStateFlow<VieNeuModelDownloadState>(VieNeuModelDownloadState.NotDownloaded())
    val state: StateFlow<VieNeuModelDownloadState> = _state.asStateFlow()

    @Volatile
    private var downloadJob: Job? = null

    @Volatile
    private var metadataSyncJob: Job? = null

    private val metadataSyncLock = Any()

    fun getModelDir(context: Context): File {
        return File(context.applicationContext.filesDir, MODELS_DIR_NAME)
    }

    fun getModelFile(context: Context, fileName: String): File {
        return File(getModelDir(context), fileName)
    }

    internal fun minValidBytesFor(fileName: String): Long = when {
        fileName.endsWith(".json", ignoreCase = true) -> MIN_VALID_JSON_BYTES
        fileName.endsWith(".npz", ignoreCase = true) -> MIN_VALID_NPZ_BYTES
        else -> MIN_VALID_ONNX_BYTES
    }

    private fun isValidLocalFile(file: File, fileName: String): Boolean {
        return file.exists() && file.isFile && file.length() >= minValidBytesFor(fileName)
    }

    fun areCoreOnnxModelsReady(context: Context): Boolean {
        val dir = getModelDir(context)
        return CORE_ONNX_FILES.all { name -> isValidLocalFile(File(dir, name), name) }
    }

    fun areMetadataFilesSynced(context: Context): Boolean {
        val dir = getModelDir(context)
        return METADATA_SYNC_FILES.all { name -> isValidLocalFile(File(dir, name), name) }
    }

    /**
     * Trả về `true` ngay khi 4 tệp trọng số ONNX cốt lõi đã có sẵn trên máy
     * (để không khóa chế độ đọc ngoại tuyến của người dùng đã tải sẵn 4 tệp ONNX trước đó;
     * còn `config.json` & `constants.npz` sẽ được tự động đồng bộ ngầm khi có mạng).
     */
    fun areAllModelsReady(context: Context): Boolean {
        return areCoreOnnxModelsReady(context)
    }

    fun areCloneModelsReady(context: Context): Boolean {
        val dir = getModelDir(context)
        return CLONE_MODEL_FILES.all { name -> isValidLocalFile(File(dir, name), name) }
    }

    fun isDenoiserReady(context: Context): Boolean {
        val f = File(getModelDir(context), FILE_DENOISER)
        return isValidLocalFile(f, FILE_DENOISER)
    }

    fun refreshStatus(context: Context): VieNeuModelDownloadState {
        if (downloadJob?.isActive == true) {
            return _state.value
        }
        val appContext = context.applicationContext
        val dir = getModelDir(appContext)
        val coreReady = areCoreOnnxModelsReady(appContext)
        var readyCount = 0
        var totalBytes = 0L
        for (name in MODEL_FILES) {
            val f = File(dir, name)
            if (isValidLocalFile(f, name)) {
                readyCount++
                totalBytes += f.length()
            }
        }
        val optionalVoices = File(dir, FILE_VOICES_JSON)
        if (isValidLocalFile(optionalVoices, FILE_VOICES_JSON)) {
            totalBytes += optionalVoices.length()
        }

        val next = if (coreReady) {
            VieNeuModelDownloadState.Ready(totalSizeBytes = totalBytes)
        } else {
            VieNeuModelDownloadState.NotDownloaded(
                downloadedCount = readyCount,
                totalCount = MODEL_FILES.size,
                partialBytes = totalBytes
            )
        }
        _state.value = next

        // Nếu người dùng đã có 4 tệp ONNX từ phiên bản trước nhưng còn thiếu config.json / constants.npz,
        // tự động tải bổ sung ngầm (~55 KB) để đồng bộ chuẩn với checkpoint HuggingFace.
        if (coreReady && !areMetadataFilesSynced(appContext)) {
            triggerBackgroundMetadataSync(appContext)
        }
        return next
    }

    /**
     * Tự động tải ngầm `config.json`, `constants.npz` (và tùy chọn `voices_v3_nano.json`)
     * nếu còn thiếu trong thư mục model. Không ném lỗi khi thiết bị đang ngoại tuyến.
     */
    fun triggerBackgroundMetadataSync(context: Context) {
        val appContext = context.applicationContext
        if (metadataSyncJob?.isActive == true) return
        metadataSyncJob = scope.launch {
            ensureMetadataSyncedBlocking(appContext)
        }
    }

    /**
     * Đồng bộ ngay `config.json` & `constants.npz` (và tùy chọn `voices_v3_nano.json`) từ HuggingFace
     * trước khi khởi tạo engine. Thất bại mạng sẽ tự fallback về tài nguyên đóng gói trong APK.
     *
     * @return `true` nếu ít nhất một tệp mới vừa được tải & xác thực thành công.
     */
    fun ensureMetadataSyncedBlocking(context: Context): Boolean {
        val appContext = context.applicationContext
        synchronized(metadataSyncLock) {
            val dir = getModelDir(appContext).apply { mkdirs() }
            var anyUpdated = false

            for (fileName in METADATA_SYNC_FILES) {
                val destFile = File(dir, fileName)
                if (isValidLocalFile(destFile, fileName)) continue
                val downloaded = runCatching {
                    downloadValidatedMetadataFile(dir, fileName, client = metadataHttpClient)
                }.onFailure { err ->
                    runCatching { Log.w(LOG_TAG, "Skip metadata sync for $fileName: ${err.message}") }
                }.getOrDefault(false)
                if (downloaded) {
                    anyUpdated = true
                }
            }

            // Tùy chọn: thử đồng bộ voices_v3_nano.json nếu repo có cung cấp ở thư mục gốc
            val voicesDest = File(dir, FILE_VOICES_JSON)
            if (!isValidLocalFile(voicesDest, FILE_VOICES_JSON)) {
                val voicesUpdated = runCatching {
                    downloadValidatedMetadataFile(dir, FILE_VOICES_JSON, client = metadataHttpClient)
                }.getOrDefault(false)
                if (voicesUpdated) {
                    anyUpdated = true
                }
            }

            if (anyUpdated) {
                VieNeuVoiceCloner.clearConfigCache()
                VieNeuVoiceRepository.clearCache()
                runCatching {
                    Log.i(LOG_TAG, "Synced VieNeu v3 Nano metadata from $HF_REPO_ID")
                }
            }
            return anyUpdated
        }
    }

    fun startDownload(context: Context) {
        val appContext = context.applicationContext
        if (downloadJob?.isActive == true) return
        if (areCoreOnnxModelsReady(appContext) && areMetadataFilesSynced(appContext)) {
            refreshStatus(appContext)
            return
        }

        downloadJob = scope.launch {
            val dir = getModelDir(appContext).apply { mkdirs() }
            val totalFiles = MODEL_FILES.size
            try {
                for ((index, fileName) in MODEL_FILES.withIndex()) {
                    if (!isActive) throw CancellationException()
                    val destFile = File(dir, fileName)
                    if (isValidLocalFile(destFile, fileName)) {
                        val doneProgress = (index + 1).toFloat() / totalFiles.toFloat()
                        _state.value = VieNeuModelDownloadState.Downloading(
                            currentFileName = fileName,
                            fileIndex = index + 1,
                            totalFiles = totalFiles,
                            fileBytesDownloaded = destFile.length(),
                            fileTotalBytes = destFile.length(),
                            overallProgress = doneProgress
                        )
                        continue
                    }

                    val partFile = File(dir, "$fileName.part")
                    val existingBytes = if (partFile.exists() && fileName.endsWith(".onnx")) partFile.length() else 0L
                    if (existingBytes == 0L && partFile.exists()) {
                        runCatching { partFile.delete() }
                    }
                    val url = "$HF_BASE_URL/$fileName"

                    _state.value = VieNeuModelDownloadState.Downloading(
                        currentFileName = fileName,
                        fileIndex = index + 1,
                        totalFiles = totalFiles,
                        fileBytesDownloaded = existingBytes,
                        fileTotalBytes = 0L,
                        overallProgress = index.toFloat() / totalFiles.toFloat()
                    )

                    downloadSingleFile(
                        url = url,
                        partFile = partFile,
                        destFile = destFile,
                        existingBytes = existingBytes,
                        minValidBytes = minValidBytesFor(fileName),
                        validator = { candidate -> validateDownloadedFile(candidate, fileName) }
                    ) { downloaded, total ->
                        val fileFraction = if (total > 0L) {
                            (downloaded.toFloat() / total.toFloat()).coerceIn(0f, 1f)
                        } else {
                            0f
                        }
                        val overall = ((index + fileFraction) / totalFiles.toFloat()).coerceIn(0f, 0.999f)
                        _state.value = VieNeuModelDownloadState.Downloading(
                            currentFileName = fileName,
                            fileIndex = index + 1,
                            totalFiles = totalFiles,
                            fileBytesDownloaded = downloaded,
                            fileTotalBytes = total,
                            overallProgress = overall
                        )
                    }
                }

                // Đồng bộ tùy chọn voices_v3_nano.json nếu có trên repo (không làm gián đoạn nếu 404)
                runCatching {
                    val voicesDest = File(dir, FILE_VOICES_JSON)
                    if (!isValidLocalFile(voicesDest, FILE_VOICES_JSON)) {
                        downloadValidatedMetadataFile(dir, FILE_VOICES_JSON, client = metadataHttpClient)
                    }
                }

                VieNeuVoiceCloner.clearConfigCache()
                VieNeuVoiceRepository.clearCache()

                // Final validation
                if (areCoreOnnxModelsReady(appContext)) {
                    var totalSize = MODEL_FILES.sumOf { File(dir, it).takeIf { f -> f.exists() }?.length() ?: 0L }
                    val voicesFile = File(dir, FILE_VOICES_JSON)
                    if (voicesFile.exists()) totalSize += voicesFile.length()
                    _state.value = VieNeuModelDownloadState.Ready(totalSizeBytes = totalSize)
                } else {
                    _state.value = VieNeuModelDownloadState.Error(
                        message = "Tải xuống chưa hoàn tất đầy đủ mô hình VieNeu v3 Nano. Vui lòng thử lại.",
                        downloadedCount = countReadyFiles(dir)
                    )
                }
            } catch (_: CancellationException) {
                downloadJob = null
                refreshStatus(appContext)
            } catch (e: Exception) {
                val friendly = when {
                    e.message?.contains("Unable to resolve host", ignoreCase = true) == true ->
                        "Không có kết nối mạng để tải mô hình VieNeu v3 Nano."
                    e.message?.contains("timeout", ignoreCase = true) == true ->
                        "Kết nối tải mô hình bị quá thời gian. Vui lòng thử lại để tiếp tục."
                    else -> e.message ?: "Lỗi khi tải mô hình VieNeu v3 Nano từ HuggingFace."
                }
                _state.value = VieNeuModelDownloadState.Error(
                    message = friendly,
                    downloadedCount = countReadyFiles(dir)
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
        metadataSyncJob?.cancel()
        metadataSyncJob = null
        val dir = getModelDir(context)
        if (dir.exists()) {
            dir.deleteRecursively()
        }
        VieNeuVoiceCloner.clearConfigCache()
        VieNeuVoiceRepository.clearCache()
        _state.value = VieNeuModelDownloadState.NotDownloaded(
            downloadedCount = 0,
            totalCount = MODEL_FILES.size,
            partialBytes = 0L
        )
    }

    suspend fun ensureCloneModelsDownloaded(
        context: Context,
        onProgress: (statusText: String, overallProgress: Float) -> Unit
    ) {
        val appContext = context.applicationContext
        if (areCloneModelsReady(appContext)) {
            onProgress("Đã sẵn sàng 3 bộ encoder nhân bản giọng", 1f)
            return
        }
        val dir = getModelDir(appContext).apply { mkdirs() }
        val totalFiles = CLONE_MODEL_FILES.size
        for ((index, fileName) in CLONE_MODEL_FILES.withIndex()) {
            if (!kotlinx.coroutines.currentCoroutineContext().isActive) throw CancellationException()
            val destFile = File(dir, fileName)
            if (isValidLocalFile(destFile, fileName)) {
                onProgress(
                    "Đã có $fileName (${index + 1}/$totalFiles)",
                    (index + 1).toFloat() / totalFiles.toFloat()
                )
                continue
            }
            val partFile = File(dir, "$fileName.part")
            val existingBytes = if (partFile.exists()) partFile.length() else 0L
            val url = "$HF_BASE_URL/$fileName"
            val label = when (fileName) {
                FILE_SPEAKER_ENCODER -> "encoder giọng nói"
                FILE_CODEC_ENCODER -> "encoder âm sắc"
                FILE_REFERENCE_ENCODER -> "encoder phong cách"
                else -> fileName
            }
            onProgress(
                "Đang tải $label (${index + 1}/$totalFiles)...",
                index.toFloat() / totalFiles.toFloat()
            )
            val currentCtx = kotlinx.coroutines.currentCoroutineContext()
            downloadSingleFile(
                url = url,
                partFile = partFile,
                destFile = destFile,
                existingBytes = existingBytes,
                minValidBytes = minValidBytesFor(fileName),
                isCancelled = { !currentCtx.isActive }
            ) { downloaded, total ->
                val frac = if (total > 0L) (downloaded.toFloat() / total.toFloat()).coerceIn(0f, 1f) else 0f
                val overall = ((index + frac) / totalFiles.toFloat()).coerceIn(0f, 0.999f)
                val sizeStr = if (total > 0L) {
                    "${formatBytes(downloaded)}/${formatBytes(total)}"
                } else {
                    formatBytes(downloaded)
                }
                onProgress("Đang tải $label (${index + 1}/$totalFiles • $sizeStr)", overall)
            }
        }
        if (!areCloneModelsReady(appContext)) {
            throw IllegalStateException("Chưa tải đủ 3 tệp encoder nhân bản giọng. Vui lòng thử lại.")
        }
        onProgress("Đã tải xong 3 bộ encoder nhân bản giọng", 1f)
    }

    /**
     * Tải bộ khử nhiễu AI `denoiser.onnx` (Resemble-Enhance) theo cơ chế tùy chọn:
     * ưu tiên repo Nano, tự động fallback sang repo Turbo (giống `v3nano.py`).
     * Trả về `true` nếu sẵn sàng, `false` nếu lỗi mạng/không có tệp để không chặn quá trình tạo giọng.
     */
    suspend fun ensureDenoiserDownloadedOptional(
        context: Context,
        onProgress: (statusText: String, progress: Float) -> Unit
    ): Boolean {
        val appContext = context.applicationContext
        if (isDenoiserReady(appContext)) {
            onProgress("Bộ khử nhiễu AI giọng mẫu đã sẵn sàng", 1f)
            return true
        }
        val dir = getModelDir(appContext).apply { mkdirs() }
        val destFile = File(dir, FILE_DENOISER)
        val partFile = File(dir, "$FILE_DENOISER.part")
        val candidateUrls = listOf(
            "$HF_BASE_URL/$FILE_DENOISER",
            "$HF_TURBO_BASE_URL/$FILE_DENOISER"
        )
        val currentCtx = kotlinx.coroutines.currentCoroutineContext()
        for (url in candidateUrls) {
            if (!currentCtx.isActive) throw CancellationException()
            val ok = runCatching {
                val existingBytes = if (partFile.exists()) partFile.length() else 0L
                onProgress("Đang tải bộ lọc khử nhiễu AI cho giọng mẫu...", 0.05f)
                downloadSingleFile(
                    url = url,
                    partFile = partFile,
                    destFile = destFile,
                    existingBytes = existingBytes,
                    minValidBytes = minValidBytesFor(FILE_DENOISER),
                    isCancelled = { !currentCtx.isActive }
                ) { downloaded, total ->
                    val frac = if (total > 0L) (downloaded.toFloat() / total.toFloat()).coerceIn(0f, 1f) else 0.3f
                    val sizeStr = if (total > 0L) "${formatBytes(downloaded)}/${formatBytes(total)}" else formatBytes(downloaded)
                    onProgress("Đang tải bộ lọc khử nhiễu AI ($sizeStr)", frac)
                }
                isDenoiserReady(appContext)
            }.onFailure { err ->
                if (err is CancellationException) throw err
                runCatching { partFile.delete() }
            }.getOrDefault(false)
            if (ok) {
                onProgress("Đã tải xong bộ lọc khử nhiễu AI", 1f)
                return true
            }
        }
        return false
    }

    private fun downloadValidatedMetadataFile(
        dir: File,
        fileName: String,
        client: OkHttpClient
    ): Boolean {
        val destFile = File(dir, fileName)
        val partFile = File(dir, "$fileName.sync.part")
        if (partFile.exists()) runCatching { partFile.delete() }
        val url = "$HF_BASE_URL/$fileName"
        return try {
            downloadSingleFile(
                url = url,
                partFile = partFile,
                destFile = destFile,
                existingBytes = 0L,
                minValidBytes = minValidBytesFor(fileName),
                client = client,
                isCancelled = { Thread.currentThread().isInterrupted },
                validator = { candidate -> validateDownloadedFile(candidate, fileName) },
                onProgress = { _, _ -> }
            )
            isValidLocalFile(destFile, fileName)
        } catch (e: Exception) {
            runCatching { partFile.delete() }
            throw e
        }
    }

    internal fun validateDownloadedFile(file: File, fileName: String): Boolean {
        if (!file.exists() || !file.isFile || file.length() < minValidBytesFor(fileName)) return false
        return when (fileName) {
            FILE_CONFIG_JSON -> runCatching {
                val cfg = VieNeuNanoOnnxEngine.parseConfigJson(file.readText(Charsets.UTF_8))
                cfg.vocab.isNotEmpty() && cfg.sampleRate >= 16_000
            }.getOrDefault(false)

            FILE_CONSTANTS_NPZ -> runCatching {
                val parsed = VieNeuNanoOnnxEngine.loadConstantsFromNpzFile(file)
                parsed != null && parsed.first.size == 192 && parsed.second.size == 50 * 256
            }.getOrDefault(false)

            FILE_VOICES_JSON -> runCatching {
                val root = JSONObject(file.readText(Charsets.UTF_8))
                val presets = root.optJSONObject("presets")
                presets != null && presets.length() > 0
            }.getOrDefault(false)

            else -> true
        }
    }

    private fun countReadyFiles(dir: File): Int {
        return MODEL_FILES.count { name -> isValidLocalFile(File(dir, name), name) }
    }

    private fun downloadSingleFile(
        url: String,
        partFile: File,
        destFile: File,
        existingBytes: Long,
        minValidBytes: Long = MIN_VALID_ONNX_BYTES,
        client: OkHttpClient = httpClient,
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

        val call = client.newCall(requestBuilder.build())
        call.execute().use { response ->
            if (!response.isSuccessful && response.code != 206) {
                // If Range was invalid (416), clean part file and retry from scratch
                if (response.code == 416 && existingBytes > 0L) {
                    partFile.delete()
                    downloadSingleFile(
                        url = url,
                        partFile = partFile,
                        destFile = destFile,
                        existingBytes = 0L,
                        minValidBytes = minValidBytes,
                        client = client,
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

    fun formatBytes(bytes: Long): String {
        if (bytes <= 0L) return "0 KB"
        if (bytes < 1024L * 1024L) {
            val kb = (bytes / 1024.0).coerceAtLeast(1.0)
            return String.format(java.util.Locale.US, "%.0f KB", kb)
        }
        val mb = bytes.toDouble() / (1024.0 * 1024.0)
        return if (mb >= 100.0) {
            String.format(java.util.Locale.US, "%.0f MB", mb)
        } else {
            String.format(java.util.Locale.US, "%.1f MB", mb)
        }
    }
}
