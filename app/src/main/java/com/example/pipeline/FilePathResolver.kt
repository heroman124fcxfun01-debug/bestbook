package com.example.pipeline

import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.DocumentsContract
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.provider.Settings
import android.util.Log
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.documentfile.provider.DocumentFile
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream

private const val TAG = "FilePathResolver"

object FilePathResolver {

    fun hasAllFilesAccess(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Environment.isExternalStorageManager()
        } else {
            val readGranted = ContextCompat.checkSelfPermission(
                context,
                android.Manifest.permission.READ_EXTERNAL_STORAGE
            ) == PackageManager.PERMISSION_GRANTED
            val writeGranted = ContextCompat.checkSelfPermission(
                context,
                android.Manifest.permission.WRITE_EXTERNAL_STORAGE
            ) == PackageManager.PERMISSION_GRANTED
            readGranted && writeGranted
        }
    }

    fun buildAllFilesAccessIntent(context: Context): Intent {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            try {
                Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION).apply {
                    data = Uri.parse("package:${context.packageName}")
                }
            } catch (_: Exception) {
                Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION)
            }
        } else {
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                data = Uri.parse("package:${context.packageName}")
            }
        }
    }

    fun inspectSourceFile(context: Context, uri: Uri): SourceFileInfo? {
        try {
            context.contentResolver.takePersistableUriPermission(
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            )
        } catch (_: SecurityException) {
            // Some document providers do not grant persistable write permissions; still usable.
        } catch (_: Exception) {
            // Ignore non-persistable URI providers.
        }

        var displayName = "book.epub"
        var fileSize = 0L

        context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) {
                val nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (nameIndex >= 0) {
                    displayName = cursor.getString(nameIndex) ?: displayName
                }
                val sizeIndex = cursor.getColumnIndex(OpenableColumns.SIZE)
                if (sizeIndex >= 0 && !cursor.isNull(sizeIndex)) {
                    fileSize = cursor.getLong(sizeIndex)
                }
            }
        }

        val resolvedPath = resolveAbsolutePath(context, uri)
        if (resolvedPath != null) {
            val f = File(resolvedPath)
            if (displayName == "book.epub" && f.name.isNotBlank()) {
                displayName = f.name
            }
            if (fileSize <= 0L && f.exists()) {
                fileSize = f.length()
            }
        }

        val mimeType = context.contentResolver.getType(uri).orEmpty().lowercase()
        val fileType = InputFileType.fromFileNameOrMime(displayName, mimeType) ?: return null

        val parentDir = resolvedPath?.let { File(it).parent }

        return SourceFileInfo(
            displayName = displayName,
            sourceUriString = uri.toString(),
            resolvedFilePath = resolvedPath,
            resolvedParentDir = parentDir,
            fileType = fileType,
            fileSizeBytes = fileSize
        )
    }

    fun copyInputToWorkFile(context: Context, source: SourceFileInfo, destFile: File): File {
        destFile.parentFile?.mkdirs()
        val directFile = source.resolvedFilePath?.let { File(it) }
        if (directFile != null && directFile.exists() && directFile.canRead()) {
            FileInputStream(directFile).use { input ->
                FileOutputStream(destFile).use { output ->
                    input.copyTo(output, bufferSize = 32 * 1024)
                }
            }
            return destFile
        }

        val uri = Uri.parse(source.sourceUriString)
        context.contentResolver.openInputStream(uri)?.use { input ->
            FileOutputStream(destFile).use { output ->
                input.copyTo(output, bufferSize = 32 * 1024)
            }
        } ?: throw IllegalStateException("Không thể đọc dữ liệu từ tệp đã chọn.")
        return destFile
    }

    fun resolveTreeUriDisplayPath(treeUri: Uri): String {
        val rawDocId = runCatching { DocumentsContract.getTreeDocumentId(treeUri) }.getOrNull()
        if (rawDocId.isNullOrBlank()) return "Thư mục đã chọn"
        val split = rawDocId.split(":")
        val volume = split.firstOrNull().orEmpty()
        val relPath = split.getOrNull(1).orEmpty().trimStart('/')
        return when {
            volume.equals("primary", ignoreCase = true) -> {
                if (relPath.isBlank()) "/Bộ nhớ trong" else "/$relPath"
            }
            relPath.isBlank() -> "/$volume"
            else -> "/$volume/$relPath"
        }
    }

    fun resolveTreeUriToAbsoluteDir(treeUri: Uri): File? {
        val rawDocId = runCatching { DocumentsContract.getTreeDocumentId(treeUri) }.getOrNull()
            ?: return null
        val split = rawDocId.split(":")
        val volume = split.firstOrNull().orEmpty()
        val relPath = split.getOrNull(1).orEmpty().trimStart('/')
        val candidate = when {
            volume.equals("primary", ignoreCase = true) -> {
                val root = Environment.getExternalStorageDirectory()
                if (relPath.isBlank()) root else File(root, relPath)
            }
            volume.isNotBlank() -> {
                val root = File("/storage/$volume")
                if (relPath.isBlank()) root else File(root, relPath)
            }
            else -> null
        }
        return candidate?.takeIf { it.exists() && it.isDirectory }
    }

    fun saveCleanedEpub(
        context: Context,
        tempEpubFile: File,
        source: SourceFileInfo,
        mode: SaveMode,
        customTreeUri: Uri? = null
    ): SaveResult {
        if (!tempEpubFile.exists() || tempEpubFile.length() == 0L) {
            return SaveResult.Failure("Tệp EPUB đầu ra không tồn tại hoặc rỗng.")
        }

        return try {
            when (mode) {
                SaveMode.REPLACE_ORIGINAL -> saveReplaceOriginal(context, tempEpubFile, source)
                SaveMode.KEEP_ORIGINAL -> {
                    if (customTreeUri != null) {
                        saveKeepOriginalToCustomFolder(context, tempEpubFile, source, customTreeUri)
                    } else {
                        saveKeepOriginal(context, tempEpubFile, source)
                    }
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed saving EPUB", e)
            SaveResult.Failure(e.localizedMessage ?: "Không thể ghi tệp vào bộ nhớ.")
        }
    }

    /**
     * Ghi đè trực tiếp tệp gốc trên bộ nhớ điện thoại bằng Android Storage Access Framework
     * ([DocumentFile] + [android.content.ContentResolver.openOutputStream]), tự động fallback
     * sang ghi trực tiếp nguyên tử nếu provider không cấp quyền ghi SAF nhưng có đường dẫn ghi được.
     * Nếu tệp gốc chỉ đọc hoặc là PDF không thể ghi đè cùng tên, trả về [SaveResult.Failure] để gợi ý "Lưu mới".
     */
    fun overwriteOriginalViaDocumentFile(
        context: Context,
        tempEpubFile: File,
        sourceUri: Uri,
        source: SourceFileInfo
    ): SaveResult {
        if (!tempEpubFile.exists() || tempEpubFile.length() == 0L) {
            return SaveResult.Failure("Tệp EPUB sạch không tồn tại hoặc rỗng.")
        }

        return try {
            if (source.fileType == InputFileType.EPUB) {
                val docFile = runCatching { DocumentFile.fromSingleUri(context, sourceUri) }.getOrNull()
                val safWriteError = tryOverwriteUriBytes(context, tempEpubFile, sourceUri)
                if (safWriteError == null) {
                    val outName = docFile?.name?.takeIf { it.isNotBlank() } ?: source.displayName
                    return SaveResult.Success(
                        outputFileName = outName,
                        outputDisplayPath = "${source.displayParentFolder}/$outName",
                        savedAbsolutePath = source.resolvedFilePath,
                        savedUriString = sourceUri.toString(),
                        mode = SaveMode.REPLACE_ORIGINAL
                    )
                }

                // Fallback: ghi nguyên tử trực tiếp nếu có quyền ghi thư mục gốc
                val originalPath = source.resolvedFilePath
                val parentDir = source.resolvedParentDir
                if (originalPath != null && parentDir != null) {
                    val dir = File(parentDir)
                    val targetFile = File(originalPath)
                    if (dir.exists() && dir.canWrite()) {
                        val stagingFile = File(dir, ".tmp_${System.currentTimeMillis()}_${targetFile.name}")
                        FileInputStream(tempEpubFile).use { input ->
                            FileOutputStream(stagingFile).use { output ->
                                input.copyTo(output, bufferSize = 32 * 1024)
                            }
                        }
                        if (targetFile.exists()) targetFile.delete()
                        if (!stagingFile.renameTo(targetFile)) {
                            stagingFile.copyTo(targetFile, overwrite = true)
                            stagingFile.delete()
                        }
                        return SaveResult.Success(
                            outputFileName = targetFile.name,
                            outputDisplayPath = formatFriendlyPath(targetFile.absolutePath),
                            savedAbsolutePath = targetFile.absolutePath,
                            savedUriString = Uri.fromFile(targetFile).toString(),
                            mode = SaveMode.REPLACE_ORIGINAL
                        )
                    }
                }

                return SaveResult.Failure(
                    "Không thể ghi đè trực tiếp tệp gốc (${safWriteError.localizedMessage ?: "tệp chỉ đọc"}). Hãy chọn \"Lưu mới\" để lưu bản EPUB sạch sang bộ nhớ."
                )
            } else {
                // Tệp nguồn là PDF -> không bao giờ ghi byte EPUB vào đuôi .pdf gây hỏng tệp.
                // Nếu thư mục gốc ghi trực tiếp được thì tạo <tên>.epub bên cạnh và xóa PDF cũ;
                // nếu chỉ có quyền đọc SAF thì báo rõ và gợi ý "Lưu mới".
                val originalPath = source.resolvedFilePath
                val parentDir = source.resolvedParentDir
                if (originalPath != null && parentDir != null) {
                    val dir = File(parentDir)
                    if (dir.exists() && dir.canWrite()) {
                        val targetFile = File(dir, "${source.baseNameWithoutExt}.epub")
                        val stagingFile = File(dir, ".tmp_${System.currentTimeMillis()}_${targetFile.name}")
                        FileInputStream(tempEpubFile).use { input ->
                            FileOutputStream(stagingFile).use { output ->
                                input.copyTo(output, bufferSize = 32 * 1024)
                            }
                        }
                        if (targetFile.exists()) targetFile.delete()
                        if (!stagingFile.renameTo(targetFile)) {
                            stagingFile.copyTo(targetFile, overwrite = true)
                            stagingFile.delete()
                        }
                        val originalPdf = File(originalPath)
                        if (originalPdf.exists() && originalPdf.absolutePath != targetFile.absolutePath) {
                            originalPdf.delete()
                        }
                        return SaveResult.Success(
                            outputFileName = targetFile.name,
                            outputDisplayPath = formatFriendlyPath(targetFile.absolutePath),
                            savedAbsolutePath = targetFile.absolutePath,
                            savedUriString = Uri.fromFile(targetFile).toString(),
                            mode = SaveMode.REPLACE_ORIGINAL
                        )
                    }
                }
                return SaveResult.Failure(
                    "Tệp nguồn định dạng .${source.fileType.extension} không thể ghi đè trực tiếp thành EPUB tại chỗ. Hãy chọn \"Lưu mới\" để lưu bản EPUB sạch vào bộ nhớ."
                )
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed overwriting original file via SAF", e)
            SaveResult.Failure(
                e.localizedMessage ?: "Không thể ghi đè tệp gốc. Hãy chọn \"Lưu mới\"."
            )
        }
    }

    /**
     * Lưu bản EPUB sạch sang một URI mới được người dùng chọn qua `CreateDocument("application/epub+zip")`.
     */
    fun saveCleanedEpubToCreatedUri(
        context: Context,
        tempEpubFile: File,
        destinationUri: Uri,
        fallbackFileName: String
    ): SaveResult {
        if (!tempEpubFile.exists() || tempEpubFile.length() == 0L) {
            return SaveResult.Failure("Tệp EPUB sạch không tồn tại hoặc rỗng.")
        }
        return try {
            val writeError = tryOverwriteUriBytes(context, tempEpubFile, destinationUri)
            if (writeError != null) {
                return SaveResult.Failure(
                    writeError.localizedMessage ?: "Không thể ghi tệp mới vào vị trí đã chọn."
                )
            }
            val docFile = runCatching { DocumentFile.fromSingleUri(context, destinationUri) }.getOrNull()
            val outName = docFile?.name?.takeIf { it.isNotBlank() } ?: fallbackFileName
            val resolvedAbs = runCatching { resolveAbsolutePath(context, destinationUri) }.getOrNull()
            val displayPath = if (!resolvedAbs.isNullOrBlank()) {
                formatFriendlyPath(resolvedAbs)
            } else {
                outName
            }
            SaveResult.Success(
                outputFileName = outName,
                outputDisplayPath = displayPath,
                savedAbsolutePath = resolvedAbs,
                savedUriString = destinationUri.toString(),
                mode = SaveMode.KEEP_ORIGINAL
            )
        } catch (e: Exception) {
            Log.e(TAG, "Failed saving cleaned EPUB to created URI", e)
            SaveResult.Failure(e.localizedMessage ?: "Không thể lưu tệp EPUB mới.")
        }
    }

    /**
     * Lưu bản EPUB sạch vào thư mục SAF ([treeUri]) qua [DocumentFile.fromTreeUri] (dùng cho lưu mới hàng loạt).
     */
    fun saveCleanedEpubToTreeViaDocumentFile(
        context: Context,
        tempEpubFile: File,
        treeUri: Uri,
        desiredFileName: String
    ): SaveResult {
        if (!tempEpubFile.exists() || tempEpubFile.length() == 0L) {
            return SaveResult.Failure("Tệp EPUB sạch không tồn tại hoặc rỗng.")
        }
        return try {
            val treeDir = DocumentFile.fromTreeUri(context, treeUri)
                ?: return SaveResult.Failure("Không thể truy cập thư mục đã chọn.")
            val safeDesired = if (desiredFileName.lowercase().endsWith(".epub")) {
                desiredFileName
            } else {
                "$desiredFileName.epub"
            }
            val uniqueName = resolveUniqueDocumentName(treeDir, safeDesired)
            val createdDoc = treeDir.createFile("application/epub+zip", uniqueName)
                ?: return SaveResult.Failure("Không thể tạo tệp \"$uniqueName\" trong thư mục đã chọn.")
            val writeError = tryOverwriteUriBytes(context, tempEpubFile, createdDoc.uri)
            if (writeError != null) {
                runCatching { createdDoc.delete() }
                return SaveResult.Failure(
                    writeError.localizedMessage ?: "Không thể ghi dữ liệu vào thư mục đã chọn."
                )
            }
            val finalName = createdDoc.name?.takeIf { it.isNotBlank() } ?: uniqueName
            val friendlyDir = resolveTreeUriDisplayPath(treeUri)
            SaveResult.Success(
                outputFileName = finalName,
                outputDisplayPath = "$friendlyDir/$finalName",
                savedAbsolutePath = null,
                savedUriString = createdDoc.uri.toString(),
                mode = SaveMode.KEEP_ORIGINAL
            )
        } catch (e: Exception) {
            Log.e(TAG, "Failed saving cleaned EPUB to DocumentTree", e)
            SaveResult.Failure(e.localizedMessage ?: "Không thể lưu tệp vào thư mục đã chọn.")
        }
    }

    /**
     * Đọc trước toàn bộ nội dung tệp từ URI (`ACTION_OPEN_DOCUMENT` / `EXTRA_ALLOW_MULTIPLE`)
     * vào thư mục đệm cục bộ của ứng dụng ngay khi quyền đọc SAF còn hiệu lực, tránh lỗi mất luồng
     * `InputStream` khi xử lý tuần tự nhiều sách.
     */
    fun stageSourceToLocalCache(
        context: Context,
        uri: Uri,
        stagingDir: File,
        index: Int
    ): Pair<SourceFileInfo, File>? {
        val source = inspectSourceFile(context, uri)?.takeIf { it.fileType.isTextBook } ?: return null
        stagingDir.mkdirs()
        val safeBase = source.baseNameWithoutExt
            .replace(Regex("""[^\p{L}\p{N}_\- ]"""), "_")
            .trim()
            .take(48)
            .ifBlank { "book_$index" }
        val stagedFile = File(stagingDir, "src_${index}_${safeBase}.${source.fileType.extension}")

        var copied = false
        var lastError: Exception? = null

        // Ưu tiên đọc trực tiếp qua ContentResolver InputStream khi quyền SAF vừa được cấp
        try {
            context.contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(stagedFile).use { output ->
                    input.copyTo(output, bufferSize = 32 * 1024)
                    output.flush()
                }
                copied = stagedFile.exists() && stagedFile.length() > 0L
            }
        } catch (e: Exception) {
            lastError = e
        }

        // Dự phòng đọc từ đường dẫn tệp cục bộ nếu ContentResolver không mở được
        if (!copied) {
            val directFile = source.resolvedFilePath?.let { File(it) }
            if (directFile != null && directFile.exists() && directFile.canRead()) {
                FileInputStream(directFile).use { input ->
                    FileOutputStream(stagedFile).use { output ->
                        input.copyTo(output, bufferSize = 32 * 1024)
                        output.flush()
                    }
                }
                copied = stagedFile.exists() && stagedFile.length() > 0L
            }
        }

        if (!copied) {
            runCatching { stagedFile.delete() }
            throw lastError ?: IllegalStateException("Không thể đọc nội dung tệp \"${source.displayName}\".")
        }

        val normalizedSource = source.copy(
            fileSizeBytes = stagedFile.length()
        )
        return normalizedSource to stagedFile
    }

    /**
     * Ghi đè hàng loạt trong thư mục SAF ([treeUri]) do người dùng chọn qua `ACTION_OPEN_DOCUMENT_TREE`:
     * - Tự động tìm khớp tên tệp gốc trong thư mục và ghi đè trực tiếp không hỏi lại từng tệp.
     * - Với tệp nguồn không phải EPUB (như PDF/TXT/MOBI), tránh ghi byte EPUB đè lên đuôi cũ gây hỏng tệp:
     *   tự động tìm/ghi đè tệp `<TenSach>.epub` tương ứng ngay trong thư mục đó.
     */
    fun overwriteMatchingFileInTree(
        context: Context,
        tempEpubFile: File,
        treeUri: Uri,
        source: SourceFileInfo
    ): SaveResult {
        if (!tempEpubFile.exists() || tempEpubFile.length() == 0L) {
            return SaveResult.Failure("Tệp EPUB sạch không tồn tại hoặc rỗng.")
        }

        val targetFileName = if (source.fileType == InputFileType.EPUB) {
            source.displayName
        } else {
            "${source.baseNameWithoutExt}.epub"
        }
        val friendlyDir = resolveTreeUriDisplayPath(treeUri)

        return try {
            // 1. Nhánh nhanh qua hệ thống tệp trực tiếp nếu thư mục ghi được trực tiếp
            val directDir = resolveTreeUriToAbsoluteDir(treeUri)
            if (directDir != null && directDir.canWrite()) {
                val matchedFile = findMatchingFileInDir(directDir, targetFileName)
                if (matchedFile != null || source.fileType != InputFileType.EPUB) {
                    val destFile = matchedFile ?: File(directDir, targetFileName)
                    val staging = File(directDir, ".tmp_${System.currentTimeMillis()}_${destFile.name}")
                    FileInputStream(tempEpubFile).use { input ->
                        FileOutputStream(staging).use { output ->
                            input.copyTo(output, bufferSize = 32 * 1024)
                            output.flush()
                        }
                    }
                    if (destFile.exists()) destFile.delete()
                    if (!staging.renameTo(destFile)) {
                        staging.copyTo(destFile, overwrite = true)
                        staging.delete()
                    }
                    return SaveResult.Success(
                        outputFileName = destFile.name,
                        outputDisplayPath = formatFriendlyPath(destFile.absolutePath),
                        savedAbsolutePath = destFile.absolutePath,
                        savedUriString = Uri.fromFile(destFile).toString(),
                        mode = SaveMode.REPLACE_ORIGINAL
                    )
                }
            }

            // 2. Ghi đè chuẩn SAF DocumentFile.fromTreeUri (hoạt động trên mọi phiên bản Android & thẻ nhớ)
            val treeDir = DocumentFile.fromTreeUri(context, treeUri)
                ?: return SaveResult.Failure("Không thể truy cập thư mục đã chọn.")

            val matchedDoc = findMatchingDocumentInTree(treeDir, targetFileName)
            if (matchedDoc != null) {
                val writeError = tryOverwriteUriBytes(context, tempEpubFile, matchedDoc.uri)
                if (writeError != null) {
                    return SaveResult.Failure(
                        "Không thể ghi đè \"${matchedDoc.name ?: targetFileName}\": ${writeError.localizedMessage ?: "tệp chỉ đọc"}"
                    )
                }
                val finalName = matchedDoc.name?.takeIf { it.isNotBlank() } ?: targetFileName
                return SaveResult.Success(
                    outputFileName = finalName,
                    outputDisplayPath = "$friendlyDir/$finalName",
                    savedAbsolutePath = directDir?.let { File(it, finalName).takeIf { f -> f.exists() }?.absolutePath },
                    savedUriString = matchedDoc.uri.toString(),
                    mode = SaveMode.REPLACE_ORIGINAL
                )
            }

            // Nếu tệp gốc là EPUB nhưng chưa tìm thấy trong thư mục đã chọn -> thử ghi đè trực tiếp qua URI gốc nếu có quyền
            if (source.fileType == InputFileType.EPUB) {
                val fallbackDirect = overwriteOriginalViaDocumentFile(
                    context = context,
                    tempEpubFile = tempEpubFile,
                    sourceUri = Uri.parse(source.sourceUriString),
                    source = source
                )
                if (fallbackDirect is SaveResult.Success) {
                    return fallbackDirect
                }
                return SaveResult.Failure(
                    "Không tìm thấy tệp gốc \"$targetFileName\" trong thư mục $friendlyDir để ghi đè."
                )
            }

            // Với tệp nguồn PDF/TXT/MOBI chưa có bản .epub sẵn trong thư mục -> tạo mới bản .epub sạch tại đúng thư mục
            val createdDoc = treeDir.createFile("application/epub+zip", targetFileName)
                ?: return SaveResult.Failure("Không thể tạo tệp \"$targetFileName\" trong thư mục đã chọn.")
            val writeError = tryOverwriteUriBytes(context, tempEpubFile, createdDoc.uri)
            if (writeError != null) {
                runCatching { createdDoc.delete() }
                return SaveResult.Failure(
                    writeError.localizedMessage ?: "Không thể ghi tệp \"$targetFileName\"."
                )
            }
            val finalName = createdDoc.name?.takeIf { it.isNotBlank() } ?: targetFileName
            SaveResult.Success(
                outputFileName = finalName,
                outputDisplayPath = "$friendlyDir/$finalName",
                savedAbsolutePath = null,
                savedUriString = createdDoc.uri.toString(),
                mode = SaveMode.REPLACE_ORIGINAL
            )
        } catch (e: Exception) {
            Log.e(TAG, "Failed overwriting matching file in tree: $targetFileName", e)
            SaveResult.Failure(e.localizedMessage ?: "Không thể ghi đè tệp \"$targetFileName\".")
        }
    }

    /**
     * Lưu mới hàng loạt vào thư mục đích ([treeUri]) với tên tệp dạng `<TenSach>_Clean.epub`.
     */
    fun saveBatchNewCopyInTree(
        context: Context,
        tempEpubFile: File,
        treeUri: Uri,
        source: SourceFileInfo
    ): SaveResult {
        val desiredName = "${source.baseNameWithoutExt}_Clean.epub"
        val resolvedDir = resolveTreeUriToAbsoluteDir(treeUri)
        if (resolvedDir != null && resolvedDir.canWrite()) {
            return try {
                val targetFile = resolveUniqueFile(resolvedDir, desiredName)
                FileInputStream(tempEpubFile).use { input ->
                    FileOutputStream(targetFile).use { output ->
                        input.copyTo(output, bufferSize = 32 * 1024)
                        output.flush()
                    }
                }
                SaveResult.Success(
                    outputFileName = targetFile.name,
                    outputDisplayPath = formatFriendlyPath(targetFile.absolutePath),
                    savedAbsolutePath = targetFile.absolutePath,
                    savedUriString = Uri.fromFile(targetFile).toString(),
                    mode = SaveMode.KEEP_ORIGINAL
                )
            } catch (e: Exception) {
                Log.w(TAG, "Direct batch save fallback to SAF DocumentFile for $desiredName", e)
                saveCleanedEpubToTreeViaDocumentFile(context, tempEpubFile, treeUri, desiredName)
            }
        }
        return saveCleanedEpubToTreeViaDocumentFile(context, tempEpubFile, treeUri, desiredName)
    }

    private fun findMatchingFileInDir(dir: File, targetFileName: String): File? {
        val exact = File(dir, targetFileName)
        if (exact.exists() && exact.isFile) return exact
        val normalizedTarget = java.text.Normalizer.normalize(targetFileName, java.text.Normalizer.Form.NFC)
        return dir.listFiles()?.firstOrNull { candidate ->
            candidate.isFile && java.text.Normalizer.normalize(candidate.name, java.text.Normalizer.Form.NFC)
                .equals(normalizedTarget, ignoreCase = true)
        }
    }

    private fun findMatchingDocumentInTree(treeDir: DocumentFile, targetFileName: String): DocumentFile? {
        val exact = treeDir.findFile(targetFileName)
        if (exact != null && exact.isFile) return exact
        val normalizedTarget = java.text.Normalizer.normalize(targetFileName, java.text.Normalizer.Form.NFC)
        return treeDir.listFiles().firstOrNull { candidate ->
            val candidateName = candidate.name ?: return@firstOrNull false
            candidate.isFile && java.text.Normalizer.normalize(candidateName, java.text.Normalizer.Form.NFC)
                .equals(normalizedTarget, ignoreCase = true)
        }
    }

    private fun resolveUniqueDocumentName(treeDir: DocumentFile, desiredName: String): String {
        if (treeDir.findFile(desiredName) == null) return desiredName
        val base = desiredName.removeSuffix(".epub")
        var counter = 2
        while (counter < 999) {
            val candidate = "${base}_$counter.epub"
            if (treeDir.findFile(candidate) == null) return candidate
            counter++
        }
        return "${base}_${System.currentTimeMillis()}.epub"
    }

    private fun tryOverwriteUriBytes(context: Context, sourceFile: File, targetUri: Uri): Exception? {
        var lastError: Exception? = null
        for (mode in listOf("wt", "w", "rwt")) {
            try {
                val outStream = context.contentResolver.openOutputStream(targetUri, mode)
                if (outStream != null) {
                    outStream.use { out ->
                        FileInputStream(sourceFile).use { input ->
                            input.copyTo(out, bufferSize = 32 * 1024)
                        }
                        out.flush()
                    }
                    return null
                }
            } catch (e: Exception) {
                lastError = e
            }
        }
        return lastError ?: IllegalStateException("Không thể mở luồng ghi cho tệp đích.")
    }

    private fun saveKeepOriginalToCustomFolder(
        context: Context,
        tempEpubFile: File,
        source: SourceFileInfo,
        treeUri: Uri
    ): SaveResult {
        val outputName = source.cleanCopyFileName

        // 1. Direct filesystem fast-path if tree resolves to a writable folder
        val resolvedDir = resolveTreeUriToAbsoluteDir(treeUri)
        if (resolvedDir != null && resolvedDir.canWrite()) {
            val targetFile = resolveUniqueFile(resolvedDir, outputName)
            FileInputStream(tempEpubFile).use { input ->
                FileOutputStream(targetFile).use { output ->
                    input.copyTo(output, bufferSize = 32 * 1024)
                }
            }
            return SaveResult.Success(
                outputFileName = targetFile.name,
                outputDisplayPath = formatFriendlyPath(targetFile.absolutePath),
                savedAbsolutePath = targetFile.absolutePath,
                savedUriString = Uri.fromFile(targetFile).toString(),
                mode = SaveMode.KEEP_ORIGINAL
            )
        }

        // 2. Standard Android SAF DocumentTree write (works on any folder/SD card)
        val treeDocId = DocumentsContract.getTreeDocumentId(treeUri)
        val parentDocUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, treeDocId)
        val createdUri = DocumentsContract.createDocument(
            context.contentResolver,
            parentDocUri,
            "application/epub+zip",
            outputName
        ) ?: throw IllegalStateException("Không thể tạo tệp mới trong thư mục đã chọn.")

        context.contentResolver.openOutputStream(createdUri, "wt")?.use { out ->
            FileInputStream(tempEpubFile).use { input ->
                input.copyTo(out, bufferSize = 32 * 1024)
            }
        } ?: throw IllegalStateException("Không thể ghi dữ liệu vào thư mục đã chọn.")

        val friendlyDir = resolveTreeUriDisplayPath(treeUri)
        return SaveResult.Success(
            outputFileName = outputName,
            outputDisplayPath = "$friendlyDir/$outputName",
            savedAbsolutePath = null,
            savedUriString = createdUri.toString(),
            mode = SaveMode.KEEP_ORIGINAL
        )
    }

    private fun saveReplaceOriginal(
        context: Context,
        tempEpubFile: File,
        source: SourceFileInfo
    ): SaveResult {
        val originalPath = source.resolvedFilePath
        val parentDir = source.resolvedParentDir

        // 1. Direct filesystem write (enabled by MANAGE_EXTERNAL_STORAGE)
        if (originalPath != null && parentDir != null) {
            val dir = File(parentDir)
            if (dir.exists() && dir.canWrite()) {
                val targetFile = if (source.fileType == InputFileType.EPUB) {
                    File(originalPath)
                } else {
                    // Input was PDF -> output must always be valid .epub in same folder; remove old PDF if replacing
                    File(dir, "${source.baseNameWithoutExt}.epub")
                }

                val stagingFile = File(dir, ".tmp_${System.currentTimeMillis()}_${targetFile.name}")
                FileInputStream(tempEpubFile).use { input ->
                    FileOutputStream(stagingFile).use { output ->
                        input.copyTo(output, bufferSize = 32 * 1024)
                    }
                }

                if (targetFile.exists()) {
                    targetFile.delete()
                }
                val renamed = stagingFile.renameTo(targetFile)
                if (!renamed) {
                    stagingFile.copyTo(targetFile, overwrite = true)
                    stagingFile.delete()
                }

                if (source.fileType != InputFileType.EPUB) {
                    val originalNonEpub = File(originalPath)
                    if (originalNonEpub.exists() && originalNonEpub.absolutePath != targetFile.absolutePath) {
                        originalNonEpub.delete()
                    }
                }

                return SaveResult.Success(
                    outputFileName = targetFile.name,
                    outputDisplayPath = formatFriendlyPath(targetFile.absolutePath),
                    savedAbsolutePath = targetFile.absolutePath,
                    savedUriString = Uri.fromFile(targetFile).toString(),
                    mode = SaveMode.REPLACE_ORIGINAL
                )
            }
        }

        // 2. Fallback: overwrite directly via ContentResolver if EPUB URI allows write
        if (source.fileType == InputFileType.EPUB) {
            val uri = Uri.parse(source.sourceUriString)
            context.contentResolver.openOutputStream(uri, "wt")?.use { out ->
                FileInputStream(tempEpubFile).use { input ->
                    input.copyTo(out, bufferSize = 32 * 1024)
                }
                return SaveResult.Success(
                    outputFileName = source.displayName,
                    outputDisplayPath = source.displayParentFolder + "/" + source.displayName,
                    savedAbsolutePath = source.resolvedFilePath,
                    savedUriString = source.sourceUriString,
                    mode = SaveMode.REPLACE_ORIGINAL
                )
            }
        }

        // 3. Final safe fallback if storage manager wasn't granted yet
        return saveToFallbackDocumentsDir(context, tempEpubFile, "${source.baseNameWithoutExt}.epub", SaveMode.REPLACE_ORIGINAL)
    }

    private fun saveKeepOriginal(
        context: Context,
        tempEpubFile: File,
        source: SourceFileInfo
    ): SaveResult {
        val outputName = source.cleanCopyFileName
        val parentDir = source.resolvedParentDir

        if (parentDir != null) {
            val dir = File(parentDir)
            if (dir.exists() && dir.canWrite()) {
                val targetFile = resolveUniqueFile(dir, outputName)
                FileInputStream(tempEpubFile).use { input ->
                    FileOutputStream(targetFile).use { output ->
                        input.copyTo(output, bufferSize = 32 * 1024)
                    }
                }
                return SaveResult.Success(
                    outputFileName = targetFile.name,
                    outputDisplayPath = formatFriendlyPath(targetFile.absolutePath),
                    savedAbsolutePath = targetFile.absolutePath,
                    savedUriString = Uri.fromFile(targetFile).toString(),
                    mode = SaveMode.KEEP_ORIGINAL
                )
            }
        }

        return saveToFallbackDocumentsDir(context, tempEpubFile, outputName, SaveMode.KEEP_ORIGINAL)
    }

    private fun saveToFallbackDocumentsDir(
        context: Context,
        tempEpubFile: File,
        desiredName: String,
        mode: SaveMode
    ): SaveResult {
        val publicDocs = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOCUMENTS)
        val appDir = File(publicDocs, "EpubCleanAI").apply { mkdirs() }
        val targetDir = if (appDir.exists() && appDir.canWrite()) {
            appDir
        } else {
            File(context.getExternalFilesDir(Environment.DIRECTORY_DOCUMENTS) ?: context.filesDir, "EpubCleanAI")
                .apply { mkdirs() }
        }
        val targetFile = resolveUniqueFile(targetDir, desiredName)
        FileInputStream(tempEpubFile).use { input ->
            FileOutputStream(targetFile).use { output ->
                input.copyTo(output, bufferSize = 32 * 1024)
            }
        }
        return SaveResult.Success(
            outputFileName = targetFile.name,
            outputDisplayPath = formatFriendlyPath(targetFile.absolutePath),
            savedAbsolutePath = targetFile.absolutePath,
            savedUriString = Uri.fromFile(targetFile).toString(),
            mode = mode
        )
    }

    private fun resolveUniqueFile(dir: File, fileName: String): File {
        val direct = File(dir, fileName)
        if (!direct.exists()) return direct
        val base = fileName.removeSuffix(".epub")
        var counter = 2
        while (counter < 999) {
            val candidate = File(dir, "${base}_$counter.epub")
            if (!candidate.exists()) return candidate
            counter++
        }
        return File(dir, "${base}_${System.currentTimeMillis()}.epub")
    }

    fun formatFriendlyPath(absolutePath: String): String {
        return absolutePath.removePrefix("/storage/emulated/0")
            .ifBlank { absolutePath }
    }

    fun buildOpenEpubIntent(context: Context, absolutePath: String?, uriString: String?): Intent? {
        val targetUri = when {
            !absolutePath.isNullOrBlank() && File(absolutePath).exists() -> {
                FileProvider.getUriForFile(
                    context,
                    "${context.packageName}.fileprovider",
                    File(absolutePath)
                )
            }
            !uriString.isNullOrBlank() -> Uri.parse(uriString)
            else -> return null
        }
        return Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(targetUri, "application/epub+zip")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

    private fun resolveAbsolutePath(context: Context, uri: Uri): String? {
        if ("file".equals(uri.scheme, ignoreCase = true)) {
            return uri.path
        }

        if (DocumentsContract.isDocumentUri(context, uri)) {
            val authority = uri.authority
            val docId = DocumentsContract.getDocumentId(uri)

            if (authority == "com.android.externalstorage.documents") {
                val parts = docId.split(":")
                if (parts.size >= 2) {
                    val volume = parts[0]
                    val relPath = parts.drop(1).joinToString(":")
                    return if ("primary".equals(volume, ignoreCase = true)) {
                        "${Environment.getExternalStorageDirectory().absolutePath}/$relPath"
                    } else {
                        "/storage/$volume/$relPath"
                    }
                }
            }

            if (authority == "com.android.providers.downloads.documents") {
                if (docId.startsWith("raw:")) {
                    return docId.removePrefix("raw:")
                }
                if (docId.startsWith("msf:") || docId.all { it.isDigit() }) {
                    val numericId = docId.removePrefix("msf:").toLongOrNull()
                    if (numericId != null) {
                        val mediaPath = queryMediaStorePath(context, numericId)
                        if (mediaPath != null) return mediaPath
                    }
                }
                // Fallback: try matching file in standard Download directory by display name
                val downloadFile = findInDownloadsByName(context, uri)
                if (downloadFile != null) return downloadFile
            }

            if (authority == "com.android.providers.media.documents") {
                val parts = docId.split(":")
                if (parts.size == 2) {
                    val numericId = parts[1].toLongOrNull()
                    if (numericId != null) {
                        return queryMediaStorePath(context, numericId)
                    }
                }
            }
        }

        return queryDataColumn(context, uri)
    }

    private fun queryMediaStorePath(context: Context, id: Long): String? {
        val contentUri = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ContentUris.withAppendedId(MediaStore.Downloads.EXTERNAL_CONTENT_URI, id)
        } else {
            ContentUris.withAppendedId(Uri.parse("content://downloads/public_downloads"), id)
        }
        return queryDataColumn(context, contentUri)
    }

    private fun queryDataColumn(context: Context, uri: Uri): String? {
        val projection = arrayOf(MediaStore.MediaColumns.DATA)
        return try {
            context.contentResolver.query(uri, projection, null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val idx = cursor.getColumnIndex(MediaStore.MediaColumns.DATA)
                    if (idx >= 0) cursor.getString(idx) else null
                } else null
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun findInDownloadsByName(context: Context, uri: Uri): String? {
        var name: String? = null
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
            if (it.moveToFirst()) name = it.getString(0)
        }
        val safeName = name?.takeIf { it.isNotBlank() } ?: return null
        val dlDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
        val candidate = File(dlDir, safeName)
        return if (candidate.exists()) candidate.absolutePath else null
    }
}
