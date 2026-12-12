package com.example.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.wde.WdeHtmlJobStatus
import com.example.wde.WdeHtmlJobStore
import com.example.wde.WdePureHtmlJsoupScraper
import com.example.wde.WdePureHtmlScrapeState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/** Giữ việc quét HTML chạy khi rời app/tắt màn hình, kèm thông báo tiến độ Tạm dừng / Tiếp tục / Hủy. */
class WdeHtmlScanService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var watcher: Job? = null
    private var wakeLock: PowerManager.WakeLock? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        ensureChannels()
        WdeHtmlJobStore.init(this)
        val prefs = getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val foreground = runCatching {
            val notification = progressNotification(WdePureHtmlJsoupScraper.state.value)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(PROGRESS_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
            } else {
                startForeground(PROGRESS_ID, notification)
            }
        }.isSuccess
        if (!foreground) {
            stopSelf()
            return START_NOT_STICKY
        }

        when (intent?.action) {
            ACTION_START -> prefs.edit().putString(KEY_JOB, intent.getStringExtra(KEY_JOB)).apply()
            ACTION_PAUSE -> WdePureHtmlJsoupScraper.pauseScraping()
            ACTION_RESUME -> WdePureHtmlJsoupScraper.resumeScraping()
            ACTION_CANCEL -> WdePureHtmlJsoupScraper.cancelScraping()
            null -> {
                // Hệ thống khởi động lại service sau khi app bị tắt: quét tiếp từ chương đang dở
                val job = prefs.getString(KEY_JOB, null)?.let { WdeHtmlJobStore.get(it) }
                if (job?.status == WdeHtmlJobStatus.SCANNING) {
                    WdePureHtmlJsoupScraper.startJob(this, job.id)
                }
            }
        }
        watch()
        return START_STICKY
    }

    private fun watch() {
        if (watcher?.isActive == true) {
            if (WdePureHtmlJsoupScraper.state.value.activeJobId == null) finish()
            return
        }
        if (wakeLock == null) {
            wakeLock = (getSystemService(Context.POWER_SERVICE) as PowerManager)
                .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "booktiflo:html-scan")
                .apply { setReferenceCounted(false) }
        }
        watcher = scope.launch {
            WdePureHtmlJsoupScraper.state.collect { state ->
                if (state.activeJobId == null) {
                    finish()
                } else {
                    if (state.isPaused) releaseWakeLock() else wakeLock?.acquire(6 * 60 * 60 * 1000L)
                    manager().notify(PROGRESS_ID, progressNotification(state))
                }
            }
        }
    }

    private fun finish() {
        val prefs = getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val job = prefs.getString(KEY_JOB, null)?.let { WdeHtmlJobStore.get(it) }
        if (job != null && job.status != WdeHtmlJobStatus.SCANNING) {
            runCatching {
                manager().notify(
                    DONE_ID,
                    NotificationCompat.Builder(this, DONE_CHANNEL)
                        .setSmallIcon(R.drawable.ic_launcher_foreground)
                        .setContentTitle(job.title)
                        .setContentText(job.message)
                        .setStyle(NotificationCompat.BigTextStyle().bigText(job.message))
                        .setContentIntent(openApp())
                        .setAutoCancel(true)
                        .build()
                )
            }
        }
        prefs.edit().remove(KEY_JOB).apply()
        releaseWakeLock()
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    /** Android 15 giới hạn thời gian chạy dataSync: tạm dừng, chương đã tải vẫn còn trong Gần đây. */
    override fun onTimeout(startId: Int, fgsType: Int) {
        WdePureHtmlJsoupScraper.cancelScraping()
        stopSelf()
    }

    override fun onDestroy() {
        releaseWakeLock()
        scope.cancel()
        super.onDestroy()
    }

    private fun releaseWakeLock() {
        wakeLock?.takeIf { it.isHeld }?.release()
    }

    private fun progressNotification(state: WdePureHtmlScrapeState): Notification {
        val total = state.totalToDownload
        val count = if (total > 0) "${state.currentDownloadedCount}/$total" else "${state.currentDownloadedCount} chương"
        return NotificationCompat.Builder(this, PROGRESS_CHANNEL)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle(state.bookTitle.ifBlank { "Quét truyện HTML" })
            .setContentText(if (state.isPaused) "Tạm dừng • $count" else "Đang quét • $count")
            .setProgress(total, state.currentDownloadedCount.coerceAtMost(total), total <= 0)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(openApp())
            .addAction(
                0,
                if (state.isPaused) "Tiếp tục" else "Tạm dừng",
                action(if (state.isPaused) ACTION_RESUME else ACTION_PAUSE)
            )
            .addAction(0, "Hủy", action(ACTION_CANCEL))
            .build()
    }

    private fun openApp(): PendingIntent = PendingIntent.getActivity(
        this,
        5410,
        Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )

    private fun action(name: String): PendingIntent = PendingIntent.getService(
        this,
        name.hashCode(),
        Intent(this, WdeHtmlScanService::class.java).setAction(name),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )

    private fun manager() = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

    private fun ensureChannels() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        manager().createNotificationChannel(
            NotificationChannel(PROGRESS_CHANNEL, "Tiến trình quét truyện HTML", NotificationManager.IMPORTANCE_LOW)
        )
        manager().createNotificationChannel(
            NotificationChannel(DONE_CHANNEL, "Hoàn tất quét truyện HTML", NotificationManager.IMPORTANCE_DEFAULT)
        )
    }

    companion object {
        private const val PREFS = "wde_html_scan_service"
        private const val KEY_JOB = "job_id"
        private const val ACTION_START = "wde.html.START"
        private const val ACTION_PAUSE = "wde.html.PAUSE"
        private const val ACTION_RESUME = "wde.html.RESUME"
        private const val ACTION_CANCEL = "wde.html.CANCEL"
        private const val PROGRESS_CHANNEL = "wde_pure_html_progress_channel"
        private const val DONE_CHANNEL = "wde_pure_html_done_channel"
        private const val PROGRESS_ID = 5401
        private const val DONE_ID = 5402

        fun start(context: Context, jobId: String) {
            ContextCompat.startForegroundService(
                context,
                Intent(context, WdeHtmlScanService::class.java).setAction(ACTION_START).putExtra(KEY_JOB, jobId)
            )
        }
    }
}
