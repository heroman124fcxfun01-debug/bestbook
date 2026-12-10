package com.example.audio.vieneu

import android.content.Context
import android.util.JsonReader
import android.util.LruCache
import com.example.data.ReaderVoiceProfile
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.InputStreamReader
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.UUID

// ==================== PHẦN 5: GIỌNG ĐỌC OFFLINE VIENEU-TTS (Engine ONNX, bảng âm vị G2P, trình phát & highlight) ====================

data class VieNeuVoiceMeta(
    val name: String,
    val description: String,
    val gender: String,
    val refSeconds: Float,
    val isDefault: Boolean = false,
    val isCustom: Boolean = false,
    val preferredSteps: Int? = null,
    val denoised: Boolean = false
) {
    val isFemale: Boolean
        get() = gender.equals("female", ignoreCase = true)

    val isMale: Boolean
        get() = gender.equals("male", ignoreCase = true)

    val shortTag: String
        get() = when {
            isCustom -> "Tự tạo"
            isFemale -> "Nữ"
            else -> "Nam"
        }

    val displayDescription: String
        get() = if (isCustom) {
            val trimmed = description.trim()
            if (trimmed.isNotEmpty() && !trimmed.startsWith("Giọng Turbo 48kHz")) trimmed else ""
        } else {
            description.ifBlank { "Giọng tiếng Việt tự nhiên" }
        }
}

/**
 * Full conditioning data for a **VieNeu-TTS v3 Turbo (48 kHz)** voice:
 * - [speakerEmb]: 192-d global x-vector speaker anchor
 * - [refCodes]: flattened `[refFrames * nVq]` MOSS RVQ codes (already stripped of trailing pad frame `code[0] == 455`).
 */
data class VieNeuTurboVoiceData(
    val meta: VieNeuVoiceMeta,
    val speakerEmb: FloatArray,
    val refCodes: IntArray,
    val refFrames: Int,
    val nVq: Int = DEFAULT_N_VQ
) {
    companion object {
        const val DEFAULT_N_VQ = 16
    }
}

/**
 * Memory-efficient loader for `assets/vieneu_turbo/voices_v3_turbo.json` (25 curated 48 kHz voices,
 * including `featured` ranking & `aliases` such as `"Minh Quân" -> "Hải Đăng"`) PLUS persistent local
 * storage for user-cloned Turbo voices (`filesDir/vieneu_turbo_custom_voices/`).
 */
object VieNeuTurboVoiceRepository {

    const val DEFAULT_VOICE_NAME = "Hải Đăng"
    const val DRAFT_VOICE_KEY = "__vieneu_turbo_draft_voice__"

    private const val ASSET_VOICES_PATH = "vieneu_turbo/voices_v3_turbo.json"
    private const val CUSTOM_VOICES_DIR = "vieneu_turbo_custom_voices"
    private const val CUSTOM_INDEX_FILE = "custom_turbo_voices_index.json"
    private const val SPEAKER_EMB_DIM = 192
    private const val N_VQ = 16
    const val ENCODER_PAD_CODE = 455

    @Volatile
    private var cachedCatalog: List<VieNeuVoiceMeta>? = null

    @Volatile
    private var cachedAliases: Map<String, String> = emptyMap()

    @Volatile
    private var draftVoice: VieNeuTurboVoiceData? = null

    private val voiceCache = LruCache<String, VieNeuTurboVoiceData>(4)

    private data class CustomTurboVoiceRecord(
        val id: String,
        val name: String,
        val description: String,
        val refSeconds: Float,
        val refFrames: Int,
        val createdAt: Long,
        val denoised: Boolean
    )

    fun setDraftVoice(voiceData: VieNeuTurboVoiceData?) {
        draftVoice = voiceData
    }

    fun getDraftVoice(): VieNeuTurboVoiceData? = draftVoice

    fun clearDraftVoice() {
        draftVoice = null
    }

