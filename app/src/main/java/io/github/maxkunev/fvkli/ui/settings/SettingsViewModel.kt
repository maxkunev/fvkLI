package io.github.maxkunev.fvkli.ui.settings

import android.app.Application
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import io.github.maxkunev.fvkli.data.LibraryBackupManager
import io.github.maxkunev.fvkli.data.LibraryRepository
import io.github.maxkunev.fvkli.models.ExportPreview
import io.github.maxkunev.fvkli.models.ExportPreviewPlaylist
import io.github.maxkunev.fvkli.models.ImportPreview
import io.github.maxkunev.fvkli.models.Playlist
import io.github.maxkunev.fvkli.models.Track
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import io.github.maxkunev.fvkli.data.DownloadQueueManager
import io.github.maxkunev.fvkli.models.EnqueueResult
import io.github.maxkunev.fvkli.data.UserPreferences
import io.github.maxkunev.fvkli.models.TrackSwipeAction
import io.github.maxkunev.fvkli.data.ImportStructureMode
import kotlinx.coroutines.flow.filterNotNull
import io.github.maxkunev.fvkli.models.TrackTransitionMode
import io.github.maxkunev.fvkli.data.YtDlpDownloader

enum class LegalDoc(val title: String, val body: String) {
    PRIVACY(
        title = "Privacy Policy",
        body = "fvkLI does not collect, store, or transmit personal data, usage analytics, or telemetry.\n\n" +
                "All downloaded audio files, cover art, and track metadata are stored locally on your device. " +
                "Network requests are made only directly to the media URLs you provide."
    ),
    TERMS(
        title = "Terms of Use",
        body = "fvkLI is provided as a personal offline audio player and media utility.\n\n" +
                "You are solely responsible for ensuring that you have the right to download and store any content, " +
                "and for complying with copyright laws and the terms of service of the source platforms."
    ),
    LICENSES(
        title = "Open Source Licenses",
        body = "fvkLI is open-source software licensed under the GNU General Public License v3.0 (GPL-3.0).\n\n" +
                "fvkLI uses the following open-source software:\n\n" +
                "• yt-dlp — The Unlicense\n" +
                "• FFmpeg — LGPL v2.1+ / GPL v2+\n" +
                "• youtubedl-android — GPL v3.0\n" +
                "• AndroidX Media3 (ExoPlayer) — Apache License 2.0\n" +
                "• Jetpack Compose — Apache License 2.0\n" +
                "• Coil — Apache License 2.0"
    )
}

data class SettingsUiState(
    val appVersion: String = "unknown",
    val libraryBytes: Long = 0L,
    val cacheBytes: Long = 0L,
    val activeLegalDoc: LegalDoc? = null,
    val exportPreview: ExportPreview? = null,
    val importPreview: ImportPreview? = null,
    val trackSwipeAction: TrackSwipeAction = TrackSwipeAction.NONE,
    val showSwipeActionDialog: Boolean = false,
    val verticalCoverSwipe: Boolean = false,
    val isRightHandedLayout: Boolean = true,
    val smartNormalization: Boolean = false,
    val beatGlowEnabled: Boolean = true,
    val coverVisualizerEnabled: Boolean = true,
    val trackTransitionMode: TrackTransitionMode = TrackTransitionMode.OFF,
    val showTransitionDialog: Boolean = false,
    val earpieceProximityEnabled: Boolean = false,
    val isUpdatingYtDlp: Boolean = false,
    val lastYtDlpUpdateMs: Long = 0L,
)

sealed interface SettingsEvent {
    data class ShowToast(val message: String, val isLong: Boolean = false) : SettingsEvent
    data class LaunchExportFileSaver(val suggestedFileName: String) : SettingsEvent
    data class ShareBackupJson(val jsonContent: String) : SettingsEvent
    data object ImportStarted : SettingsEvent
}

class SettingsViewModel(application: Application) : AndroidViewModel(application) {

    private val appContext = application.applicationContext
    private var pendingExportJson: String? = null
    private val userPrefs = UserPreferences(appContext)
    private val _uiState = MutableStateFlow(
        SettingsUiState(
            appVersion = resolveAppVersionLabel(),
            trackSwipeAction = userPrefs.trackSwipeAction,
            verticalCoverSwipe = userPrefs.verticalCoverSwipe,
            isRightHandedLayout = userPrefs.isRightHandedLayout,
            smartNormalization = userPrefs.smartNormalization,
            beatGlowEnabled = userPrefs.beatGlowEnabled,
            coverVisualizerEnabled = userPrefs.coverVisualizerEnabled,
            trackTransitionMode = userPrefs.trackTransitionMode,
            earpieceProximityEnabled = userPrefs.earpieceProximityEnabled,
            lastYtDlpUpdateMs = userPrefs.lastYtDlpUpdateMs,
        )
    )
    val uiState: StateFlow<SettingsUiState> = _uiState.asStateFlow()

