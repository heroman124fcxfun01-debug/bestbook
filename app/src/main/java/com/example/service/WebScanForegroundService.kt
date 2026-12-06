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
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.util.Log
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.wde.WdeScrapePhase
import com.example.wde.WdeScraperEngine

private const val WEB_SCAN_TAG = "WebScanForegroundService"
private const val WEB_SCAN_PROGRESS_CHANNEL_ID = "wde_scraper_progress_channel"
private const val WEB_SCAN_ALERT_CHANNEL_ID = "wde_scraper_alert_channel"
private const val WEB_SCAN_PROGRESS_NOTIF_ID = 5301
private const val WEB_SCAN_OBSTACLE_NOTIF_ID = 5302
private const val WEB_SCAN_COMPLETED_NOTIF_ID = 5303
private const val WEB_SCAN_TIMER_DONE_NOTIF_ID = 5304

/**
 * PHẦN 7: Foreground Service bền bỉ (`foregroundServiceType="dataSync"`, `stopWithTask="false"`)
 * giữ tiến trình quét truyện Web (WDE) chạy ngầm ổn định kể cả khi tắt màn hình hoặc vuốt tắt app:
 * - Giữ `PARTIAL_WAKE_LOCK` trong suốt phiên quét và tự giải phóng an toàn khi dừng/hết giờ/hủy.
 * - Quản lý trực tiếp một khung `FrameLayout` ẩn có kích thước màn hình di động chuẩn ngay trong Service
 *   để gắn instance `WebView` chạy ẩn khi Activity bị thu nhỏ hoặc bị vuốt tắt khỏi đa nhiệm.
 * - Quản lý bộ đếm ngược hẹn giờ chạy ẩn theo phút (`maxBackgroundMinutes`), tự dừng an toàn
 *   và lưu điểm dừng `wde_scan_checkpoint.json` khi hết giờ.
 */
class WebScanForegroundService : Service() {

    private var wakeLock: PowerManager.WakeLock? = null
    private var hiddenWebViewHost: FrameLayout? = null
    private val mainHandler = Handler(Looper.getMainLooper())

    private var timerDeadlineElapsedMs: Long = 0L
    private var isTimerActive: Boolean = false
    private var lastTitle: String = "Đang quét truyện Web"
    private var lastDetail: String = "Đang trích xuất nội dung chương…"
    private var lastChapterCount: Int = 0
    private var lastTargetCount: Int = 0
    private var lastUnitLabel: String = "chương"

    private val timerTickRunnable = object : Runnable {
        override fun run() {
            if (!isTimerActive || timerDeadlineElapsedMs <= 0L) return
            val remainingMs = timerDeadlineElapsedMs - SystemClock.elapsedRealtime()
            if (remainingMs <= 0L) {
                isTimerActive = false
                timerDeadlineElapsedMs = 0L
                WdeScraperEngine.updateRemainingBackgroundSeconds(0L)
                Log.i(WEB_SCAN_TAG, "Background scan timer expired — stopping safely and saving checkpoint.")
                WdeScraperEngine.handleBackgroundTimerExpired(applicationContext)
                return
            }
            val remainingSec = (remainingMs + 999L) / 1000L
            WdeScraperEngine.updateRemainingBackgroundSeconds(remainingSec)
            // Update notification every 5s or in the last 10s so status bar countdown stays fresh without spam
            if (remainingSec <= 10L || remainingSec % 5L == 0L) {
                val notif = buildProgressNotification(
                    bookTitle = lastTitle,
                    detail = lastDetail,
                    chapterCount = lastChapterCount,
                    targetCount = lastTargetCount,
                    unitLabel = lastUnitLabel,
                    remainingSeconds = remainingSec
                )
                runCatching { notificationManager().notify(WEB_SCAN_PROGRESS_NOTIF_ID, notif) }
            }
            mainHandler.postDelayed(this, 1000L)
        }
    }

