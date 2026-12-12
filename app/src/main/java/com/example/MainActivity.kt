package com.example

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.view.Display
import android.widget.FrameLayout
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.data.ErrorMemoryManager
import com.example.pipeline.FilePathResolver
import com.example.pipeline.ProcessingPhase
import com.example.pipeline.SaveMode
import com.example.service.BookAudioPlaybackService
import com.example.service.WdeScraperForegroundService
import com.example.sync.CloudProviderType
import com.example.ui.BookLibraryViewModel
import com.example.ui.CloudSyncViewModel
import com.example.ui.PendingGoogleDriveAction
import com.example.ui.LibraryImportFlowState
import com.example.ui.MainViewModel
import com.example.ui.components.AppMainTab
import com.example.ui.components.EpubMetadataEditorDialog
import com.example.ui.components.ExternalAudiobookVinylControlSheet
import com.example.ui.components.FloatingBottomNavBar
import com.example.ui.components.FloatingVinylAudioDisc
import com.example.ui.components.FloatingWdeStatusBanner
import com.example.ui.components.LibraryReaderGeneralSettingsSheet
import com.example.ui.components.SettingsDialog
import com.example.ui.components.SpacingRepairDialog
import com.example.ui.components.StoragePermissionRequiredDialog
import com.example.ui.components.TwoTapDeletePillButton
import com.example.ui.screens.BookLibraryScreen
import com.example.ui.screens.BookReaderScreen
import com.example.ui.screens.MainScreen
import com.example.ui.screens.ManualEditorScreen
import com.example.ui.screens.ProcessingScreen
import com.example.ui.screens.ReviewScreen
import com.example.ui.screens.StudioScreen
import com.example.ui.screens.SyncSettingsScreen
import com.example.ui.screens.WdeBrowserScreen
import com.example.ui.screens.WdeSaveBookDialog
import com.example.ui.screens.WdeScreen
import com.example.ui.theme.EpubCleanAITheme
import com.example.ui.theme.IosGreen
import com.example.ui.theme.IosRed
import com.example.wde.WdeNavigationEvent
import com.example.wde.WdeScrapePhase
import com.example.wde.WdeScraperEngine
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

// ==================== PHẦN 1: GIAO DIỆN CHÍNH & THƯ VIỆN SÁCH ====================

const val ROUTE_HOME = "home"
const val ROUTE_BOOK_LIBRARY = "book_library"
const val ROUTE_BOOK_READER = "book_reader"
const val ROUTE_PROCESSING = "processing"
const val ROUTE_REVIEW = "review"
const val ROUTE_MANUAL_EDITOR = "manual_editor"
const val ROUTE_WDE_BROWSER = "wde_browser"
const val ROUTE_CLOUD_SYNC = "cloud_sync"

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        // Cài đặt trình bắt lỗi toàn cục ngay từ đầu để lưu stacktrace & hiển thị hộp thoại thay vì văng im lặng
        CrashReportStore.installUncaughtExceptionHandler(applicationContext)
        super.onCreate(savedInstanceState)
        WdeScraperEngine.ensureInitialized(applicationContext)
        handleWdeNavigationIntent(intent)

        // Khởi tạo tài nguyên PDFBox bất đồng bộ trên Dispatchers.IO (không chặn Main Thread lúc mở app)
        CoroutineScope(Dispatchers.IO).launch {
            runCatching { PDFBoxResourceLoader.init(applicationContext) }
        }

        // Request highest supported display refresh rate (90Hz/120Hz) for ultra-smooth transitions
        enableHighRefreshRate()

        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.light(
                android.graphics.Color.TRANSPARENT,
                android.graphics.Color.TRANSPARENT
            ),
            navigationBarStyle = SystemBarStyle.light(
                android.graphics.Color.TRANSPARENT,
                android.graphics.Color.TRANSPARENT
            )
        )

        setContent {
            val viewModel: MainViewModel = viewModel()
            val libraryViewModel: BookLibraryViewModel = viewModel()
            val cloudSyncViewModel: CloudSyncViewModel = viewModel()
            val isDarkMode by viewModel.isDarkMode.collectAsStateWithLifecycle()
            var forceLightSystemBars by remember { mutableStateOf(false) }

            LaunchedEffect(isDarkMode, forceLightSystemBars) {
                val useDarkBars = isDarkMode && !forceLightSystemBars
                enableEdgeToEdge(
                    statusBarStyle = if (useDarkBars) {
                        SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
                    } else {
                        SystemBarStyle.light(
                            android.graphics.Color.TRANSPARENT,
                            android.graphics.Color.TRANSPARENT
                        )
                    },
                    navigationBarStyle = if (useDarkBars) {
                        SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
                    } else {
                        SystemBarStyle.light(
                            android.graphics.Color.TRANSPARENT,
                            android.graphics.Color.TRANSPARENT
                        )
                    }
                )
            }

            EpubCleanAITheme(darkTheme = isDarkMode) {
                EpubCleanNavHost(
                    viewModel = viewModel,
                    libraryViewModel = libraryViewModel,
                    cloudSyncViewModel = cloudSyncViewModel,
                    onForceLightBarsChanged = { forceLightSystemBars = it }
                )
            }
        }
    }

    override fun onStop() {
        super.onStop()
        runCatching { BookAudioPlaybackService.setAmbientPreview(applicationContext, false) }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleWdeNavigationIntent(intent)
    }

    private fun handleWdeNavigationIntent(intent: Intent?) {
        val action = intent?.getStringExtra(WdeScraperForegroundService.EXTRA_WDE_NAV_ACTION) ?: return
        when (action) {
            WdeScraperForegroundService.WDE_NAV_OPEN_BROWSER -> {
                WdeScraperEngine.emitNavigationEvent(WdeNavigationEvent.OpenBrowser)
            }
            WdeScraperForegroundService.WDE_NAV_OPEN_BOOK -> {
                val bookId = intent.getStringExtra(WdeScraperForegroundService.EXTRA_WDE_NAV_BOOK_ID)
                if (!bookId.isNullOrBlank()) {
                    WdeScraperEngine.emitNavigationEvent(WdeNavigationEvent.OpenBook(bookId))
                }
            }
        }
        intent.removeExtra(WdeScraperForegroundService.EXTRA_WDE_NAV_ACTION)
        intent.removeExtra(WdeScraperForegroundService.EXTRA_WDE_NAV_BOOK_ID)
    }

    private fun enableHighRefreshRate() {
        runCatching {
            val activeDisplay: Display? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                display
            } else {
                @Suppress("DEPRECATION")
                windowManager.defaultDisplay
            }
            val currentMode = activeDisplay?.mode ?: return
            val bestMode = activeDisplay.supportedModes
                .filter {
                    it.physicalWidth == currentMode.physicalWidth &&
                        it.physicalHeight == currentMode.physicalHeight
                }
                .maxByOrNull { it.refreshRate }
            if (bestMode != null && bestMode.refreshRate > currentMode.refreshRate) {
                window.attributes = window.attributes.apply {
                    preferredDisplayModeId = bestMode.modeId
                }
            }
        }
    }
}

