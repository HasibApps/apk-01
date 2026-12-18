package com.example

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Scaffold
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.example.model.ThemeMode
import com.example.ui.StudyViewModel
import com.example.ui.components.AccountMenuDialog
import com.example.ui.components.AppBottomBar
import com.example.ui.components.BackupDialog
import com.example.ui.components.BottomMenu
import com.example.ui.components.SettingsDialog
import com.example.ui.components.VideoPlayerView
import com.example.ui.screens.DetailedAnalyticsScreen
import com.example.ui.screens.DownloadsScreen
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.SubjectDetailScreen
import com.example.ui.theme.MyApplicationTheme

class MainActivity : ComponentActivity() {
    private val viewModel: StudyViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        requestNeededPermissions()

        handleShareIntent(intent)

        setContent {
            val themeMode by viewModel.themeMode.collectAsState()
            val isDark = when (themeMode) {
                ThemeMode.DARK -> true
                ThemeMode.LIGHT -> false
                ThemeMode.SYSTEM -> isSystemInDarkTheme()
            }

            MyApplicationTheme(darkTheme = isDark) {
                StudyTrackerApp(viewModel = viewModel)
            }
        }
    }

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleShareIntent(intent)
    }

    /** অন্য অ্যাপ (YouTube/Facebook/Instagram/Telegram...) থেকে Share করা লিঙ্ক গ্রহণ */
    private fun handleShareIntent(intent: android.content.Intent?) {
        if (intent?.action != android.content.Intent.ACTION_SEND) return
        val text = intent.getStringExtra(android.content.Intent.EXTRA_TEXT) ?: return
        intent.action = null // রোটেশন/রিক্রিয়েটে দ্বিতীয়বার না চলার জন্য
        viewModel.handleSharedText(text)
    }

    private val permissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { }

    /** ডাউনলোড নোটিফিকেশন (Android 13+) ও PDF পৃষ্ঠা সেভ (Android 9 ও নিচে) এর অনুমতি */
    private fun requestNeededPermissions() {
        val needed = mutableListOf<String>()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) needed.add(Manifest.permission.POST_NOTIFICATIONS)
        if (Build.VERSION.SDK_INT <= Build.VERSION_CODES.P &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED
        ) needed.add(Manifest.permission.WRITE_EXTERNAL_STORAGE)
        if (needed.isNotEmpty()) permissionLauncher.launch(needed.toTypedArray())
    }
}