    override fun onCreate() {
        super.onCreate()
        ensureNotificationChannels()
        ensureHiddenWebViewHost()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        ensureNotificationChannels()
        val host = ensureHiddenWebViewHost()

        when (intent?.action) {
            ACTION_START_OR_UPDATE -> {
                lastTitle = intent.getStringExtra(EXTRA_TITLE).orEmpty().ifBlank { "Đang quét truyện Web" }
                lastDetail = intent.getStringExtra(EXTRA_DETAIL).orEmpty().ifBlank { "Đang trích xuất nội dung chương…" }
                lastChapterCount = intent.getIntExtra(EXTRA_CHAPTER_COUNT, 0)
                lastTargetCount = intent.getIntExtra(EXTRA_TARGET_COUNT, 0)
                lastUnitLabel = intent.getStringExtra(EXTRA_UNIT_LABEL).orEmpty().ifBlank { "chương" }

                val configureTimer = intent.getBooleanExtra(EXTRA_CONFIGURE_TIMER, false)
                val maxBgMinutes = intent.getIntExtra(EXTRA_MAX_BG_MINUTES, -1)
                if (configureTimer) {
                    configureCountdownTimer(maxBgMinutes)
                }

                val attachWebView = intent.getBooleanExtra(EXTRA_ATTACH_WEBVIEW_TO_SERVICE, false)
                if (attachWebView) {
                    WdeScraperEngine.attachWebViewToServiceHost(applicationContext, host)
                }

                acquireWakeLockSafe(if (maxBgMinutes > 0) maxBgMinutes else 360)
                notificationManager().cancel(WEB_SCAN_OBSTACLE_NOTIF_ID)
                notificationManager().cancel(WEB_SCAN_TIMER_DONE_NOTIF_ID)

                val remSec = computeRemainingSeconds()
                val notif = buildProgressNotification(
                    bookTitle = lastTitle,
                    detail = lastDetail,
                    chapterCount = lastChapterCount,
                    targetCount = lastTargetCount,
                    unitLabel = lastUnitLabel,
                    remainingSeconds = remSec
                )
                startForegroundCompat(notif)
                return START_STICKY
            }

            ACTION_ATTACH_SERVICE_WEBVIEW -> {
                if (WdeScraperEngine.state.value.isActiveJob) {
                    WdeScraperEngine.attachWebViewToServiceHost(applicationContext, host)
                    acquireWakeLockSafe(360)
                    val st = WdeScraperEngine.state.value
                    val notif = buildProgressNotification(
                        bookTitle = st.bookTitle.ifBlank { lastTitle },
                        detail = st.statusMessage.ifBlank { lastDetail },
                        chapterCount = st.scrapedChapterCount,
                        targetCount = st.scanTargetCount,
                        unitLabel = st.scanUnit.label,
                        remainingSeconds = computeRemainingSeconds()
                    )
                    startForegroundCompat(notif)
                    return START_STICKY
                }
            }

            ACTION_NOTIFY_OBSTACLE -> {
                val reason = intent.getStringExtra(EXTRA_DETAIL).orEmpty()
                    .ifBlank { "Trang web đang bị chặn bởi quảng cáo hoặc xác minh." }
                val count = intent.getIntExtra(EXTRA_CHAPTER_COUNT, 0)
                val pausedProgress = buildPausedForegroundNotification(reason, count)
                startForegroundCompat(pausedProgress)
                val alert = buildObstacleAlertNotification(reason, count)
                notificationManager().notify(WEB_SCAN_OBSTACLE_NOTIF_ID, alert)
                return START_STICKY
            }

            ACTION_NOTIFY_TIMER_EXPIRED -> {
                val title = intent.getStringExtra(EXTRA_TITLE).orEmpty().ifBlank { lastTitle }
                val count = intent.getIntExtra(EXTRA_CHAPTER_COUNT, lastChapterCount)
                val unitLabel = intent.getStringExtra(EXTRA_UNIT_LABEL).orEmpty().ifBlank { lastUnitLabel }
                stopCountdownTimer()
                releaseWakeLockSafe()
                detachServiceHostIfNeeded()
                notificationManager().cancel(WEB_SCAN_OBSTACLE_NOTIF_ID)
                stopForegroundCompat()
                val doneNotif = buildTimerExpiredNotification(title, count, unitLabel)
                notificationManager().notify(WEB_SCAN_TIMER_DONE_NOTIF_ID, doneNotif)
                stopSelf()
                return START_NOT_STICKY
            }

            ACTION_NOTIFY_COMPLETED -> {
                val bookId = intent.getStringExtra(EXTRA_BOOK_ID).orEmpty()
                val bookTitle = intent.getStringExtra(EXTRA_TITLE).orEmpty().ifBlank { "Truyện Web EPUB" }
                val count = intent.getIntExtra(EXTRA_CHAPTER_COUNT, 0)
                val isAppend = intent.getBooleanExtra(EXTRA_IS_APPEND, false)
                val addedCount = intent.getIntExtra(EXTRA_ADDED_COUNT, count)
                val unitLabel = intent.getStringExtra(EXTRA_UNIT_LABEL).orEmpty().ifBlank { "chương" }
                stopCountdownTimer()
                releaseWakeLockSafe()
                detachServiceHostIfNeeded()
                notificationManager().cancel(WEB_SCAN_OBSTACLE_NOTIF_ID)
                stopForegroundCompat()
                if (bookId.isNotBlank()) {
                    val doneNotif = buildCompletedNotification(
                        bookId = bookId,
                        bookTitle = bookTitle,
                        chapterCount = count,
                        isAppend = isAppend,
                        addedCount = addedCount,
                        unitLabel = unitLabel
                    )
                    notificationManager().notify(WEB_SCAN_COMPLETED_NOTIF_ID, doneNotif)
                }
                stopSelf()
                return START_NOT_STICKY
            }

            ACTION_STOP_AND_SAVE -> {
                notificationManager().cancel(WEB_SCAN_OBSTACLE_NOTIF_ID)
                WdeScraperEngine.stopAndBuildEpub(applicationContext)
                return START_NOT_STICKY
            }

            ACTION_CANCEL_AND_EXIT -> {
                stopCountdownTimer()
                releaseWakeLockSafe()
                detachServiceHostIfNeeded()
                notificationManager().cancel(WEB_SCAN_OBSTACLE_NOTIF_ID)
                WdeScraperEngine.cancelAndExitScraping(applicationContext)
                stopForegroundCompat()
                stopSelf()
                return START_NOT_STICKY
            }

            ACTION_STOP_SERVICE -> {
                stopCountdownTimer()
                releaseWakeLockSafe()
                detachServiceHostIfNeeded()
                notificationManager().cancel(WEB_SCAN_OBSTACLE_NOTIF_ID)
                stopForegroundCompat()
                stopSelf()
                return START_NOT_STICKY
            }
        }
        return START_NOT_STICKY
    }

