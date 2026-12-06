package com.example.sync

import android.content.Context
import android.net.Uri
import com.example.audio.vieneu.PronunciationDictionaryManager
import com.example.audio.vieneu.VieNeuTurboModelManager
import com.example.audio.vieneu.VieNeuTurboVoiceRepository
import com.example.data.AppDatabase
import com.example.data.CustomReplaceManager
import com.example.data.ErrorMemoryManager
import com.example.data.LibraryManager
import com.example.data.ReadingProgressEntity
import com.example.service.BookAudioPlaybackService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.zip.Deflater
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

// ==================== PHẦN 7: TRÌNH DUYỆT WEB QUÉT TRUYỆN & ĐỒNG BỘ (WebView, chạy ngầm, WebDAV, Google Drive, Dropbox) ====================

data class BackupExportSummary(
    val success: Boolean,
    val message: String,
    val fileName: String = "",
    val archiveSizeBytes: Long = 0L,
    val bookCount: Int = 0,
    val customVoiceCount: Int = 0,
    val dictionaryRuleCount: Int = 0,
    val uploadedToCloudProvider: String? = null
)

data class BackupRestoreSummary(
    val success: Boolean,
    val message: String,
    val restoredFileCount: Int = 0,
    val bookCount: Int = 0,
    val customVoiceCount: Int = 0,
    val dictionaryRuleCount: Int = 0,
    val restoredSyncConfig: Boolean = false,
    val triggeredVieNeuAutoDownload: Boolean = false
)

/**
 * Bộ máy Sao lưu (Xuất .zip) và Khôi phục (Nhập .zip) toàn bộ dữ liệu cá nhân BookFlux
 * (thuộc PHẦN 7: Đồng bộ):
 *
 * - LOẠI TRỪ tuyệt đối các tệp trọng số/model gốc nặng (.onnx) trong `vieneu_nano_models/`
 *   và toàn bộ bộ nhớ đệm (cacheDir, bản dịch đệm `translations/`, file tạm `.tmp`/`.part`).
 * - BAO GỒM đầy đủ 4 nhóm dữ liệu người dùng:
 *   1. Giọng đọc cá nhân & âm thanh mẫu đã import (`vieneu_nano_custom_voices/`, `custom_ambient/`, `.wav`/`.mp3`...).
 *   2. Thư viện sách, ảnh bìa, tiến độ chương/trang, dấu trang, ghi chú (`book_library/`, `wde_epubs/`, Room progress).
 *   3. Từ điển làm sạch CleanBook ("Thư viện thay thế nhanh" & "Thư viện ghi nhớ lỗi").
 *   4. Cài đặt cá nhân (font chữ, nền giấy, giọng đọc/EQ) & cấu hình đồng bộ (mã hóa lại qua Android Keystore khi khôi phục).
 */