    private val _events = MutableSharedFlow<SettingsEvent>(extraBufferCapacity = 8)


    val events: SharedFlow<SettingsEvent> = _events.asSharedFlow()

    init {
        viewModelScope.launch {
            UserPreferences.smartNormalizationFlow
                .filterNotNull()
                .collect { enabled ->
                    _uiState.update { it.copy(smartNormalization = enabled) }
                }
        }
    }

    fun setSmartNormalization(enabled: Boolean) {
        userPrefs.smartNormalization = enabled
        _uiState.update { it.copy(smartNormalization = enabled) }
    }
    fun setEarpieceProximityEnabled(enabled: Boolean) {
        userPrefs.earpieceProximityEnabled = enabled
        _uiState.update { it.copy(earpieceProximityEnabled = enabled) }
    }
    fun openTransitionDialog() {
        _uiState.update { it.copy(showTransitionDialog = true) }
    }

    fun dismissTransitionDialog() {
        _uiState.update { it.copy(showTransitionDialog = false) }
    }

    fun selectTrackTransitionMode(mode: TrackTransitionMode) {
        userPrefs.trackTransitionMode = mode
        _uiState.update {
            it.copy(
                trackTransitionMode = mode,
                showTransitionDialog = false
            )
        }
    }
    fun setBeatGlowEnabled(enabled: Boolean) {
        userPrefs.beatGlowEnabled = enabled
        _uiState.update { it.copy(beatGlowEnabled = enabled) }
    }

    fun setCoverVisualizerEnabled(enabled: Boolean) {
        userPrefs.coverVisualizerEnabled = enabled
        _uiState.update { it.copy(coverVisualizerEnabled = enabled) }
    }
    fun onScreenVisibilityChanged(visible: Boolean) {
        if (visible) {
            refreshCacheSize()
            _uiState.update { it.copy(lastYtDlpUpdateMs = userPrefs.lastYtDlpUpdateMs) }
        } else {
            _uiState.update {
                it.copy(
                    activeLegalDoc = null,
                    exportPreview = null,
                    importPreview = null,
                    showSwipeActionDialog = false,
                    showTransitionDialog = false,
                )
            }
        }
    }

    fun updateYtDlp() {
        if (_uiState.value.isUpdatingYtDlp) return
        _uiState.update { it.copy(isUpdatingYtDlp = true) }
        viewModelScope.launch {
            YtDlpDownloader.forceUpdate(appContext)
                .onSuccess { message ->
                    _uiState.update {
                        it.copy(
                            isUpdatingYtDlp = false,
                            lastYtDlpUpdateMs = userPrefs.lastYtDlpUpdateMs
                        )
                    }
                    emitToast(message)
                }
                .onFailure { err ->
                    _uiState.update { it.copy(isUpdatingYtDlp = false) }
                    emitToast(err.message ?: "Failed to update yt-dlp", isLong = true)
                }
        }
    }
    fun refreshLibrarySize(tracks: List<Track>) {
        viewModelScope.launch {
            val bytes = LibraryRepository.calculateLibraryBytes(tracks)
            _uiState.update { it.copy(libraryBytes = bytes) }
        }
    }

    private fun refreshCacheSize() {
        viewModelScope.launch {
            val bytes = LibraryRepository.calculateCacheBytes(appContext)
            _uiState.update { it.copy(cacheBytes = bytes) }
        }
    }

    fun clearCache() {
        viewModelScope.launch {
            val remainingBytes = LibraryRepository.clearCache(appContext)
            _uiState.update { it.copy(cacheBytes = remainingBytes) }
            emitToast("Cache cleared")
        }
    }

    fun openSwipeActionDialog() {
        _uiState.update { it.copy(showSwipeActionDialog = true) }
    }

    fun dismissSwipeActionDialog() {
        _uiState.update { it.copy(showSwipeActionDialog = false) }
    }

    fun selectTrackSwipeAction(action: TrackSwipeAction) {
        userPrefs.trackSwipeAction = action
        _uiState.update {
            it.copy(
                trackSwipeAction = action,
                showSwipeActionDialog = false
            )
        }
    }
    fun setVerticalCoverSwipe(enabled: Boolean) {
        userPrefs.verticalCoverSwipe = enabled
        _uiState.update { it.copy(verticalCoverSwipe = enabled) }
    }

    fun setRightHandedLayout(enabled: Boolean) {
        userPrefs.isRightHandedLayout = enabled
        _uiState.update { it.copy(isRightHandedLayout = enabled) }
    }
    fun openLegalDoc(doc: LegalDoc?) {
        _uiState.update { it.copy(activeLegalDoc = doc) }
    }

