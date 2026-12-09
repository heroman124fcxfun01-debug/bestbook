package com.example.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.PlaybackParams
import android.os.Build
import android.util.Log
import com.example.data.ExternalAudiobookItem
import com.example.data.LibraryManager
import com.example.service.BookAudioPlaybackService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.File

data class ExternalAudiobookPlaybackState(
    val activeId: String? = null,
    val title: String = "",
    val author: String = "",
    val coverPath: String? = null,
    val isPlaying: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val speed: Float = 1.0f,
    val errorMessage: String? = null
)

/**
 * Offline External Audiobook Player (MediaPlayer-backed) for the "Sách nói" section
 * inside Book Library. Syncs with [BookAudioPlaybackService] so the foreground media
 * notification and lockscreen "Tắt" button cleanly control or stop all playback.
 */
object ExternalAudiobookPlayer {

    private const val TAG = "ExternalAudiobookPlayer"

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val _state = MutableStateFlow(ExternalAudiobookPlaybackState())
    val state: StateFlow<ExternalAudiobookPlaybackState> = _state.asStateFlow()

    private var mediaPlayer: MediaPlayer? = null
    private var progressJob: Job? = null
    private var activeLibraryManager: LibraryManager? = null
    private var activeAppContext: Context? = null
    private var lastSavedPosMs: Long = 0L