    /**
     * Khi người dùng vuốt tắt app khỏi màn hình đa nhiệm (`stopWithTask="false"`):
     * Nếu phiên quét vẫn đang hoạt động, chuyển ngay WebView sang khung ẩn của Service
     * và lưu checkpoint tức thì để tiến trình chạy ngầm tiếp tục không bị ngắt!
     */
    override fun onTaskRemoved(rootIntent: Intent?) {
        super.onTaskRemoved(rootIntent)
        val st = WdeScraperEngine.state.value
        if (st.phase == WdeScrapePhase.RUNNING || st.phase == WdeScrapePhase.BUILDING_EPUB) {
            Log.i(WEB_SCAN_TAG, "App swiped from recents — handing WebView over to Service host to keep scanning.")
            val host = ensureHiddenWebViewHost()
            WdeScraperEngine.attachWebViewToServiceHost(applicationContext, host)
            WdeScraperEngine.saveImmediateCheckpoint(applicationContext, stopReason = "Đang chạy ẩn khi thoát app")
            acquireWakeLockSafe(360)
        } else {
            WdeScraperEngine.saveImmediateCheckpoint(applicationContext, stopReason = "Đã đóng ứng dụng giữa chừng")
            stopCountdownTimer()
            releaseWakeLockSafe()
            stopForegroundCompat()
            stopSelf()
        }
    }