class BackupRestoreManager(
    context: Context,
    private val credentialStore: CloudSyncCredentialStore = CloudSyncCredentialStore(context)
) {
    private val appContext = context.applicationContext

    suspend fun exportBackupToUri(
        destUri: Uri,
        includeStudioData: Boolean = false,
        onProgress: (progress: Float, label: String) -> Unit = { _, _ -> }
    ): BackupExportSummary = withContext(Dispatchers.IO) {
        val tempZip = File(appContext.cacheDir, "bookflux_export_${System.currentTimeMillis()}.zip")
        try {
            val summary = buildBackupZipFile(
                outputZip = tempZip,
                includeStudioData = includeStudioData
            ) { p, label ->
                onProgress((p * 0.85f).coerceIn(0f, 0.85f), label)
            }
            if (!summary.success) return@withContext summary

            onProgress(0.90f, "Đang ghi tệp sao lưu vào bộ nhớ đã chọn...")
            appContext.contentResolver.openOutputStream(destUri, "wt")?.use { out ->
                FileInputStream(tempZip).use { input ->
                    copyStreamBuffered(input, out)
                }
            } ?: return@withContext BackupExportSummary(
                success = false,
                message = "Không thể mở tệp đích để ghi bản sao lưu (.zip)."
            )

            onProgress(1f, "Xuất bản sao lưu hoàn tất")
            summary.copy(archiveSizeBytes = tempZip.length())
        } catch (t: Throwable) {
            BackupExportSummary(
                success = false,
                message = "Lỗi xuất bản sao lưu: ${t.message ?: "Không xác định"}"
            )
        } finally {
            runCatching { tempZip.delete() }
        }
    }

    suspend fun exportBackupToCloud(
        provider: CloudSyncProvider,
        providerDisplayName: String,
        includeStudioData: Boolean = false,
        onProgress: (progress: Float, label: String) -> Unit = { _, _ -> }
    ): BackupExportSummary = withContext(Dispatchers.IO) {
        if (!provider.isConnected()) {
            return@withContext BackupExportSummary(
                success = false,
                message = "Dịch vụ $providerDisplayName chưa được kết nối."
            )
        }
        val remoteName = buildDefaultBackupFileName()
        val tempZip = File(appContext.cacheDir, "bookflux_cloud_export_${System.currentTimeMillis()}.zip")
        try {
            val summary = buildBackupZipFile(
                outputZip = tempZip,
                includeStudioData = includeStudioData
            ) { p, label ->
                onProgress((p * 0.72f).coerceIn(0f, 0.72f), label)
            }
            if (!summary.success) return@withContext summary

            onProgress(0.80f, "Đang tải $remoteName lên $providerDisplayName...")
            val uploaded = provider.uploadFile(tempZip, remoteName)
            if (!uploaded) {
                return@withContext BackupExportSummary(
                    success = false,
                    message = "Không thể đẩy tệp $remoteName lên $providerDisplayName."
                )
            }
            onProgress(1f, "Đã đẩy bản sao lưu lên $providerDisplayName")
            val studioSuffix = if (includeStudioData) " (kèm trọn gói dữ liệu Studio)" else " (chỉ cài đặt & tiến độ)"
            summary.copy(
                fileName = remoteName,
                archiveSizeBytes = tempZip.length(),
                uploadedToCloudProvider = providerDisplayName,
                message = "Đã sao lưu & đẩy $remoteName (${formatSizeMb(tempZip.length())})$studioSuffix lên $providerDisplayName: " +
                    "${summary.bookCount} sách, ${summary.customVoiceCount} giọng cá nhân, ${summary.dictionaryRuleCount} mục từ điển."
            )
        } catch (t: Throwable) {
            BackupExportSummary(
                success = false,
                message = "Lỗi đẩy bản sao lưu lên $providerDisplayName: ${t.message ?: "Không xác định"}"
            )
        } finally {
            runCatching { tempZip.delete() }
        }
    }

    suspend fun importBackupFromUri(
        sourceUri: Uri,
        onProgress: (progress: Float, label: String) -> Unit = { _, _ -> }
    ): BackupRestoreSummary = withContext(Dispatchers.IO) {
        val tempZip = File(appContext.cacheDir, "bookflux_import_${System.currentTimeMillis()}.zip")
        try {
            onProgress(0.05f, "Đang đọc tệp bản sao lưu (.zip)...")
            appContext.contentResolver.openInputStream(sourceUri)?.use { input ->
                FileOutputStream(tempZip).use { out ->
                    copyStreamBuffered(input, out)
                }
            } ?: return@withContext BackupRestoreSummary(
                success = false,
                message = "Không thể đọc tệp sao lưu đã chọn."
            )
            if (!tempZip.isFile || tempZip.length() <= 0L) {
                return@withContext BackupRestoreSummary(
                    success = false,
                    message = "Tệp bản sao lưu rỗng hoặc không hợp lệ."
                )
            }
            restoreFromBackupZipFile(tempZip) { p, label ->
                onProgress((0.10f + p * 0.90f).coerceIn(0.10f, 1f), label)
            }
        } catch (t: Throwable) {
            BackupRestoreSummary(
                success = false,
                message = "Lỗi nhập bản sao lưu: ${t.message ?: "Không xác định"}"
            )
        } finally {
            runCatching { tempZip.delete() }
        }
    }

    // -------------------------------------------------------------------------
    // Core Export Pipeline (Full Settings + Optional Studio Models & Custom Voices)
    // -------------------------------------------------------------------------

    private suspend fun buildBackupZipFile(
        outputZip: File,
        includeStudioData: Boolean = false,
        onProgress: (progress: Float, label: String) -> Unit
    ): BackupExportSummary {
        onProgress(
            0.05f,
            if (includeStudioData) {
                "Đang quét sách, cài đặt & trọn bộ dữ liệu Studio..."
            } else {
                "Đang quét cài đặt, thư viện sách & từ điển..."
            }
        )
        val filesRoot = appContext.filesDir
        val filesToPack = collectUserFilesToBackup(filesRoot, includeStudioData = includeStudioData)

        val libraryManager = LibraryManager(appContext)
        // Bảo đảm 100% thông số đọc & nghe hiện tại (font, cỡ chữ, độ đậm 3 mức, giấy/ảnh nền, lề, giãn dòng/đoạn, giọng, tốc độ, EQ...)
        // đều được ghi đầy đủ vào SharedPreferences trước khi đóng gói .zip
        runCatching {
            val snapshotPrefs = libraryManager.getReaderPreferences()
            libraryManager.saveReaderPreferences(snapshotPrefs)
        }

        val (books, _) = runCatching { libraryManager.loadLibraryIndex() }.getOrDefault(emptyList<com.example.data.LibraryBook>() to emptyList())
        val customVoiceCount = if (includeStudioData) {
            runCatching {
                VieNeuTurboVoiceRepository.loadVoiceCatalog(appContext).count { it.isCustom }
            }.getOrDefault(0)
        } else {
            0
        }
        val packedStudioModelFiles = if (includeStudioData) {
            filesToPack.count { (rel, _) ->
                val seg0 = rel.substringBefore('/').lowercase(Locale.ROOT)
                seg0 in STUDIO_VIENEU_MODEL_DIRS
            }
        } else {
            0
        }
        val replaceRuleCount = runCatching { CustomReplaceManager(appContext).getRules().size }.getOrDefault(0)
        val errorRuleCount = runCatching { ErrorMemoryManager(appContext).getRuleCount() }.getOrDefault(0)
        val pronunciationRuleCount = runCatching { PronunciationDictionaryManager.getTotalRuleCount(appContext) }.getOrDefault(0)
        val totalDictRules = replaceRuleCount + errorRuleCount + pronunciationRuleCount

        val totalSteps = (filesToPack.size + USER_PREFS_NAMES.size + 3).coerceAtLeast(1)
        var completedSteps = 0

        ZipOutputStream(BufferedOutputStream(FileOutputStream(outputZip))).use { zos ->
            zos.setLevel(if (includeStudioData) Deflater.BEST_SPEED else Deflater.DEFAULT_COMPRESSION)

            // 1. Đóng gói các tệp trong filesDir (tùy chọn kèm toàn bộ dữ liệu Studio)
            for ((relPath, file) in filesToPack) {
                completedSteps++
                val pct = completedSteps.toFloat() / totalSteps.toFloat()
                onProgress(pct, "Đang nén dữ liệu (${completedSteps}/${filesToPack.size})...")
                val entryName = "$ZIP_FILES_PREFIX$relPath"
                zos.putNextEntry(ZipEntry(entryName).apply { time = file.lastModified() })
                FileInputStream(file).use { fis ->
                    copyStreamBuffered(fis, zos)
                }
                zos.closeEntry()
            }

            // 2. Đóng gói 100% SharedPreferences cá nhân (font, cỡ chữ, độ đậm, giấy/ảnh nền, lề trên/dưới/trái-phải, khoảng cách đoạn, giọng, tốc độ, EQ, từ điển...)
            onProgress(0.86f, "Đang đóng gói cài đặt đọc/nghe & từ điển...")
            val activeReaderPrefs = runCatching { libraryManager.getReaderPreferences() }.getOrNull()
            for (prefName in USER_PREFS_NAMES) {
                val prefs = appContext.getSharedPreferences(prefName, Context.MODE_PRIVATE)
                val mergedEntries = LinkedHashMap<String, Any?>()
                mergedEntries.putAll(prefs.all)
                if (prefName == READER_PREFS_NAME && activeReaderPrefs != null) {
                    mergedEntries.putIfAbsent(LibraryManager.KEY_TOP_MARGIN_DP, activeReaderPrefs.topMarginDp)
                    mergedEntries.putIfAbsent(LibraryManager.KEY_BOTTOM_MARGIN_DP, activeReaderPrefs.bottomMarginDp)
                    mergedEntries.putIfAbsent(LibraryManager.KEY_PARAGRAPH_SPACING_DP, activeReaderPrefs.paragraphSpacingDp)
                    mergedEntries.putIfAbsent(LibraryManager.KEY_CUSTOM_PAPER_BG_UPDATED_AT, activeReaderPrefs.customPaperBgUpdatedAt)
                    mergedEntries.putIfAbsent(LibraryManager.KEY_CUSTOM_PAPER_BG_OVERLAY_ALPHA, activeReaderPrefs.customPaperBgOverlayAlpha)
                    mergedEntries.putIfAbsent(LibraryManager.KEY_CUSTOM_PAPER_BG_OVERLAY_DARK, activeReaderPrefs.customPaperBgOverlayDark)
                }
                if (mergedEntries.isNotEmpty()) {
                    val jsonBytes = serializePrefsMapToJson(mergedEntries).toByteArray(Charsets.UTF_8)
                    zos.putNextEntry(ZipEntry("$ZIP_PREFS_PREFIX$prefName.json"))
                    zos.write(jsonBytes)
                    zos.closeEntry()
                }
                completedSteps++
            }

            // 3. Đóng gói tiến độ đọc trong Room DB
            onProgress(0.91f, "Đang đóng gói tiến độ đọc & dấu trang...")
            val roomEntities = runCatching {
                AppDatabase.getInstance(appContext).readingProgressDao().getAll()
            }.getOrDefault(emptyList())
            val roomJson = serializeRoomProgressEntities(roomEntities).toByteArray(Charsets.UTF_8)
            zos.putNextEntry(ZipEntry(ZIP_ROOM_PROGRESS_ENTRY))
            zos.write(roomJson)
            zos.closeEntry()
            completedSteps++

            // 4. Đóng gói cấu hình tài khoản đồng bộ (sẽ được mã hóa lại bằng Android Keystore khi khôi phục)
            onProgress(0.95f, "Đang đóng gói cấu hình đồng bộ...")
            val syncConfigJson = serializeSyncAccountConfig(credentialStore).toByteArray(Charsets.UTF_8)
            zos.putNextEntry(ZipEntry(ZIP_SYNC_CONFIG_ENTRY))
            zos.write(syncConfigJson)
            zos.closeEntry()
            completedSteps++

            // 5. Ghi manifest tổng quan
            val manifest = JSONObject().apply {
                put("formatVersion", BACKUP_FORMAT_VERSION)
                put("appName", "BookFlux")
                put("createdAtMillis", System.currentTimeMillis())
                put("includesStudioData", includeStudioData)
                put("studioModelFileCount", packedStudioModelFiles)
                put("bookCount", books.size)
                put("customVoiceCount", customVoiceCount)
                put("customReplaceRuleCount", replaceRuleCount)
                put("errorMemoryRuleCount", errorRuleCount)
                put("pronunciationRuleCount", pronunciationRuleCount)
                put("includedFileCount", filesToPack.size)
                put(
                    "excluded",
                    if (includeStudioData) {
                        "Temporary caches & incomplete downloads only"
                    } else {
                        "Studio VieNeu-TTS models, custom voices & temporary caches"
                    }
                )
            }
            zos.putNextEntry(ZipEntry(ZIP_MANIFEST_ENTRY))
            zos.write(manifest.toString(2).toByteArray(Charsets.UTF_8))
            zos.closeEntry()
        }

        val defaultName = buildDefaultBackupFileName()
        val sizeText = formatSizeMb(outputZip.length())
        val message = if (includeStudioData) {
            "Xuất trọn gói $defaultName ($sizeText): ${books.size} sách, cài đặt đọc/nghe, $packedStudioModelFiles tệp model Studio, $customVoiceCount giọng tự tạo & $totalDictRules mục từ điển."
        } else {
            "Xuất gọn $defaultName ($sizeText): ${books.size} sách, toàn bộ cài đặt đọc/nghe, tiến độ & $totalDictRules mục từ điển (không kèm dữ liệu Studio)."
        }
        return BackupExportSummary(
            success = true,
            fileName = defaultName,
            archiveSizeBytes = outputZip.length(),
            bookCount = books.size,
            customVoiceCount = customVoiceCount,
            dictionaryRuleCount = totalDictRules,
            message = message
        )
    }

    private fun collectUserFilesToBackup(
        filesRoot: File,
        includeStudioData: Boolean = false
    ): List<Pair<String, File>> {
        if (!filesRoot.exists() || !filesRoot.isDirectory) return emptyList()
        val collected = mutableListOf<Pair<String, File>>()
        val rootPath = filesRoot.canonicalPath

        fun walkDir(dir: File) {
            val children = dir.listFiles() ?: return
            for (child in children) {
                val canonical = runCatching { child.canonicalPath }.getOrNull() ?: continue
                if (!canonical.startsWith(rootPath + File.separator)) continue
                val rel = canonical.substring(rootPath.length + 1).replace('\\', '/')
                if (shouldExcludeRelativePath(rel, child.isDirectory, includeStudioData = includeStudioData)) continue
                if (child.isDirectory) {
                    walkDir(child)
                } else if (child.isFile && shouldIncludeUserFile(rel, includeStudioData = includeStudioData)) {
                    collected.add(rel to child)
                }
            }
        }

        walkDir(filesRoot)
        return collected.sortedBy { it.first }
    }

    // -------------------------------------------------------------------------
    // Core Restore Pipeline (Safe Staged Extraction + Keystore Re-Encryption + Studio Model Restore)
    // -------------------------------------------------------------------------

    private suspend fun restoreFromBackupZipFile(
        zipFile: File,
        onProgress: (progress: Float, label: String) -> Unit
    ): BackupRestoreSummary {
        val stageDir = File(appContext.cacheDir, "bookflux_restore_stage_${System.currentTimeMillis()}").apply {
            mkdirs()
        }
        try {
            // Bước 1: Kiểm tra tính hợp lệ và đếm số mục trong tệp .zip
            onProgress(0.05f, "Đang kiểm tra cấu trúc bản sao lưu...")
            var totalEntries = 0
            var hasValidStructure = false
            ZipInputStream(BufferedInputStream(FileInputStream(zipFile))).use { zis ->
                var entry = zis.nextEntry
                while (entry != null) {
                    val name = entry.name.replace('\\', '/')
                    if (!entry.isDirectory) totalEntries++
                    if (name == ZIP_MANIFEST_ENTRY ||
                        name.startsWith(ZIP_FILES_PREFIX) ||
                        name.startsWith(ZIP_PREFS_PREFIX) ||
                        name == ZIP_SYNC_CONFIG_ENTRY ||
                        name == ZIP_ROOM_PROGRESS_ENTRY
                    ) {
                        hasValidStructure = true
                    }
                    zis.closeEntry()
                    entry = zis.nextEntry
                }
            }

            if (!hasValidStructure || totalEntries == 0) {
                return BackupRestoreSummary(
                    success = false,
                    message = "Tệp .zip không phải bản sao lưu hợp lệ của BookFlux."
                )
            }

            // Bước 2: Giải nén an toàn vào thư mục tạm (chặn Zip-Slip; hỗ trợ giải nén trọn bộ dữ liệu Studio nếu có trong .zip)
            val stageFilesDir = File(stageDir, "files").apply { mkdirs() }
            val stageFilesCanonical = stageFilesDir.canonicalPath
            val restoredPrefsJson = LinkedHashMap<String, String>()
            var restoredRoomJson: String? = null
            var restoredSyncConfigJson: String? = null
            var extractedFileCount = 0
            var extractedStudioModelFiles = 0
            var processedEntries = 0

            ZipInputStream(BufferedInputStream(FileInputStream(zipFile))).use { zis ->
                var entry = zis.nextEntry
                while (entry != null) {
                    val rawName = entry.name.replace('\\', '/')
                    if (!entry.isDirectory) {
                        processedEntries++
                        val pct = 0.08f + (processedEntries.toFloat() / totalEntries.toFloat()) * 0.57f
                        onProgress(pct, "Đang giải nén (${processedEntries}/$totalEntries)...")

                        when {
                            rawName.startsWith(ZIP_FILES_PREFIX) -> {
                                val relPath = rawName.removePrefix(ZIP_FILES_PREFIX)
                                if (isSafeRelativePath(relPath) && !shouldExcludeRelativePath(relPath, false, includeStudioData = true)) {
                                    val destFile = File(stageFilesDir, relPath)
                                    val destCanonical = destFile.canonicalPath
                                    if (destCanonical.startsWith(stageFilesCanonical + File.separator)) {
                                        destFile.parentFile?.mkdirs()
                                        FileOutputStream(destFile).use { fos ->
                                            copyStreamBuffered(zis, fos)
                                        }
                                        extractedFileCount++
                                        val firstSeg = relPath.substringBefore('/').lowercase(Locale.ROOT)
                                        if (firstSeg in STUDIO_VIENEU_MODEL_DIRS) {
                                            extractedStudioModelFiles++
                                        }
                                    }
                                }
                            }
                            rawName.startsWith(ZIP_PREFS_PREFIX) && rawName.endsWith(".json") -> {
                                val prefName = rawName
                                    .removePrefix(ZIP_PREFS_PREFIX)
                                    .removeSuffix(".json")
                                if (prefName in USER_PREFS_NAMES) {
                                    restoredPrefsJson[prefName] = zis.readBytes().toString(Charsets.UTF_8)
                                }
                            }
                            rawName == ZIP_ROOM_PROGRESS_ENTRY -> {
                                restoredRoomJson = zis.readBytes().toString(Charsets.UTF_8)
                            }
                            rawName == ZIP_SYNC_CONFIG_ENTRY -> {
                                restoredSyncConfigJson = zis.readBytes().toString(Charsets.UTF_8)
                            }
                        }
                    }
                    zis.closeEntry()
                    entry = zis.nextEntry
                }
            }

            // Bước 3: Ghi đè đúng cấu trúc thư mục dữ liệu ứng dụng (nếu .zip có dữ liệu Studio sẽ khôi phục sạch, nếu không vẫn giữ nguyên model hiện có trên máy)
            onProgress(0.70f, "Đang khôi phục thư viện sách, giọng đọc & dữ liệu Studio...")
            val appFilesDir = appContext.filesDir
            applyStagedUserDirectories(stageFilesDir, appFilesDir)

            // Bước 4: Khôi phục 100% SharedPreferences đọc/nghe trực tiếp vào bộ nhớ & ổ đĩa (có hiệu lực ngay lập tức)
            onProgress(0.80f, "Đang áp dụng cài đặt đọc/nghe & từ điển...")
            for ((prefName, jsonText) in restoredPrefsJson) {
                restorePrefsFromJson(appContext, prefName, jsonText)
            }
            // Chuẩn hóa đường dẫn ảnh nền đọc sách khi khôi phục sang thiết bị khác
            normalizeRestoredCustomReaderBgPath(appContext)
            runCatching { com.example.ui.components.ReaderPaperTextureCache.clearCustomBackgroundCache() }

            // Bước 5: Khôi phục tiến độ đọc vào Room DB
            if (!restoredRoomJson.isNullOrBlank()) {
                onProgress(0.86f, "Đang khôi phục tiến độ đọc & dấu trang...")
                val dao = AppDatabase.getInstance(appContext).readingProgressDao()
                val entities = parseRoomProgressEntities(restoredRoomJson!!)
                for (entity in entities) {
                    dao.upsert(entity)
                }
            }

            // Bước 6: Khôi phục và mã hóa lại cấu hình tài khoản đồng bộ qua Android Keystore
            var restoredSync = false
            if (!restoredSyncConfigJson.isNullOrBlank()) {
                onProgress(0.91f, "Đang mã hóa lại cấu hình tài khoản đồng bộ...")
                restoredSync = restoreSyncAccountConfig(credentialStore, restoredSyncConfigJson!!)
            }

            // Bước 7: Xóa cache giọng đọc cũ & tải lại từ điển "Sửa cách đọc", đồng bộ dịch vụ âm thanh
            onProgress(0.95f, "Đang cập nhật danh sách sách, cài đặt & giọng đọc...")
            VieNeuTurboVoiceRepository.clearCache()
            val restoredPronunciationRules = runCatching {
                PronunciationDictionaryManager.reloadFromDisk(appContext).size
            }.getOrDefault(0)
            val restoredCustomVoices = runCatching {
                VieNeuTurboVoiceRepository.loadVoiceCatalog(appContext).count { it.isCustom }
            }.getOrDefault(0)
            val restoredBooks = runCatching {
                LibraryManager(appContext).loadLibraryIndex().first.size
            }.getOrDefault(0)
            val restoredDictRules = runCatching {
                CustomReplaceManager(appContext).getRules().size +
                    ErrorMemoryManager(appContext).getRuleCount() +
                    restoredPronunciationRules
            }.getOrDefault(restoredPronunciationRules)

            runCatching { BookAudioPlaybackService.syncSettings(appContext) }

            // Bước 8: Kiểm tra thư mục model gốc VieNeu-TTS — nếu bản sao lưu đã chứa model Studio, sẵn sàng dùng ngay không cần tải lại
            val baseModelsReady = VieNeuTurboModelManager.areAllModelsReady(appContext)
            var autoTriggeredDownload = false
            if (!baseModelsReady) {
                VieNeuTurboModelManager.startDownload(appContext)
                autoTriggeredDownload = true
            } else {
                VieNeuTurboModelManager.refreshStatus(appContext)
            }

            onProgress(1f, "Khôi phục dữ liệu hoàn tất")
            val summaryMsg = buildString {
                append("Khôi phục thành công: $restoredBooks sách, toàn bộ cài đặt đọc/nghe, $restoredCustomVoices giọng tự tạo & $restoredDictRules mục từ điển.")
                if (extractedStudioModelFiles > 0 && baseModelsReady) {
                    append("\nĐã khôi phục trọn bộ mô hình & dữ liệu Studio — sẵn sàng đọc ngay không cần tải lại.")
                } else if (autoTriggeredDownload) {
                    append("\nPhát hiện chưa có mô hình gốc VieNeu-TTS trên máy — đang tự động tải lại.")
                }
            }
            return BackupRestoreSummary(
                success = true,
                message = summaryMsg,
                restoredFileCount = extractedFileCount,
                bookCount = restoredBooks,
                customVoiceCount = restoredCustomVoices,
                dictionaryRuleCount = restoredDictRules,
                restoredSyncConfig = restoredSync,
                triggeredVieNeuAutoDownload = autoTriggeredDownload
            )
        } catch (t: Throwable) {
            return BackupRestoreSummary(
                success = false,
                message = "Lỗi khôi phục dữ liệu: ${t.message ?: "Không xác định"}"
            )
        } finally {
            runCatching { stageDir.deleteRecursively() }
        }
    }

    private fun applyStagedUserDirectories(stageFilesDir: File, targetFilesDir: File) {
        val stagedChildren = stageFilesDir.listFiles() ?: return
        for (child in stagedChildren) {
            val name = child.name
            val dest = File(targetFilesDir, name)
            if (child.isDirectory) {
                // Chỉ ghi đè sạch các thư mục thực sự có mặt trong bản sao lưu .zip
                if (name.lowercase(Locale.ROOT) in MANAGED_REPLACE_DIRS && dest.exists()) {
                    dest.deleteRecursively()
                }
                copyDirectoryRecursive(child, dest)
            } else if (child.isFile) {
                dest.parentFile?.mkdirs()
                child.copyTo(dest, overwrite = true)
            }
        }
    }

    private fun normalizeRestoredCustomReaderBgPath(context: Context) {
        val prefs = context.getSharedPreferences(READER_PREFS_NAME, Context.MODE_PRIVATE)
        val canonicalFile = File(context.filesDir, LibraryManager.CUSTOM_READER_BG_FILE_NAME)
        val savedPath = prefs.getString(KEY_CUSTOM_PAPER_BG_PATH, null)?.trim().orEmpty()

        // Nếu bản sao lưu cũ lưu ảnh nền trong book_library/custom_reader_bg*.jpg -> chuyển về tệp chuẩn filesDir/custom_reader_bg.jpg
        if (!canonicalFile.isFile && savedPath.isNotEmpty()) {
            val savedName = File(savedPath).name
            val legacyCandidate = if (savedName.isNotBlank()) {
                File(File(context.filesDir, "book_library"), savedName)
            } else {
                null
            }
            if (legacyCandidate != null && legacyCandidate.isFile) {
                runCatching {
                    legacyCandidate.copyTo(canonicalFile, overwrite = true)
                }
            }
        }

        if (canonicalFile.isFile && canonicalFile.length() > 0L) {
            val now = System.currentTimeMillis()
            canonicalFile.setLastModified(now)
            prefs.edit()
                .putString(KEY_CUSTOM_PAPER_BG_PATH, canonicalFile.absolutePath)
                .putLong(LibraryManager.KEY_CUSTOM_PAPER_BG_UPDATED_AT, now)
                .commit()
        } else if (savedPath.isNotEmpty() && !File(savedPath).isFile) {
            val editor = prefs.edit()
                .putString(KEY_CUSTOM_PAPER_BG_PATH, "")
                .putLong(LibraryManager.KEY_CUSTOM_PAPER_BG_UPDATED_AT, 0L)
            if (prefs.getString("reader_paper_theme", null) == "custom_image") {
                editor.putString("reader_paper_theme", "classic_sample")
            }
            editor.commit()
        }
    }

    private fun copyDirectoryRecursive(srcDir: File, dstDir: File) {
        dstDir.mkdirs()
        val entries = srcDir.listFiles() ?: return
        for (entry in entries) {
            val target = File(dstDir, entry.name)
            if (entry.isDirectory) {
                copyDirectoryRecursive(entry, target)
            } else if (entry.isFile) {
                target.parentFile?.mkdirs()
                entry.copyTo(target, overwrite = true)
            }
        }
    }

    private fun copyStreamBuffered(input: InputStream, output: OutputStream) {
        val buffer = ByteArray(16 * 1024)
        while (true) {
            val read = input.read(buffer)
            if (read <= 0) break
            output.write(buffer, 0, read)
        }
    }

    private fun formatSizeMb(bytes: Long): String {
        val mb = bytes / (1024.0 * 1024.0)
        return if (mb >= 1.0) {
            String.format(Locale.US, "%.1f MB", mb)
        } else {
            val kb = (bytes / 1024.0).coerceAtLeast(1.0)
            String.format(Locale.US, "%.0f KB", kb)
        }
    }

    companion object {
        private const val BACKUP_FORMAT_VERSION = 2
        private const val ZIP_MANIFEST_ENTRY = "manifest.json"
        private const val ZIP_FILES_PREFIX = "files/"
        private const val ZIP_PREFS_PREFIX = "prefs/"
        private const val ZIP_ROOM_PROGRESS_ENTRY = "database/reading_progress_room.json"
        private const val ZIP_SYNC_CONFIG_ENTRY = "sync/sync_account_config.json"
        private const val KEY_CUSTOM_PAPER_BG_PATH = "reader_custom_paper_bg_path"

        private val STUDIO_VIENEU_MODEL_DIRS = setOf(
            "vieneu_turbo_models",
            "vieneu_nano_models"
        )

        private val STUDIO_CUSTOM_VOICE_DIRS = setOf(
            "vieneu_turbo_custom_voices",
            "vieneu_nano_custom_voices"
        )

        private val STUDIO_ALL_DIRS = STUDIO_VIENEU_MODEL_DIRS + STUDIO_CUSTOM_VOICE_DIRS

        private val MANAGED_REPLACE_DIRS = setOf(
            "book_library",
            "vieneu_turbo_models",
            "vieneu_nano_models",
            "vieneu_turbo_custom_voices",
            "vieneu_nano_custom_voices",
            "wde_epubs",
            "history_diffs"
        )

        private val BASE_INCLUDED_ROOT_DIRS = setOf(
            "book_library",
            "wde_epubs",
            "history_diffs"
        )

        private val INCLUDED_ROOT_FILES = setOf(
            "error_memory_lib.json",
            PronunciationDictionaryManager.FILE_NAME,
            LibraryManager.CUSTOM_READER_BG_FILE_NAME
        )

        private val USER_AUDIO_EXTENSIONS = setOf(
            "wav", "mp3", "m4a", "ogg", "flac", "aac", "opus"
        )

        private const val READER_PREFS_NAME = "epub_clean_book_reader_prefs"

        private val USER_PREFS_NAMES = listOf(
            READER_PREFS_NAME,
            "epub_clean_ai_settings",
            "epub_clean_custom_replace_prefs",
            "epub_clean_error_memory_prefs",
            "epub_clean_manual_editor_prefs",
            "wde_scraper_prefs"
        )

        fun buildDefaultBackupFileName(nowMillis: Long = System.currentTimeMillis()): String {
            val datePart = SimpleDateFormat("yyyyMMdd", Locale.US).format(Date(nowMillis))
            return "BookFlux_Backup_$datePart.zip"
        }

        /**
         * Quy tắc lọc đường dẫn sao lưu / giải nén:
         * - Khi [includeStudioData] = false ("Chỉ xuất cài đặt & tiến độ"): loại trừ toàn bộ thư mục
         *   model VieNeu-TTS (`vieneu_turbo_models/`, `vieneu_nano_models/`), giọng tự tạo
         *   (`vieneu_turbo_custom_voices/`, `vieneu_nano_custom_voices/`) và tệp trọng số `.onnx`/`.data`/`.npz`.
         * - Khi [includeStudioData] = true ("Xuất trọn gói cả dữ liệu Studio" hoặc giải nén khôi phục):
         *   cho phép nén/giải nén đầy đủ mô hình VieNeu-TTS và toàn bộ giọng đọc tự tạo + file âm thanh mẫu.
         * - Luôn loại trừ cache tạm, bản dịch đệm (`translations/`), file tải dở (`.part`/`.tmp`) và crash log.
         */
        internal fun shouldExcludeRelativePath(
            relativePath: String,
            isDirectory: Boolean,
            includeStudioData: Boolean = false
        ): Boolean {
            val normalized = relativePath.replace('\\', '/').trimStart('/')
            if (normalized.isEmpty()) return true
            val lower = normalized.lowercase(Locale.ROOT)
            val segments = lower.split('/')

            if (!includeStudioData && segments.any { it in STUDIO_ALL_DIRS }) {
                return true
            }

            // Loại trừ các thư mục đệm tạm thời (cache, bản dịch đệm)
            if (segments.any {
                    it == "cache" ||
                        it == "code_cache" ||
                        it == "translations" ||
                        it == "edit_states" ||
                        it == "drafts"
                }
            ) {
                return true
            }

            if (!isDirectory) {
                // Luôn loại trừ tệp tải dở / file tạm / crash log
                if (lower.endsWith(".onnx.part") ||
                    lower.endsWith(".part") ||
                    lower.endsWith(".tmp") ||
                    lower.endsWith(".lock") ||
                    lower.endsWith(".wal") ||
                    lower.endsWith(".shm") ||
                    lower == "last_startup_crash.txt" ||
                    lower == "native_breadcrumb.txt"
                ) {
                    return true
                }
                if (!includeStudioData && (
                        lower.endsWith(".onnx") ||
                            lower.endsWith(".data") ||
                            lower.endsWith(".npz")
                        )
                ) {
                    return true
                }
            }
            return false
        }

        internal fun shouldIncludeUserFile(
            relativePath: String,
            includeStudioData: Boolean = false
        ): Boolean {
            val normalized = relativePath.replace('\\', '/').trimStart('/')
            if (normalized.isEmpty()) return false
            val firstSegment = normalized.substringBefore('/').lowercase(Locale.ROOT)
            if (firstSegment in BASE_INCLUDED_ROOT_DIRS) return true
            if (includeStudioData && firstSegment in STUDIO_ALL_DIRS) return true
            if (normalized in INCLUDED_ROOT_FILES) return true
            val ext = normalized.substringAfterLast('.', "").lowercase(Locale.ROOT)
            return includeStudioData && ext in USER_AUDIO_EXTENSIONS
        }

        internal fun isSafeRelativePath(relativePath: String): Boolean {
            if (relativePath.isBlank()) return false
            if (relativePath.contains('\u0000')) return false
            if (relativePath.startsWith("/") || relativePath.startsWith("\\")) return false
            val segments = relativePath.replace('\\', '/').split('/')
            return segments.none { it.isEmpty() || it == "." || it == ".." }
        }

        internal fun serializePrefsMapToJson(entries: Map<String, *>): String {
            val root = JSONObject()
            for ((key, value) in entries) {
                if (value == null) continue
                val wrapper = JSONObject()
                when (value) {
                    is String -> {
                        wrapper.put("type", "string")
                        wrapper.put("value", value)
                    }
                    is Boolean -> {
                        wrapper.put("type", "boolean")
                        wrapper.put("value", value)
                    }
                    is Int -> {
                        wrapper.put("type", "int")
                        wrapper.put("value", value)
                    }
                    is Long -> {
                        wrapper.put("type", "long")
                        wrapper.put("value", value)
                    }
                    is Float -> {
                        wrapper.put("type", "float")
                        wrapper.put("value", value.toDouble())
                    }
                    is Set<*> -> {
                        wrapper.put("type", "string_set")
                        val arr = JSONArray()
                        value.filterIsInstance<String>().forEach { arr.put(it) }
                        wrapper.put("value", arr)
                    }
                    else -> continue
                }
                root.put(key, wrapper)
            }
            return root.toString()
        }

        internal fun restorePrefsFromJson(context: Context, prefName: String, jsonText: String) {
            val root = runCatching { JSONObject(jsonText) }.getOrNull() ?: return
            val prefs = context.getSharedPreferences(prefName, Context.MODE_PRIVATE)
            val editor = prefs.edit().clear()
            val keys = root.keys()
            while (keys.hasNext()) {
                val key = keys.next()
                val wrapper = root.optJSONObject(key) ?: continue
                when (wrapper.optString("type")) {
                    "string" -> editor.putString(key, wrapper.optString("value", ""))
                    "boolean" -> editor.putBoolean(key, wrapper.optBoolean("value", false))
                    "int" -> editor.putInt(key, wrapper.optInt("value", 0))
                    "long" -> editor.putLong(key, wrapper.optLong("value", 0L))
                    "float" -> editor.putFloat(key, wrapper.optDouble("value", 0.0).toFloat())
                    "string_set" -> {
                        val arr = wrapper.optJSONArray("value")
                        val set = LinkedHashSet<String>()
                        if (arr != null) {
                            for (i in 0 until arr.length()) {
                                set.add(arr.optString(i))
                            }
                        }
                        editor.putStringSet(key, set)
                    }
                }
            }
            editor.commit()
        }

        private fun serializeRoomProgressEntities(entities: List<ReadingProgressEntity>): String {
            val arr = JSONArray()
            for (e in entities) {
                arr.put(
                    JSONObject().apply {
                        put("bookMd5", e.bookMd5)
                        put("localBookId", e.localBookId)
                        put("title", e.title)
                        put("currentPage", e.currentPage)
                        put("currentParagraphIndex", e.currentParagraphIndex)
                        put("totalPages", e.totalPages)
                        put("bookmarksJson", e.bookmarksJson)
                        put("timestamp", e.timestamp)
                    }
                )
            }
            return arr.toString()
        }

        private fun parseRoomProgressEntities(jsonText: String): List<ReadingProgressEntity> {
            val arr = runCatching { JSONArray(jsonText) }.getOrNull() ?: return emptyList()
            val list = ArrayList<ReadingProgressEntity>(arr.length())
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val md5 = obj.optString("bookMd5")
                if (md5.isBlank()) continue
                list.add(
                    ReadingProgressEntity(
                        bookMd5 = md5,
                        localBookId = obj.optString("localBookId", ""),
                        title = obj.optString("title", ""),
                        currentPage = obj.optInt("currentPage", 0),
                        currentParagraphIndex = obj.optInt("currentParagraphIndex", 0),
                        totalPages = obj.optInt("totalPages", 1).coerceAtLeast(1),
                        bookmarksJson = obj.optString("bookmarksJson", "[]"),
                        timestamp = obj.optLong("timestamp", 0L)
                    )
                )
            }
            return list
        }

        private fun serializeSyncAccountConfig(store: CloudSyncCredentialStore): String {
            return JSONObject().apply {
                put("activeProvider", store.activeProvider.storageKey)
                put("googleAccountEmail", store.googleAccountEmail ?: "")
                put("googleSyncFolderId", store.googleSyncFolderId ?: "")
                put("dropboxAccountLabel", store.dropboxAccountLabel ?: "")
                put("dropboxCredentialJson", store.dropboxCredentialJson ?: "")
                put("webDavUrl", store.webDavUrl)
                put("webDavUsername", store.webDavUsername)
                put("webDavPassword", store.webDavPassword)
                put("webDavConnected", store.webDavConnected)
                put("lastSyncAtMillis", store.lastSyncAtMillis)
            }.toString()
        }

        /**
         * Khôi phục cấu hình tài khoản đồng bộ vào [CloudSyncCredentialStore]
         * để Android Keystore ([EncryptedSharedPreferences]) tự động mã hóa lại an toàn trên máy đích.
         */
        private fun restoreSyncAccountConfig(store: CloudSyncCredentialStore, jsonText: String): Boolean {
            val obj = runCatching { JSONObject(jsonText) }.getOrNull() ?: return false
            val provider = CloudProviderType.fromKey(obj.optString("activeProvider", ""))
            store.activeProvider = provider

            val gEmail = obj.optString("googleAccountEmail", "").trim()
            val gFolder = obj.optString("googleSyncFolderId", "").trim()
            if (gEmail.isNotEmpty()) store.googleAccountEmail = gEmail
            if (gFolder.isNotEmpty()) store.googleSyncFolderId = gFolder

            val dbxLabel = obj.optString("dropboxAccountLabel", "").trim()
            val dbxCred = obj.optString("dropboxCredentialJson", "")
            if (dbxLabel.isNotEmpty()) store.dropboxAccountLabel = dbxLabel
            if (dbxCred.isNotBlank()) store.dropboxCredentialJson = dbxCred

            val wdUrl = obj.optString("webDavUrl", "").trim()
            val wdUser = obj.optString("webDavUsername", "").trim()
            val wdPass = obj.optString("webDavPassword", "")
            val wdConnected = obj.optBoolean("webDavConnected", false)
            if (wdUrl.isNotEmpty()) {
                store.webDavUrl = wdUrl
                store.webDavUsername = wdUser
                store.webDavPassword = wdPass
                store.webDavConnected = wdConnected
            }

            val lastSync = obj.optLong("lastSyncAtMillis", 0L)
            if (lastSync > 0L) store.lastSyncAtMillis = lastSync
            return true
        }
    }
}