    fun playOrToggle(
        context: Context,
        item: ExternalAudiobookItem,
        libraryManager: LibraryManager
    ) {
        val appCtx = context.applicationContext
        activeAppContext = appCtx
        activeLibraryManager = libraryManager

        val cur = _state.value
        if (cur.activeId == item.id && mediaPlayer != null) {
            if (cur.isPlaying) {
                pause(appCtx)
            } else {
                resume(appCtx)
            }
            return
        }

        // Stop TTS & WDE Live Reader before starting external audiobook
        BookAudioPlaybackService.stopTtsOnlyForExternalAudiobook(appCtx)

        val file = File(item.filePath)
        if (!file.isFile || file.length() <= 0L) {
            _state.value = cur.copy(
                errorMessage = "Không tìm thấy tệp âm thanh trên máy."
            )
            return
        }

        releasePlayerOnly()

        try {
            val mp = MediaPlayer().apply {
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build()
                )
                setDataSource(file.absolutePath)
                prepare()
            }
            val totalDur = mp.duration.toLong().coerceAtLeast(item.durationMs).coerceAtLeast(1L)
            val resumePos = item.positionMs.coerceIn(0L, (totalDur - 1000L).coerceAtLeast(0L))
            if (resumePos > 0L) {
                mp.seekTo(resumePos.toInt())
            }
            val desiredSpeed = cur.speed.coerceIn(0.6f, 2.0f)
            applySpeedToPlayer(mp, desiredSpeed)

            mp.setOnCompletionListener {
                val finishedId = _state.value.activeId
                val finishedDur = _state.value.durationMs
                if (finishedId != null) {
                    persistProgress(finishedId, 0L, finishedDur)
                }
                _state.value = _state.value.copy(
                    isPlaying = false,
                    positionMs = 0L
                )
                stopProgressTicker()
                activeAppContext?.let { ctx ->
                    BookAudioPlaybackService.syncExternalAudiobookNotification(
                        context = ctx,
                        title = _state.value.title,
                        author = _state.value.author,
                        isPlaying = false,
                        isActive = false
                    )
                }
            }

            mp.start()
            mediaPlayer = mp
            lastSavedPosMs = resumePos

            _state.value = ExternalAudiobookPlaybackState(
                activeId = item.id,
                title = item.title,
                author = item.author,
                coverPath = item.coverPath,
                isPlaying = true,
                positionMs = resumePos,
                durationMs = totalDur,
                speed = desiredSpeed,
                errorMessage = null
            )

            startProgressTicker()
            BookAudioPlaybackService.syncExternalAudiobookNotification(
                context = appCtx,
                title = item.title,
                author = item.author,
                isPlaying = true,
                isActive = true
            )
        } catch (t: Throwable) {
            Log.e(TAG, "Failed to play external audiobook: ${item.filePath}", t)
            releasePlayerOnly()
            _state.value = _state.value.copy(
                isPlaying = false,
                errorMessage = "Không thể phát tệp âm thanh này (${t.localizedMessage ?: "lỗi định dạng"})."
            )
        }
    }

    fun toggleCurrent(context: Context) {
        val appCtx = context.applicationContext
        val cur = _state.value
        if (cur.activeId == null || mediaPlayer == null) return
        if (cur.isPlaying) {
            pause(appCtx)
        } else {
            resume(appCtx)
        }
    }

    fun pause(context: Context) {
        val mp = mediaPlayer ?: return
        runCatching {
            if (mp.isPlaying) mp.pause()
        }
        val pos = runCatching { mp.currentPosition.toLong() }.getOrDefault(_state.value.positionMs)
        val dur = _state.value.durationMs
        _state.value.activeId?.let { persistProgress(it, pos, dur) }
        stopProgressTicker()
        _state.value = _state.value.copy(isPlaying = false, positionMs = pos)
        BookAudioPlaybackService.syncExternalAudiobookNotification(
            context = context.applicationContext,
            title = _state.value.title,
            author = _state.value.author,
            isPlaying = false,
            isActive = true
        )
    }

    fun resume(context: Context) {
        val mp = mediaPlayer ?: return
        val appCtx = context.applicationContext
        BookAudioPlaybackService.stopTtsOnlyForExternalAudiobook(appCtx)
        runCatching {
            applySpeedToPlayer(mp, _state.value.speed)
            mp.start()
        }
        _state.value = _state.value.copy(isPlaying = true, errorMessage = null)
        startProgressTicker()
        BookAudioPlaybackService.syncExternalAudiobookNotification(
            context = appCtx,
            title = _state.value.title,
            author = _state.value.author,
            isPlaying = true,
            isActive = true
        )
    }

    fun seekBy(deltaMs: Long) {
        val mp = mediaPlayer ?: return
        val cur = _state.value
        val dur = cur.durationMs.coerceAtLeast(1L)
        val currentPos = runCatching { mp.currentPosition.toLong() }.getOrDefault(cur.positionMs)
        val target = (currentPos + deltaMs).coerceIn(0L, dur)
        runCatching { mp.seekTo(target.toInt()) }
        _state.value = cur.copy(positionMs = target)
        cur.activeId?.let { persistProgress(it, target, dur) }
    }

    fun setSpeed(newSpeed: Float) {
        val clamped = newSpeed.coerceIn(0.6f, 2.0f)
        _state.value = _state.value.copy(speed = clamped)
        mediaPlayer?.let { mp ->
            applySpeedToPlayer(mp, clamped)
        }
    }

    fun stop(context: Context) {
        stopSilently()
        BookAudioPlaybackService.syncExternalAudiobookNotification(
            context = context.applicationContext,
            title = "",
            author = "",
            isPlaying = false,
            isActive = false
        )
    }

    /**
     * Stops and releases MediaPlayer without recursively invoking BookAudioPlaybackService.
     * Called directly from [BookAudioPlaybackService.stopPlaybackAndService].
     */
    fun stopSilently() {
        val cur = _state.value
        val pos = runCatching { mediaPlayer?.currentPosition?.toLong() }.getOrNull() ?: cur.positionMs
        if (cur.activeId != null) {
            persistProgress(cur.activeId, pos, cur.durationMs)
        }
        stopProgressTicker()
        releasePlayerOnly()
        _state.value = ExternalAudiobookPlaybackState(speed = cur.speed)
    }

    fun onAudiobookMetadataUpdated(
        context: Context,
        updatedId: String,
        newTitle: String,
        newAuthor: String,
        newCoverPath: String?
    ) {
        val cur = _state.value
        if (cur.activeId == updatedId) {
            _state.value = cur.copy(
                title = newTitle,
                author = newAuthor,
                coverPath = newCoverPath
            )
            BookAudioPlaybackService.syncExternalAudiobookNotification(
                context = context.applicationContext,
                title = newTitle,
                author = newAuthor,
                isPlaying = cur.isPlaying,
                isActive = true
            )
        }
    }

    fun resetPositionToStart(id: String) {
        val cur = _state.value
        if (cur.activeId == id) {
            runCatching { mediaPlayer?.seekTo(0) }
            _state.value = cur.copy(positionMs = 0L)
            lastSavedPosMs = 0L
        }
    }

    fun onAudiobookDeleted(context: Context, deletedId: String) {
        if (_state.value.activeId == deletedId) {
            stop(context)
        }
    }

    private fun applySpeedToPlayer(mp: MediaPlayer, speed: Float) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            runCatching {
                val wasPlaying = mp.isPlaying
                val params = runCatching { mp.playbackParams }.getOrElse { PlaybackParams() }
                params.speed = speed.coerceIn(0.6f, 2.0f)
                mp.playbackParams = params
                if (!wasPlaying && mp.isPlaying) {
                    mp.pause()
                }
            }
        }
    }

    private fun startProgressTicker() {
        progressJob?.cancel()
        progressJob = scope.launch {
            while (isActive) {
                delay(400L)
                val mp = mediaPlayer ?: break
                val playing = runCatching { mp.isPlaying }.getOrDefault(false)
                if (!playing) break
                val pos = runCatching { mp.currentPosition.toLong() }.getOrDefault(_state.value.positionMs)
                val dur = runCatching { mp.duration.toLong() }.getOrDefault(_state.value.durationMs).coerceAtLeast(1L)
                _state.value = _state.value.copy(positionMs = pos, durationMs = dur, isPlaying = true)
                if (kotlin.math.abs(pos - lastSavedPosMs) >= 3000L) {
                    lastSavedPosMs = pos
                    _state.value.activeId?.let { persistProgress(it, pos, dur) }
                }
            }
        }
    }

    private fun stopProgressTicker() {
        progressJob?.cancel()
        progressJob = null
    }

    private fun persistProgress(id: String, positionMs: Long, durationMs: Long) {
        val mgr = activeLibraryManager ?: return
        scope.launch(Dispatchers.IO) {
            runCatching {
                mgr.updateExternalAudiobookProgress(id, positionMs, durationMs)
            }
        }
    }

    private fun releasePlayerOnly() {
        val mp = mediaPlayer
        mediaPlayer = null
        if (mp != null) {
            runCatching { if (mp.isPlaying) mp.stop() }
            runCatching { mp.reset() }
            runCatching { mp.release() }
        }
    }
}
