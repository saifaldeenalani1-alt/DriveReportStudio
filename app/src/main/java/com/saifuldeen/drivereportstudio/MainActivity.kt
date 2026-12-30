package com.saifuldeen.drivereportstudio

import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.ImageLoader
import coil.compose.AsyncImage
import coil.decode.VideoFrameDecoder
import coil.request.CachePolicy
import coil.request.ImageRequest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.time.LocalDate
import java.time.format.DateTimeFormatter

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val prefs = Prefs(this)
        StorageManager.cleanupOldReports(this, prefs.retentionDays)
        SyncWorker.scheduleDaily(this, prefs)

        setContent {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                MaterialTheme(
                    colorScheme = lightColorScheme(
                        primary = Color(0xFF0F6CBD),
                        secondary = Color(0xFF107C41),
                        background = Color(0xFFF5F7FA),
                        surface = Color.White,
                    )
                ) {
                    MainAppShell(prefs = prefs)
                }
            }
        }
    }
}

@Composable
fun MainAppShell(prefs: Prefs) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var selectedTab by remember { mutableIntStateOf(0) }
    var isFullScreenPreview by remember { mutableStateOf(false) }
    var availableUpdate by remember { mutableStateOf<ReleaseInfo?>(null) }
    var isDownloadingUpdate by remember { mutableStateOf(false) }
    var updateProgress by remember { mutableIntStateOf(0) }
    var downloadedMb by remember { mutableStateOf("0.0") }
    var downloadedApkFile by remember { mutableStateOf<File?>(null) }
    var updateError by remember { mutableStateOf("") }

    LaunchedEffect(Unit) {
        availableUpdate = AppUpdater.checkForUpdate()
    }

    if (availableUpdate != null) {
        val rel = availableUpdate!!
        AlertDialog(
            onDismissRequest = {
                if (!isDownloadingUpdate) {
                    availableUpdate = null
                    downloadedApkFile = null
                    updateError = ""
                }
            },
            title = { Text("يتوفر تحديث جديد (v${rel.versionName})") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        if (rel.notes.isNotBlank()) rel.notes
                        else "يتوفر إصدار أحدث من التطبيق على GitHub."
                    )
                    if (isDownloadingUpdate) {
                        if (updateProgress in 0..100) {
                            LinearProgressIndicator(
                                progress = { updateProgress / 100f },
                                modifier = Modifier.fillMaxWidth(),
                            )
                            Text("جاري التحميل: $updateProgress% ($downloadedMb MB)", fontSize = 12.sp)
                        } else {
                            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                            Text("جاري التحميل: $downloadedMb MB", fontSize = 12.sp)
                        }
                    }
                    if (downloadedApkFile != null && !isDownloadingUpdate) {
                        Text(
                            "✔ اكتمل التحميل ($downloadedMb MB). اضغط تثبيت التحديث الآن.",
                            color = Color(0xFF107C41),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                    if (updateError.isNotBlank()) {
                        Text(updateError, color = Color(0xFFB00020), fontSize = 12.sp)
                    }
                }
            },
            confirmButton = {
                if (downloadedApkFile != null && !isDownloadingUpdate) {
                    Button(
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF107C41)),
                        onClick = {
                            AppUpdater.installApk(context, downloadedApkFile!!)
                        },
                    ) {
                        Text("تثبيت التحديث الآن")
                    }
                } else {
                    Button(
                        enabled = !isDownloadingUpdate,
                        onClick = {
                            scope.launch {
                                isDownloadingUpdate = true
                                updateError = ""
                                updateProgress = 0
                                downloadedMb = "0.0"
                                val apk = AppUpdater.downloadUpdate(context, rel.downloadUrl) { pct, bytes, _ ->
                                    updateProgress = pct
                                    downloadedMb = String.format(java.util.Locale.US, "%.1f", bytes / (1024.0 * 1024.0))
                                }
                                isDownloadingUpdate = false
                                if (apk != null) {
                                    downloadedApkFile = apk
                                    AppUpdater.installApk(context, apk)
                                } else {
                                    updateError = "تعذر تحميل التحديث، تأكد من اتصال الإنترنت."
                                }
                            }
                        },
                    ) {
                        Text(if (isDownloadingUpdate) "جاري التحميل..." else "تحديث الآن")
                    }
                }
            },
            dismissButton = {
                if (!isDownloadingUpdate) {
                    TextButton(
                        onClick = {
                            availableUpdate = null
                            downloadedApkFile = null
                            updateError = ""
                        }
                    ) {
                        Text("لاحقاً")
                    }
                }
            },
        )
    }

    Scaffold(
        bottomBar = {
            if (!isFullScreenPreview) {
                NavigationBar {
                    NavigationBarItem(
                        selected = selectedTab == 0,
                        onClick = { selectedTab = 0 },
                        icon = { Icon(Icons.Default.PhotoLibrary, contentDescription = null) },
                        label = { Text("استوديو الوسائط") },
                    )
                    NavigationBarItem(
                        selected = selectedTab == 1,
                        onClick = { selectedTab = 1 },
                        icon = { Icon(Icons.Default.FactCheck, contentDescription = null) },
                        label = { Text("تأشير التقارير") },
                    )
                    NavigationBarItem(
                        selected = selectedTab == 2,
                        onClick = { selectedTab = 2 },
                        icon = { Icon(Icons.Default.CleaningServices, contentDescription = null) },
                        label = { Text("تنظيف زوهو") },
                    )
                }
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            when (selectedTab) {
                0 -> StudioScreen(
                    prefs = prefs,
                    onFullScreenChanged = { isFullScreenPreview = it },
                )
                1 -> ProjectReportsTab(modifier = Modifier.fillMaxSize())
                else -> ZohoCleanerTab(prefs = prefs, modifier = Modifier.fillMaxSize())
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StudioScreen(
    prefs: Prefs,
    onFullScreenChanged: (Boolean) -> Unit = {},
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val videoImageLoader = remember {
        ImageLoader.Builder(context)
            .components { add(VideoFrameDecoder.Factory()) }
            .build()
    }

    val todayStr = remember { LocalDate.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd")) }
    var availableDates by remember { mutableStateOf(StorageManager.listAvailableDates(context)) }
    var selectedDate by remember {
        mutableStateOf(availableDates.firstOrNull() ?: todayStr)
    }
    var mediaFilter by remember { mutableStateOf(MediaFilter.ALL) }
    var projectGroups by remember { mutableStateOf<List<ProjectGroup>>(emptyList()) }
    var selectedIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    var openedFolderName by remember { mutableStateOf<String?>(null) }
    var imageReloadTick by remember { mutableIntStateOf(0) }

    var isSyncing by remember { mutableStateOf(false) }
    var syncCurrent by remember { mutableIntStateOf(0) }
    var syncTotal by remember { mutableIntStateOf(0) }
    var statusText by remember { mutableStateOf(prefs.lastSyncStatus) }
    var isResizingAll by remember { mutableStateOf(false) }
    var isMutingVideos by remember { mutableStateOf(false) }
    var showSettings by remember { mutableStateOf(false) }
    var previewImageItem by remember { mutableStateOf<MediaItem?>(null) }
    var importTargetFolder by remember { mutableStateOf<String?>(null) }
    var mutedSet by remember { mutableStateOf<Set<String>>(emptySet()) }
    var dateBannerSent by remember(selectedDate) { mutableStateOf(prefs.isDateBannerSent(selectedDate)) }
    var totalFoldersCount by remember { mutableIntStateOf(0) }
    var totalImagesCount by remember { mutableIntStateOf(0) }
    var totalVideosCount by remember { mutableIntStateOf(0) }
    var cropTargetItem by remember { mutableStateOf<MediaItem?>(null) }
    var isCurrentImageZoomed by remember { mutableStateOf(false) }

    BackHandler(enabled = openedFolderName != null) {
        openedFolderName = null
        selectedIds = emptySet()
    }

    BackHandler(enabled = openedFolderName == null && selectedIds.isNotEmpty()) {
        selectedIds = emptySet()
    }

    fun reloadLocal() {
        StorageManager.cleanupOldReports(context, prefs.retentionDays)
        val dates = StorageManager.listAvailableDates(context)
        availableDates = dates
        if (selectedDate !in dates && dates.isNotEmpty()) {
            selectedDate = dates.first()
        }
        val allGroups = StorageManager.loadProjectGroups(context, selectedDate, MediaFilter.ALL)
        totalFoldersCount = allGroups.size
        totalImagesCount = allGroups.sumOf { g -> g.items.count { !it.isVideo } }
        totalVideosCount = allGroups.sumOf { g -> g.items.count { it.isVideo } }

        val groups = StorageManager.loadProjectGroups(context, selectedDate, mediaFilter)
        projectGroups = groups
        mutedSet = StorageManager.loadMutedSet(StorageManager.getDateDir(context, selectedDate))
        if (openedFolderName != null && groups.none { it.projectName == openedFolderName }) {
            openedFolderName = null
        }
    }

    LaunchedEffect(Unit) {
        if (prefs.autoSyncEnabled && prefs.isConnected && StorageManager.listTodayFolderNames(context).isEmpty()) {
            isSyncing = true
            syncCurrent = 0
            syncTotal = 0
            statusText = "مزامنة تلقائية لمجلد اليوم..."
            val res = DriveApi.syncTodayFolder(context, prefs) { prog, cur, tot ->
                statusText = prog
                syncCurrent = cur
                syncTotal = tot
            }
            statusText = res.message
            isSyncing = false
            reloadLocal()
        }
    }

    val mediaPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia()
    ) { uris ->
        val targetFolder = importTargetFolder
        if (uris.isNotEmpty() && targetFolder != null) {
            scope.launch {
                statusText = "جاري نسخ ${uris.size} ملف إلى $targetFolder..."
                val added = withContext(Dispatchers.IO) {
                    StorageManager.importMediaToFolder(context, selectedDate, targetFolder, uris)
                }
                imageReloadTick++
                reloadLocal()
                statusText = "تمت إضافة $added ملف إلى $targetFolder"
            }
        }
    }

    LaunchedEffect(selectedDate, mediaFilter) {
        reloadLocal()
    }

    val allVisibleItems = remember(projectGroups) { projectGroups.flatMap { it.items } }
    val selectedItems = remember(allVisibleItems, selectedIds) {
        allVisibleItems.filter { it.id in selectedIds }
    }
    val selectedImages = remember(selectedItems) { selectedItems.filter { !it.isVideo } }
    val selectedVideos = remember(selectedItems) { selectedItems.filter { it.isVideo } }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("استوديو التقارير اليومي", fontWeight = FontWeight.Bold, fontSize = 18.sp)
                        Text(
                            statusText,
                            fontSize = 11.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                },
                actions = {
                    if (selectedIds.isNotEmpty()) {
                        IconButton(onClick = { selectedIds = emptySet() }) {
                            Icon(Icons.Default.Deselect, contentDescription = "إلغاء التحديد")
                        }
                    }
                    IconButton(
                        enabled = !isSyncing,
                        onClick = {
                            if (!prefs.isConnected) {
                                showSettings = true
                                return@IconButton
                            }
                            scope.launch {
                                isSyncing = true
                                syncCurrent = 0
                                syncTotal = 0
                                statusText = "جاري المزامنة من Google Drive..."
                                val res = DriveApi.syncTodayFolder(context, prefs) { prog, cur, tot ->
                                    statusText = prog
                                    syncCurrent = cur
                                    syncTotal = tot
                                }
                                statusText = res.message
                                isSyncing = false
                                reloadLocal()
                            }
                        }
                    ) {
                        if (isSyncing) {
                            CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                        } else {
                            Icon(Icons.Default.Sync, contentDescription = "تحديث")
                        }
                    }
                    IconButton(onClick = { showSettings = true }) {
                        Icon(Icons.Default.Settings, contentDescription = "الإعدادات")
                    }
                }
            )
        },
        bottomBar = {
            Surface(tonalElevation = 6.dp, shadowElevation = 8.dp) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        OutlinedButton(
                            enabled = !dateBannerSent,
                            onClick = {
                                WhatsAppSharer.shareDateBannerOnly(context, selectedDate)
                                prefs.markDateBannerSent(selectedDate)
                                dateBannerSent = true
                            },
                            modifier = Modifier.weight(1f),
                        ) {
                            Icon(
                                if (dateBannerSent) Icons.Default.CheckCircle else Icons.Default.DateRange,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(Modifier.width(4.dp))
                            Text(
                                if (dateBannerSent) "تم إرسال التاريخ ✔" else WhatsAppSharer.buildDateBanner(selectedDate),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                fontSize = 12.sp,
                            )
                        }

                        OutlinedButton(
                            enabled = !isResizingAll,
                            onClick = {
                                scope.launch {
                                    val allDateGroups = StorageManager.loadProjectGroups(
                                        context, selectedDate, MediaFilter.IMAGES_ONLY
                                    )
                                    val allImgs = allDateGroups.flatMap { it.items }.map { it.file }
                                    if (allImgs.isEmpty()) {
                                        statusText = "لا توجد صور لتوحيد أبعادها."
                                        return@launch
                                    }
                                    isResizingAll = true
                                    statusText = "جاري توحيد أبعاد ${allImgs.size} صورة إلى 1200×900..."
                                    val converted = ImageProcessor.resizeAllImagesInPlace(
                                        context, selectedDate, allImgs
                                    ) { cur, tot ->
                                        statusText = "تعديل الأبعاد: $cur / $tot"
                                    }
                                    imageReloadTick++
                                    isResizingAll = false
                                    statusText = "تم توحيد أبعاد $converted صورة إلى 1200×900 (جاهزة للمعاينة والاختيار)."
                                    reloadLocal()
                                }
                            },
                            modifier = Modifier.weight(1.2f),
                        ) {
                            if (isResizingAll) {
                                CircularProgressIndicator(modifier = Modifier.size(15.dp), strokeWidth = 2.dp)
                            } else {
                                Icon(Icons.Default.PhotoSizeSelectLarge, contentDescription = null, modifier = Modifier.size(16.dp))
                            }
                            Spacer(Modifier.width(4.dp))
                            Text("توحيد 1200×900", maxLines = 1, fontSize = 12.sp)
                        }
                    }

                    if (selectedImages.isNotEmpty() || selectedVideos.isNotEmpty()) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            if (selectedImages.isNotEmpty()) {
                                Button(
                                    enabled = dateBannerSent,
                                    onClick = {
                                        WhatsAppSharer.shareMediaBatch(
                                            context,
                                            selectedImages.map { it.file },
                                            isVideo = false,
                                            dateStr = selectedDate,
                                        )
                                        selectedIds = emptySet()
                                    },
                                    modifier = Modifier.weight(1f),
                                ) {
                                    Icon(Icons.Default.Send, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("إرسال الصور (${selectedImages.size})", fontSize = 12.sp)
                                }
                            }

                            if (selectedVideos.isNotEmpty()) {
                                val dateDir = StorageManager.getDateDir(context, selectedDate)
                                val anyMuted = selectedVideos.any {
                                    it.file.relativeToOrSelf(dateDir).path in mutedSet
                                }
                                val anyUnmuted = selectedVideos.any {
                                    it.file.relativeToOrSelf(dateDir).path !in mutedSet
                                }

                                if (anyUnmuted) {
                                    OutlinedButton(
                                        enabled = !isMutingVideos,
                                        onClick = {
                                            scope.launch {
                                                isMutingVideos = true
                                                statusText = "جاري كتم صوت ${selectedVideos.size} فيديو..."
                                                val muted = VideoProcessor.muteVideosInPlace(
                                                    context,
                                                    selectedDate,
                                                    selectedVideos.map { it.file },
                                                ) { cur, tot ->
                                                    statusText = "كتم الصوت: $cur / $tot"
                                                }
                                                isMutingVideos = false
                                                statusText = "تم كتم صوت $muted فيديو بنجاح."
                                                reloadLocal()
                                            }
                                        },
                                    ) {
                                        if (isMutingVideos) {
                                            CircularProgressIndicator(modifier = Modifier.size(15.dp), strokeWidth = 2.dp)
                                        } else {
                                            Icon(Icons.Default.VolumeOff, contentDescription = null, modifier = Modifier.size(16.dp))
                                        }
                                        Spacer(Modifier.width(4.dp))
                                        Text("كتم", fontSize = 11.sp, maxLines = 1)
                                    }
                                }

                                if (anyMuted) {
                                    OutlinedButton(
                                        enabled = !isMutingVideos,
                                        onClick = {
                                            scope.launch {
                                                val unmuted = VideoProcessor.unmuteVideos(
                                                    context,
                                                    selectedDate,
                                                    selectedVideos.map { it.file },
                                                )
                                                statusText = "تم إلغاء كتم صوت $unmuted فيديو."
                                                reloadLocal()
                                            }
                                        },
                                    ) {
                                        Icon(Icons.Default.VolumeUp, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("إلغاء الكتم", fontSize = 11.sp, maxLines = 1)
                                    }
                                }

                                Button(
                                    enabled = dateBannerSent,
                                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF107C41)),
                                    onClick = {
                                        val filesToSend = selectedVideos.map {
                                            StorageManager.resolveVideoFileForAction(context, selectedDate, it.file)
                                        }
                                        WhatsAppSharer.shareMediaBatch(
                                            context,
                                            filesToSend,
                                            isVideo = true,
                                            dateStr = selectedDate,
                                        )
                                        selectedIds = emptySet()
                                    },
                                    modifier = Modifier.weight(1f),
                                ) {
                                    Icon(Icons.Default.Videocam, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("إرسال (${selectedVideos.size})", fontSize = 12.sp, maxLines = 1)
                                }
                            }
                        }
                    }
                }
            }
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            if (isSyncing) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Color.White)
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                ) {
                    if (syncTotal > 0) {
                        val pct = ((syncCurrent * 100) / syncTotal).coerceIn(0, 100)
                        LinearProgressIndicator(
                            progress = { syncCurrent.toFloat() / syncTotal.toFloat() },
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(
                            "جاري التنزيل: $pct% ($syncCurrent / $syncTotal)",
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.Medium,
                        )
                    } else {
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    }
                }
            }

            // Dates row
            if (availableDates.isNotEmpty()) {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(availableDates) { date ->
                        FilterChip(
                            selected = date == selectedDate,
                            onClick = {
                                selectedDate = date
                                selectedIds = emptySet()
                            },
                            label = { Text(if (date == todayStr) "اليوم ($date)" else date) },
                        )
                    }
                }
            }

            // Type filter row
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 12.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FilterChip(
                    selected = mediaFilter == MediaFilter.ALL,
                    onClick = {
                        mediaFilter = MediaFilter.ALL
                        openedFolderName = null
                    },
                    label = { Text("المجلدات ($totalFoldersCount)", maxLines = 1, softWrap = false, fontSize = 12.sp) },
                )
                FilterChip(
                    selected = mediaFilter == MediaFilter.IMAGES_ONLY,
                    onClick = {
                        mediaFilter = MediaFilter.IMAGES_ONLY
                        openedFolderName = null
                    },
                    leadingIcon = { Icon(Icons.Default.Image, contentDescription = null, modifier = Modifier.size(16.dp)) },
                    label = { Text("صور فقط ($totalImagesCount)", maxLines = 1, softWrap = false, fontSize = 12.sp) },
                )
                FilterChip(
                    selected = mediaFilter == MediaFilter.VIDEOS_ONLY,
                    onClick = {
                        mediaFilter = MediaFilter.VIDEOS_ONLY
                        openedFolderName = null
                    },
                    leadingIcon = { Icon(Icons.Default.Videocam, contentDescription = null, modifier = Modifier.size(16.dp)) },
                    label = { Text("فيديوهات فقط ($totalVideosCount)", maxLines = 1, softWrap = false, fontSize = 12.sp) },
                )
            }

            if (projectGroups.isEmpty()) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(24.dp)) {
                        Icon(
                            Icons.Default.FolderOff,
                            contentDescription = null,
                            modifier = Modifier.size(56.dp),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.height(12.dp))
                        Text(
                            if (!prefs.isConnected) "يرجى ربط حساب Google Drive من الإعدادات"
                            else "لا توجد ملفات مطابقة لهذا اليوم ($selectedDate)",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.height(12.dp))
                        if (!prefs.isConnected) {
                            Button(onClick = { showSettings = true }) {
                                Text("فتح الإعدادات")
                            }
                        }
                    }
                }
            } else if (mediaFilter == MediaFilter.ALL && openedFolderName == null) {
                LazyColumn(
                    contentPadding = PaddingValues(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(projectGroups, key = { it.projectName }) { group ->
                        val groupIds = group.items.map { it.id }.toSet()
                        val selectedInGroup = groupIds.count { it in selectedIds }
                        val imgCount = group.items.count { !it.isVideo }
                        val vidCount = group.items.count { it.isVideo }

                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { openedFolderName = group.projectName },
                            colors = CardDefaults.cardColors(containerColor = Color.White),
                            elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(
                                    Icons.Default.Folder,
                                    contentDescription = null,
                                    tint = Color(0xFFE09F1F),
                                    modifier = Modifier.size(32.dp),
                                )
                                Spacer(Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        group.projectName,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 15.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        "$imgCount صورة • $vidCount فيديو" +
                                            if (selectedInGroup > 0) "  (محدد: $selectedInGroup)" else "",
                                        fontSize = 12.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                Icon(
                                    Icons.Default.ChevronLeft,
                                    contentDescription = "فتح",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            } else {
                val displayedGroups = if (mediaFilter == MediaFilter.ALL && openedFolderName != null) {
                    projectGroups.filter { it.projectName == openedFolderName }
                } else {
                    projectGroups
                }

                Column(modifier = Modifier.fillMaxSize()) {
                    if (mediaFilter == MediaFilter.ALL && openedFolderName != null) {
                        Surface(color = Color.White, tonalElevation = 2.dp) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 8.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                IconButton(onClick = {
                                    openedFolderName = null
                                    selectedIds = emptySet()
                                }) {
                                    Icon(Icons.Default.ArrowForward, contentDescription = "رجوع للمجلدات")
                                }
                                Text(
                                    openedFolderName ?: "",
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 15.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                                IconButton(
                                    onClick = {
                                        importTargetFolder = openedFolderName
                                        mediaPickerLauncher.launch(
                                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo)
                                        )
                                    }
                                ) {
                                    Icon(
                                        Icons.Default.AddPhotoAlternate,
                                        contentDescription = "إضافة من الاستوديو",
                                        tint = MaterialTheme.colorScheme.primary,
                                    )
                                }
                            }
                        }
                    }

                    LazyColumn(
                        contentPadding = PaddingValues(12.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        items(displayedGroups, key = { it.projectName }) { group ->
                            val groupIds = group.items.map { it.id }.toSet()
                            val allGroupSelected = groupIds.isNotEmpty() && groupIds.all { it in selectedIds }

                            Card(
                                modifier = Modifier.fillMaxWidth(),
                                colors = CardDefaults.cardColors(containerColor = Color.White),
                                elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
                            ) {
                                Column(modifier = Modifier.padding(10.dp)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Icon(
                                            Icons.Default.Folder,
                                            contentDescription = null,
                                            tint = Color(0xFFE09F1F),
                                        )
                                        Spacer(Modifier.width(8.dp))
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                group.projectName,
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 14.sp,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                            val imgCount = group.items.count { !it.isVideo }
                                            val vidCount = group.items.count { it.isVideo }
                                            Text(
                                                "$imgCount صورة • $vidCount فيديو",
                                                fontSize = 11.sp,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                        }
                                        TextButton(
                                            onClick = {
                                                selectedIds = if (allGroupSelected) {
                                                    selectedIds - groupIds
                                                } else {
                                                    selectedIds + groupIds
                                                }
                                            }
                                        ) {
                                            Text(if (allGroupSelected) "إلغاء الكل" else "تحديد الكل", fontSize = 12.sp)
                                        }
                                    }

                                    Spacer(Modifier.height(8.dp))
                                    val rows = group.items.chunked(3)
                                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                        for (rowItems in rows) {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                            ) {
                                                for (item in rowItems) {
                                                    val isSelected = item.id in selectedIds
                                                    Box(
                                                        modifier = Modifier
                                                            .weight(1f)
                                                            .aspectRatio(1f)
                                                            .clip(RoundedCornerShape(8.dp))
                                                            .border(
                                                                BorderStroke(
                                                                    if (isSelected) 3.dp else 1.dp,
                                                                    if (isSelected) MaterialTheme.colorScheme.primary
                                                                    else Color(0xFFE0E0E0),
                                                                ),
                                                                RoundedCornerShape(8.dp),
                                                            )
                                                            .clickable {
                                                                if (item.isVideo) {
                                                                    val playFile = StorageManager.resolveVideoFileForAction(
                                                                        context, selectedDate, item.file
                                                                    )
                                                                    WhatsAppSharer.openVideoExternally(context, playFile)
                                                                } else {
                                                                    previewImageItem = item
                                                                }
                                                            }
                                                    ) {
                                                        AsyncImage(
                                                            model = ImageRequest.Builder(context)
                                                                .data(item.file)
                                                                .memoryCacheKey("${item.id}_$imageReloadTick")
                                                                .build(),
                                                            imageLoader = videoImageLoader,
                                                            contentDescription = item.file.name,
                                                            contentScale = ContentScale.Crop,
                                                            modifier = Modifier.fillMaxSize(),
                                                        )

                                                        if (item.isVideo) {
                                                            Box(
                                                                modifier = Modifier
                                                                    .align(Alignment.Center)
                                                                    .size(34.dp)
                                                                    .background(Color.Black.copy(alpha = 0.55f), CircleShape),
                                                                contentAlignment = Alignment.Center,
                                                            ) {
                                                                Icon(
                                                                    Icons.Default.PlayArrow,
                                                                    contentDescription = "فيديو",
                                                                    tint = Color.White,
                                                                )
                                                            }
                                                            val dateDir = StorageManager.getDateDir(context, selectedDate)
                                                            val relPath = item.file.relativeToOrSelf(dateDir).path
                                                            if (relPath in mutedSet) {
                                                                Box(
                                                                    modifier = Modifier
                                                                        .align(Alignment.BottomStart)
                                                                        .padding(4.dp)
                                                                        .background(Color.Black.copy(alpha = 0.7f), RoundedCornerShape(6.dp))
                                                                        .padding(horizontal = 4.dp, vertical = 2.dp),
                                                                ) {
                                                                    Icon(
                                                                        Icons.Default.VolumeOff,
                                                                        contentDescription = "مكتوم",
                                                                        tint = Color.White,
                                                                        modifier = Modifier.size(14.dp),
                                                                    )
                                                                }
                                                            }
                                                        }

                                                        Box(
                                                            modifier = Modifier
                                                                .align(Alignment.TopEnd)
                                                                .padding(4.dp)
                                                                .size(26.dp)
                                                                .clip(CircleShape)
                                                                .background(
                                                                    if (isSelected) MaterialTheme.colorScheme.primary
                                                                    else Color.Black.copy(alpha = 0.45f)
                                                                )
                                                                .clickable {
                                                                    selectedIds = if (isSelected) {
                                                                        selectedIds - item.id
                                                                    } else {
                                                                        selectedIds + item.id
                                                                    }
                                                                },
                                                            contentAlignment = Alignment.Center,
                                                        ) {
                                                            if (isSelected) {
                                                                Icon(
                                                                    Icons.Default.Check,
                                                                    contentDescription = null,
                                                                    tint = Color.White,
                                                                    modifier = Modifier.size(16.dp),
                                                                )
                                                            }
                                                        }
                                                    }
                                                }
                                                repeat(3 - rowItems.size) {
                                                    Spacer(Modifier.weight(1f))
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    val visibleImages = remember(projectGroups, openedFolderName, mediaFilter) {
        val sourceGroups = if (mediaFilter == MediaFilter.ALL && openedFolderName != null) {
            projectGroups.filter { it.projectName == openedFolderName }
        } else {
            projectGroups
        }
        sourceGroups.flatMap { it.items }.filter { !it.isVideo }
    }
    val activePreview = previewImageItem
    val activeCrop = cropTargetItem
    val isPreviewOpen = activePreview != null && visibleImages.isNotEmpty()
    LaunchedEffect(isPreviewOpen || activeCrop != null) {
        onFullScreenChanged(isPreviewOpen || activeCrop != null)
    }
    BackHandler(enabled = activeCrop != null) {
        cropTargetItem = null
    }
    BackHandler(enabled = isPreviewOpen && activeCrop == null) {
        previewImageItem = null
        isCurrentImageZoomed = false
    }

    if (activeCrop != null) {
        ImageCropOverlay(
            file = activeCrop.file,
            reloadTick = imageReloadTick,
            onCancel = { cropTargetItem = null },
            onConfirmCrop = { l, t, r, b ->
                scope.launch {
                    val ok = ImageProcessor.cropImageInPlace(context, selectedDate, activeCrop.file, l, t, r, b)
                    cropTargetItem = null
                    if (ok) {
                        imageReloadTick++
                        statusText = "تم قص الصورة بنجاح"
                        reloadLocal()
                    }
                }
            },
        )
    } else if (isPreviewOpen && activePreview != null) {
        val initialIdx = visibleImages.indexOfFirst { it.id == activePreview.id }.coerceAtLeast(0)
        val pagerState = rememberPagerState(initialPage = initialIdx, pageCount = { visibleImages.size })

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black)
                .systemBarsPadding()
        ) {
            HorizontalPager(
                state = pagerState,
                userScrollEnabled = !isCurrentImageZoomed,
                modifier = Modifier.fillMaxSize(),
            ) { page ->
                val pageItem = visibleImages[page]
                ZoomableImage(
                    file = pageItem.file,
                    reloadTick = imageReloadTick,
                    isCurrentPage = (page == pagerState.currentPage),
                    onZoomStateChanged = { zoomed ->
                        if (page == pagerState.currentPage) {
                            isCurrentImageZoomed = zoomed
                        }
                    },
                )
            }

            val currentItem = visibleImages[pagerState.currentPage]
            val isCurrentSelected = currentItem.id in selectedIds

            // Top bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.TopCenter)
                    .background(Color.Black.copy(alpha = 0.65f))
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = {
                    previewImageItem = null
                    isCurrentImageZoomed = false
                }) {
                    Icon(Icons.Default.Close, contentDescription = "إغلاق", tint = Color.White)
                }
                Spacer(Modifier.width(8.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        currentItem.projectName,
                        color = Color.White,
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        "${pagerState.currentPage + 1} / ${visibleImages.size}  •  ${currentItem.file.name}",
                        color = Color.White.copy(alpha = 0.75f),
                        fontSize = 11.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            // Bottom bar (inside app bounds, never clipped)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.BottomCenter)
                    .background(Color.Black.copy(alpha = 0.75f))
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    "المحدد: ${selectedIds.size}",
                    color = Color.White,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = { cropTargetItem = currentItem },
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White),
                    ) {
                        Icon(Icons.Default.Crop, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("قص")
                    }
                    Button(
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (isCurrentSelected) Color(0xFF107C41) else MaterialTheme.colorScheme.primary
                        ),
                        onClick = {
                            selectedIds = if (isCurrentSelected) {
                                selectedIds - currentItem.id
                            } else {
                                selectedIds + currentItem.id
                            }
                        },
                    ) {
                        Icon(
                            if (isCurrentSelected) Icons.Default.CheckCircle else Icons.Default.RadioButtonUnchecked,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(if (isCurrentSelected) "محدد ✔" else "تحديد")
                    }
                }
            }
        }
    }

    if (showSettings) {
        SettingsDialog(
            prefs = prefs,
            onDismiss = { showSettings = false },
            onSaved = {
                SyncWorker.scheduleDaily(context, prefs)
                reloadLocal()
            },
        )
    }
}

@Composable
fun SettingsDialog(
    prefs: Prefs,
    onDismiss: () -> Unit,
    onSaved: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var clientId by remember { mutableStateOf(prefs.clientId) }
    var clientSecret by remember { mutableStateOf(prefs.clientSecret) }
    var driveFolder by remember { mutableStateOf(prefs.driveFolderName) }
    var retentionDays by remember { mutableStateOf(prefs.retentionDays.toString()) }
    var autoSync by remember { mutableStateOf(prefs.autoSyncEnabled) }
    var syncHour by remember { mutableStateOf(prefs.syncHour.toString()) }
    var syncMinute by remember { mutableStateOf(prefs.syncMinute.toString()) }
    var isConnected by remember { mutableStateOf(prefs.isConnected) }
    var authMsg by remember { mutableStateOf("") }
    var isAuthenticating by remember { mutableStateOf(false) }
    var showAdvancedOAuth by remember { mutableStateOf(false) }

    Dialog(onDismissRequest = onDismiss) {
        Card(shape = RoundedCornerShape(14.dp)) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text("إعدادات التطبيق", fontWeight = FontWeight.Bold, fontSize = 17.sp)

                OutlinedTextField(
                    value = driveFolder,
                    onValueChange = { driveFolder = it },
                    label = { Text("اسم المجلد في Google Drive") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = retentionDays,
                        onValueChange = { retentionDays = it.filter(Char::isDigit) },
                        label = { Text("حذف بعد (أيام)") },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                    OutlinedTextField(
                        value = syncHour,
                        onValueChange = { syncHour = it.filter(Char::isDigit) },
                        label = { Text("الساعة") },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                    OutlinedTextField(
                        value = syncMinute,
                        onValueChange = { syncMinute = it.filter(Char::isDigit) },
                        label = { Text("الدقيقة") },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = autoSync, onCheckedChange = { autoSync = it })
                    Text("تفعيل المزامنة اليومية التلقائية")
                }

                HorizontalDivider()
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text("حساب Google Drive", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                    TextButton(onClick = { showAdvancedOAuth = !showAdvancedOAuth }) {
                        Text(if (showAdvancedOAuth) "إخفاء المتقدمة" else "إعدادات متقدمة", fontSize = 11.sp)
                    }
                }

                if (showAdvancedOAuth) {
                    OutlinedTextField(
                        value = clientId,
                        onValueChange = { clientId = it },
                        label = { Text("Client ID") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = clientSecret,
                        onValueChange = { clientSecret = it },
                        label = { Text("Client Secret") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }

                if (authMsg.isNotBlank()) {
                    Text(authMsg, fontSize = 12.sp, color = MaterialTheme.colorScheme.primary)
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        enabled = !isAuthenticating,
                        onClick = {
                            prefs.clientId = clientId
                            prefs.clientSecret = clientSecret
                            scope.launch {
                                isAuthenticating = true
                                authMsg = "جاري فتح المتصفح..."
                                val res = DriveApi.authenticateWithLoopback(context, prefs)
                                isAuthenticating = false
                                isConnected = prefs.isConnected
                                authMsg = if (res.isSuccess) "✔ تم ربط الحساب بنجاح" else "✖ ${res.exceptionOrNull()?.message}"
                            }
                        },
                        modifier = Modifier.weight(1f),
                    ) {
                        Text(if (isConnected) "إعادة ربط الحساب" else "ربط Google Drive", fontSize = 12.sp)
                    }
                    if (isConnected) {
                        OutlinedButton(
                            onClick = {
                                prefs.clearAuth()
                                isConnected = false
                                authMsg = "تم فصل الحساب."
                            }
                        ) {
                            Text("فصل", fontSize = 12.sp)
                        }
                    }
                }

                OutlinedButton(
                    onClick = {
                        runCatching {
                            context.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("استثناء التطبيق من توفير البطارية (للمزامنة التلقائية)", fontSize = 11.sp)
                }

                var updateCheckMsg by remember { mutableStateOf("") }
                var foundRel by remember { mutableStateOf<ReleaseInfo?>(null) }
                var isChecking by remember { mutableStateOf(false) }
                var isManualDownloading by remember { mutableStateOf(false) }
                var manualPct by remember { mutableIntStateOf(0) }
                var manualMb by remember { mutableStateOf("0.0") }
                var manualApk by remember { mutableStateOf<File?>(null) }

                OutlinedButton(
                    enabled = !isChecking && !isManualDownloading,
                    onClick = {
                        scope.launch {
                            isChecking = true
                            updateCheckMsg = "جاري التحقق..."
                            val rel = AppUpdater.checkForUpdate()
                            isChecking = false
                            if (rel != null) {
                                foundRel = rel
                                updateCheckMsg = "يتوفر الإصدار v${rel.versionName}"
                            } else {
                                updateCheckMsg = "التطبيق محدث لآخر إصدار (v${BuildConfig.VERSION_NAME})"
                            }
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("التحقق من التحديثات (v${BuildConfig.VERSION_NAME})", fontSize = 11.sp)
                }

                if (updateCheckMsg.isNotBlank()) {
                    Text(updateCheckMsg, fontSize = 11.sp, color = MaterialTheme.colorScheme.primary)
                }

                if (isManualDownloading) {
                    if (manualPct in 0..100) {
                        LinearProgressIndicator(
                            progress = { manualPct / 100f },
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Text("جاري التحميل: $manualPct% ($manualMb MB)", fontSize = 11.sp)
                    } else {
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                        Text("جاري التحميل: $manualMb MB", fontSize = 11.sp)
                    }
                }

                if (foundRel != null && manualApk == null && !isManualDownloading) {
                    Button(
                        onClick = {
                            scope.launch {
                                isManualDownloading = true
                                manualPct = 0
                                manualMb = "0.0"
                                val apk = AppUpdater.downloadUpdate(context, foundRel!!.downloadUrl) { pct, bytes, _ ->
                                    manualPct = pct
                                    manualMb = String.format(java.util.Locale.US, "%.1f", bytes / (1024.0 * 1024.0))
                                }
                                isManualDownloading = false
                                if (apk != null) {
                                    manualApk = apk
                                    AppUpdater.installApk(context, apk)
                                } else {
                                    updateCheckMsg = "فشل التحميل، حاول مجدداً."
                                }
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("تحميل التحديث v${foundRel!!.versionName}")
                    }
                }

                if (manualApk != null && !isManualDownloading) {
                    Button(
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF107C41)),
                        onClick = { AppUpdater.installApk(context, manualApk!!) },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("تثبيت التحديث الآن ($manualMb MB)")
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                ) {
                    TextButton(onClick = onDismiss) { Text("إلغاء") }
                    Spacer(Modifier.width(8.dp))
                    Button(
                        onClick = {
                            prefs.clientId = clientId
                            prefs.clientSecret = clientSecret
                            prefs.driveFolderName = driveFolder.ifBlank { "مرفقات المشروع الرئيسية" }
                            prefs.retentionDays = retentionDays.toIntOrNull()?.coerceIn(1, 30) ?: 2
                            prefs.autoSyncEnabled = autoSync
                            prefs.syncHour = syncHour.toIntOrNull()?.coerceIn(0, 23) ?: 10
                            prefs.syncMinute = syncMinute.toIntOrNull()?.coerceIn(0, 59) ?: 0
                            onSaved()
                            onDismiss()
                        }
                    ) {
                        Text("حفظ")
                    }
                }
            }
        }
    }
}