@Composable
fun StudyTrackerApp(viewModel: StudyViewModel) {
    val subjects by viewModel.subjects.collectAsState()
    val activeSubjectId by viewModel.activeSubjectId.collectAsState()
    val activePlayingLecture by viewModel.activePlayingLecture.collectAsState()
    val searchQuery by viewModel.searchQuery.collectAsState()
    val lectureFilter by viewModel.lectureFilter.collectAsState()
    val themeMode by viewModel.themeMode.collectAsState()
    val isAdminUnlocked by viewModel.isAdminUnlocked.collectAsState()
    val isAdminHidden by viewModel.isAdminHidden.collectAsState()

    var showSettingsDialog by remember { mutableStateOf(false) }
    var showBackupDialog by remember { mutableStateOf(false) }
    var showRecentDialog by remember { mutableStateOf(false) }
    val recentVideos by viewModel.recent.collectAsState()
    var showSplashScreen by remember { mutableStateOf(true) }
    var showDetailedAnalytics by remember { mutableStateOf(false) }
    // ফুল-স্ক্রিন "ডাউনলোড" পেজ (নিচের মেনুর ডাউনলোড বাটন)
    var showDownloadsScreen by remember { mutableStateOf(false) }
    var showAccountMenu by remember { mutableStateOf(false) }
    val profiles by viewModel.profiles.collectAsState()
    val activeProfileId by viewModel.activeProfileId.collectAsState()
    var settingsInitialTab by remember { mutableStateOf(0) }
    // true = ভিডিও ফ্লোটিং মিনি-প্লেয়ারে (নিচের স্ক্রিন ব্যবহার করা যায়, ভিডিও চলতেই থাকে)
    var isPlayerMinimized by remember { mutableStateOf(false) }
    // নতুন লেকচার/ভিডিও চালালে আবার ফুল প্লেয়ারে; প্লেয়ার বন্ধ হলে মিনি অবস্থা রিসেট
    LaunchedEffect(activePlayingLecture?.subjectId, activePlayingLecture?.chapterName, activePlayingLecture?.lecture?.id) {
        isPlayerMinimized = false
    }
    LaunchedEffect(activePlayingLecture == null) {
        if (activePlayingLecture == null) isPlayerMinimized = false
    }

    LaunchedEffect(Unit) {
        kotlinx.coroutines.delay(1200)
        showSplashScreen = false
    }

    val context = androidx.compose.ui.platform.LocalContext.current

    // Toast event collector
    LaunchedEffect(Unit) {
        viewModel.toastEvent.collect { msg ->
            Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
        }
    }

    // System Back Press handling
    BackHandler(enabled = showDetailedAnalytics || showDownloadsScreen || (activePlayingLecture != null && !isPlayerMinimized) || activeSubjectId != null) {
        if (showDetailedAnalytics) {
            showDetailedAnalytics = false
        } else if (showDownloadsScreen && !(activePlayingLecture != null && !isPlayerMinimized)) {
            showDownloadsScreen = false
        } else if (activePlayingLecture != null && !isPlayerMinimized) {
            // Back = YouTube এর মতো মিনি-প্লেয়ারে নামানো (✕ চাপলে বন্ধ হয়)
            isPlayerMinimized = true
        } else if (activeSubjectId != null) {
            viewModel.backToHome()
        }
    }

    val activeSubject = subjects.firstOrNull { it.id == activeSubjectId }

    androidx.compose.foundation.layout.Box(modifier = Modifier.fillMaxSize()) {
        val playerExpanded = activePlayingLecture != null && !isPlayerMinimized
        // ৫টি মেনু বাটন হোম, প্রোগ্রেস ও ডাউনলোড — তিন পেজেই দেখা যাবে
        val showBottomBar = !playerExpanded && activeSubject == null
        Scaffold(
            modifier = Modifier.fillMaxSize(),
            bottomBar = {
                if (showBottomBar) {
                    AppBottomBar(
                        selected = when {
                            showRecentDialog -> BottomMenu.RECENT
                            showSettingsDialog || showBackupDialog -> BottomMenu.SETTINGS
                            showDetailedAnalytics -> BottomMenu.PROGRESS
                            showDownloadsScreen -> BottomMenu.DOWNLOADS
                            else -> BottomMenu.HOME
                        },
                        onSelect = { menu ->
                            showSettingsDialog = false; showBackupDialog = false; showRecentDialog = false
                            when (menu) {
                                BottomMenu.HOME -> { showDetailedAnalytics = false; showDownloadsScreen = false }
                                BottomMenu.PROGRESS -> { showDownloadsScreen = false; showDetailedAnalytics = true }
                                BottomMenu.DOWNLOADS -> { showDetailedAnalytics = false; showDownloadsScreen = true }
                                BottomMenu.RECENT -> showRecentDialog = true
                                BottomMenu.SETTINGS -> { settingsInitialTab = 0; showSettingsDialog = true }
                            }
                        }
                    )
                }
            }
        ) { innerPadding ->
            when {
                // Downloads: ফুল-স্ক্রিন পেজ, শুধু ডাউনলোড করা ভিডিও
                showDownloadsScreen && !showDetailedAnalytics -> {
                    val downloads = remember(subjects) { viewModel.getAllDownloads() }
                    DownloadsScreen(
                        downloads = downloads,
                        onPlay = { item ->
                            viewModel.playLecture(item.subjectId, item.subjectName, item.chapterName, item.lecture)
                        },
                        onDelete = { item ->
                            viewModel.deleteDownloadedVideo(item.subjectId, item.chapterName, item.lecture.id)
                        },
                        onDeleteAll = {
                            val n = viewModel.deleteAllDownloadedVideos()
                            Toast.makeText(context, "$n টি ডাউনলোড মুছে ফেলা হয়েছে", Toast.LENGTH_SHORT).show()
                        },
                        modifier = Modifier.padding(innerPadding)
                    )
                }

                // Screen 0: Detailed Analytics View (Requirement 2)
                showDetailedAnalytics -> {
                    DetailedAnalyticsScreen(
                        subjects = subjects,
                        onNavigateToChapter = { subId, paperIdx, chapterIdx ->
                            viewModel.selectPaper(subId, paperIdx)
                            viewModel.selectChapter(subId, chapterIdx)
                            viewModel.openSubject(subId)
                            showDetailedAnalytics = false
                        },
                        onBack = { showDetailedAnalytics = false },
                        modifier = Modifier.padding(innerPadding)
                    )
                }

                // Screen 2: Subject Detail View
                activeSubject != null -> {
                    SubjectDetailScreen(
                        subject = activeSubject,
                        searchQuery = searchQuery,
                        lectureFilter = lectureFilter,
                        isAdminUnlocked = isAdminUnlocked,
                        adminHidden = isAdminHidden,
                        onBack = { viewModel.backToHome() },
                        onSearchQueryChange = { viewModel.setSearchQuery(it) },
                        onLectureFilterChange = { viewModel.setLectureFilter(it) },
                        onSelectPaper = { viewModel.selectPaper(activeSubject.id, it) },
                        onSelectChapter = { viewModel.selectChapter(activeSubject.id, it) },
                        onPlayLecture = { subId, subName, chapName, lecture ->
                            viewModel.playLecture(subId, subName, chapName, lecture)
                        },
                        onToggleFavorite = { subId, lecId ->
                            viewModel.toggleFavorite(subId, lecId)
                        },
                        onToggleCompleted = { subId, lecId ->
                            viewModel.toggleCompleted(subId, lecId)
                        },
                        onVerifyAdminPassword = { viewModel.verifyAdminPassword(it) },
                        onBulkMapVideoLinks = { subId, rawText ->
                            viewModel.bulkMapVideoLinks(subId, rawText)
                        },
                        onBulkMapSheetLinks = { subId, rawText ->
                            viewModel.bulkMapSheetLinks(subId, rawText)
                        },
                        onMapLectureTitles = { subId, rawText ->
                            viewModel.mapLectureTitles(subId, rawText)
                        },
                        onUpdateLectureTitle = { subId, lecId, newTitle ->
                            viewModel.updateLectureTitle(subId, lecId, newTitle)
                        },
                        onAddNewChapter = { subId, name ->
                            viewModel.addNewChapter(subId, name)
                        },
                        onRenameChapter = { subId, newName ->
                            viewModel.renameChapter(subId, newName)
                        },
                        onDeleteChapter = { subId ->
                            viewModel.deleteChapter(subId)
                        },
                        onDeleteAllLectures = { subId ->
                            viewModel.deleteAllLecturesInChapter(subId)
                        },
                        onDeleteLecture = { subId, lecId ->
                            viewModel.deleteLecture(subId, lecId)
                        },
                        onSaveNotes = { subId, notes ->
                            viewModel.saveNotes(subId, notes)
                        },
                        onDeleteDownloadedVideo = { subId, lecId ->
                            viewModel.removeDownloadedVideo(subId, lecId)
                        },
                        modifier = Modifier.padding(innerPadding)
                    )
                }

            // Screen 3: Home Dashboard (Banner, Overall Progress, Subjects Grid, Analytics Donut Chart)
            else -> {
                HomeScreen(
                    subjects = subjects,
                    onSubjectClick = { viewModel.openSubject(it) },
                    onOpenSettings = { showSettingsDialog = true },
                    onOpenBackup = { showBackupDialog = true },
                    onOpenDetailedAnalytics = { showDetailedAnalytics = true },
                    activeProfileName = profiles.firstOrNull { it.id == activeProfileId }?.name.orEmpty(),
                    onOpenAccount = { showAccountMenu = true },
                    modifier = Modifier.padding(innerPadding)
                )
            }
        }

        // ▶ ভিডিও প্লেয়ার — Scaffold এর বাইরে স্থায়ী লেয়ার।
        //   ফুল প্লেয়ার ↔ ফ্লোটিং মিনি-প্লেয়ার বদলালেও একই composable থাকে, তাই ভিডিও রিলোড হয় না।
        //   (বিশ্লেষণ স্ক্রিন খোলা থাকলে প্লেয়ার চালু হয় না, আগের মতোই)
        val playing = activePlayingLecture
        if (playing != null) {
            VideoPlayerView(
                state = playing,
                isAdminUnlocked = isAdminUnlocked,
                adminHidden = isAdminHidden,
                onVerifyAdminPassword = { viewModel.verifyAdminPassword(it) },
                onClose = { viewModel.closePlayer() },
                onToggleComplete = { viewModel.toggleCompleted(playing.subjectId, playing.lecture.id) },
                onToggleFavorite = { viewModel.toggleFavorite(playing.subjectId, playing.lecture.id) },
                onUpdateLecture = { title, videoLink, sheetLink ->
                    viewModel.updateLecture(playing.subjectId, playing.lecture.id, title, videoLink, sheetLink)
                },
                onPlayPreviousLecture = { viewModel.playPreviousLecture() },
                onPlayNextLecture = { viewModel.playNextLecture() },
                onUpdateDownloadedVideo = { path ->
                    viewModel.updateDownloadedVideo(playing.subjectId, playing.lecture.id, path)
                },
                onSaveDownloadedVideoFor = { subjectId, lectureId, path ->
                    viewModel.updateDownloadedVideo(subjectId, lectureId, path)
                },
                onDeleteDownloadedVideo = {
                    viewModel.removeDownloadedVideo(playing.subjectId, playing.lecture.id)
                },
                onSaveVideoNote = { html ->
                    viewModel.saveVideoNote(playing.subjectId, playing.chapterName, playing.lecture.id, html)
                },
                isMinimized = isPlayerMinimized,
                onMinimize = { isPlayerMinimized = true },
                onExpand = { isPlayerMinimized = false },
                modifier = Modifier.fillMaxSize()
            )
        }
    }

    if (showRecentDialog) {
        com.example.ui.components.RecentDialog(
            items = recentVideos,
            onPlay = { item -> showRecentDialog = false; viewModel.playRecent(item) },
            onDelete = { viewModel.removeRecent(it.url) },
            onClearAll = { viewModel.clearRecent() },
            onDismiss = { showRecentDialog = false }
        )
    }

    // শেয়ার করা ভিডিও এলে Recent ডায়ালগ/সেটিংস বন্ধ
    LaunchedEffect(activePlayingLecture?.subjectId) {
        if (activePlayingLecture != null) { showRecentDialog = false; showSettingsDialog = false; showBackupDialog = false }
    }

    // Settings Dialog (Favorites list + Dark/Light theme toggle)
    if (showSettingsDialog) {
        val favorites = remember(subjects) { viewModel.getAllFavorites() }
        SettingsDialog(
            initialTab = settingsInitialTab,
            onOpenBackup = { showSettingsDialog = false; showBackupDialog = true },
            onExportJson = { viewModel.exportDataJson() },
            onImportJson = { viewModel.importDataJson(it) },
            favorites = favorites,
            currentTheme = themeMode,
            onThemeSelected = { viewModel.setThemeMode(it) },
            onPlayFavorite = { fav ->
                showSettingsDialog = false
                viewModel.playLecture(fav.subjectId, fav.subjectName, fav.chapterName, fav.lecture)
            },
            onRemoveFavorite = { subId, lecId ->
                viewModel.toggleFavorite(subId, lecId)
            },
            onDismiss = { showSettingsDialog = false }
        )
    }

    // অ্যাকাউন্ট মেনু (Main / FRB'24 / FRB'25 / FRB'26 ...)
    if (showAccountMenu) {
        AccountMenuDialog(
            profiles = profiles,
            activeProfileId = activeProfileId,
            onSelect = { id ->
                showDetailedAnalytics = false
                showDownloadsScreen = false
                viewModel.switchProfile(id)
            },
            onRename = { id, name -> viewModel.renameProfile(id, name) },
            onDelete = { id -> viewModel.deleteProfile(id) },
            onAdd = { name -> viewModel.addProfile(name) },
            onDismiss = { showAccountMenu = false },
            adminHidden = isAdminHidden,
            onToggleAdminHidden = { viewModel.toggleAdminHidden() }
        )
    }

    // Backup & Sync Dialog
    if (showBackupDialog) {
        var totalLectures = 0
        var completedLectures = 0
        for (sub in subjects) {
            for (paper in sub.papers) {
                for (chapter in paper.chapters) {
                    totalLectures += chapter.lectures.size
                    completedLectures += chapter.lectures.count { it.completed }
                }
            }
        }

        BackupDialog(
            totalSubjects = subjects.size,
            completedLectures = completedLectures,
            onExportJson = { viewModel.exportDataJson() },
            onImportJson = { viewModel.importDataJson(it) },
            onResetDefaults = { viewModel.resetData() },
            onDismiss = { showBackupDialog = false }
        )
    }

    // Splash / Flash Screen Branding Overlay matching Screenshot_20261026-175942.jpg & file_00000000f1888211adc68367a842b092.png
    androidx.compose.animation.AnimatedVisibility(
        visible = showSplashScreen,
        exit = androidx.compose.animation.fadeOut(animationSpec = androidx.compose.animation.core.tween(500))
    ) {
        androidx.compose.foundation.layout.Box(
            modifier = Modifier
                .fillMaxSize()
                .background(androidx.compose.ui.graphics.Color(0xFF0F172A)),
            contentAlignment = androidx.compose.ui.Alignment.Center
        ) {
            androidx.compose.foundation.layout.Column(
                horizontalAlignment = androidx.compose.ui.Alignment.CenterHorizontally,
                verticalArrangement = androidx.compose.foundation.layout.Arrangement.Center
            ) {
                androidx.compose.foundation.Image(
                    painter = androidx.compose.ui.res.painterResource(id = com.example.R.drawable.app_logo),
                    contentDescription = "App Logo",
                    modifier = Modifier
                        .size(130.dp)
                        .clip(androidx.compose.foundation.shape.RoundedCornerShape(32.dp))
                )
                androidx.compose.foundation.layout.Spacer(modifier = Modifier.height(20.dp))
                androidx.compose.material3.Text(
                    text = "স্টাডি ট্র্যাকার",
                    fontSize = 24.sp,
                    fontWeight = androidx.compose.ui.text.font.FontWeight.ExtraBold,
                    color = androidx.compose.ui.graphics.Color.White
                )
                androidx.compose.foundation.layout.Spacer(modifier = Modifier.height(6.dp))
                androidx.compose.material3.Text(
                    text = "এইচএসসি কোর্স লেকচার ও স্মার্ট ট্র্যাকার",
                    fontSize = 13.sp,
                    color = androidx.compose.ui.graphics.Color(0xFF94A3B8)
                )
            }
        }
    }
}
}