    override fun onDestroy() {
        stopCountdownTimer()
        if (WdeScraperEngine.state.value.scrapedChapterCount > 0) {
            WdeScraperEngine.saveImmediateCheckpoint(applicationContext, stopReason = "Dịch vụ chạy nền đã dừng")
        }
        detachServiceHostIfNeeded()
        releaseWakeLockSafe()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    /**
     * Tạo khung FrameLayout ẩn được đo & bố trí sẵn theo kích thước màn hình thiết bị
     * để Chromium WebView tiếp tục chạy layout, JS timers và sự kiện chạm cạnh phải khi Activity không còn tồn tại.
     */
    private fun ensureHiddenWebViewHost(): FrameLayout {
        val existing = hiddenWebViewHost
        if (existing != null) return existing

        val dm = resources.displayMetrics
        val widthPx = dm.widthPixels.coerceAtLeast(720)
        val heightPx = dm.heightPixels.coerceAtLeast(1280)

        val frame = FrameLayout(applicationContext).apply {
            layoutParams = ViewGroup.LayoutParams(widthPx, heightPx)
            measure(
                View.MeasureSpec.makeMeasureSpec(widthPx, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(heightPx, View.MeasureSpec.EXACTLY)
            )
            layout(0, 0, widthPx, heightPx)
        }
        hiddenWebViewHost = frame
        return frame
    }

    private fun detachServiceHostIfNeeded() {
        val host = hiddenWebViewHost ?: return
        WdeScraperEngine.detachWebViewIfHostedBy(host)
    }

    private fun configureCountdownTimer(maxMinutes: Int) {
        mainHandler.removeCallbacks(timerTickRunnable)
        if (maxMinutes > 0) {
            val durationMs = maxMinutes.toLong() * 60_000L
            timerDeadlineElapsedMs = SystemClock.elapsedRealtime() + durationMs
            isTimerActive = true
            WdeScraperEngine.updateRemainingBackgroundSeconds(maxMinutes.toLong() * 60L)
            mainHandler.postDelayed(timerTickRunnable, 1000L)
        } else {
            timerDeadlineElapsedMs = 0L
            isTimerActive = false
            WdeScraperEngine.updateRemainingBackgroundSeconds(-1L)
        }
    }

    private fun stopCountdownTimer() {
        isTimerActive = false
        timerDeadlineElapsedMs = 0L
        mainHandler.removeCallbacks(timerTickRunnable)
        WdeScraperEngine.updateRemainingBackgroundSeconds(-1L)
    }

    private fun computeRemainingSeconds(): Long {
        if (!isTimerActive || timerDeadlineElapsedMs <= 0L) return -1L
        val remMs = (timerDeadlineElapsedMs - SystemClock.elapsedRealtime()).coerceAtLeast(0L)
        return (remMs + 999L) / 1000L
    }

    private fun acquireWakeLockSafe(timeoutMinutes: Int) {
        runCatching {
            val pm = getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return
            val existing = wakeLock
            if (existing == null) {
                val wl = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "BookFlux:WebScanWakeLock")
                wl.setReferenceCounted(false)
                wakeLock = wl
            }
            val safeTimeoutMs = (timeoutMinutes.coerceIn(5, 720).toLong() + 5L) * 60_000L
            wakeLock?.let { wl ->
                if (!wl.isHeld) {
                    wl.acquire(safeTimeoutMs)
                }
            }
        }.onFailure { err ->
            Log.w(WEB_SCAN_TAG, "Unable to acquire PARTIAL_WAKE_LOCK", err)
        }
    }

    private fun releaseWakeLockSafe() {
        runCatching {
            wakeLock?.let { wl ->
                if (wl.isHeld) {
                    wl.release()
                }
            }
        }
    }

    private fun notificationManager(): NotificationManager {
        return getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
    }

    private fun startForegroundCompat(notification: Notification) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                WEB_SCAN_PROGRESS_NOTIF_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
            )
        } else {
            startForeground(WEB_SCAN_PROGRESS_NOTIF_ID, notification)
        }
    }

    private fun stopForegroundCompat() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            stopForeground(STOP_FOREGROUND_REMOVE)
        } else {
            @Suppress("DEPRECATION")
            stopForeground(true)
        }
    }

    private fun formatRemainingTimer(remainingSeconds: Long): String {
        if (remainingSeconds < 0L) return ""
        val mins = remainingSeconds / 60L
        val secs = remainingSeconds % 60L
        return if (mins > 0L) {
            "Còn ${mins}p ${secs.toString().padStart(2, '0')}s"
        } else {
            "Còn ${secs}s"
        }
    }

    private fun buildProgressNotification(
        bookTitle: String,
        detail: String,
        chapterCount: Int,
        targetCount: Int = 0,
        unitLabel: String = "chương",
        remainingSeconds: Long = -1L
    ): Notification {
        val openBrowserPending = createMainActivityPendingIntent(
            requestCode = 5311,
            wdeAction = WDE_NAV_OPEN_BROWSER,
            bookId = null
        )
        val stopPending = if (chapterCount > 0) {
            createServicePendingIntent(5312, ACTION_STOP_AND_SAVE)
        } else {
            createServicePendingIntent(5318, ACTION_CANCEL_AND_EXIT)
        }
        val stopActionLabel = if (chapterCount > 0) "Dừng & Lưu" else "Thoát quét"

        val timerSuffix = formatRemainingTimer(remainingSeconds).takeIf { it.isNotBlank() }?.let { " • $it" }.orEmpty()
        val header = when {
            targetCount > 0 -> "Quét ẩn: $chapterCount/$targetCount $unitLabel$timerSuffix"
            chapterCount > 0 -> "WDE • Đã quét $chapterCount $unitLabel$timerSuffix"
            else -> "WDE • Đang quét siêu tốc$timerSuffix"
        }

        val builder = NotificationCompat.Builder(this, WEB_SCAN_PROGRESS_CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(header)
            .setContentText("$bookTitle — $detail")
            .setStyle(NotificationCompat.BigTextStyle().bigText("$bookTitle\n$detail"))
            .setContentIntent(openBrowserPending)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .addAction(0, "Mở lại", openBrowserPending)
            .addAction(0, stopActionLabel, stopPending)

        if (targetCount > 0) {
            builder.setProgress(targetCount, chapterCount.coerceIn(0, targetCount), false)
        } else {
            builder.setProgress(0, 0, true)
        }
        return builder.build()
    }

    private fun buildPausedForegroundNotification(reason: String, chapterCount: Int): Notification {
        val openBrowserPending = createMainActivityPendingIntent(
            requestCode = 5313,
            wdeAction = WDE_NAV_OPEN_BROWSER,
            bookId = null
        )
        val finishOrExitPending = if (chapterCount > 0) {
            createServicePendingIntent(5316, ACTION_STOP_AND_SAVE)
        } else {
            createServicePendingIntent(5319, ACTION_CANCEL_AND_EXIT)
        }
        val finishOrExitLabel = if (chapterCount > 0) "Dừng & Lưu" else "Thoát quét"

        return NotificationCompat.Builder(this, WEB_SCAN_PROGRESS_CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("WDE • Tạm dừng (đã quét $chapterCount chương)")
            .setContentText(reason)
            .setContentIntent(openBrowserPending)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .addAction(0, "Tiếp tục", openBrowserPending)
            .addAction(0, finishOrExitLabel, finishOrExitPending)
            .build()
    }

    private fun buildObstacleAlertNotification(reason: String, chapterCount: Int): Notification {
        val openBrowserPending = createMainActivityPendingIntent(
            requestCode = 5314,
            wdeAction = WDE_NAV_OPEN_BROWSER,
            bookId = null
        )
        val finishOrExitPending = if (chapterCount > 0) {
            createServicePendingIntent(5317, ACTION_STOP_AND_SAVE)
        } else {
            createServicePendingIntent(5320, ACTION_CANCEL_AND_EXIT)
        }
        val finishOrExitLabel = if (chapterCount > 0) "Dừng & Lưu" else "Thoát quét"
        val bodyText = if (chapterCount > 0) {
            "$reason Bấm \"Tiếp tục\" để xử lý rồi quét tiếp, hoặc \"Dừng & Lưu\" để đóng gói $chapterCount chương đã quét."
        } else {
            "$reason Bấm \"Tiếp tục\" để xử lý, hoặc \"Thoát quét\" để dừng."
        }
        return NotificationCompat.Builder(this, WEB_SCAN_ALERT_CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("Quét truyện tạm dừng — Cần xử lý")
            .setContentText(bodyText)
            .setStyle(NotificationCompat.BigTextStyle().bigText(bodyText))
            .setContentIntent(openBrowserPending)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setDefaults(NotificationCompat.DEFAULT_ALL)
            .addAction(0, "Tiếp tục", openBrowserPending)
            .addAction(0, finishOrExitLabel, finishOrExitPending)
            .build()
    }

    private fun buildTimerExpiredNotification(
        bookTitle: String,
        chapterCount: Int,
        unitLabel: String
    ): Notification {
        val openBrowserPending = createMainActivityPendingIntent(
            requestCode = 5321,
            wdeAction = WDE_NAV_OPEN_BROWSER,
            bookId = null
        )
        val body = if (chapterCount > 0) {
            "Hết thời gian chạy ẩn cho \"$bookTitle\". Đã tự động lưu điểm dừng ($chapterCount $unitLabel). Mở tab WDE để Quét tiếp hoặc Lưu luôn."
        } else {
            "Hết thời gian chạy ẩn cho \"$bookTitle\". Dịch vụ đã tự động dừng an toàn."
        }
        return NotificationCompat.Builder(this, WEB_SCAN_ALERT_CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("Đã hết giờ quét ẩn ($chapterCount $unitLabel)")
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setContentIntent(openBrowserPending)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setDefaults(NotificationCompat.DEFAULT_ALL)
            .addAction(0, "Mở WDE", openBrowserPending)
            .build()
    }

    private fun buildCompletedNotification(
        bookId: String,
        bookTitle: String,
        chapterCount: Int,
        isAppend: Boolean = false,
        addedCount: Int = chapterCount,
        unitLabel: String = "chương"
    ): Notification {
        val openBookPending = createMainActivityPendingIntent(
            requestCode = 5315,
            wdeAction = WDE_NAV_OPEN_BOOK,
            bookId = bookId
        )
        val titleText = if (isAppend) "Đã gộp chương mới!" else "Quét truyện hoàn tất!"
        val bodyText = if (isAppend) {
            "Đã gộp thêm $addedCount $unitLabel mới vào \"$bookTitle\" (tổng $chapterCount chương). Chạm để đọc tiếp ngay."
        } else {
            "Đã tạo xong EPUB \"$bookTitle\" ($chapterCount chương) và lưu vào Thư viện sách. Chạm để mở đọc ngay."
        }
        return NotificationCompat.Builder(this, WEB_SCAN_ALERT_CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(titleText)
            .setContentText(bodyText)
            .setStyle(NotificationCompat.BigTextStyle().bigText(bodyText))
            .setContentIntent(openBookPending)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setDefaults(NotificationCompat.DEFAULT_ALL)
            .addAction(0, "Đọc ngay", openBookPending)
            .build()
    }

    private fun createMainActivityPendingIntent(
        requestCode: Int,
        wdeAction: String,
        bookId: String?
    ): PendingIntent {
        val intent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_NEW_TASK
            putExtra(EXTRA_WDE_NAV_ACTION, wdeAction)
            if (!bookId.isNullOrBlank()) {
                putExtra(EXTRA_WDE_NAV_BOOK_ID, bookId)
            }
        }
        return PendingIntent.getActivity(
            this,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun createServicePendingIntent(requestCode: Int, serviceAction: String): PendingIntent {
        val intent = Intent(this, WebScanForegroundService::class.java).apply {
            action = serviceAction
        }
        return PendingIntent.getService(
            this,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun ensureNotificationChannels() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = notificationManager()
            val progressChannel = NotificationChannel(
                WEB_SCAN_PROGRESS_CHANNEL_ID,
                "Quét truyện Web chạy nền (WDE)",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Hiển thị tiến độ và hẹn giờ quét chương truyện Web thành EPUB khi chạy ẩn."
                setShowBadge(false)
            }
            val alertChannel = NotificationChannel(
                WEB_SCAN_ALERT_CHANNEL_ID,
                "Thông báo sự cố & hoàn tất WDE",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Cảnh báo khi gặp quảng cáo/Captcha, hết giờ chạy ẩn hoặc khi đóng gói xong EPUB."
            }
            nm.createNotificationChannel(progressChannel)
            nm.createNotificationChannel(alertChannel)
        }
    }

    companion object {
        private const val FLAG_NEW_TASK_COMPAT = Intent.FLAG_ACTIVITY_NEW_TASK

        const val ACTION_START_OR_UPDATE = "com.example.wde.WEBSCAN_START_OR_UPDATE"
        const val ACTION_ATTACH_SERVICE_WEBVIEW = "com.example.wde.WEBSCAN_ATTACH_SERVICE_WEBVIEW"
        const val ACTION_NOTIFY_OBSTACLE = "com.example.wde.WEBSCAN_NOTIFY_OBSTACLE"
        const val ACTION_NOTIFY_TIMER_EXPIRED = "com.example.wde.WEBSCAN_NOTIFY_TIMER_EXPIRED"
        const val ACTION_NOTIFY_COMPLETED = "com.example.wde.WEBSCAN_NOTIFY_COMPLETED"
        const val ACTION_STOP_AND_SAVE = "com.example.wde.WEBSCAN_STOP_AND_SAVE"
        const val ACTION_CANCEL_AND_EXIT = "com.example.wde.WEBSCAN_CANCEL_AND_EXIT"
        const val ACTION_STOP_SERVICE = "com.example.wde.WEBSCAN_STOP_SERVICE"

        const val EXTRA_TITLE = "extra_wde_title"
        const val EXTRA_DETAIL = "extra_wde_detail"
        const val EXTRA_CHAPTER_COUNT = "extra_wde_chapter_count"
        const val EXTRA_TARGET_COUNT = "extra_wde_target_count"
        const val EXTRA_UNIT_LABEL = "extra_wde_unit_label"
        const val EXTRA_IS_APPEND = "extra_wde_is_append"
        const val EXTRA_ADDED_COUNT = "extra_wde_added_count"
        const val EXTRA_BOOK_ID = "extra_wde_book_id"
        const val EXTRA_CONFIGURE_TIMER = "extra_wde_configure_timer"
        const val EXTRA_MAX_BG_MINUTES = "extra_wde_max_bg_minutes"
        const val EXTRA_ATTACH_WEBVIEW_TO_SERVICE = "extra_wde_attach_webview"

        // Re-use exact same extra keys as WdeScraperForegroundService for MainActivity compatibility
        const val EXTRA_WDE_NAV_ACTION = WdeScraperForegroundService.EXTRA_WDE_NAV_ACTION
        const val EXTRA_WDE_NAV_BOOK_ID = WdeScraperForegroundService.EXTRA_WDE_NAV_BOOK_ID
        const val WDE_NAV_OPEN_BROWSER = WdeScraperForegroundService.WDE_NAV_OPEN_BROWSER
        const val WDE_NAV_OPEN_BOOK = WdeScraperForegroundService.WDE_NAV_OPEN_BOOK

        fun startOrUpdate(
            context: Context,
            bookTitle: String,
            detail: String,
            chapterCount: Int,
            targetCount: Int = 0,
            unitLabel: String = "chương",
            configureTimer: Boolean = false,
            maxBackgroundMinutes: Int = 0,
            attachWebViewToService: Boolean = false
        ) {
            val intent = Intent(context, WebScanForegroundService::class.java).apply {
                action = ACTION_START_OR_UPDATE
                putExtra(EXTRA_TITLE, bookTitle)
                putExtra(EXTRA_DETAIL, detail)
                putExtra(EXTRA_CHAPTER_COUNT, chapterCount)
                putExtra(EXTRA_TARGET_COUNT, targetCount)
                putExtra(EXTRA_UNIT_LABEL, unitLabel)
                putExtra(EXTRA_CONFIGURE_TIMER, configureTimer)
                putExtra(EXTRA_MAX_BG_MINUTES, maxBackgroundMinutes)
                putExtra(EXTRA_ATTACH_WEBVIEW_TO_SERVICE, attachWebViewToService)
            }
            runCatching { ContextCompat.startForegroundService(context, intent) }
        }

        fun attachServiceWebViewHost(context: Context) {
            val intent = Intent(context, WebScanForegroundService::class.java).apply {
                action = ACTION_ATTACH_SERVICE_WEBVIEW
            }
            runCatching { ContextCompat.startForegroundService(context, intent) }
        }

        fun notifyObstacle(context: Context, reason: String, chapterCount: Int) {
            val intent = Intent(context, WebScanForegroundService::class.java).apply {
                action = ACTION_NOTIFY_OBSTACLE
                putExtra(EXTRA_DETAIL, reason)
                putExtra(EXTRA_CHAPTER_COUNT, chapterCount)
            }
            runCatching { ContextCompat.startForegroundService(context, intent) }
        }

        fun notifyTimerExpired(
            context: Context,
            bookTitle: String,
            chapterCount: Int,
            unitLabel: String = "chương"
        ) {
            val intent = Intent(context, WebScanForegroundService::class.java).apply {
                action = ACTION_NOTIFY_TIMER_EXPIRED
                putExtra(EXTRA_TITLE, bookTitle)
                putExtra(EXTRA_CHAPTER_COUNT, chapterCount)
                putExtra(EXTRA_UNIT_LABEL, unitLabel)
            }
            runCatching { context.startService(intent) }
        }

        fun notifyCompleted(
            context: Context,
            bookId: String,
            bookTitle: String,
            chapterCount: Int,
            isAppend: Boolean = false,
            addedCount: Int = chapterCount,
            unitLabel: String = "chương"
        ) {
            val intent = Intent(context, WebScanForegroundService::class.java).apply {
                action = ACTION_NOTIFY_COMPLETED
                putExtra(EXTRA_BOOK_ID, bookId)
                putExtra(EXTRA_TITLE, bookTitle)
                putExtra(EXTRA_CHAPTER_COUNT, chapterCount)
                putExtra(EXTRA_IS_APPEND, isAppend)
                putExtra(EXTRA_ADDED_COUNT, addedCount)
                putExtra(EXTRA_UNIT_LABEL, unitLabel)
            }
            runCatching { context.startService(intent) }
        }

        fun stop(context: Context) {
            val intent = Intent(context, WebScanForegroundService::class.java).apply {
                action = ACTION_STOP_SERVICE
            }
            runCatching { context.startService(intent) }
        }
    }
}
