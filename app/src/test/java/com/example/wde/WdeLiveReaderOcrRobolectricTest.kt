package com.example.wde

import android.app.Activity
import android.app.Application
import android.webkit.WebView
import android.widget.FrameLayout
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.example.service.AudioPlaybackStateHolder
import com.example.service.BookAudioPlaybackService
import com.example.ui.screens.WdeLiveReaderOverlay
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class WdeLiveReaderOcrRobolectricTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var app: Application

    @Before
    fun setUp() {
        app = ApplicationProvider.getApplicationContext()
        WdeLiveReaderEngine.exitLiveReader()
        AudioPlaybackStateHolder.reset()
        Shadows.shadowOf(app).clearStartedServices()
    }

    @After
    fun tearDown() {
        WdeLiveReaderEngine.exitLiveReader()
        AudioPlaybackStateHolder.reset()
    }

    @Test
    fun stopForWdeLiveReader_doesNotStartServiceWhenEpubAudioIdle() {
        // Khi chưa phát sách EPUB nào, gọi stopForWdeLiveReader không được phép gửi Intent khởi động Service
        BookAudioPlaybackService.stopForWdeLiveReader(app)

        val startedIntent = Shadows.shadowOf(app).nextStartedService
        assertNull("Should not start BookAudioPlaybackService when no EPUB audio session is active", startedIntent)
    }

    @Test
    fun stopForWdeLiveReader_stopsEpubServiceWithoutKillingWdeLiveReader() {
        // Giả lập đang có phiên phát EPUB song song + người dùng vừa bấm Nghe đọc (OCR) trong WDE
        val activity = Robolectric.buildActivity(Activity::class.java).create().resume().get()
        val hostFrame = FrameLayout(activity)
        activity.setContentView(hostFrame)
        WdeScraperEngine.attachWebView(activity, hostFrame)

        AudioPlaybackStateHolder.update {
            it.copy(
                bookId = "book_test_1",
                isPlaying = true,
                isPaused = false
            )
        }

        // Bấm khởi động Nghe đọc OCR
        WdeLiveReaderEngine.startSpeaking(activity)
        assertTrue("WDE Live Reader should enter speaking state immediately", WdeLiveReaderEngine.state.value.isSpeaking)

        // Kiểm tra Intent gửi tới BookAudioPlaybackService có cờ EXTRA_KEEP_WDE_LIVE_READER = true
        val stopIntent = Shadows.shadowOf(app).nextStartedService
        assertNotNull("Expected stop Intent for active EPUB session", stopIntent)
        assertTrue(
            "Stop Intent from WDE must preserve WDE Live Reader",
            stopIntent!!.getBooleanExtra(BookAudioPlaybackService.EXTRA_KEEP_WDE_LIVE_READER, false)
        )

        // Cho BookAudioPlaybackService xử lý thật Intent đó trên Robolectric
        val serviceController = Robolectric.buildService(BookAudioPlaybackService::class.java, stopIntent)
        serviceController.create().startCommand(0, 0)

        // Quan trọng nhất: WDE Live Reader KHÔNG bị tắt ngược lại!
        assertTrue(
            "WdeLiveReaderEngine must remain active after BookAudioPlaybackService handles stopForWdeLiveReader",
            WdeLiveReaderEngine.state.value.isSpeaking
        )
        assertFalse(
            "EPUB audio session must be stopped",
            AudioPlaybackStateHolder.state.value.isPlaying
        )
    }

    @Test
    fun regularBookAudioStop_stillStopsWdeLiveReader() {
        val activity = Robolectric.buildActivity(Activity::class.java).create().resume().get()
        val hostFrame = FrameLayout(activity)
        activity.setContentView(hostFrame)
        WdeScraperEngine.attachWebView(activity, hostFrame)

        WdeLiveReaderEngine.startSpeaking(activity)
        assertTrue(WdeLiveReaderEngine.state.value.isSpeaking)
        Shadows.shadowOf(app).clearStartedServices()

        // Lệnh stop thông thường (ví dụ bấm nút Dừng trên thông báo) vẫn phải dừng cả WDE Live Reader
        BookAudioPlaybackService.stop(app)
        val regularStopIntent = Shadows.shadowOf(app).nextStartedService
        assertNotNull(regularStopIntent)
        Robolectric.buildService(BookAudioPlaybackService::class.java, regularStopIntent)
            .create()
            .startCommand(0, 0)

        assertFalse(
            "Regular BookAudioPlaybackService.stop should stop WdeLiveReaderEngine",
            WdeLiveReaderEngine.state.value.isSpeaking
        )
    }

    @Test
    fun resolveHostActivityForWebView_findsActivityWhenWebViewUsesApplicationContext() {
        val activity = Robolectric.buildActivity(Activity::class.java).create().resume().get()
        val hostFrame = FrameLayout(activity)
        activity.setContentView(hostFrame)

        // Tái hiện đúng cách WdeScraperEngine tạo WebView bằng applicationContext
        val appContextWebView = WebView(activity.applicationContext)
        hostFrame.addView(appContextWebView)

        val resolved = WdeLiveReaderEngine.resolveHostActivityForWebView(appContextWebView)
        assertNotNull("Must resolve host Activity for applicationContext-backed WebView so PixelCopy runs", resolved)
        assertSame(activity, resolved)
    }

    @Test
    fun wdeLiveReaderOverlay_playOcrButtonAndHiddenOcrDialogRespondToClicks() {
        var playClickedCount = 0
        var rescanClickedCount = 0
        var uiState by mutableStateOf(
            WdeLiveReaderState(
                isLiveReaderActive = true,
                areControlsVisible = true,
                isSpeaking = false,
                ocrDialogLines = listOf(
                    "Chương 1: Khởi đầu hành trình mới.",
                    "Ánh nắng sớm xuyên qua khung cửa sổ cũ."
                ),
                ocrDialogPageNumber = 1,
                ocrDialogActiveLineIndex = 0,
                ocrDialogSourceLabel = "OCR màn hình",
                isOcrDialogVisible = false
            )
        )

        composeRule.setContent {
            WdeLiveReaderOverlay(
                liveState = uiState,
                savedNextTarget = null,
                isDarkSurface = false,
                onTogglePlayPause = {
                    playClickedCount++
                    uiState = uiState.copy(isSpeaking = true, areControlsVisible = false)
                },
                onStopSpeaking = {
                    uiState = uiState.copy(isSpeaking = false, areControlsVisible = true)
                },
                onToggleCollectNewEpub = {},
                onOpenAppendBookPicker = {},
                onClearAppendTarget = {},
                onSelectPageTurnMode = {},
                onStartPickNextButton = {},
                onCancelPickNextButton = {},
                onPickNextButtonCoordinate = { _, _ -> },
                onClearSavedNextTarget = {},
                onOpenStylePopover = {},
                onSetControlsVisible = { visible -> uiState = uiState.copy(areControlsVisible = visible) },
                onSetBlackScreenSaver = {},
                onExitLiveReader = {},
                onToggleOcrDialogVisible = {
                    uiState = uiState.copy(isOcrDialogVisible = !uiState.isOcrDialogVisible)
                },
                onRescanCurrentPageOcr = { rescanClickedCount++ },
                isImmersiveTopEdge = true
            )
        }

        composeRule.waitForIdle()

        // 1. Nút Nghe đọc (OCR) hiển thị và phản hồi ngay khi bấm
        composeRule.onNodeWithTag("wde_live_reader_play_pause_button").assertIsDisplayed().performClick()
        composeRule.waitForIdle()
        assertEquals(1, playClickedCount)
        assertTrue(uiState.isSpeaking)

        // 2. Sau khi đang nghe ẩn, bấm chip OCR trên thanh nghe ẩn -> mở Hộp thoại OCR ẩn hiển thị đủ các dòng quét
        composeRule.onNodeWithTag("wde_live_reader_banner_ocr_peek_button").assertIsDisplayed().performClick()
        composeRule.waitForIdle()
        assertTrue(uiState.isOcrDialogVisible)
        composeRule.onNodeWithTag("wde_live_ocr_hidden_dialog").assertIsDisplayed()
        composeRule.onNodeWithText("Chương 1: Khởi đầu hành trình mới.").assertIsDisplayed()

        // 3. Bấm nút Quét lại OCR trong hộp thoại
        composeRule.onNodeWithTag("wde_live_ocr_dialog_rescan_button").assertIsDisplayed().performClick()
        composeRule.waitForIdle()
        assertEquals(1, rescanClickedCount)
    }
}