    fun openExportDialog(playlists: List<Playlist>, tracks: List<Track>) {
        viewModelScope.launch {
            val preview = withContext(Dispatchers.Default) {
                LibraryBackupManager.buildExportPreview(playlists, tracks)
            }
            _uiState.update { it.copy(exportPreview = preview) }
        }
    }

    fun dismissExportDialog() {
        _uiState.update { it.copy(exportPreview = null) }
    }

    fun saveExportToFile(
        selectedPlaylists: List<ExportPreviewPlaylist>,
        includeStandalone: Boolean
    ) {
        val standaloneTracks = _uiState.value.exportPreview?.standaloneExportable.orEmpty()
        _uiState.update { it.copy(exportPreview = null) }
        viewModelScope.launch {
            val json = withContext(Dispatchers.Default) {
                LibraryBackupManager.buildBackupJson(
                    selectedPlaylists = selectedPlaylists,
                    includeStandalone = includeStandalone,
                    standaloneTracks = standaloneTracks
                )
            }
            pendingExportJson = json
            _events.tryEmit(
                SettingsEvent.LaunchExportFileSaver(LibraryBackupManager.defaultBackupFileName())
            )
        }
    }

    fun onExportFileDestinationSelected(uri: Uri?) {
        val json = pendingExportJson
        pendingExportJson = null
        if (uri == null || json == null) return

        viewModelScope.launch {
            val ok = LibraryBackupManager.writeBackupToUri(appContext, uri, json)
            emitToast(if (ok) "Backup saved" else "Failed to save backup")
        }
    }

    fun shareExport(
        selectedPlaylists: List<ExportPreviewPlaylist>,
        includeStandalone: Boolean
    ) {
        val standaloneTracks = _uiState.value.exportPreview?.standaloneExportable.orEmpty()
        _uiState.update { it.copy(exportPreview = null) }
        viewModelScope.launch {
            val json = withContext(Dispatchers.Default) {
                LibraryBackupManager.buildBackupJson(
                    selectedPlaylists = selectedPlaylists,
                    includeStandalone = includeStandalone,
                    standaloneTracks = standaloneTracks
                )
            }
            _events.tryEmit(SettingsEvent.ShareBackupJson(json))
        }
    }

    fun canStartImport(): Boolean = true

    fun onImportFileSelected(uri: Uri?, playlists: List<Playlist>, tracks: List<Track>) {
        if (uri == null) return
        viewModelScope.launch {
            LibraryBackupManager.parseImportJson(
                context = appContext,
                uri = uri,
                existingPlaylists = playlists,
                existingTracks = tracks
            ).onSuccess { parsed ->
                _uiState.update { it.copy(importPreview = parsed) }
            }.onFailure { err ->
                emitToast(err.message ?: "Invalid backup file", isLong = true)
            }
        }
    }

    fun dismissImportDialog() {
        _uiState.update { it.copy(importPreview = null) }
    }

    fun confirmImport(
        selectedPlaylistNames: Set<String>,
        includeStandalone: Boolean,
        structureMode: ImportStructureMode = ImportStructureMode.KeepOriginal
    ) {
        val preview = _uiState.value.importPreview ?: return
        val queue = LibraryBackupManager.buildImportQueue(
            preview = preview,
            selectedPlaylistNames = selectedPlaylistNames,
            includeStandalone = includeStandalone,
            structureMode = structureMode
        )
        _uiState.update { it.copy(importPreview = null) }
        if (queue.isEmpty()) return

        viewModelScope.launch {
            when (DownloadQueueManager.enqueueImportBatch(appContext, queue)) {
                is EnqueueResult.Enqueued -> {
                    _events.tryEmit(SettingsEvent.ImportStarted)
                    emitToast("Added ${queue.size} tracks to download queue")
                }
                EnqueueResult.QueueFull -> {
                    emitToast("Queue limit reached (100). Wait or clear failed items.")
                }
                else -> {
                    emitToast("Failed to start import")
                }
            }
        }
    }

    private fun emitToast(message: String, isLong: Boolean = false) {
        _events.tryEmit(SettingsEvent.ShowToast(message, isLong))
    }

    private fun resolveAppVersionLabel(): String {
        return runCatching {
            val packageInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                appContext.packageManager.getPackageInfo(
                    appContext.packageName,
                    PackageManager.PackageInfoFlags.of(0)
                )
            } else {
                @Suppress("DEPRECATION")
                appContext.packageManager.getPackageInfo(appContext.packageName, 0)
            }
            val versionName = packageInfo.versionName ?: "0.1.0"
            val versionCode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                packageInfo.longVersionCode
            } else {
                @Suppress("DEPRECATION")
                packageInfo.versionCode.toLong()
            }
            "v$versionName ($versionCode)"
        }.getOrDefault("unknown")
    }
}