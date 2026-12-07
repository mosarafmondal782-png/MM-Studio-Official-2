package com.example.ui

import android.content.Context
import android.net.Uri
import android.webkit.WebView
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.R
import com.example.data.EditableCodeFile
import com.example.data.WallpaperEntity
import com.example.data.WallpaperRepository
import com.example.wallpaper.StaticWallpaperTarget
import com.example.wallpaper.WallpaperApplier
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class StudioTab {
    LIBRARY,
    GUIDE
}

sealed interface AppScreen {
    data object Studio : AppScreen
    data class Preview(val wallpaperId: String) : AppScreen
    data class CodeEditor(val wallpaperId: String) : AppScreen
}

data class ZipPaperUiState(
    val wallpapers: List<WallpaperEntity> = emptyList(),
    val activeLiveId: String? = null,
    val screen: AppScreen = AppScreen.Studio,
    val selectedTab: StudioTab = StudioTab.LIBRARY,
    val previewRevision: Long = 1L,
    val isBusy: Boolean = false,
    val busyMessage: String? = null,
    val snackbarMessage: String? = null,
    val editorFiles: List<EditableCodeFile> = emptyList(),
    val selectedEditorFile: String? = null,
    val editorContent: String = "",
    val isEditorLoading: Boolean = false,
    val isEditorDirty: Boolean = false
) {
    fun currentWallpaper(id: String): WallpaperEntity? = wallpapers.firstOrNull { it.id == id }
}