    fun loadVoiceCatalog(context: Context): List<VieNeuVoiceMeta> {
        cachedCatalog?.let { return it }
        synchronized(this) {
            cachedCatalog?.let { return it }

            val appContext = context.applicationContext
            val customMetas = loadCustomRecords(appContext)
                .sortedByDescending { it.createdAt }
                .map { rec ->
                    VieNeuVoiceMeta(
                        name = rec.name,
                        description = rec.description,
                        gender = "custom",
                        refSeconds = rec.refSeconds,
                        isDefault = false,
                        isCustom = true,
                        denoised = rec.denoised
                    )
                }

            val presetsWithRank = mutableListOf<Pair<VieNeuVoiceMeta, Int?>>()
            val aliases = LinkedHashMap<String, String>()
            var defaultName = DEFAULT_VOICE_NAME

            runCatching {
                openPresetVoicesStream(appContext).use { stream ->
                    JsonReader(InputStreamReader(stream, Charsets.UTF_8)).use { reader ->
                        reader.beginObject()
                        while (reader.hasNext()) {
                            when (reader.nextName()) {
                                "default_voice" -> defaultName = reader.nextString()
                                "presets" -> {
                                    reader.beginObject()
                                    while (reader.hasNext()) {
                                        val voiceName = reader.nextName()
                                        var desc = ""
                                        var gender = "male"
                                        var featured: Int? = null
                                        var codesCount = 0
                                        reader.beginObject()
                                        while (reader.hasNext()) {
                                            when (reader.nextName()) {
                                                "description" -> desc = reader.nextString()
                                                "gender" -> gender = reader.nextString()
                                                "featured" -> {
                                                    val rank = runCatching { reader.nextInt() }.getOrNull()
                                                    if (rank != null && rank > 0) featured = rank
                                                }
                                                "aliases" -> {
                                                    reader.beginArray()
                                                    while (reader.hasNext()) {
                                                        val alias = reader.nextString().trim()
                                                        if (alias.isNotEmpty()) aliases[alias] = voiceName
                                                    }
                                                    reader.endArray()
                                                }
                                                "codes" -> {
                                                    reader.beginArray()
                                                    while (reader.hasNext()) {
                                                        reader.skipValue()
                                                        codesCount++
                                                    }
                                                    reader.endArray()
                                                }
                                                else -> reader.skipValue()
                                            }
                                        }
                                        reader.endObject()
                                        val refSec = (codesCount / 12.5f).coerceAtLeast(0f)
                                        presetsWithRank.add(
                                            VieNeuVoiceMeta(
                                                name = voiceName,
                                                description = desc,
                                                gender = gender,
                                                refSeconds = refSec,
                                                isDefault = voiceName == defaultName,
                                                isCustom = false
                                            ) to featured
                                        )
                                    }
                                    reader.endObject()
                                }
                                else -> reader.skipValue()
                            }
                        }
                        reader.endObject()
                    }
                }
            }

            // Mirror v3turbo.py `sorted_voices`: default first, then featured by ascending rank, then rest
            val sortedPresets = presetsWithRank.sortedWith(
                compareByDescending<Pair<VieNeuVoiceMeta, Int?>> { it.first.name == defaultName }
                    .thenBy { it.second == null }
                    .thenBy { it.second ?: Int.MAX_VALUE }
            ).map { it.first }

            cachedAliases = aliases
            val combined = customMetas + sortedPresets
            cachedCatalog = combined
            return combined
        }
    }

    fun loadVoiceData(context: Context, requestedName: String): VieNeuTurboVoiceData? {
        if (requestedName == DRAFT_VOICE_KEY) {
            return draftVoice
        }

        val appContext = context.applicationContext
        val catalog = loadVoiceCatalog(appContext)
        val trimmed = requestedName.trim().ifBlank { DEFAULT_VOICE_NAME }
        val targetName = cachedAliases[trimmed] ?: trimmed

        voiceCache.get(targetName)?.let { return it }

        // 1. Check custom Turbo cloned voices first
        val customData = runCatching { loadCustomVoiceDataByName(appContext, targetName) }.getOrNull()
        if (customData != null) {
            voiceCache.put(targetName, customData)
            return customData
        }

        // 2. Preset lookup with default fallback
        val resolvedName = catalog.firstOrNull { !it.isCustom && it.name == targetName }?.name
            ?: catalog.firstOrNull { it.isDefault }?.name
            ?: catalog.firstOrNull { !it.isCustom }?.name
            ?: return null

        voiceCache.get(resolvedName)?.let { return it }

        val parsed = runCatching {
            parseSingleVoiceFromAssets(appContext, resolvedName)
        }.getOrNull() ?: return null

        voiceCache.put(resolvedName, parsed)
        return parsed
    }