@Composable
fun HasibBroWatermark(modifier: Modifier = Modifier) {
    androidx.compose.foundation.Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(72.dp)
            .padding(horizontal = 24.dp)
    ) {
        val w = size.width
        val h = size.height

        val path = android.graphics.Path().apply {
            moveTo(w * 0.08f, h * 0.85f)
            quadTo(w * 0.5f, h * 0.15f, w * 0.92f, h * 0.85f)
        }

        drawContext.canvas.nativeCanvas.apply {
            val strokePaint = android.graphics.Paint().apply {
                isAntiAlias = true
                textSize = 34.sp.toPx()
                typeface = android.graphics.Typeface.create(android.graphics.Typeface.DEFAULT, android.graphics.Typeface.BOLD)
                style = android.graphics.Paint.Style.STROKE
                strokeWidth = 3.dp.toPx()
                color = android.graphics.Color.argb(220, 255, 255, 255)
                textAlign = android.graphics.Paint.Align.CENTER
                letterSpacing = 0.18f
            }

            val fillPaint = android.graphics.Paint().apply {
                isAntiAlias = true
                textSize = 34.sp.toPx()
                typeface = android.graphics.Typeface.create(android.graphics.Typeface.DEFAULT, android.graphics.Typeface.BOLD)
                style = android.graphics.Paint.Style.FILL
                color = android.graphics.Color.argb(70, 255, 255, 255)
                textAlign = android.graphics.Paint.Align.CENTER
                letterSpacing = 0.18f
            }

            drawTextOnPath("HASIB_BRO", path, 0f, 0f, fillPaint)
            drawTextOnPath("HASIB_BRO", path, 0f, 0f, strokePaint)
        }
    }
}