@Composable
private fun EpubCleanNavHost(
    viewModel: MainViewModel,
    libraryViewModel: BookLibraryViewModel,
    cloudSyncViewModel: CloudSyncViewModel,
    onForceLightBarsChanged: (Boolean) -> Unit
) {
    val context = LocalContext.current
    val navController = rememberNavController()
    val lifecycleOwner = LocalLifecycleOwner.current

    val recentFiles by viewModel.recentFiles.collectAsStateWithLifecycle()
    val isResumingDraft by viewModel.isResumingDraft.collectAsStateWithLifecycle()
    val autoSaveDraft by viewModel.autoSaveDraft.collectAsStateWithLifecycle()
    val customReplaceRules by viewModel.customReplaceRules.collectAsStateWithLifecycle()
    val errorMemoryAutoApply by viewModel.errorMemoryAutoApply.collectAsStateWithLifecycle()
    val errorMemoryRuleCount by viewModel.errorMemoryRuleCount.collectAsStateWithLifecycle()
    val statusToastMessage by viewModel.statusToastMessage.collectAsStateWithLifecycle()
    val hasAllFilesAccess by viewModel.hasAllFilesAccess.collectAsStateWithLifecycle()
    val snapshot by viewModel.processingSnapshot.collectAsStateWithLifecycle()
    val saveUiState by viewModel.saveUiState.collectAsStateWithLifecycle()
    val homeError by viewModel.homeErrorBanner.collectAsStateWithLifecycle()
    val isDarkMode by viewModel.isDarkMode.collectAsStateWithLifecycle()
    val cleaningOptions by viewModel.cleaningOptions.collectAsStateWithLifecycle()
    val isLoadingMetadata by viewModel.isLoadingMetadata.collectAsStateWithLifecycle()
    val pendingImport by viewModel.pendingImport.collectAsStateWithLifecycle()
    val customSaveFolderLabel by viewModel.customSaveFolderLabel.collectAsStateWithLifecycle()
    val manualEditorState by viewModel.manualEditorState.collectAsStateWithLifecycle()
    val batchCleanState by viewModel.batchCleanState.collectAsStateWithLifecycle()
    val spacingRepairState by viewModel.spacingRepairState.collectAsStateWithLifecycle()

    val libraryBooks by libraryViewModel.books.collectAsStateWithLifecycle()
    val libraryBookSizesBytes by libraryViewModel.bookSizesBytes.collectAsStateWithLifecycle()
    val libraryCollections by libraryViewModel.collections.collectAsStateWithLifecycle()
    val libraryAudiobooks by libraryViewModel.audiobooks.collectAsStateWithLifecycle()
    val libraryAudiobookCollections by libraryViewModel.audiobookCollections.collectAsStateWithLifecycle()
    val pendingImportedAudiobookIds by libraryViewModel.pendingImportedAudiobookIds.collectAsStateWithLifecycle()
    val isImportingAudiobook by libraryViewModel.isImportingAudiobook.collectAsStateWithLifecycle()
    val externalAudiobookState by libraryViewModel.externalAudiobookState.collectAsStateWithLifecycle()
    val isImportingLibraryBook by libraryViewModel.isImporting.collectAsStateWithLifecycle()
    val libraryImportFlowState by libraryViewModel.importFlowState.collectAsStateWithLifecycle()
    val libraryBookActionState by libraryViewModel.bookActionState.collectAsStateWithLifecycle()
    val libraryToastMessage by libraryViewModel.statusMessage.collectAsStateWithLifecycle()
    val libraryAutoOpenBook by libraryViewModel.autoOpenBookEvent.collectAsStateWithLifecycle()
    val bookReaderState by libraryViewModel.readerState.collectAsStateWithLifecycle()
    val bookReaderPrefs by libraryViewModel.readerPrefs.collectAsStateWithLifecycle()
    val wdeWebReaderPrefs by libraryViewModel.wdeWebReaderPrefs.collectAsStateWithLifecycle()
    val customFonts by libraryViewModel.customFonts.collectAsStateWithLifecycle()
    val customAmbientTracks by libraryViewModel.customAmbientTracks.collectAsStateWithLifecycle()
    val isImportingAmbient by libraryViewModel.isImportingAmbient.collectAsStateWithLifecycle()
    val audioPlaybackState by libraryViewModel.audioPlaybackState.collectAsStateWithLifecycle()
    val vieNeuModelState by libraryViewModel.vieNeuModelState.collectAsStateWithLifecycle()
    val vieNeuVoices by libraryViewModel.vieNeuVoices.collectAsStateWithLifecycle()
    val vieNeuCloneState by libraryViewModel.vieNeuCloneState.collectAsStateWithLifecycle()
    val wdeState by WdeScraperEngine.state.collectAsStateWithLifecycle()
    val wdeLiveReaderState by com.example.wde.WdeLiveReaderEngine.state.collectAsStateWithLifecycle()
    val cloudSyncState by cloudSyncViewModel.uiState.collectAsStateWithLifecycle()

    val currentBackStackEntry by navController.currentBackStackEntryAsState()
    LaunchedEffect(currentBackStackEntry?.destination?.route) {
        val route = currentBackStackEntry?.destination?.route
        onForceLightBarsChanged(route == ROUTE_MANUAL_EDITOR || route == ROUTE_BOOK_READER)
    }

    var activeMainTab by rememberSaveable { mutableStateOf(AppMainTab.CLEAN_EPUB) }
    var bookLaunchOrigin by remember { mutableStateOf(TransformOrigin.Center) }
    var openReaderDirectlyToAudio by remember { mutableStateOf(false) }
    var isLaunchingFromAudioVinyl by remember { mutableStateOf(false) }
    var showSettingsDialog by remember { mutableStateOf(false) }
    var showLibraryReaderSettingsSheet by remember { mutableStateOf(false) }
    var showReviewMetadataDialog by remember { mutableStateOf(false) }
    var coverPickerForReview by remember { mutableStateOf(false) }
    var pickedLibraryEditCoverUri by remember { mutableStateOf<android.net.Uri?>(null) }
    var pendingExportBookSpec by remember { mutableStateOf<com.example.data.ExportableBookSpec?>(null) }
    var pendingCrashReport by remember { mutableStateOf<String?>(null) }
    var pendingStoragePermissionReason by remember { mutableStateOf<String?>(null) }

    // Bộ chọn ảnh nền đọc sách đặt cố định ở cấp màn hình gốc (PHẦN 1) bằng Android Photo Picker (zero-permission)
    // để không bao giờ bị hủy vòng đời hoặc lỗi quyền URI khi hộp thoại Cài đặt đóng/mở.
    val customReaderBgPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            libraryViewModel.importCustomReaderBackground(uri, context)
        }
    }

    LaunchedEffect(Unit) {
        val savedCrash = withContext(Dispatchers.IO) {
            CrashReportStore.readPendingCrashReport(context)
        }
        if (!savedCrash.isNullOrBlank()) {
            pendingCrashReport = savedCrash
        }
    }

    LaunchedEffect(activeMainTab) {
        if (activeMainTab == AppMainTab.BOOK_LIBRARY || activeMainTab == AppMainTab.STUDIO) {
            libraryViewModel.refreshLibrary()
        }
    }

    LaunchedEffect(statusToastMessage) {
        val msg = statusToastMessage
        if (!msg.isNullOrBlank()) {
            Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
            viewModel.clearStatusToast()
        }
    }

    LaunchedEffect(libraryToastMessage) {
        val msg = libraryToastMessage
        if (!msg.isNullOrBlank()) {
            Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
            libraryViewModel.clearStatusMessage()
        }
    }

    LaunchedEffect(libraryAutoOpenBook) {
        val targetBook = libraryAutoOpenBook ?: return@LaunchedEffect
        libraryViewModel.consumeAutoOpenBookEvent()
        libraryViewModel.openBookForReading(targetBook) {
            navController.navigate(ROUTE_BOOK_READER) {
                launchSingleTop = true
            }
        }
    }

    // Re-check MANAGE_EXTERNAL_STORAGE, offline TTS voices & Dropbox OAuth2 PKCE return on ON_RESUME
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                viewModel.refreshStoragePermission()
                cloudSyncViewModel.onActivityResumed()
                if (libraryViewModel.audioPlaybackState.value.isTtsReady) {
                    BookAudioPlaybackService.refreshDeviceVoices(context)
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // Request POST_NOTIFICATIONS on Android 13+ for Foreground Service progress & background audio controls
    val notifPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
        onResult = { /* Service continues safely regardless of notification permission */ }
    )

    val legacyStorageLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions(),
        onResult = { viewModel.refreshStoragePermission() }
    )

    // ==================== PHẦN 2: MÀN HÌNH ĐỌC SÁCH (Font chữ, nền vân giấy, chạm lật trang, hiệu ứng, phóng to ảnh) ====================

    // Offline font importer (.ttf / .otf) for Book Reader general settings
    val fontImportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
        onResult = { uri ->
            if (uri != null) {
                libraryViewModel.importCustomFont(uri)
            }
        }
    )

    // Zero-permission SAF multi-audio picker for external Audiobooks ("Sách nói")
    val audiobookImportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments(),
        onResult = { uris ->
            if (uris.isNotEmpty()) {
                libraryViewModel.importExternalAudiobooks(uris)
            }
        }
    )

    // ==================== PHẦN 3: BỘ LỌC LÀM SẠCH 1 LỚP (CleanBook, ghép âm tiết tiếng Việt, thư viện thay thế & ghi nhớ lỗi) ====================

    // Upgrade 1.3: SAF Export Error Memory Library (`EpubCleanAI_ErrorLib.json`)
    val exportErrorLibLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json"),
        onResult = { uri ->
            if (uri != null) {
                viewModel.exportErrorMemoryLibrary(uri)
            }
        }
    )

    // Upgrade 1.3: SAF Import & Merge Error Memory Library (`.json`)
    val importErrorLibLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
        onResult = { uri ->
            if (uri != null) {
                viewModel.importErrorMemoryLibrary(uri)
            }
        }
    )

    // Batch multi-book auto-clean picker for Cleanbook (automatically cleans & saves all books)
    val cleanbookBatchLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments(),
        onResult = { uris ->
            if (uris.isNotEmpty()) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    val notifGranted = ContextCompat.checkSelfPermission(
                        context,
                        Manifest.permission.POST_NOTIFICATIONS
                    ) == PackageManager.PERMISSION_GRANTED
                    if (!notifGranted) {
                        notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    }
                }
                viewModel.startBatchAutoClean(uris)
            }
        }
    )

    // SAF OpenDocumentTree cho lưu hàng loạt PHẦN 3 ("Ghi đè" bản gốc hoặc "Lưu mới" _Clean.epub)
    var pendingCleanbookBatchSaveMode by remember { mutableStateOf(SaveMode.KEEP_ORIGINAL) }
    val cleanbookBatchSaveTreeLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree(),
        onResult = { treeUri ->
            if (treeUri != null) {
                viewModel.saveStagedBatchToTree(treeUri, pendingCleanbookBatchSaveMode)
            }
        }
    )

    // Automatic screen transition when CleanBook processing completes in foreground or background
    LaunchedEffect(snapshot.phase) {
        val currentRoute = navController.currentDestination?.route
        if (snapshot.phase == ProcessingPhase.COMPLETED && currentRoute == ROUTE_PROCESSING) {
            navController.navigate(ROUTE_REVIEW) {
                popUpTo(ROUTE_PROCESSING) { inclusive = true }
                launchSingleTop = true
            }
        }
    }

    // ==================== PHẦN 4: NHẬP & ĐÓNG GÓI SÁCH (Import EPUB, PDF, TXT, MOBI, AZW3, FB2, CBZ, CBR và lưu tệp) ====================

    // Zero-permission Android Photo Picker for changing book cover
    val coverPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
        onResult = { uri ->
            if (uri != null) {
                viewModel.onCoverImagePicked(uri, forReviewScreen = coverPickerForReview)
            }
        }
    )

    // System Folder Picker (SAF OpenDocumentTree) for re-selecting output save folder
    val saveFolderPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree(),
        onResult = { treeUri ->
            if (treeUri != null) {
                viewModel.onSaveFolderPicked(treeUri)
            }
        }
    )

    // Direct offline single/multi-book picker for Book Library (.epub / .pdf) -> auto-scans immediately
    val libraryImportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments(),
        onResult = { uris ->
            if (uris.isNotEmpty()) {
                libraryViewModel.onLibraryFilesPicked(uris)
            }
        }
    )

    // Multi-EPUB picker for "Nhập bộ sưu tập" -> prompts collection name -> imports to All Books & Collection
    val libraryImportCollectionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments(),
        onResult = { uris ->
            if (uris.isNotEmpty()) {
                libraryViewModel.onCollectionEpubFilesPicked(uris)
            }
        }
    )

    // SAF "Lưu mới" (1 sách) -> saves cleaned EPUB to chosen file & imports exact URI into Library
    val librarySaveNewEpubLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/epub+zip"),
        onResult = { uri ->
            if (uri != null) {
                libraryViewModel.saveNewToUriAndImportToLibrary(uri)
            }
        }
    )

    // SAF "Lưu mới" (nhiều sách) -> saves cleaned EPUBs to chosen folder & imports exact URIs into Library
    val librarySaveBatchTreeLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree(),
        onResult = { treeUri ->
            if (treeUri != null) {
                libraryViewModel.saveBatchNewToTreeAndImport(treeUri)
            }
        }
    )

    // Zero-permission Android Photo Picker for editing a Library book's cover
    val libraryEditCoverPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
        onResult = { uri ->
            if (uri != null) {
                pickedLibraryEditCoverUri = uri
            }
        }
    )

    // SAF exact-format exporter for Library books (EPUB/PDF/TXT/MOBI/AZW3/FB2/CBZ/CBR)
    val libraryExportBookLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult(),
        onResult = { result ->
            val spec = pendingExportBookSpec
            val destinationUri = result.data?.data
            if (result.resultCode == android.app.Activity.RESULT_OK && spec != null && destinationUri != null) {
                libraryViewModel.exportBookToUri(spec, destinationUri)
            }
            pendingExportBookSpec = null
        }
    )

    // System file picker for .epub and .pdf -> opens Metadata & Cover Editor before scanning
    val documentPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
        onResult = { uri ->
            if (uri != null) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    val notifGranted = ContextCompat.checkSelfPermission(
                        context,
                        Manifest.permission.POST_NOTIFICATIONS
                    ) == PackageManager.PERMISSION_GRANTED
                    if (!notifGranted) {
                        notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    }
                }
                viewModel.onFilePicked(uri)
            }
        }
    )

    fun requestStorageAccess() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val intent = FilePathResolver.buildAllFilesAccessIntent(context)
            runCatching { context.startActivity(intent) }
        } else {
            legacyStorageLauncher.launch(
                arrayOf(
                    Manifest.permission.READ_EXTERNAL_STORAGE,
                    Manifest.permission.WRITE_EXTERNAL_STORAGE
                )
            )
        }
    }

    /**
     * Cổng kiểm tra quyền truy cập bộ nhớ thống nhất cho mọi thao tác Import tệp.
     * Nếu chưa cấp quyền -> luôn hiện thông báo xin quyền (cùng luồng với nút "Cấp quyền" góc phải
     * trên cùng ở CleanBook). Khi đã cấp quyền -> mở thẳng trình chọn tệp mà không hỏi lại.
     */
    fun requireStoragePermissionForImport(featureLabel: String, action: () -> Unit) {
        viewModel.refreshStoragePermission()
        if (FilePathResolver.hasAllFilesAccess(context)) {
            action()
        } else {
            pendingStoragePermissionReason = featureLabel
        }
    }

    fun openEpubExternally(absolutePath: String?, uriString: String?) {
        val intent = FilePathResolver.buildOpenEpubIntent(context, absolutePath, uriString)
        if (intent != null) {
            runCatching { context.startActivity(intent) }.onFailure {
                Toast.makeText(
                    context,
                    "Không tìm thấy ứng dụng đọc EPUB trên thiết bị.",
                    Toast.LENGTH_SHORT
                ).show()
            }
        }
    }

    // ==================== PHẦN 5: GIỌNG ĐỌC OFFLINE VIENEU-TTS (Engine ONNX, bảng âm vị G2P, trình phát & highlight) ====================

    // Offline background music importer (.mp3 / .m4a / .wav / .ogg)
    val ambientImportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
        onResult = { uri ->
            if (uri != null) {
                libraryViewModel.importCustomAmbientTrack(uri)
            }
        }
    )

    LaunchedEffect(audioPlaybackState.playbackNotice) {
        val notice = audioPlaybackState.playbackNotice
        if (!notice.isNullOrBlank()) {
            Toast.makeText(context, notice, Toast.LENGTH_LONG).show()
            com.example.service.AudioPlaybackStateHolder.clearNotice()
        }
    }

    LaunchedEffect(audioPlaybackState.isPlaying) {
        if (audioPlaybackState.isPlaying && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val notifGranted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!notifGranted) {
                notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    // ==================== PHẦN 7: TRÌNH DUYỆT WEB QUÉT TRUYỆN & ĐỒNG BỘ (WebView, chạy ngầm, WebDAV, Google Drive, Dropbox) ====================

    // Google Sign-In ActivityResult launcher for Google Drive (`drive.file` non-sensitive scope)
    var pendingGoogleDriveAction by remember { mutableStateOf<PendingGoogleDriveAction?>(null) }
    val googleDriveSignInLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult(),
        onResult = { result ->
            val pending = pendingGoogleDriveAction
            pendingGoogleDriveAction = null
            cloudSyncViewModel.onGoogleSignInActivityResult(
                data = result.data,
                onSignInSucceeded = {
                    when (pending) {
                        PendingGoogleDriveAction.SYNC_BOOKS_AND_DATA -> {
                            cloudSyncViewModel.syncGoogleDriveBooksAndData(
                                onLibraryChanged = { libraryViewModel.refreshLibrary() }
                            )
                        }
                        PendingGoogleDriveAction.SAVE_JSON_TO_DRIVE -> {
                            cloudSyncViewModel.backupAppDataJsonToGoogleDrive()
                        }
                        PendingGoogleDriveAction.LOAD_JSON_FROM_DRIVE -> {
                            cloudSyncViewModel.restoreLatestAppDataJsonFromGoogleDrive(
                                onDataRestored = {
                                    libraryViewModel.refreshLibrary()
                                    libraryViewModel.refreshVieNeuAssetsAndStatus()
                                }
                            )
                        }
                        null -> Unit
                    }
                }
            )
        }
    )

    // Android SAF launchers cho Sao lưu (ACTION_CREATE_DOCUMENT) và Khôi phục (ACTION_OPEN_DOCUMENT) tệp .zip
    var pendingBackupIncludeStudioData by remember { mutableStateOf(false) }
    val backupExportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/zip"),
        onResult = { uri ->
            if (uri != null) {
                cloudSyncViewModel.exportBackupToUri(
                    destUri = uri,
                    includeStudioData = pendingBackupIncludeStudioData
                )
            }
        }
    )

    val backupImportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
        onResult = { uri ->
            if (uri != null) {
                cloudSyncViewModel.importBackupFromUri(
                    sourceUri = uri,
                    onDataRestored = {
                        libraryViewModel.refreshLibrary()
                        libraryViewModel.refreshVieNeuAssetsAndStatus()
                    }
                )
            }
        }
    )

    LaunchedEffect(Unit) {
        WdeScraperEngine.ensureInitialized(context)
    }

    LaunchedEffect(Unit) {
        WdeScraperEngine.libraryUpdatedEvents.collect {
            libraryViewModel.refreshLibrary()
        }
    }

    LaunchedEffect(Unit) {
        WdeScraperEngine.navigationEvents.collect { event ->
            when (event) {
                is WdeNavigationEvent.OpenBrowser -> {
                    navController.navigate(ROUTE_WDE_BROWSER) {
                        launchSingleTop = true
                    }
                }
                is WdeNavigationEvent.OpenBook -> {
                    isLaunchingFromAudioVinyl = false
                    openReaderDirectlyToAudio = false
                    libraryViewModel.openBookById(event.bookId) {
                        navController.navigate(ROUTE_BOOK_READER) {
                            launchSingleTop = true
                        }
                    }
                }
            }
        }
    }

    val currentRoute = currentBackStackEntry?.destination?.route
    var showGlobalWdeSaveDialog by remember { mutableStateOf(false) }

    LaunchedEffect(wdeState.phase, currentRoute) {
        if (wdeState.phase != WdeScrapePhase.READY_TO_SAVE || currentRoute == ROUTE_WDE_BROWSER) {
            showGlobalWdeSaveDialog = false
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        // ==================== PHẦN 7: KHUNG WEBVIEW CHẠY ẨN (ĐẶT DƯỚI NAVHOST) ====================
        // Kept mounted with real full-screen viewport dimensions (fillMaxSize + alpha 0f) behind
        // NavHost so Chromium keeps JS timers, DOM layout & right-edge tap coordinates alive while
        // the user browses Library, Cleanbook, Studio or reads a book, without intercepting touches.
        if (wdeState.isActiveJob && currentRoute != ROUTE_WDE_BROWSER) {
            var hiddenHost by remember { mutableStateOf<FrameLayout?>(null) }
            DisposableEffect(Unit) {
                onDispose {
                    hiddenHost?.let { WdeScraperEngine.detachWebViewIfHostedBy(it) }
                }
            }
            AndroidView(
                factory = { ctx ->
                    FrameLayout(ctx).also { frame ->
                        frame.isClickable = false
                        frame.isFocusable = false
                        hiddenHost = frame
                        WdeScraperEngine.attachWebView(ctx, frame)
                    }
                },
                update = { frame ->
                    frame.isClickable = false
                    frame.isFocusable = false
                    hiddenHost = frame
                    WdeScraperEngine.attachWebView(frame.context, frame)
                },
                modifier = Modifier
                    .fillMaxSize()
                    .alpha(0f)
            )
        }

        NavHost(
            navController = navController,
            startDestination = ROUTE_HOME,
            enterTransition = {
                slideInHorizontally(
                    initialOffsetX = { fullWidth -> (fullWidth * 0.22f).toInt() },
                    animationSpec = tween(durationMillis = 260, easing = FastOutSlowInEasing)
                ) + fadeIn(animationSpec = tween(durationMillis = 220))
            },
            exitTransition = {
                slideOutHorizontally(
                    targetOffsetX = { fullWidth -> -(fullWidth * 0.10f).toInt() },
                    animationSpec = tween(durationMillis = 240, easing = FastOutSlowInEasing)
                ) + fadeOut(animationSpec = tween(durationMillis = 180))
            },
            popEnterTransition = {
                slideInHorizontally(
                    initialOffsetX = { fullWidth -> -(fullWidth * 0.14f).toInt() },
                    animationSpec = tween(durationMillis = 240, easing = FastOutSlowInEasing)
                ) + fadeIn(animationSpec = tween(durationMillis = 200))
            },
            popExitTransition = {
                slideOutHorizontally(
                    targetOffsetX = { fullWidth -> (fullWidth * 0.25f).toInt() },
                    animationSpec = tween(durationMillis = 240, easing = FastOutSlowInEasing)
                ) + fadeOut(animationSpec = tween(durationMillis = 180))
            }
        ) {
        // ==================== PHẦN 1: GIAO DIỆN CHÍNH & THƯ VIỆN SÁCH ====================
        composable(
            route = ROUTE_HOME,
            exitTransition = {
                if (targetState.destination.route == ROUTE_BOOK_READER) {
                    if (isLaunchingFromAudioVinyl) {
                        val smoothVinylEasing = CubicBezierEasing(0.22f, 1.0f, 0.36f, 1.0f)
                        scaleOut(
                            targetScale = 0.96f,
                            animationSpec = tween(durationMillis = 260, easing = smoothVinylEasing)
                        ) + fadeOut(animationSpec = tween(durationMillis = 190, easing = LinearOutSlowInEasing))
                    } else {
                        scaleOut(
                            targetScale = 0.94f,
                            animationSpec = spring(dampingRatio = 0.84f, stiffness = 340f)
                        ) + fadeOut(animationSpec = tween(durationMillis = 210))
                    }
                } else {
                    slideOutHorizontally(
                        targetOffsetX = { fullWidth -> -(fullWidth * 0.10f).toInt() },
                        animationSpec = tween(durationMillis = 220, easing = FastOutSlowInEasing)
                    ) + fadeOut(animationSpec = tween(durationMillis = 180))
                }
            },
            popEnterTransition = {
                if (initialState.destination.route == ROUTE_BOOK_READER) {
                    if (isLaunchingFromAudioVinyl) {
                        val smoothVinylEasing = CubicBezierEasing(0.22f, 1.0f, 0.36f, 1.0f)
                        scaleIn(
                            initialScale = 0.96f,
                            animationSpec = tween(durationMillis = 240, easing = smoothVinylEasing)
                        ) + fadeIn(animationSpec = tween(durationMillis = 190, easing = LinearOutSlowInEasing))
                    } else {
                        scaleIn(
                            initialScale = 0.94f,
                            animationSpec = spring(dampingRatio = 0.82f, stiffness = 360f)
                        ) + fadeIn(animationSpec = tween(durationMillis = 210))
                    }
                } else {
                    slideInHorizontally(
                        initialOffsetX = { fullWidth -> -(fullWidth * 0.10f).toInt() },
                        animationSpec = tween(durationMillis = 240, easing = FastOutSlowInEasing)
                    ) + fadeIn(animationSpec = tween(durationMillis = 200))
                }
            }
        ) {
            val mainTabPagerState = rememberPagerState(
                initialPage = activeMainTab.ordinal,
                pageCount = { AppMainTab.entries.size }
            )
            LaunchedEffect(activeMainTab) {
                val targetPage = activeMainTab.ordinal
                if (mainTabPagerState.currentPage != targetPage) {
                    mainTabPagerState.animateScrollToPage(
                        page = targetPage,
                        animationSpec = tween(durationMillis = 220, easing = FastOutSlowInEasing)
                    )
                }
            }

            HorizontalPager(
                state = mainTabPagerState,
                beyondViewportPageCount = 3,
                userScrollEnabled = false,
                modifier = Modifier.fillMaxSize()
            ) { pageIndex ->
                when (AppMainTab.entries[pageIndex]) {
                    AppMainTab.CLEAN_EPUB -> {
                        MainScreen(
                            recentFiles = recentFiles,
                            isOpeningEditor = isResumingDraft,
                            hasAllFilesAccess = hasAllFilesAccess,
                            cleaningOptions = cleaningOptions,
                            isLoadingMetadata = isLoadingMetadata,
                            batchCleanState = batchCleanState,
                            errorBanner = homeError,
                            onSelectFileClick = {
                                requireStoragePermissionForImport("chọn tệp sách cho CleanBook") {
                                    documentPickerLauncher.launch(
                                        arrayOf(
                                            "application/epub+zip",
                                            "application/pdf",
                                            "text/plain",
                                            "application/octet-stream",
                                            "*/*"
                                        )
                                    )
                                }
                            },
                            onBatchCleanClick = {
                                requireStoragePermissionForImport("chọn nhiều tệp sách cho CleanBook") {
                                    cleanbookBatchLauncher.launch(
                                        arrayOf(
                                            "application/epub+zip",
                                            "application/pdf",
                                            "text/plain",
                                            "application/octet-stream",
                                            "*/*"
                                        )
                                    )
                                }
                            },
                            onCancelBatchClean = { viewModel.cancelBatchAutoClean() },
                            onDismissBatchClean = { viewModel.dismissBatchCleanState() },
                            onBatchChooseOverwrite = {
                                pendingCleanbookBatchSaveMode = SaveMode.REPLACE_ORIGINAL
                                cleanbookBatchSaveTreeLauncher.launch(null)
                            },
                            onBatchChooseSaveNew = {
                                pendingCleanbookBatchSaveMode = SaveMode.KEEP_ORIGINAL
                                cleanbookBatchSaveTreeLauncher.launch(null)
                            },
                            onRequestStoragePermission = ::requestStorageAccess,
                            onOpenSettingsClick = { showSettingsDialog = true },
                            onUpdateCleaningOptions = { viewModel.updateCleaningOptions(it) },
                            onContinueEditHistoryFile = { entry ->
                                viewModel.continueEditingHistoryItem(entry) {
                                    navController.navigate(ROUTE_MANUAL_EDITOR) {
                                        launchSingleTop = true
                                    }
                                }
                            },
                            onOpenHistoryFile = { entry ->
                                openEpubExternally(entry.filePath, entry.uriString)
                            },
                            onReprocessHistoryFile = { entry ->
                                viewModel.reprocessHistoryItem(entry)
                            },
                            onLearnErrorsFromHistory = { entry ->
                                viewModel.learnErrorsFromHistory(entry)
                            },
                            onDeleteHistoryFile = { id -> viewModel.deleteHistoryItem(id) },
                            onClearAllHistory = { viewModel.clearAllHistory() },
                            onOpenBookLibraryClick = { activeMainTab = AppMainTab.BOOK_LIBRARY },
                            onDismissError = { viewModel.clearHomeError() }
                        )
                    }

                    AppMainTab.BOOK_LIBRARY -> {
                        BookLibraryScreen(
                            books = libraryBooks,
                            bookSizesBytes = libraryBookSizesBytes,
                            collections = libraryCollections,
                            isImporting = isImportingLibraryBook,
                            importFlowState = libraryImportFlowState,
                            isCloudSyncConnected = cloudSyncState.activeProvider != CloudProviderType.NONE,
                            isDarkMode = isDarkMode,
                            onToggleDarkMode = { enabled -> viewModel.setDarkMode(enabled) },
                            onOpenCloudSyncClick = {
                                cloudSyncViewModel.refreshConnectionStates()
                                navController.navigate(ROUTE_CLOUD_SYNC) {
                                    launchSingleTop = true
                                }
                            },
                            onOpenReaderGeneralSettingsClick = { showLibraryReaderSettingsSheet = true },
                            onImportBookClick = {
                                requireStoragePermissionForImport("nhập sách vào Thư viện") {
                                    libraryImportLauncher.launch(
                                        arrayOf(
                                            "application/epub+zip",
                                            "application/pdf",
                                            "text/plain",
                                            "application/octet-stream",
                                            "*/*"
                                        )
                                    )
                                }
                            },
                            onImportCollectionClick = {
                                requireStoragePermissionForImport("nhập bộ sách vào Thư viện") {
                                    libraryImportCollectionLauncher.launch(
                                        arrayOf(
                                            "application/epub+zip",
                                            "application/octet-stream",
                                            "*/*"
                                        )
                                    )
                                }
                            },
                            onConfirmCollectionImportName = { name ->
                                libraryViewModel.confirmImportCollectionWithName(name)
                            },
                            onChooseScanClean = {
                                libraryViewModel.chooseScanAndCleanTextBooks()
                            },
                            onChooseSkipScan = {
                                libraryViewModel.chooseSkipScanTextBooks()
                            },
                            onChooseKeepOriginal = {
                                libraryViewModel.chooseKeepOriginalFormat()
                            },
                            onChooseConvertToEpub = {
                                libraryViewModel.chooseConvertToStandardEpub()
                            },
                            onCancelImportScan = {
                                libraryViewModel.cancelActiveImportScan()
                            },
                            onFinishScanDone = {
                                libraryViewModel.finishImportDirectlyToLibrary()
                            },
                            onOpenSaveModeChoice = {
                                libraryViewModel.openSaveModeDialog()
                            },
                            onBackToScanCompleted = {
                                libraryViewModel.backToScanCompletedDialog()
                            },
                            onSaveOverwriteOriginal = {
                                libraryViewModel.overwriteOriginalAndImportToLibrary()
                            },
                            onSaveNewCopyClick = {
                                when (val st = libraryImportFlowState) {
                                    is LibraryImportFlowState.SaveModeSelection -> {
                                        librarySaveNewEpubLauncher.launch(st.stagedItem.source.cleanCopyFileName)
                                    }
                                    is LibraryImportFlowState.BatchSaveModeSelection -> {
                                        librarySaveBatchTreeLauncher.launch(null)
                                    }
                                    is LibraryImportFlowState.Error -> {
                                        if (st.isBatchFallback) {
                                            librarySaveBatchTreeLauncher.launch(null)
                                        } else {
                                            val suggested = st.suggestedSaveNewFileName
                                                ?.takeIf { it.isNotBlank() }
                                                ?: "sach_sach_clean.epub"
                                            librarySaveNewEpubLauncher.launch(suggested)
                                        }
                                    }
                                    else -> Unit
                                }
                            },
                            onDismissImportFlow = {
                                libraryViewModel.dismissImportFlow()
                            },
                            onOpenBook = { book ->
                                isLaunchingFromAudioVinyl = false
                                openReaderDirectlyToAudio = false
                                libraryViewModel.openBookForReading(book) {
                                    navController.navigate(ROUTE_BOOK_READER) {
                                        launchSingleTop = true
                                    }
                                }
                            },
                            onBookCardOriginCaptured = { origin ->
                                bookLaunchOrigin = origin
                            },
                            onDeleteBook = { bookId -> libraryViewModel.deleteBook(bookId) },
                            onDeleteBooks = { ids -> libraryViewModel.deleteBooks(ids) },
                            onCreateCollection = { name -> libraryViewModel.createCollection(name) },
                            onRenameCollection = { colId, newName ->
                                libraryViewModel.renameCollection(colId, newName)
                            },
                            onUpdateCollectionColor = { colId, colorArgb ->
                                libraryViewModel.updateCollectionColor(colId, colorArgb)
                            },
                            onSetCollectionBooks = { colId, bookIds ->
                                libraryViewModel.setCollectionBooks(colId, bookIds)
                            },
                            onAddBookToCollection = { colId, bookId ->
                                libraryViewModel.addBookToCollection(colId, bookId)
                            },
                            onDeleteCollection = { colId -> libraryViewModel.deleteCollection(colId) },
                            audiobooks = libraryAudiobooks,
                            audiobookCollections = libraryAudiobookCollections,
                            pendingImportedAudiobookIds = pendingImportedAudiobookIds,
                            isImportingAudiobook = isImportingAudiobook,
                            externalAudiobookState = externalAudiobookState,
                            onImportAudiobooksClick = {
                                requireStoragePermissionForImport("nhập tệp sách nói") {
                                    audiobookImportLauncher.launch(arrayOf("audio/*"))
                                }
                            },
                            onDismissPendingAudiobookImportPrompt = {
                                libraryViewModel.dismissPendingAudiobookImportPrompt()
                            },
                            onCreateAudiobookCollection = { name, initialIds ->
                                libraryViewModel.createAudiobookCollection(name, initialIds)
                            },
                            onAddAudiobooksToCollections = { audiobookIds, collectionIds ->
                                libraryViewModel.addAudiobooksToCollections(audiobookIds, collectionIds)
                            },
                            onSetCollectionsForAudiobook = { audiobookId, collectionIds ->
                                libraryViewModel.setCollectionsForAudiobook(audiobookId, collectionIds)
                            },
                            onRenameAudiobookCollection = { colId, newName ->
                                libraryViewModel.renameAudiobookCollection(colId, newName)
                            },
                            onDeleteAudiobookCollection = { colId ->
                                libraryViewModel.deleteAudiobookCollection(colId)
                            },
                            onPlayOrToggleAudiobook = { item ->
                                libraryViewModel.playOrToggleAudiobook(item)
                            },
                            onStopAudiobook = { libraryViewModel.stopAudiobook() },
                            onSeekAudiobookBy = { deltaMs -> libraryViewModel.seekAudiobookBy(deltaMs) },
                            onSetAudiobookSpeed = { speed -> libraryViewModel.setAudiobookSpeed(speed) },
                            onRenameAudiobook = { id, newTitle ->
                                libraryViewModel.renameAudiobook(id, newTitle)
                            },
                            onSaveAudiobookEdit = { id, title, author, genre, template, customCoverUri, coverAccentColor, readingStatus ->
                                libraryViewModel.updateAudiobookMetadataAndCover(
                                    audiobookId = id,
                                    newTitle = title,
                                    newAuthor = author,
                                    newGenre = genre,
                                    selectedTemplate = template,
                                    customCoverUri = customCoverUri,
                                    coverAccentColor = coverAccentColor,
                                    readingStatus = readingStatus
                                )
                                pickedLibraryEditCoverUri = null
                            },
                            onResetAudiobookProgress = { id ->
                                libraryViewModel.resetAudiobookProgress(id)
                            },
                            onExportAudiobook = { item ->
                                libraryViewModel.prepareAudiobookExport(item) { spec ->
                                    pendingExportBookSpec = spec
                                    val createIntent = Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
                                        addCategory(Intent.CATEGORY_OPENABLE)
                                        type = spec.mimeType
                                        putExtra(Intent.EXTRA_TITLE, spec.suggestedFileName)
                                    }
                                    runCatching {
                                        libraryExportBookLauncher.launch(createIntent)
                                    }.onFailure {
                                        pendingExportBookSpec = null
                                        Toast.makeText(
                                            context,
                                            "Không thể mở trình chọn thư mục để xuất sách nói.",
                                            Toast.LENGTH_SHORT
                                        ).show()
                                    }
                                }
                            },
                            onDeleteAudiobook = { id -> libraryViewModel.deleteAudiobook(id) },
                            bookActionState = libraryBookActionState,
                            pickedEditCoverUri = pickedLibraryEditCoverUri,
                            onPickEditCoverFromGallery = {
                                libraryEditCoverPickerLauncher.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                )
                            },
                            onClearPickedEditCoverUri = { pickedLibraryEditCoverUri = null },
                            onSaveBookEdit = { bookId, title, author, genre, template, customCoverUri, coverAccentColor, readingStatus ->
                                libraryViewModel.updateBookMetadataAndCover(
                                    bookId = bookId,
                                    newTitle = title,
                                    newAuthor = author,
                                    newGenre = genre,
                                    selectedTemplate = template,
                                    customCoverUri = customCoverUri,
                                    coverAccentColor = coverAccentColor,
                                    readingStatus = readingStatus
                                )
                                pickedLibraryEditCoverUri = null
                            },
                            onRequestPreTranslateBook = { book ->
                                libraryViewModel.requestPreTranslateBook(book)
                            },
                            onStartPreTranslateBook = { book, mode ->
                                libraryViewModel.startPreTranslateBook(book, mode)
                            },
                            onCleanBookInPlace = { book ->
                                libraryViewModel.startCleanLibraryBookInPlace(book)
                            },
                            onExportBook = { book ->
                                libraryViewModel.prepareBookExport(book) { spec ->
                                    pendingExportBookSpec = spec
                                    val createIntent = Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
                                        addCategory(Intent.CATEGORY_OPENABLE)
                                        type = spec.mimeType
                                        putExtra(Intent.EXTRA_TITLE, spec.suggestedFileName)
                                    }
                                    runCatching {
                                        libraryExportBookLauncher.launch(createIntent)
                                    }.onFailure {
                                        pendingExportBookSpec = null
                                        Toast.makeText(
                                            context,
                                            "Không thể mở trình chọn thư mục để xuất sách.",
                                            Toast.LENGTH_SHORT
                                        ).show()
                                    }
                                }
                            },
                            onCancelBookAction = { libraryViewModel.cancelBookAction() },
                            onDismissBookAction = { libraryViewModel.dismissBookAction() }
                        )
                    }

                    AppMainTab.STUDIO -> {
                        StudioScreen(
                            readerPrefs = bookReaderPrefs,
                            audioPlaybackState = audioPlaybackState,
                            onSelectNarratorVoice = { profile -> libraryViewModel.selectNarratorVoice(profile) },
                            onSelectSystemVoice = { voiceName -> libraryViewModel.selectSystemDeviceVoice(voiceName) },
                            onToggleAdvancedCustom = { enabled -> libraryViewModel.setAdvancedVoiceCustomEnabled(enabled) },
                            onAdvancedPitchChanged = { pitch -> libraryViewModel.setAdvancedCustomPitch(pitch) },
                            onAdvancedRateChanged = { rate -> libraryViewModel.setAdvancedCustomSpeechRate(rate) },
                            onSentencePauseChanged = { pauseMs -> libraryViewModel.setSentencePauseMs(pauseMs) },
                            onResetAdvancedDefaults = { libraryViewModel.resetAdvancedVoiceSettings() },
                            onSelectAmbientSound = { track -> libraryViewModel.selectAmbientSound(track) },
                            customAmbientTracks = customAmbientTracks,
                            isImportingAmbient = isImportingAmbient,
                            onImportCustomAmbientClick = {
                                requireStoragePermissionForImport("nhập âm thanh nền") {
                                    ambientImportLauncher.launch(arrayOf("audio/*"))
                                }
                            },
                            onSelectCustomAmbient = { id -> libraryViewModel.selectCustomAmbientTrack(id) },
                            onDeleteCustomAmbient = { id -> libraryViewModel.deleteCustomAmbientTrack(id) },
                            onChangeAmbientVolume = { vol -> libraryViewModel.setAmbientVolume(vol) },
                            onToggleAutoPlayAmbient = { enabled ->
                                libraryViewModel.setAutoPlayAmbientWithAudio(enabled)
                            },
                            vieNeuModelState = vieNeuModelState,
                            vieNeuVoices = vieNeuVoices,
                            vieNeuCloneState = vieNeuCloneState,
                            onSelectTtsEngine = { engine -> libraryViewModel.selectTtsEngineType(engine) },
                            onSelectVieNeuVoice = { name -> libraryViewModel.selectVieNeuVoice(name) },
                            onDeleteCustomVieNeuVoice = { name -> libraryViewModel.deleteCustomVieNeuVoice(name) },
                            onSelectVieNeuSteps = { steps -> libraryViewModel.selectVieNeuSteps(steps) },
                            onSelectVieNeuCfg = { cfg -> libraryViewModel.selectVieNeuCfg(cfg) },
                            onToggleVieNeuClarityBoost = { enabled -> libraryViewModel.setVieNeuClarityBoost(enabled) },
                            onDownloadVieNeuModels = { libraryViewModel.downloadVieNeuModels() },
                            onCancelVieNeuDownload = { libraryViewModel.cancelVieNeuDownload() },
                            onDeleteVieNeuModels = { libraryViewModel.deleteVieNeuModels() },
                            onImportVieNeuCloneAudio = { uri -> libraryViewModel.onImportVieNeuCloneAudio(uri) },
                            onUpdateVieNeuCloneVoiceName = { name -> libraryViewModel.onUpdateVieNeuCloneVoiceName(name) },
                            onUpdateVieNeuCloneVoiceDescription = { desc -> libraryViewModel.onUpdateVieNeuCloneVoiceDescription(desc) },
                            onSelectVieNeuCloneSteps = { steps -> libraryViewModel.onSelectVieNeuCloneSteps(steps) },
                            onToggleVieNeuCloneDenoise = { enabled -> libraryViewModel.onToggleVieNeuCloneDenoise(enabled) },
                            onCreateClonedVieNeuVoice = { libraryViewModel.createClonedVieNeuVoice() },
                            onSaveClonedVieNeuVoice = { libraryViewModel.saveClonedVieNeuVoice() }
                        )
                    }

                    AppMainTab.WDE -> {
                        WdeScreen(
                            wdeState = wdeState,
                            onOpenBrowserClick = {
                                navController.navigate(ROUTE_WDE_BROWSER) {
                                    launchSingleTop = true
                                }
                            },
                            onOpenUrlInBrowser = { rawUrl ->
                                WdeScraperEngine.openUrlInNewTab(context, rawUrl)
                                navController.navigate(ROUTE_WDE_BROWSER) {
                                    launchSingleTop = true
                                }
                            },
                            onSwitchTabAndOpen = { tabId ->
                                WdeScraperEngine.switchToTab(context, tabId)
                                navController.navigate(ROUTE_WDE_BROWSER) {
                                    launchSingleTop = true
                                }
                            },
                            onCreateNewTabAndOpen = {
                                WdeScraperEngine.createNewTab(context)
                                navController.navigate(ROUTE_WDE_BROWSER) {
                                    launchSingleTop = true
                                }
                            },
                            onCloseTab = { tabId ->
                                WdeScraperEngine.closeTab(context, tabId)
                            },
                            onPureHtmlBookImported = { _ ->
                                libraryViewModel.refreshLibrary()
                            },
                            onStopAndSaveClick = {
                                WdeScraperEngine.stopAndBuildEpub(context)
                            },
                            onCancelAndExitClick = {
                                WdeScraperEngine.cancelAndExitScraping(context)
                            },
                            onOpenScrapedBook = { bookId ->
                                isLaunchingFromAudioVinyl = false
                                openReaderDirectlyToAudio = false
                                bookLaunchOrigin = TransformOrigin.Center
                                libraryViewModel.openBookById(bookId) {
                                    navController.navigate(ROUTE_BOOK_READER) {
                                        launchSingleTop = true
                                    }
                                }
                            },
                            onSaveRecentBook = { rec ->
                                val targetBook = libraryBooks.firstOrNull { it.id == rec.bookId }
                                if (targetBook == null) {
                                    Toast.makeText(
                                        context,
                                        "Không tìm thấy tệp sách \"${rec.title}\" để lưu.",
                                        Toast.LENGTH_SHORT
                                    ).show()
                                } else {
                                    libraryViewModel.prepareBookExport(targetBook) { spec ->
                                        pendingExportBookSpec = spec
                                        val createIntent = Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
                                            addCategory(Intent.CATEGORY_OPENABLE)
                                            type = spec.mimeType
                                            putExtra(Intent.EXTRA_TITLE, spec.suggestedFileName)
                                        }
                                        runCatching {
                                            libraryExportBookLauncher.launch(createIntent)
                                        }.onFailure {
                                            pendingExportBookSpec = null
                                            Toast.makeText(
                                                context,
                                                "Không thể mở trình chọn thư mục để lưu sách.",
                                                Toast.LENGTH_SHORT
                                            ).show()
                                        }
                                    }
                                }
                            },
                            onDeleteRecentBook = { rec ->
                                WdeScraperEngine.removeRecentBookRecord(context, rec.bookId)
                                libraryViewModel.deleteBook(rec.bookId)
                                Toast.makeText(
                                    context,
                                    "Đã xoá bản quét \"${rec.title}\"",
                                    Toast.LENGTH_SHORT
                                ).show()
                            },
                            onDismissCompleted = {
                                WdeScraperEngine.dismissBannerOrCompleted()
                            },
                            onResumeCheckpoint = {
                                val runInBg = wdeState.pendingCheckpoint?.config?.runInBackground == true
                                if (!runInBg) {
                                    navController.navigate(ROUTE_WDE_BROWSER) {
                                        launchSingleTop = true
                                    }
                                }
                                WdeScraperEngine.resumeFromCheckpoint(context)
                            },
                            onSaveCheckpointNow = {
                                WdeScraperEngine.openSaveDialogFromCheckpoint(context)
                                showGlobalWdeSaveDialog = true
                            },
                            onDiscardCheckpoint = {
                                WdeScraperEngine.discardPendingCheckpoint(context)
                            }
                        )
                    }
                }
            }
        }

        // ==================== PHẦN 2: MÀN HÌNH ĐỌC SÁCH (Font chữ, nền vân giấy, chạm lật trang, hiệu ứng, phóng to ảnh) ====================
        composable(
            route = ROUTE_BOOK_READER,
            enterTransition = {
                if (isLaunchingFromAudioVinyl) {
                    // Chuyển mượt từ đĩa than đang phát vào giao diện đọc & thanh nghe:
                    // tránh thu phóng gắt 0.16f toàn màn hình (gây khựng khung hình khi đang phát giọng đọc).
                    val smoothVinylEasing = CubicBezierEasing(0.22f, 1.0f, 0.36f, 1.0f)
                    slideInVertically(
                        initialOffsetY = { fullHeight -> (fullHeight * 0.07f).toInt() },
                        animationSpec = tween(durationMillis = 280, easing = smoothVinylEasing)
                    ) + scaleIn(
                        initialScale = 0.92f,
                        transformOrigin = TransformOrigin(0.88f, 0.94f),
                        animationSpec = tween(durationMillis = 280, easing = smoothVinylEasing)
                    ) + fadeIn(
                        animationSpec = tween(durationMillis = 190, easing = LinearOutSlowInEasing)
                    )
                } else {
                    scaleIn(
                        initialScale = 0.16f,
                        transformOrigin = bookLaunchOrigin,
                        animationSpec = spring(dampingRatio = 0.82f, stiffness = 340f)
                    ) + fadeIn(
                        animationSpec = tween(durationMillis = 190, easing = FastOutSlowInEasing)
                    )
                }
            },
            popExitTransition = {
                if (isLaunchingFromAudioVinyl) {
                    val smoothExitEasing = CubicBezierEasing(0.4f, 0.0f, 0.2f, 1.0f)
                    slideOutVertically(
                        targetOffsetY = { fullHeight -> (fullHeight * 0.07f).toInt() },
                        animationSpec = tween(durationMillis = 230, easing = smoothExitEasing)
                    ) + scaleOut(
                        targetScale = 0.92f,
                        transformOrigin = TransformOrigin(0.88f, 0.94f),
                        animationSpec = tween(durationMillis = 230, easing = smoothExitEasing)
                    ) + fadeOut(
                        animationSpec = tween(durationMillis = 170, easing = FastOutLinearInEasing)
                    )
                } else {
                    scaleOut(
                        targetScale = 0.16f,
                        transformOrigin = bookLaunchOrigin,
                        animationSpec = spring(dampingRatio = 0.86f, stiffness = 380f)
                    ) + fadeOut(
                        animationSpec = tween(durationMillis = 180, easing = FastOutSlowInEasing)
                    )
                }
            }
        ) {
            BookReaderScreen(
                readerState = bookReaderState,
                readerPrefs = bookReaderPrefs,
                customFonts = customFonts,
                audioPlaybackState = audioPlaybackState,
                openAudioInterfaceOnLaunch = openReaderDirectlyToAudio,
                onConsumeOpenAudioInterface = { openReaderDirectlyToAudio = false },
                onBackClick = { chapIdx, paraIdx, charOffset, verticalScrollPx ->
                    libraryViewModel.saveReadingProgress(chapIdx, paraIdx, charOffset, verticalScrollPx)
                    cloudSyncViewModel.onReaderExitedBook(
                        onLibraryChanged = { libraryViewModel.refreshLibrary() }
                    )
                    navController.popBackStack()
                },
                onSelectChapter = { chapIdx, startPara, continueAudio ->
                    libraryViewModel.selectChapter(chapIdx, startPara, continueAudio)
                    cloudSyncViewModel.onReadingPositionChanged(
                        onLibraryChanged = { libraryViewModel.refreshLibrary() }
                    )
                },
                onConsumeAutoContinueAudio = { libraryViewModel.consumeAutoContinueAudioFlag() },
                onSaveProgress = { chapIdx, paraIdx, charOffset, verticalScrollPx ->
                    libraryViewModel.saveReadingProgress(chapIdx, paraIdx, charOffset, verticalScrollPx)
                    cloudSyncViewModel.onReadingPositionChanged(
                        onLibraryChanged = { libraryViewModel.refreshLibrary() }
                    )
                },
                onSelectFont = { fontId -> libraryViewModel.selectReaderFont(fontId) },
                onSelectFontWeight = { weight -> libraryViewModel.selectReaderFontWeight(weight) },
                onSetFontSize = { size -> libraryViewModel.setReaderFontSize(size) },
                onAdjustFontSize = { delta -> libraryViewModel.adjustReaderFontSize(delta) },
                onSelectPaperTheme = { theme -> libraryViewModel.selectReaderPaperTheme(theme) },
                onImportCustomPaperBgUri = { uri -> libraryViewModel.importCustomReaderBackground(uri, context) },
                onClearCustomPaperBg = { libraryViewModel.clearCustomReaderBackground() },
                onSetCustomPaperBgOverlayAlpha = { alpha -> libraryViewModel.setCustomPaperBgOverlayAlpha(alpha) },
                onSetCustomPaperBgOverlayDark = { isDarkOverlay -> libraryViewModel.setCustomPaperBgOverlayDark(isDarkOverlay) },
                onSelectScrollDirection = { dir -> libraryViewModel.selectScrollDirection(dir) },
                onSelectHorizontalPageEffect = { effect -> libraryViewModel.selectHorizontalPageEffect(effect) },
                onSetPageTurnSpeed = { speed -> libraryViewModel.setPageTurnSpeed(speed) },
                onResetPageTurnSpeed = { libraryViewModel.resetPageTurnSpeed() },
                onAdjustPageMargin = { delta -> libraryViewModel.adjustPageMargin(delta) },
                onSetTopMargin = { value -> libraryViewModel.setTopMarginDp(value) },
                onAdjustTopMargin = { delta -> libraryViewModel.adjustTopMarginDp(delta) },
                onSetBottomMargin = { value -> libraryViewModel.setBottomMarginDp(value) },
                onAdjustBottomMargin = { delta -> libraryViewModel.adjustBottomMarginDp(delta) },
                onAdjustLineHeight = { delta -> libraryViewModel.adjustLineHeightMultiplier(delta) },
                onSetParagraphSpacing = { value -> libraryViewModel.setParagraphSpacingDp(value) },
                onAdjustParagraphSpacing = { delta -> libraryViewModel.adjustParagraphSpacingDp(delta) },
                onAdjustLetterSpacing = { delta -> libraryViewModel.adjustLetterSpacing(delta) },
                // ==================== PHẦN 5: GIỌNG ĐỌC OFFLINE VIENEU-TTS (Engine ONNX, bảng âm vị G2P, trình phát & highlight) ====================
                onSelectSpeechRate = { rate -> libraryViewModel.selectSpeechRate(rate) },
                onCycleVoiceProfile = { libraryViewModel.cycleVoiceProfile() },
                onSelectNarratorVoice = { profile -> libraryViewModel.selectNarratorVoice(profile) },
                onSelectSystemVoice = { voiceName -> libraryViewModel.selectSystemDeviceVoice(voiceName) },
                onToggleAdvancedCustom = { enabled -> libraryViewModel.setAdvancedVoiceCustomEnabled(enabled) },
                onAdvancedPitchChanged = { pitch -> libraryViewModel.setAdvancedCustomPitch(pitch) },
                onAdvancedRateChanged = { rate -> libraryViewModel.setAdvancedCustomSpeechRate(rate) },
                onSentencePauseChanged = { pauseMs -> libraryViewModel.setSentencePauseMs(pauseMs) },
                onResetAdvancedDefaults = { libraryViewModel.resetAdvancedVoiceSettings() },
                onToggleCharacterVoicesEnabled = { enabled -> libraryViewModel.setCharacterVoicesEnabled(enabled) },
                onScanCharacters = { libraryViewModel.scanCharactersForCurrentBook() },
                onToggleCharacterPickerExpanded = { libraryViewModel.toggleCharacterVoicePicker() },
                onConfirmCharacterAssignments = { map ->
                    libraryViewModel.confirmCharacterVoiceAssignments(map)
                },
                onUpdateVoiceCastingConfig = { config, closePicker ->
                    libraryViewModel.updateVoiceCastingConfig(config, closePicker)
                },
                onHideCharacterPicker = { libraryViewModel.hideCharacterVoicePicker() },
                onSelectAmbientSound = { track -> libraryViewModel.selectAmbientSound(track) },
                onChangeAmbientVolume = { vol -> libraryViewModel.setAmbientVolume(vol) },
                onToggleAmbientEnabled = { enabled -> libraryViewModel.setAutoPlayAmbientWithAudio(enabled) },
                customAmbientTracks = customAmbientTracks,
                onImportCustomAmbientClick = {
                    requireStoragePermissionForImport("nhập âm thanh nền") {
                        ambientImportLauncher.launch(arrayOf("audio/*"))
                    }
                },
                onSelectCustomAmbient = { id -> libraryViewModel.selectCustomAmbientTrack(id) },
                onDeleteCustomAmbient = { id -> libraryViewModel.deleteCustomAmbientTrack(id) },
                vieNeuModelState = vieNeuModelState,
                vieNeuVoices = vieNeuVoices,
                vieNeuCloneState = vieNeuCloneState,
                onSelectTtsEngine = { engine -> libraryViewModel.selectTtsEngineType(engine) },
                onSelectVieNeuVoice = { name -> libraryViewModel.selectVieNeuVoice(name) },
                onDeleteCustomVieNeuVoice = { name -> libraryViewModel.deleteCustomVieNeuVoice(name) },
                onSelectVieNeuSteps = { steps -> libraryViewModel.selectVieNeuSteps(steps) },
                onSelectVieNeuCfg = { cfg -> libraryViewModel.selectVieNeuCfg(cfg) },
                onToggleVieNeuClarityBoost = { enabled -> libraryViewModel.setVieNeuClarityBoost(enabled) },
                onDownloadVieNeuModels = { libraryViewModel.downloadVieNeuModels() },
                onCancelVieNeuDownload = { libraryViewModel.cancelVieNeuDownload() },
                onDeleteVieNeuModels = { libraryViewModel.deleteVieNeuModels() },
                onImportVieNeuCloneAudio = { uri -> libraryViewModel.onImportVieNeuCloneAudio(uri) },
                onUpdateVieNeuCloneVoiceName = { name -> libraryViewModel.onUpdateVieNeuCloneVoiceName(name) },
                onCreateClonedVieNeuVoice = { libraryViewModel.createClonedVieNeuVoice() },
                onSaveClonedVieNeuVoice = { libraryViewModel.saveClonedVieNeuVoice() },
                // ==================== PHẦN 6: DỊCH THUẬT TẠI CHỖ (ML Kit dịch đè, dịch song ngữ & bộ nhớ đệm) ====================
                onSelectTranslationMode = { mode -> libraryViewModel.selectTranslationMode(mode) },
                onRequestTranslateRange = { pStart, pEnd, preEnd ->
                    libraryViewModel.requestTranslationForRange(pStart, pEnd, preEnd)
                },
                onRetryTranslation = { libraryViewModel.retryTranslation() },
                onToggleBookmark = { chapIdx, chapTitle, paraIdx, excerpt ->
                    libraryViewModel.toggleBookmarkAt(chapIdx, chapTitle, paraIdx, excerpt)
                },
                onDeleteBookmark = { id -> libraryViewModel.deleteBookmark(id) },
                onAddNote = { chapIdx, chapTitle, paraIdx, excerpt, noteText ->
                    libraryViewModel.addNoteAt(chapIdx, chapTitle, paraIdx, excerpt, noteText)
                },
                onDeleteNote = { id -> libraryViewModel.deleteNote(id) }
            )
        }

        // ==================== PHẦN 3: BỘ LỌC LÀM SẠCH 1 LỚP (CleanBook, ghép âm tiết tiếng Việt, thư viện thay thế & ghi nhớ lỗi) ====================
        composable(ROUTE_PROCESSING) {
            ProcessingScreen(
                snapshot = snapshot,
                onCancelClick = {
                    viewModel.cancelProcessing()
                },
                onRetryClick = {
                    viewModel.retryProcessing()
                },
                onBackHomeClick = {
                    viewModel.resetProcessingSession()
                    navController.popBackStack(ROUTE_HOME, inclusive = false)
                }
            )
        }

        composable(ROUTE_REVIEW) {
            ReviewScreen(
                snapshot = snapshot,
                saveUiState = saveUiState,
                customSaveFolderLabel = customSaveFolderLabel,
                onToggleRegenerateToc = { enabled -> viewModel.setRegenerateToc(enabled) },
                onToggleDiff = { diffId -> viewModel.toggleDiffAccepted(diffId) },
                onSetAllDiffs = { accepted -> viewModel.setAllDiffsAccepted(accepted) },
                onToggleGroupedSpelling = { fixId -> viewModel.toggleGroupedSpellingFix(fixId) },
                onSetAllGroupedSpelling = { selected -> viewModel.setAllGroupedSpellingFixes(selected) },
                onMemorizeSelectedSpelling = { viewModel.memorizeSelectedSpellingFixes() },
                onToggleSuspiciousSuggestion = { entryId -> viewModel.toggleSuspiciousSuggestion(entryId) },
                onSetGroupSuspiciousSuggestions = { ids, accept ->
                    viewModel.setGroupSuspiciousSuggestions(ids, accept)
                },
                onSetAllSuspiciousSuggestions = { accept -> viewModel.setAllSuspiciousSuggestions(accept) },
                onApplyCheckedSuspiciousSuggestions = { viewModel.applyCheckedSuspiciousSuggestions() },
                onEditSuspiciousSentence = { entry, edited ->
                    viewModel.editSuspiciousSentence(entry, edited)
                },
                onAddQuickReplaceFromSuspicious = { entry, find, repl, applyNow ->
                    viewModel.addQuickReplaceFromSuspicious(entry, find, repl, applyNow)
                },
                onEditMetadataClick = { showReviewMetadataDialog = true },
                onPickSaveFolderClick = { saveFolderPickerLauncher.launch(null) },
                onSaveWithMode = { mode -> viewModel.saveProcessedBook(mode) },
                onContinueEdit = { mode ->
                    viewModel.openManualEditor(mode)
                    navController.navigate(ROUTE_MANUAL_EDITOR) {
                        launchSingleTop = true
                    }
                },
                onOpenSavedFile = { absPath, uriStr -> openEpubExternally(absPath, uriStr) },
                onFinishToHome = {
                    viewModel.resetProcessingSession()
                    navController.popBackStack(ROUTE_HOME, inclusive = false)
                },
                onDismissSaveError = { viewModel.dismissSaveState() }
            )
        }

        composable(ROUTE_MANUAL_EDITOR) {
            ManualEditorScreen(
                editorState = manualEditorState,
                snapshot = snapshot,
                saveUiState = saveUiState,
                customSaveFolderLabel = customSaveFolderLabel,
                autoSaveDraft = autoSaveDraft,
                customReplaceRules = customReplaceRules,
                onSelectChapter = { chapIdx, paraIdx ->
                    viewModel.selectManualChapter(chapIdx, paraIdx)
                },
                onActiveParagraphChanged = { paraIdx ->
                    viewModel.setActiveParagraphIndex(paraIdx)
                },
                onToggleEditMode = { viewModel.toggleManualEditMode() },
                onToggleCompareMode = { viewModel.toggleManualCompareMode() },
                onAdjustFontSize = { delta -> viewModel.adjustManualFontSize(delta) },
                onSelectReadingMode = { mode -> viewModel.setManualReadingMode(mode) },
                onUpdateParagraph = { chapIdx, paraIdx, text ->
                    viewModel.updateManualParagraph(chapIdx, paraIdx, text)
                },
                onUndoEdit = { viewModel.undoManualEdit() },
                onSetSkipUndoConfirm = { skip -> viewModel.setSkipUndoConfirm(skip) },
                onAddManualToc = { chapIdx, paraIdx, title ->
                    viewModel.addManualTocBookmark(chapIdx, paraIdx, title)
                },
                onAddNewChapter = { title -> viewModel.addNewChapterInManualEditor(title) },
                onRenameTocItem = { id, newTitle -> viewModel.renameTocItem(id, newTitle) },
                onDeleteTocItem = { id -> viewModel.deleteTocItem(id) },
                onSplitChapterAtActiveParagraph = { viewModel.splitCurrentChapterAtActiveParagraph() },
                onMergeChapterWithNext = { sourceIdx -> viewModel.mergeChapterWithNext(sourceIdx) },
                onSearchQueryChange = { q -> viewModel.updateManualSearchQuery(q) },
                onReplaceQueryChange = { r -> viewModel.updateManualReplaceQuery(r) },
                onNavigateSearchMatch = { step -> viewModel.navigateSearchMatch(step) },
                onReplaceCurrentMatch = { viewModel.replaceCurrentSearchMatch() },
                onReplaceAllMatches = { viewModel.replaceAllSearchMatches() },
                onSaveDraftClick = { viewModel.saveCurrentManualDraft(showFeedback = true) },
                onAutoSaveDraft = { viewModel.saveCurrentManualDraft(showFeedback = false) },
                onAddCustomReplaceRule = { find, repl -> viewModel.addCustomReplaceRule(find, repl) },
                onDeleteCustomReplaceRule = { id -> viewModel.deleteCustomReplaceRule(id) },
                onApplyAllCustomReplaceRules = { viewModel.applyAllCustomReplaceRulesToBook() },
                onBulkReplaceAndSaveRule = { find, repl -> viewModel.bulkReplaceAndSaveToLibrary(find, repl) },
                onClearFeedback = { viewModel.clearManualFeedbackMessage() },
                onPickSaveFolderClick = { saveFolderPickerLauncher.launch(null) },
                onSaveWithMode = { mode -> viewModel.saveFromManualEditor(mode) },
                onOpenSavedFile = { absPath, uriStr -> openEpubExternally(absPath, uriStr) },
                onBackToReview = { navController.popBackStack() },
                onSaveDraftAndExitToHome = {
                    viewModel.saveCurrentManualDraft(showFeedback = false) {
                        viewModel.resetProcessingSession()
                        navController.popBackStack(ROUTE_HOME, inclusive = false)
                    }
                },
                onFinishToHome = {
                    viewModel.resetProcessingSession()
                    navController.popBackStack(ROUTE_HOME, inclusive = false)
                },
                onDismissSaveError = { viewModel.dismissSaveState() },
                spacingRepairState = spacingRepairState,
                onOpenSpacingRepair = { viewModel.openSpacingRepairDialog(initialTab = 0) },
                onSelectSpacingScope = { scope -> viewModel.setSpacingRepairScope(scope) },
                onRunSpacingRepairScan = { scope -> viewModel.runSpacingRepairScan(scope) },
                onToggleSpacingChangeAccepted = { id -> viewModel.toggleSpacingChangeAccepted(id) },
                onSetAllSpacingChangesAccepted = { acc -> viewModel.setAllSpacingChangesAccepted(acc) },
                onApplyAcceptedSpacingChanges = { viewModel.applyAcceptedSpacingChanges() },
                onRunSpacingSelfTests = { viewModel.runSpacingSelfTests() },
                onDismissSpacingRepair = { viewModel.dismissSpacingRepairDialog() }
            )
        }

        // ==================== PHẦN 7: TRÌNH DUYỆT WEB QUÉT TRUYỆN & ĐỒNG BỘ (WebView, chạy ngầm, WebDAV, Google Drive, Dropbox) ====================
        composable(ROUTE_WDE_BROWSER) {
            WdeBrowserScreen(
                wdeState = wdeState,
                libraryBooks = libraryBooks,
                readerPrefs = wdeWebReaderPrefs,
                customFonts = customFonts,
                onSelectFont = { fontId -> libraryViewModel.selectWdeWebFont(fontId) },
                onSelectFontWeight = { weight -> libraryViewModel.selectWdeWebFontWeight(weight) },
                onSetFontSize = { size -> libraryViewModel.setWdeWebFontSize(size) },
                onAdjustFontSize = { delta -> libraryViewModel.adjustWdeWebFontSize(delta) },
                onSetJustifyText = { enabled -> libraryViewModel.setWdeWebJustifyText(enabled) },
                onSelectScrollDirection = { dir -> libraryViewModel.selectWdeWebScrollDirection(dir) },
                onSelectHorizontalPageEffect = { effect -> libraryViewModel.selectWdeWebHorizontalPageEffect(effect) },
                onSetPageTurnSpeed = { speed -> libraryViewModel.setWdeWebPageTurnSpeed(speed) },
                onResetPageTurnSpeed = { libraryViewModel.resetWdeWebPageTurnSpeed() },
                onAdjustPageMargin = { delta -> libraryViewModel.adjustWdeWebPageMargin(delta) },
                onAdjustTopMargin = { delta -> libraryViewModel.adjustWdeWebTopMarginDp(delta) },
                onAdjustBottomMargin = { delta -> libraryViewModel.adjustWdeWebBottomMarginDp(delta) },
                onAdjustLineHeight = { delta -> libraryViewModel.adjustWdeWebLineHeightMultiplier(delta) },
                onAdjustParagraphSpacing = { delta -> libraryViewModel.adjustWdeWebParagraphSpacingDp(delta) },
                onAdjustLetterSpacing = { delta -> libraryViewModel.adjustWdeWebLetterSpacing(delta) },
                onSelectPaperTheme = { theme -> libraryViewModel.selectWdeWebPaperTheme(theme) },
                onImportCustomPaperBg = { uri -> libraryViewModel.importWdeCustomReaderBackground(uri, context) },
                onClearCustomPaperBg = { libraryViewModel.clearWdeCustomReaderBackground() },
                onSetCustomPaperBgOverlayAlpha = { alpha -> libraryViewModel.setWdeCustomPaperBgOverlayAlpha(alpha) },
                onSetCustomPaperBgOverlayDark = { dark -> libraryViewModel.setWdeCustomPaperBgOverlayDark(dark) },
                onCloseBrowser = {
                    navController.popBackStack()
                },
                onMinimizeToBackground = {
                    navController.popBackStack()
                },
                onOpenCompletedBook = { bookId ->
                    libraryViewModel.openBookById(bookId) {
                        navController.navigate(ROUTE_BOOK_READER) {
                            launchSingleTop = true
                        }
                    }
                },
                onLibraryRefresh = { libraryViewModel.refreshLibrary() }
            )
        }

        composable(ROUTE_CLOUD_SYNC) {
            SyncSettingsScreen(
                uiState = cloudSyncState,
                onBack = { navController.popBackStack() },
                onSignInGoogleDrive = {
                    pendingGoogleDriveAction = null
                    googleDriveSignInLauncher.launch(cloudSyncViewModel.buildGoogleSignInIntent())
                },
                onTestGoogleDrive = { cloudSyncViewModel.testGoogleDriveConnection() },
                onDisconnectGoogleDrive = {
                    pendingGoogleDriveAction = null
                    cloudSyncViewModel.disconnectGoogleDrive()
                },
                onSignInDropbox = { cloudSyncViewModel.startDropboxSignIn(context) },
                onTestDropbox = { cloudSyncViewModel.testDropboxConnection() },
                onDisconnectDropbox = { cloudSyncViewModel.disconnectDropbox() },
                onUpdateWebDavDraft = { url, user, pass ->
                    cloudSyncViewModel.updateWebDavDraft(url, user, pass)
                },
                onTestWebDavConnection = { persist ->
                    cloudSyncViewModel.testWebDavConnection(persistOnSuccess = persist)
                },
                onDisconnectWebDav = { cloudSyncViewModel.disconnectWebDav() },
                onSelectActiveProvider = { type -> cloudSyncViewModel.selectActiveProvider(type) },
                onSyncNow = {
                    cloudSyncViewModel.syncNow(
                        onLibraryChanged = { libraryViewModel.refreshLibrary() }
                    )
                },
                onSyncProgressOnly = {
                    cloudSyncViewModel.syncProgressOnly(
                        onLibraryChanged = { libraryViewModel.refreshLibrary() }
                    )
                },
                onRefreshRemoteFiles = { cloudSyncViewModel.refreshRemoteFiles() },
                onExportBackupToDevice = { includeStudioData ->
                    pendingBackupIncludeStudioData = includeStudioData
                    backupExportLauncher.launch(cloudSyncViewModel.defaultBackupFileName())
                },
                onExportBackupToCloud = { includeStudioData ->
                    cloudSyncViewModel.exportBackupToActiveCloud(includeStudioData = includeStudioData)
                },
                onImportBackupFromDevice = {
                    requireStoragePermissionForImport("nhập tệp sao lưu dữ liệu") {
                        backupImportLauncher.launch(arrayOf("application/zip", "application/x-zip-compressed", "application/octet-stream"))
                    }
                },
                onSyncGoogleDriveBooksAndData = {
                    if (cloudSyncState.googleDriveConnected) {
                        cloudSyncViewModel.prepareGoogleDriveBooksAndDataSync()
                    } else {
                        pendingGoogleDriveAction = PendingGoogleDriveAction.SYNC_BOOKS_AND_DATA
                        googleDriveSignInLauncher.launch(cloudSyncViewModel.buildGoogleSignInIntent())
                    }
                },
                onConfirmGoogleDriveSyncPlan = { selectedIds ->
                    cloudSyncViewModel.startSelectedGoogleDriveBooksAndDataSync(
                        selectedIds = selectedIds,
                        onLibraryChanged = { libraryViewModel.refreshLibrary() }
                    )
                },
                onDismissGoogleDriveSyncPlan = {
                    cloudSyncViewModel.dismissGoogleDriveSyncPlan()
                },
                onCancelGoogleDriveBooksSync = {
                    cloudSyncViewModel.cancelGoogleDriveBooksAndDataSync()
                },
                onDismissGoogleDriveJsonReport = {
                    cloudSyncViewModel.dismissGoogleDriveJsonReport()
                },
                onBackupJsonToGoogleDrive = {
                    if (cloudSyncState.googleDriveConnected) {
                        cloudSyncViewModel.backupAppDataJsonToGoogleDrive()
                    } else {
                        pendingGoogleDriveAction = PendingGoogleDriveAction.SAVE_JSON_TO_DRIVE
                        googleDriveSignInLauncher.launch(cloudSyncViewModel.buildGoogleSignInIntent())
                    }
                },
                onRestoreJsonFromGoogleDrive = {
                    if (cloudSyncState.googleDriveConnected) {
                        cloudSyncViewModel.restoreLatestAppDataJsonFromGoogleDrive(
                            onDataRestored = {
                                libraryViewModel.refreshLibrary()
                                libraryViewModel.refreshVieNeuAssetsAndStatus()
                            }
                        )
                    } else {
                        pendingGoogleDriveAction = PendingGoogleDriveAction.LOAD_JSON_FROM_DRIVE
                        googleDriveSignInLauncher.launch(cloudSyncViewModel.buildGoogleSignInIntent())
                    }
                },
                onSyncBookTifloPositions = {
                    cloudSyncViewModel.syncReadingPositionsManual(
                        onLibraryChanged = { libraryViewModel.refreshLibrary() }
                    )
                },
                onToggleAutoSyncPosition = { enabled ->
                    cloudSyncViewModel.setAutoSyncReadingPosition(enabled)
                },
                onResolvePositionConflicts = { choices ->
                    cloudSyncViewModel.resolveReadingPositionConflicts(
                        choices = choices,
                        onLibraryChanged = { libraryViewModel.refreshLibrary() }
                    )
                },
                onDismissPositionConflicts = {
                    cloudSyncViewModel.dismissReadingPositionConflicts()
                },
                onRefreshLocalCollections = {
                    cloudSyncViewModel.refreshLocalCollections()
                },
                onUploadCollections = { selectedIds ->
                    cloudSyncViewModel.uploadCollectionsToDrive(selectedIds)
                },
                onLoadRemoteCollections = {
                    cloudSyncViewModel.loadRemoteCollectionsFromDrive()
                },
                onDownloadCollections = { selectedCollections ->
                    cloudSyncViewModel.downloadCollectionsFromDrive(
                        selectedCollections = selectedCollections,
                        onLibraryChanged = { libraryViewModel.refreshLibrary() }
                    )
                },
                onCancelCollectionTransfer = {
                    cloudSyncViewModel.cancelActiveCollectionTransfer()
                }
            )
        }
        }

        // ==================== PHẦN 7: THANH TRẠNG THÁI CHẠY ẨN & LƯU SÁCH TOÀN CỤC ====================

        // Persistent floating WDE banner when running in background, paused on obstacle, ready to save, or newly completed
        // (Ẩn hoàn toàn trong giao diện đọc sách ROUTE_BOOK_READER theo yêu cầu người dùng)
        val showWdeFloatingBanner = currentRoute != ROUTE_WDE_BROWSER &&
            currentRoute != ROUTE_BOOK_READER && (
            (wdeState.phase == WdeScrapePhase.RUNNING && wdeState.isRunningInBackground) ||
                wdeState.phase == WdeScrapePhase.BUILDING_EPUB ||
                wdeState.phase == WdeScrapePhase.PAUSED_OBSTACLE ||
                (wdeState.phase == WdeScrapePhase.READY_TO_SAVE && wdeState.scrapedChapterCount > 0) ||
                (wdeState.phase == WdeScrapePhase.COMPLETED && !wdeState.completedBookId.isNullOrBlank())
            )
        val hasExternalAudiobookActive = !externalAudiobookState.activeId.isNullOrBlank()
        val hasAudioVinylVisible = (audioPlaybackState.hasActiveSession || hasExternalAudiobookActive) &&
            currentRoute != ROUTE_BOOK_READER &&
            currentRoute != ROUTE_WDE_BROWSER
        AnimatedVisibility(
            visible = showWdeFloatingBanner,
            enter = slideInVertically { it } + fadeIn(),
            exit = slideOutVertically { it } + fadeOut(),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .widthIn(max = 560.dp)
                .padding(
                    start = 16.dp,
                    end = 16.dp,
                    bottom = if (currentRoute == ROUTE_HOME || hasAudioVinylVisible) 82.dp else 12.dp
                )
        ) {
            FloatingWdeStatusBanner(
                wdeState = wdeState,
                onOpenBrowser = {
                    navController.navigate(ROUTE_WDE_BROWSER) {
                        launchSingleTop = true
                    }
                },
                onOpenSaveDialog = {
                    showGlobalWdeSaveDialog = true
                },
                onStopAndFinish = {
                    if (wdeState.isAppendSession) {
                        WdeScraperEngine.stopAndBuildEpub(context)
                    } else if (wdeState.scrapedChapterCount > 0) {
                        WdeScraperEngine.openSaveDialogForCollectedChapters(context)
                        showGlobalWdeSaveDialog = true
                    } else {
                        WdeScraperEngine.cancelAndExitScraping(context)
                    }
                },
                onCancelAndExit = {
                    showGlobalWdeSaveDialog = false
                    WdeScraperEngine.cancelAndExitScraping(context)
                },
                onOpenCompletedBook = { bookId ->
                    WdeScraperEngine.dismissBannerOrCompleted()
                    libraryViewModel.openBookById(bookId) {
                        navController.navigate(ROUTE_BOOK_READER) {
                            launchSingleTop = true
                        }
                    }
                },
                onDismiss = {
                    if (wdeState.phase == WdeScrapePhase.READY_TO_SAVE) {
                        showGlobalWdeSaveDialog = false
                        WdeScraperEngine.dismissReadyToSaveDialog()
                    } else {
                        WdeScraperEngine.dismissBannerOrCompleted()
                    }
                }
            )
        }

        // Thanh nổi "Đang nghe ẩn Web" khi người dùng bấm nút Nghe ẩn nhảy ra giao diện chính của ứng dụng
        val showWdeLiveBackgroundBanner = currentRoute != ROUTE_WDE_BROWSER &&
            currentRoute != ROUTE_BOOK_READER &&
            wdeLiveReaderState.isSpeaking
        AnimatedVisibility(
            visible = showWdeLiveBackgroundBanner,
            enter = slideInVertically { it } + fadeIn(),
            exit = slideOutVertically { it } + fadeOut(),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .widthIn(max = 560.dp)
                .padding(
                    start = 16.dp,
                    end = 16.dp,
                    bottom = when {
                        showWdeFloatingBanner && (currentRoute == ROUTE_HOME || hasAudioVinylVisible) -> 152.dp
                        showWdeFloatingBanner -> 82.dp
                        currentRoute == ROUTE_HOME || hasAudioVinylVisible -> 82.dp
                        else -> 12.dp
                    }
                )
        ) {
            val chapLabel = wdeLiveReaderState.currentChapterTitle.ifBlank {
                "Trang ${wdeLiveReaderState.currentReadingPageNumber.coerceAtLeast(1)}"
            }
            val progressSuffix = if (wdeLiveReaderState.totalSentencesInChapter > 0 && wdeLiveReaderState.currentSentenceIndex >= 0) {
                " • ${(wdeLiveReaderState.currentSentenceIndex + 1).coerceIn(1, wdeLiveReaderState.totalSentencesInChapter)}/${wdeLiveReaderState.totalSentencesInChapter}"
            } else {
                ""
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(20.dp))
                    .background(Color(0xF2151922))
                    .border(1.3.dp, IosGreen.copy(alpha = 0.72f), RoundedCornerShape(20.dp))
                    .clickable {
                        navController.navigate(ROUTE_WDE_BROWSER) {
                            launchSingleTop = true
                        }
                    }
                    .padding(horizontal = 12.dp, vertical = 9.dp)
                    .testTag("global_wde_hidden_listening_banner"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(IosGreen.copy(alpha = 0.22f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Headphones,
                        contentDescription = "Đang nghe ẩn Web",
                        tint = Color(0xFF7CF5A4),
                        modifier = Modifier.size(18.dp)
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Nghe ẩn Web • $chapLabel$progressSuffix",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = wdeLiveReaderState.currentSubtitle.ifBlank {
                            "Chạm để quay lại trình duyệt Web"
                        },
                        fontSize = 10.5.sp,
                        color = Color(0xFFB7C4D6),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.14f))
                        .clickable { com.example.wde.WdeLiveReaderEngine.togglePlayPauseSpeaking(context) }
                        .testTag("global_wde_hidden_play_pause_button"),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (wdeLiveReaderState.isPaused) Icons.Rounded.PlayArrow else Icons.Rounded.Pause,
                        contentDescription = if (wdeLiveReaderState.isPaused) "Tiếp tục nghe ẩn" else "Tạm dừng nghe ẩn",
                        tint = Color.White,
                        modifier = Modifier.size(18.dp)
                    )
                }
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(IosRed.copy(alpha = 0.24f))
                        .clickable { com.example.wde.WdeLiveReaderEngine.stopSpeaking() }
                        .testTag("global_wde_hidden_stop_button"),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Dừng nghe ẩn Web",
                        tint = Color(0xFFFF8E8E),
                        modifier = Modifier.size(17.dp)
                    )
                }
            }
        }

        // Global Save Book Dialog when a background new-book scrape finishes outside WdeBrowserScreen & BookReaderScreen
        if (showGlobalWdeSaveDialog &&
            currentRoute != ROUTE_WDE_BROWSER &&
            currentRoute != ROUTE_BOOK_READER &&
            wdeState.phase == WdeScrapePhase.READY_TO_SAVE &&
            wdeState.scrapedChapterCount > 0
        ) {
            val detected = wdeState.detectedStory
            WdeSaveBookDialog(
                initialTitle = wdeState.bookTitle.ifBlank { detected?.bookTitle.orEmpty() },
                initialAuthor = wdeState.bookAuthor.ifBlank { detected?.author.orEmpty() },
                initialGenre = wdeState.bookGenre.ifBlank { detected?.genre.orEmpty() },
                initialCoverUrl = wdeState.bookCoverUrl.ifBlank { detected?.coverUrl.orEmpty() },
                chapterCount = wdeState.scrapedChapterCount,
                autoTocPreview = wdeState.autoTocPreview,
                onDismiss = {
                    showGlobalWdeSaveDialog = false
                    WdeScraperEngine.dismissReadyToSaveDialog()
                },
                onConfirmSave = { title, author, genre, coverChoice, webCoverBytes, customCoverUri ->
                    showGlobalWdeSaveDialog = false
                    WdeScraperEngine.saveCollectedBookToLibrary(
                        context = context,
                        title = title,
                        author = author,
                        genre = genre,
                        coverChoice = coverChoice,
                        webCoverBytes = webCoverBytes,
                        customCoverUri = customCoverUri
                    )
                }
            )
        }

        // ==================== PHẦN 1 & PHẦN 5: THANH DOCK CHÍNH & ICON ĐĨA THAN NGHE SÁCH NỀN ====================
        var showExternalAudiobookVinylSheet by remember { mutableStateOf(false) }
        LaunchedEffect(hasExternalAudiobookActive) {
            if (!hasExternalAudiobookActive) {
                showExternalAudiobookVinylSheet = false
            }
        }
        val activeAudioBookCoverPath = remember(
            libraryBooks,
            libraryAudiobooks,
            audioPlaybackState.bookId,
            bookReaderState.book,
            externalAudiobookState.activeId,
            externalAudiobookState.coverPath,
            hasExternalAudiobookActive
        ) {
            if (hasExternalAudiobookActive) {
                externalAudiobookState.coverPath
                    ?: libraryAudiobooks.firstOrNull { it.id == externalAudiobookState.activeId }?.coverPath
            } else {
                val activeId = audioPlaybackState.bookId
                if (activeId.isNullOrBlank()) {
                    null
                } else {
                    libraryBooks.firstOrNull { it.id == activeId }?.coverPath
                        ?: bookReaderState.book?.takeIf { it.id == activeId }?.coverPath
                }
            }
        }
        val vinylIsPlaying = if (hasExternalAudiobookActive) {
            externalAudiobookState.isPlaying
        } else {
            audioPlaybackState.isPlaying
        }
        val vinylTitle = if (hasExternalAudiobookActive) {
            externalAudiobookState.title.ifBlank { "Sách nói" }
        } else {
            audioPlaybackState.bookTitle.ifBlank { "Đang nghe sách" }
        }
        val showBottomDock = currentRoute == ROUTE_HOME

        AnimatedVisibility(
            visible = showBottomDock || hasAudioVinylVisible,
            enter = fadeIn(tween(durationMillis = 200, easing = LinearOutSlowInEasing)) +
                slideInVertically(
                    initialOffsetY = { it / 3 },
                    animationSpec = tween(durationMillis = 220, easing = CubicBezierEasing(0.22f, 1.0f, 0.36f, 1.0f))
                ),
            exit = fadeOut(tween(durationMillis = 140, easing = FastOutLinearInEasing)) +
                scaleOut(
                    targetScale = 0.94f,
                    animationSpec = tween(durationMillis = 150, easing = FastOutSlowInEasing)
                ),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .widthIn(max = 532.dp)
                .fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(
                        horizontal = if (showBottomDock && hasAudioVinylVisible) 12.dp else 16.dp,
                        vertical = 10.dp
                    ),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.End
            ) {
                if (showBottomDock) {
                    FloatingBottomNavBar(
                        selectedTab = activeMainTab,
                        onSelectTab = { selected -> activeMainTab = selected },
                        includeOuterContainerPadding = false,
                        compactMode = hasAudioVinylVisible,
                        modifier = Modifier.weight(1f)
                    )
                } else {
                    Spacer(modifier = Modifier.weight(1f))
                }

                AnimatedVisibility(
                    visible = hasAudioVinylVisible,
                    enter = expandHorizontally(
                        expandFrom = Alignment.End,
                        animationSpec = spring(dampingRatio = 0.78f, stiffness = 420f)
                    ) + scaleIn(
                        initialScale = 0.72f,
                        animationSpec = spring(dampingRatio = 0.70f, stiffness = 440f)
                    ) + fadeIn(tween(180)),
                    exit = shrinkHorizontally(
                        shrinkTowards = Alignment.End,
                        animationSpec = tween(160)
                    ) + scaleOut(
                        targetScale = 0.78f,
                        animationSpec = tween(150)
                    ) + fadeOut(tween(130))
                ) {
                    FloatingVinylAudioDisc(
                        isPlaying = vinylIsPlaying,
                        title = vinylTitle,
                        coverPath = activeAudioBookCoverPath,
                        discSize = 60.dp,
                        onClick = {
                            if (hasExternalAudiobookActive) {
                                showExternalAudiobookVinylSheet = true
                            } else {
                                bookLaunchOrigin = TransformOrigin(0.88f, 0.94f)
                                isLaunchingFromAudioVinyl = true
                                openReaderDirectlyToAudio = true
                                libraryViewModel.openCurrentlyPlayingBook {
                                    navController.navigate(ROUTE_BOOK_READER) {
                                        launchSingleTop = true
                                    }
                                }
                            }
                        },
                        modifier = Modifier.padding(start = if (showBottomDock) 8.dp else 0.dp)
                    )
                }
            }
        }

        if (showExternalAudiobookVinylSheet && hasExternalAudiobookActive) {
            ExternalAudiobookVinylControlSheet(
                playbackState = externalAudiobookState,
                onTogglePlayPause = { libraryViewModel.toggleActiveAudiobook() },
                onSeekBy = { deltaMs -> libraryViewModel.seekAudiobookBy(deltaMs) },
                onSetSpeed = { speed -> libraryViewModel.setAudiobookSpeed(speed) },
                onStopAndClose = { libraryViewModel.stopAudiobook() },
                onDismiss = { showExternalAudiobookVinylSheet = false }
            )
        }
    }

    // ==================== PHẦN 3: BỘ LỌC LÀM SẠCH 1 LỚP (CleanBook, ghép âm tiết tiếng Việt, thư viện thay thế & ghi nhớ lỗi) ====================

    // Ultra-Compact Floating Settings Dialog (Auto-Save + Error Memory + Embedded Custom Replace Table)
    SettingsDialog(
        visible = showSettingsDialog,
        autoSaveDraft = autoSaveDraft,
        customReplaceRules = customReplaceRules,
        errorMemoryAutoApply = errorMemoryAutoApply,
        errorMemoryRuleCount = errorMemoryRuleCount,
        onToggleAutoSaveDraft = { enabled -> viewModel.setAutoSaveDraft(enabled) },
        onAddCustomReplaceRule = { find, repl -> viewModel.addCustomReplaceRule(find, repl) },
        onDeleteCustomReplaceRule = { id -> viewModel.deleteCustomReplaceRule(id) },
        onToggleErrorMemoryAutoApply = { enabled -> viewModel.setErrorMemoryAutoApply(enabled) },
        onExportErrorMemoryClick = {
            exportErrorLibLauncher.launch(ErrorMemoryManager.DEFAULT_EXPORT_FILENAME)
        },
        onImportErrorMemoryClick = {
            requireStoragePermissionForImport("nhập thư viện ghi nhớ lỗi") {
                importErrorLibLauncher.launch(arrayOf("application/json", "text/plain", "*/*"))
            }
        },
        onOpenSpacingSelfTests = {
            viewModel.openSpacingRepairDialog(initialTab = 1)
        },
        onDismiss = { showSettingsDialog = false }
    )

    // Standalone Spacing Self-Test viewer when opened outside ManualEditorScreen (e.g., from Settings)
    if (currentRoute != ROUTE_MANUAL_EDITOR) {
        SpacingRepairDialog(
            state = spacingRepairState,
            canScanBook = manualEditorState.chapters.isNotEmpty(),
            initialTab = spacingRepairState.initialTab,
            onSelectScope = { scope -> viewModel.setSpacingRepairScope(scope) },
            onRunScan = { scope -> viewModel.runSpacingRepairScan(scope) },
            onToggleChangeAccepted = { id -> viewModel.toggleSpacingChangeAccepted(id) },
            onSetAllAccepted = { acc -> viewModel.setAllSpacingChangesAccepted(acc) },
            onApplyAccepted = { viewModel.applyAcceptedSpacingChanges() },
            onRunSelfTests = { viewModel.runSpacingSelfTests() },
            onDismiss = { viewModel.dismissSpacingRepairDialog() }
        )
    }

    // ==================== PHẦN 2: MÀN HÌNH ĐỌC SÁCH (Font chữ, nền vân giấy, chạm lật trang, hiệu ứng, phóng to ảnh) ====================

    // Cài đặt đọc sách chung (đồng bộ 1-1 với menu + trong màn hình đọc sách, áp dụng cho tất cả sách)
    if (showLibraryReaderSettingsSheet) {
        LibraryReaderGeneralSettingsSheet(
            readerPrefs = bookReaderPrefs,
            customFonts = customFonts,
            onSelectFont = { fontId -> libraryViewModel.selectReaderFont(fontId) },
            onSelectFontWeight = { weight -> libraryViewModel.selectReaderFontWeight(weight) },
            onImportFontClick = {
                requireStoragePermissionForImport("nhập phông chữ đọc sách") {
                    fontImportLauncher.launch(
                        arrayOf(
                            "font/ttf",
                            "font/otf",
                            "application/x-font-ttf",
                            "application/x-font-otf",
                            "application/octet-stream",
                            "*/*"
                        )
                    )
                }
            },
            onDeleteCustomFont = { fontId -> libraryViewModel.deleteCustomFont(fontId) },
            onSetFontSize = { size -> libraryViewModel.setReaderFontSize(size) },
            onAdjustFontSize = { delta -> libraryViewModel.adjustReaderFontSize(delta) },
            onSelectPaperTheme = { theme -> libraryViewModel.selectReaderPaperTheme(theme) },
            onImportCustomPaperBgClick = {
                customReaderBgPickerLauncher.launch(
                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                )
            },
            onClearCustomPaperBg = { libraryViewModel.clearCustomReaderBackground() },
            onSetCustomPaperBgOverlayAlpha = { alpha -> libraryViewModel.setCustomPaperBgOverlayAlpha(alpha) },
            onSetCustomPaperBgOverlayDark = { isDarkOverlay -> libraryViewModel.setCustomPaperBgOverlayDark(isDarkOverlay) },
            onAdjustPageMargin = { delta -> libraryViewModel.adjustPageMargin(delta) },
            onSetTopMargin = { value -> libraryViewModel.setTopMarginDp(value) },
            onAdjustTopMargin = { delta -> libraryViewModel.adjustTopMarginDp(delta) },
            onSetBottomMargin = { value -> libraryViewModel.setBottomMarginDp(value) },
            onAdjustBottomMargin = { delta -> libraryViewModel.adjustBottomMarginDp(delta) },
            onAdjustLineHeight = { delta -> libraryViewModel.adjustLineHeightMultiplier(delta) },
            onSetParagraphSpacing = { value -> libraryViewModel.setParagraphSpacingDp(value) },
            onAdjustParagraphSpacing = { delta -> libraryViewModel.adjustParagraphSpacingDp(delta) },
            onAdjustLetterSpacing = { delta -> libraryViewModel.adjustLetterSpacing(delta) },
            onSelectScrollDirection = { dir -> libraryViewModel.selectScrollDirection(dir) },
            onSelectHorizontalPageEffect = { effect -> libraryViewModel.selectHorizontalPageEffect(effect) },
            onSetPageTurnSpeed = { speed -> libraryViewModel.setPageTurnSpeed(speed) },
            onResetPageTurnSpeed = { libraryViewModel.resetPageTurnSpeed() },
            onDismiss = { showLibraryReaderSettingsSheet = false }
        )
    }

    // ==================== PHẦN 4: NHẬP & ĐÓNG GÓI SÁCH (Import EPUB, PDF, TXT, MOBI, AZW3, FB2, CBZ, CBR và lưu tệp) ====================

    // Floating iOS Metadata & Cover Editor Dialog immediately on file import
    val currentPending = pendingImport
    if (currentPending != null) {
        EpubMetadataEditorDialog(
            metadata = currentPending.metadata,
            fileDisplayName = currentPending.source.displayName,
            confirmButtonLabel = "Bắt đầu xử lý",
            onPickCoverClick = {
                coverPickerForReview = false
                coverPickerLauncher.launch(
                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                )
            },
            onConfirm = { edited ->
                val started = viewModel.confirmImportAndStartProcessing(edited)
                if (started) {
                    navController.navigate(ROUTE_PROCESSING) {
                        launchSingleTop = true
                    }
                }
            },
            onDismiss = { viewModel.dismissPendingImport() }
        )
    }

    // Optional Metadata & Cover Editor from Review screen before saving
    val reviewMeta = snapshot.metadata
    val reviewSource = snapshot.sourceFile
    if (showReviewMetadataDialog && reviewMeta != null && reviewSource != null) {
        EpubMetadataEditorDialog(
            metadata = reviewMeta,
            fileDisplayName = reviewSource.displayName,
            confirmButtonLabel = "Áp dụng thông tin",
            onPickCoverClick = {
                coverPickerForReview = true
                coverPickerLauncher.launch(
                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                )
            },
            onConfirm = { edited ->
                viewModel.updateReviewMetadata(edited)
                showReviewMetadataDialog = false
            },
            onDismiss = { showReviewMetadataDialog = false }
        )
    }

    // ==================== PHẦN 1: GIAO DIỆN CHÍNH & THƯ VIỆN SÁCH ====================

    val storagePromptReason = pendingStoragePermissionReason
    if (storagePromptReason != null) {
        StoragePermissionRequiredDialog(
            featureLabel = storagePromptReason,
            onGrantPermission = ::requestStorageAccess,
            onDismiss = { pendingStoragePermissionReason = null }
        )
    }

    // Hộp thoại hiển thị chi tiết stacktrace nếu lần mở trước gặp lỗi chưa bắt được
    val crashLogText = pendingCrashReport
    if (!crashLogText.isNullOrBlank()) {
        androidx.compose.material3.AlertDialog(
            onDismissRequest = {
                CrashReportStore.clearCrashReport(context)
                pendingCrashReport = null
            },
            title = {
                androidx.compose.material3.Text(
                    text = "Chi tiết lỗi từ lần chạy trước",
                    fontWeight = androidx.compose.ui.text.font.FontWeight.Bold
                )
            },
            text = {
                androidx.compose.foundation.text.selection.SelectionContainer {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 360.dp)
                            .padding(vertical = 4.dp)
                            .verticalScroll(androidx.compose.foundation.rememberScrollState())
                    ) {
                        androidx.compose.material3.Text(
                            text = crashLogText,
                            fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace,
                            style = androidx.compose.material3.MaterialTheme.typography.bodySmall
                        )
                    }
                }
            },
            confirmButton = {
                androidx.compose.material3.TextButton(
                    onClick = {
                        val cm = context.getSystemService(android.content.Context.CLIPBOARD_SERVICE)
                            as? android.content.ClipboardManager
                        cm?.setPrimaryClip(
                            android.content.ClipData.newPlainText("Cleanbook Crash Log", crashLogText)
                        )
                        Toast.makeText(context, "Đã sao chép nhật ký lỗi.", Toast.LENGTH_SHORT).show()
                    }
                ) {
                    androidx.compose.material3.Text("Sao chép log")
                }
            },
            dismissButton = {
                TwoTapDeletePillButton(
                    label = "Đóng & xóa log",
                    armedLabel = "Bấm lại để xóa",
                    onConfirmedDelete = {
                        CrashReportStore.clearCrashReport(context)
                        pendingCrashReport = null
                    }
                )
            }
        )
    }
}