class ZipPaperViewModel(
    private val repository: WallpaperRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow(
        ZipPaperUiState(activeLiveId = repository.getActiveLiveWallpaperId())
    )
    val uiState: StateFlow<ZipPaperUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            repository.ensureBuiltInTemplatesSeeded()
            _uiState.update { it.copy(activeLiveId = repository.getActiveLiveWallpaperId()) }
        }
        viewModelScope.launch {
            repository.allWallpapers.collect { list ->
                _uiState.update { state ->
                    state.copy(
                        wallpapers = list,
                        activeLiveId = repository.getActiveLiveWallpaperId()
                    )
                }
            }
        }
    }

    fun selectTab(tab: StudioTab) {
        _uiState.update { it.copy(selectedTab = tab) }
    }

    fun openPreview(wallpaperId: String) {
        _uiState.update {
            it.copy(
                screen = AppScreen.Preview(wallpaperId),
                previewRevision = System.currentTimeMillis()
            )
        }
    }

    fun openCodeEditor(wallpaper: WallpaperEntity) {
        _uiState.update {
            it.copy(
                screen = AppScreen.CodeEditor(wallpaper.id),
                isEditorLoading = true,
                isEditorDirty = false
            )
        }
        viewModelScope.launch {
            val files = repository.listEditableFiles(wallpaper)
            val defaultFile = files.firstOrNull { it.relativePath == wallpaper.entryFile }
                ?: files.firstOrNull()
            if (defaultFile == null) {
                _uiState.update {
                    it.copy(
                        editorFiles = emptyList(),
                        selectedEditorFile = null,
                        editorContent = "",
                        isEditorLoading = false
                    )
                }
                return@launch
            }
            val text = repository.readCodeFile(wallpaper, defaultFile.relativePath).getOrDefault("")
            _uiState.update {
                it.copy(
                    editorFiles = files,
                    selectedEditorFile = defaultFile.relativePath,
                    editorContent = text,
                    isEditorLoading = false,
                    isEditorDirty = false
                )
            }
        }
    }

    fun selectEditorFile(wallpaper: WallpaperEntity, relativePath: String) {
        _uiState.update { it.copy(isEditorLoading = true) }
        viewModelScope.launch {
            val text = repository.readCodeFile(wallpaper, relativePath).getOrDefault("")
            _uiState.update {
                it.copy(
                    selectedEditorFile = relativePath,
                    editorContent = text,
                    isEditorLoading = false,
                    isEditorDirty = false
                )
            }
        }
    }

    fun updateEditorContent(content: String) {
        _uiState.update { it.copy(editorContent = content, isEditorDirty = true) }
    }

    fun saveEditorFile(context: Context, wallpaper: WallpaperEntity, returnToPreview: Boolean) {
        val targetPath = _uiState.value.selectedEditorFile ?: return
        val content = _uiState.value.editorContent
        viewModelScope.launch {
            val result = repository.saveCodeFile(wallpaper, targetPath, content)
            result.onSuccess {
                _uiState.update { state ->
                    state.copy(
                        isEditorDirty = false,
                        previewRevision = System.currentTimeMillis(),
                        screen = if (returnToPreview) AppScreen.Preview(wallpaper.id) else state.screen,
                        snackbarMessage = context.getString(R.string.code_saved_msg)
                    )
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(snackbarMessage = err.localizedMessage ?: "কোড সংরক্ষণ করা যায়নি")
                }
            }
        }
    }

    fun importZipUri(context: Context, uri: Uri) {
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isBusy = true,
                    busyMessage = context.getString(R.string.importing_zip_label)
                )
            }
            val result = repository.importZip(uri)
            result.onSuccess { entity ->
                _uiState.update {
                    it.copy(
                        isBusy = false,
                        busyMessage = null,
                        screen = AppScreen.Preview(entity.id),
                        previewRevision = System.currentTimeMillis(),
                        snackbarMessage = context.getString(R.string.import_success_msg, entity.title)
                    )
                }
            }.onFailure { err ->
                val detail = err.localizedMessage ?: "অজানা ত্রুটি"
                _uiState.update {
                    it.copy(
                        isBusy = false,
                        busyMessage = null,
                        snackbarMessage = context.getString(R.string.import_error_generic, detail)
                    )
                }
            }
        }
    }

    fun createNewCodeWallpaper(title: String) {
        viewModelScope.launch {
            val entity = repository.createCustomCodePackage(title)
            openCodeEditor(entity)
        }
    }

    fun activateLiveWallpaper(context: Context, wallpaper: WallpaperEntity) {
        repository.markAsActiveLiveWallpaper(wallpaper)
        _uiState.update { it.copy(activeLiveId = wallpaper.id) }
        val result = WallpaperApplier.launchLiveWallpaperPicker(context)
        val msg = if (result.isSuccess) {
            context.getString(R.string.live_set_launched)
        } else {
            context.getString(R.string.live_set_error)
        }
        _uiState.update { it.copy(snackbarMessage = msg) }
    }

    fun applyStaticWallpaper(
        context: Context,
        webView: WebView?,
        target: StaticWallpaperTarget
    ) {
        if (webView == null) {
            _uiState.update {
                it.copy(snackbarMessage = context.getString(R.string.static_set_error, "প্রিভিউ প্রস্তুত নয়"))
            }
            return
        }
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isBusy = true,
                    busyMessage = context.getString(R.string.applying_wallpaper_label)
                )
            }
            val result = WallpaperApplier.applyStaticWallpaperFromWebView(context, webView, target)
            result.onSuccess {
                _uiState.update {
                    it.copy(
                        isBusy = false,
                        busyMessage = null,
                        snackbarMessage = context.getString(R.string.static_set_success)
                    )
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        isBusy = false,
                        busyMessage = null,
                        snackbarMessage = context.getString(
                            R.string.static_set_error,
                            err.localizedMessage ?: "ত্রুটি"
                        )
                    )
                }
            }
        }
    }

    fun exportPackageToZip(context: Context, uri: Uri, wallpaper: WallpaperEntity?) {
        viewModelScope.launch {
            val result = repository.exportSampleZip(uri, wallpaper?.folderPath)
            val msg = if (result.isSuccess) {
                context.getString(R.string.export_success_msg)
            } else {
                context.getString(R.string.export_error_msg)
            }
            _uiState.update { it.copy(snackbarMessage = msg) }
        }
    }

    fun deleteWallpaper(wallpaper: WallpaperEntity) {
        viewModelScope.launch {
            repository.deleteWallpaper(wallpaper)
            _uiState.update { state ->
                val resetScreen = when (val s = state.screen) {
                    is AppScreen.Preview -> if (s.wallpaperId == wallpaper.id) AppScreen.Studio else s
                    is AppScreen.CodeEditor -> if (s.wallpaperId == wallpaper.id) AppScreen.Studio else s
                    AppScreen.Studio -> AppScreen.Studio
                }
                state.copy(
                    screen = resetScreen,
                    activeLiveId = repository.getActiveLiveWallpaperId()
                )
            }
        }
    }

    fun triggerPreviewReload() {
        _uiState.update { it.copy(previewRevision = System.currentTimeMillis()) }
    }

    fun navigateBack() {
        _uiState.update { state ->
            val next = when (val s = state.screen) {
                is AppScreen.CodeEditor -> AppScreen.Preview(s.wallpaperId)
                is AppScreen.Preview -> AppScreen.Studio
                AppScreen.Studio -> AppScreen.Studio
            }
            state.copy(screen = next, previewRevision = System.currentTimeMillis())
        }
    }

    fun consumeSnackbar() {
        _uiState.update { it.copy(snackbarMessage = null) }
    }

    class Factory(private val repository: WallpaperRepository) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return ZipPaperViewModel(repository) as T
        }
    }
}
