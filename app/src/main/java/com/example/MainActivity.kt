package com.example

import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.data.ActiveWallpaperPrefs
import com.example.data.AppDatabase
import com.example.data.WallpaperEntity
import com.example.data.WallpaperRepository
import com.example.data.ZipWallpaperExtractor
import com.example.ui.AppScreen
import com.example.ui.CodeEditorScreen
import com.example.ui.StudioHomeScreen
import com.example.ui.WallpaperPreviewScreen
import com.example.ui.ZipPaperViewModel
import com.example.ui.theme.ZipPaperTheme

class MainActivity : ComponentActivity() {

    private val repository by lazy {
        val db = AppDatabase.getInstance(applicationContext)
        WallpaperRepository(
            dao = db.wallpaperDao(),
            extractor = ZipWallpaperExtractor(applicationContext),
            activePrefs = ActiveWallpaperPrefs(applicationContext)
        )
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT)
        )
        setContent {
            ZipPaperTheme(darkTheme = true) {
                val vm: ZipPaperViewModel = viewModel(
                    factory = ZipPaperViewModel.Factory(repository)
                )
                ZipPaperAppRoot(viewModel = vm)
            }
        }
    }
}

@Composable
private fun ZipPaperAppRoot(viewModel: ZipPaperViewModel) {
    val context = LocalContext.current
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    var pendingExportWallpaper by remember { mutableStateOf<WallpaperEntity?>(null) }

    // Zero-permission Storage Access Framework ZIP picker
    val zipPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            viewModel.importZipUri(context, uri)
        }
    }

    // Zero-permission Storage Access Framework ZIP exporter
    val zipExportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/zip")
    ) { uri ->
        if (uri != null) {
            viewModel.exportPackageToZip(context, uri, pendingExportWallpaper)
        }
        pendingExportWallpaper = null
    }

    LaunchedEffect(uiState.snackbarMessage) {
        val message = uiState.snackbarMessage
        if (message != null) {
            snackbarHostState.showSnackbar(message)
            viewModel.consumeSnackbar()
        }
    }

    val launchZipPicker = {
        zipPickerLauncher.launch(
            arrayOf(
                "application/zip",
                "application/x-zip-compressed",
                "application/octet-stream"
            )
        )
    }

    Box(modifier = Modifier.fillMaxSize()) {
        AnimatedContent(
            targetState = uiState.screen,
            transitionSpec = { fadeIn() togetherWith fadeOut() },
            label = "screen_transition"
        ) { screen ->
            when (screen) {
                AppScreen.Studio -> {
                    StudioHomeScreen(
                        uiState = uiState,
                        snackbarHostState = snackbarHostState,
                        onSelectTab = viewModel::selectTab,
                        onUploadZipClick = launchZipPicker,
                        onCreateCodePackage = viewModel::createNewCodeWallpaper,
                        onExportSampleZip = {
                            pendingExportWallpaper = null
                            zipExportLauncher.launch("zippaper_sample_aurora.zip")
                        },
                        onOpenPreview = { viewModel.openPreview(it.id) },
                        onOpenCodeEditor = { viewModel.openCodeEditor(it) }
                    )
                }

                is AppScreen.Preview -> {
                    val wallpaper = uiState.currentWallpaper(screen.wallpaperId)
                    if (wallpaper == null) {
                        LaunchedEffect(Unit) { viewModel.navigateBack() }
                    } else {
                        WallpaperPreviewScreen(
                            wallpaper = wallpaper,
                            revision = uiState.previewRevision,
                            snackbarHostState = snackbarHostState,
                            onBack = viewModel::navigateBack,
                            onReload = viewModel::triggerPreviewReload,
                            onOpenCodeEditor = { viewModel.openCodeEditor(wallpaper) },
                            onSetLiveWallpaper = {
                                viewModel.activateLiveWallpaper(context, wallpaper)
                            },
                            onApplyStaticWallpaper = { webView, target ->
                                viewModel.applyStaticWallpaper(context, webView, target)
                            },
                            onExportZip = {
                                pendingExportWallpaper = wallpaper
                                val exportName = wallpaper.sourceFileName.let {
                                    if (it.endsWith(".zip", ignoreCase = true)) it else "$it.zip"
                                }
                                zipExportLauncher.launch(exportName)
                            },
                            onDeleteWallpaper = { viewModel.deleteWallpaper(wallpaper) }
                        )
                    }
                }

                is AppScreen.CodeEditor -> {
                    val wallpaper = uiState.currentWallpaper(screen.wallpaperId)
                    if (wallpaper == null) {
                        LaunchedEffect(Unit) { viewModel.navigateBack() }
                    } else {
                        CodeEditorScreen(
                            wallpaper = wallpaper,
                            files = uiState.editorFiles,
                            selectedFile = uiState.selectedEditorFile,
                            content = uiState.editorContent,
                            isLoading = uiState.isEditorLoading,
                            isDirty = uiState.isEditorDirty,
                            snackbarHostState = snackbarHostState,
                            onBack = viewModel::navigateBack,
                            onSelectFile = { rel -> viewModel.selectEditorFile(wallpaper, rel) },
                            onContentChange = viewModel::updateEditorContent,
                            onSaveAndPreview = {
                                viewModel.saveEditorFile(
                                    context = context,
                                    wallpaper = wallpaper,
                                    returnToPreview = true
                                )
                            }
                        )
                    }
                }
            }
        }

        // Busy overlay during ZIP extraction or WallpaperManager bitmap processing
        if (uiState.isBusy) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(androidx.compose.ui.graphics.Color(0x99060912)),
                contentAlignment = Alignment.Center
            ) {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.surface,
                    tonalElevation = 8.dp
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 28.dp, vertical = 22.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                        if (!uiState.busyMessage.isNullOrBlank()) {
                            Spacer(modifier = Modifier.height(14.dp))
                            Text(
                                text = uiState.busyMessage!!,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
            }
        }
    }
}