    fun saveCustomVoice(
        context: Context,
        rawName: String,
        rawDescription: String = "",
        speakerEmb: FloatArray,
        refCodes: IntArray,
        refFrames: Int,
        refSeconds: Float,
        sourceFileName: String,
        denoised: Boolean = true
    ): VieNeuVoiceMeta {
        synchronized(this) {
            val appContext = context.applicationContext
            val dir = getCustomVoicesDir(appContext).apply { mkdirs() }
            val existing = loadCustomRecords(appContext).toMutableList()

            val baseName = rawName.trim().ifBlank { "Giọng Turbo ${existing.size + 1}" }
            val presetNames = loadVoiceCatalog(appContext).filter { !it.isCustom }.map { it.name }.toSet()
            var finalName = baseName
            var suffix = 2
            while (finalName in presetNames) {
                finalName = "$baseName ($suffix)"
                suffix++
            }

            val prevRecord = existing.firstOrNull { it.name.equals(finalName, ignoreCase = true) }
            val voiceId = prevRecord?.id ?: UUID.randomUUID().toString().replace("-", "").take(12)
            existing.removeAll { it.id == voiceId }

            val (cleanCodes, cleanFrames) = stripEncoderPadFrame(refCodes, refFrames, N_VQ)
            val totalBytes = SPEAKER_EMB_DIM * 4 + 4 + cleanCodes.size * 4
            val bb = ByteBuffer.allocate(totalBytes).order(ByteOrder.LITTLE_ENDIAN)
            for (i in 0 until SPEAKER_EMB_DIM) {
                bb.putFloat(if (i < speakerEmb.size) speakerEmb[i] else 0f)
            }
            bb.putInt(cleanFrames)
            for (c in cleanCodes) {
                bb.putInt(c)
            }
            File(dir, "$voiceId.tbin").writeBytes(bb.array())

            val description = rawDescription.trim()

            val newRecord = CustomTurboVoiceRecord(
                id = voiceId,
                name = finalName,
                description = description,
                refSeconds = refSeconds,
                refFrames = cleanFrames,
                createdAt = System.currentTimeMillis(),
                denoised = denoised
            )
            existing.add(0, newRecord)
            saveCustomRecords(appContext, existing)

            val meta = VieNeuVoiceMeta(
                name = finalName,
                description = description,
                gender = "custom",
                refSeconds = refSeconds,
                isDefault = false,
                isCustom = true,
                denoised = denoised
            )
            val savedData = VieNeuTurboVoiceData(
                meta = meta,
                speakerEmb = speakerEmb.copyOf(SPEAKER_EMB_DIM),
                refCodes = cleanCodes,
                refFrames = cleanFrames,
                nVq = N_VQ
            )
            voiceCache.put(finalName, savedData)
            cachedCatalog = null
            return meta
        }
    }

    fun deleteCustomVoice(context: Context, voiceName: String): List<VieNeuVoiceMeta> {
        synchronized(this) {
            val appContext = context.applicationContext
            val dir = getCustomVoicesDir(appContext)
            val existing = loadCustomRecords(appContext).toMutableList()
            val removed = existing.filter { it.name == voiceName }
            if (removed.isNotEmpty()) {
                removed.forEach { rec ->
                    runCatching { File(dir, "${rec.id}.tbin").delete() }
                    voiceCache.remove(rec.name)
                }
                existing.removeAll { it.name == voiceName }
                saveCustomRecords(appContext, existing)
                cachedCatalog = null
            }
            return loadVoiceCatalog(appContext)
        }
    }

    fun mapCharacterProfileToVoice(
        profile: ReaderVoiceProfile,
        fallbackNarratorVoice: String
    ): String {
        return when (profile) {
            ReaderVoiceProfile.FEMALE_1 -> "Mỹ Duyên"
            ReaderVoiceProfile.FEMALE_2 -> "Trúc Ly"
            ReaderVoiceProfile.FEMALE_3 -> "Quỳnh Anh"
            ReaderVoiceProfile.MALE_1 -> "Hải Đăng"
            ReaderVoiceProfile.MALE_2 -> "Đức Trí"
            ReaderVoiceProfile.MALE_3 -> "Thiện Minh"
        }.ifBlank { fallbackNarratorVoice }
    }

    /**
     * Exact Kotlin port of `core_utils.strip_encoder_pad_frame` (issue #198):
     * strips trailing encoder pad frame when `codes[frames - 1, 0] == 455`.
     */
    fun stripEncoderPadFrame(codes: IntArray, frames: Int, nVq: Int = N_VQ): Pair<IntArray, Int> {
        if (frames <= 1 || nVq <= 0 || codes.size < frames * nVq) return codes to frames
        val lastRowStart = (frames - 1) * nVq
        return if (codes[lastRowStart] == ENCODER_PAD_CODE) {
            val keptFrames = frames - 1
            codes.copyOf(keptFrames * nVq) to keptFrames
        } else {
            codes to frames
        }
    }

    fun clearCache() {
        voiceCache.evictAll()
        cachedCatalog = null
    }

    private fun getCustomVoicesDir(context: Context): File = File(context.filesDir, CUSTOM_VOICES_DIR)

    private fun loadCustomRecords(context: Context): List<CustomTurboVoiceRecord> {
        val indexFile = File(getCustomVoicesDir(context), CUSTOM_INDEX_FILE)
        if (!indexFile.exists()) return emptyList()
        return runCatching {
            val arr = JSONArray(indexFile.readText(Charsets.UTF_8))
            val list = ArrayList<CustomTurboVoiceRecord>(arr.length())
            for (i in 0 until arr.length()) {
                val obj = arr.getJSONObject(i)
                val id = obj.optString("id")
                val name = obj.optString("name")
                val frames = obj.optInt("refFrames", 0)
                if (id.isNotBlank() && name.isNotBlank() && frames > 0) {
                    val binFile = File(getCustomVoicesDir(context), "$id.tbin")
                    if (binFile.exists() && binFile.length() >= (SPEAKER_EMB_DIM * 4 + 4).toLong()) {
                        list.add(
                            CustomTurboVoiceRecord(
                                id = id,
                                name = name,
                                description = obj.optString("description", "Giọng Turbo 48kHz"),
                                refSeconds = obj.optDouble("refSeconds", frames / 12.5).toFloat(),
                                refFrames = frames,
                                createdAt = obj.optLong("createdAt", 0L),
                                denoised = obj.optBoolean("denoised", true)
                            )
                        )
                    }
                }
            }
            list
        }.getOrDefault(emptyList())
    }

    private fun saveCustomRecords(context: Context, records: List<CustomTurboVoiceRecord>) {
        val dir = getCustomVoicesDir(context).apply { mkdirs() }
        val arr = JSONArray()
        records.forEach { rec ->
            arr.put(
                JSONObject().apply {
                    put("id", rec.id)
                    put("name", rec.name)
                    put("description", rec.description)
                    put("refSeconds", rec.refSeconds.toDouble())
                    put("refFrames", rec.refFrames)
                    put("createdAt", rec.createdAt)
                    put("denoised", rec.denoised)
                }
            )
        }
        File(dir, CUSTOM_INDEX_FILE).writeText(arr.toString(), Charsets.UTF_8)
    }

    private fun loadCustomVoiceDataByName(context: Context, voiceName: String): VieNeuTurboVoiceData? {
        val rec = loadCustomRecords(context).firstOrNull { it.name == voiceName } ?: return null
        val binFile = File(getCustomVoicesDir(context), "${rec.id}.tbin")
        if (!binFile.exists()) return null
        val bytes = binFile.readBytes()
        if (bytes.size < SPEAKER_EMB_DIM * 4 + 4) return null
        val bb = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        val spk = FloatArray(SPEAKER_EMB_DIM) { bb.float }
        val storedFrames = bb.int.coerceAtLeast(0)
        val codeCount = minOf(storedFrames * N_VQ, (bytes.size - SPEAKER_EMB_DIM * 4 - 4) / 4)
        val actualFrames = codeCount / N_VQ
        val rawCodes = IntArray(actualFrames * N_VQ) { bb.int }
        val (cleanCodes, cleanFrames) = stripEncoderPadFrame(rawCodes, actualFrames, N_VQ)
        return VieNeuTurboVoiceData(
            meta = VieNeuVoiceMeta(
                name = rec.name,
                description = rec.description,
                gender = "custom",
                refSeconds = rec.refSeconds,
                isDefault = false,
                isCustom = true,
                denoised = rec.denoised
            ),
            speakerEmb = spk,
            refCodes = cleanCodes,
            refFrames = cleanFrames,
            nVq = N_VQ
        )
    }

    private fun openPresetVoicesStream(context: Context): java.io.InputStream {
        val syncedFile = VieNeuTurboModelManager.getModelFile(
            context.applicationContext,
            VieNeuTurboModelManager.FILE_VOICES_JSON
        )
        if (syncedFile.exists() && syncedFile.isFile && syncedFile.length() > 128L) {
            runCatching { return syncedFile.inputStream() }
        }
        return context.applicationContext.assets.open(ASSET_VOICES_PATH)
    }

    private fun parseSingleVoiceFromAssets(context: Context, voiceName: String): VieNeuTurboVoiceData? {
        openPresetVoicesStream(context).use { stream ->
            JsonReader(InputStreamReader(stream, Charsets.UTF_8)).use { reader ->
                var defaultName = DEFAULT_VOICE_NAME
                reader.beginObject()
                while (reader.hasNext()) {
                    when (reader.nextName()) {
                        "default_voice" -> defaultName = reader.nextString()
                        "presets" -> {
                            reader.beginObject()
                            while (reader.hasNext()) {
                                val currentName = reader.nextName()
                                if (currentName != voiceName) {
                                    reader.skipValue()
                                    continue
                                }
                                var desc = ""
                                var gender = "male"
                                val spk = FloatArray(SPEAKER_EMB_DIM)
                                val codeRows = ArrayList<IntArray>(64)

                                reader.beginObject()
                                while (reader.hasNext()) {
                                    when (reader.nextName()) {
                                        "description" -> desc = reader.nextString()
                                        "gender" -> gender = reader.nextString()
                                        "speaker_emb" -> {
                                            var idx = 0
                                            reader.beginArray()
                                            while (reader.hasNext()) {
                                                val v = reader.nextDouble().toFloat()
                                                if (idx < spk.size) spk[idx] = v
                                                idx++
                                            }
                                            reader.endArray()
                                        }
                                        "codes" -> {
                                            reader.beginArray()
                                            while (reader.hasNext()) {
                                                val row = IntArray(N_VQ)
                                                var col = 0
                                                reader.beginArray()
                                                while (reader.hasNext()) {
                                                    val code = reader.nextInt()
                                                    if (col < N_VQ) row[col] = code
                                                    col++
                                                }
                                                reader.endArray()
                                                codeRows.add(row)
                                            }
                                            reader.endArray()
                                        }
                                        else -> reader.skipValue()
                                    }
                                }
                                reader.endObject()

                                val rawFrames = codeRows.size
                                val flat = IntArray(rawFrames * N_VQ)
                                for (r in 0 until rawFrames) {
                                    System.arraycopy(codeRows[r], 0, flat, r * N_VQ, N_VQ)
                                }
                                val (cleanCodes, cleanFrames) = stripEncoderPadFrame(flat, rawFrames, N_VQ)
                                return VieNeuTurboVoiceData(
                                    meta = VieNeuVoiceMeta(
                                        name = currentName,
                                        description = desc,
                                        gender = gender,
                                        refSeconds = cleanFrames / 12.5f,
                                        isDefault = currentName == defaultName,
                                        isCustom = false
                                    ),
                                    speakerEmb = spk,
                                    refCodes = cleanCodes,
                                    refFrames = cleanFrames,
                                    nVq = N_VQ
                                )
                            }
                            reader.endObject()
                        }
                        else -> reader.skipValue()
                    }
                }
                reader.endObject()
            }
        }
        return null
    }
}
