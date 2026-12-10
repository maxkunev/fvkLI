package com.example.fvkli.ui.library

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.fvkli.data.DownloadQueueManager
import com.example.fvkli.data.LibraryRepository
import com.example.fvkli.data.LibrarySnapshot
import com.example.fvkli.data.LocalMediaImporter
import com.example.fvkli.data.UserPreferences
import com.example.fvkli.models.DownloadQueueState
import com.example.fvkli.models.EnqueueResult
import com.example.fvkli.models.Playlist
import com.example.fvkli.models.SortOption
import com.example.fvkli.models.Track
import com.example.fvkli.player.AudioPlayer
import com.example.fvkli.player.PlaybackState
import com.example.fvkli.ui.components.TrackAnchor
import com.example.fvkli.ui.library.playlist.PlaylistAnchor
import com.example.fvkli.ui.library.playlist.PlaylistShelfAnchor
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import com.example.fvkli.models.TrackSwipeAction
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import com.example.fvkli.models.TrackAudioEffects

class LibraryViewModel(application: Application) : AndroidViewModel(application) {

    private val appContext = application.applicationContext
    private val userPrefs = UserPreferences(appContext)

    private var highlightJob: Job? = null
    val playbackState: StateFlow<PlaybackState> = AudioPlayer.playbackState
    val downloadQueueState: StateFlow<DownloadQueueState> = DownloadQueueManager.state

    private val _uiState = MutableStateFlow(
        LibraryUiState(
            isGridView = userPrefs.isGridView,
            sortOption = userPrefs.sortOption,
            sortAscending = userPrefs.sortAscending,
            trackSwipeAction = userPrefs.trackSwipeAction,
            verticalCoverSwipe = userPrefs.verticalCoverSwipe,
            isRightHandedLayout = userPrefs.isRightHandedLayout,
            smartNormalization = userPrefs.smartNormalization,
            beatGlowEnabled = userPrefs.beatGlowEnabled,
            coverVisualizerEnabled = userPrefs.coverVisualizerEnabled
        )
    )
    val uiState: StateFlow<LibraryUiState> = _uiState.asStateFlow()

    private val _events = MutableSharedFlow<LibraryEvent>(extraBufferCapacity = 8)
    val events: SharedFlow<LibraryEvent> = _events.asSharedFlow()

    private var lastHandledTick = 0
    private var hasLoadedLibrary = false
    private var hasRestoredSession = false

    init {
        viewModelScope.launch {
            AudioPlayer.playbackState.collect { pb ->
                if (pb.isConnected && hasLoadedLibrary && !hasRestoredSession) {
                    restoreSessionIfNeeded()
                }
            }
        }
        viewModelScope.launch {
            DownloadQueueManager.initialize(appContext)
        }
        viewModelScope.launch {
            UserPreferences.trackSwipeActionFlow
                .filterNotNull()
                .collect { action ->
                    updateState { it.copy(trackSwipeAction = action) }
                }
        }
        viewModelScope.launch {
            UserPreferences.verticalCoverSwipeFlow
                .filterNotNull()
                .collect { enabled ->
                    updateState { it.copy(verticalCoverSwipe = enabled) }
                }
        }
        viewModelScope.launch {
            UserPreferences.isRightHandedLayoutFlow
                .filterNotNull()
                .collect { enabled ->
                    updateState { it.copy(isRightHandedLayout = enabled) }
                }
        }
        viewModelScope.launch {
            UserPreferences.smartNormalizationFlow
                .filterNotNull()
                .collect { enabled ->
                    updateState { it.copy(smartNormalization = enabled) }
                    AudioPlayer.setSmartNormalizationEnabled(appContext, enabled)
                }
        }
        viewModelScope.launch {
            UserPreferences.beatGlowEnabledFlow
                .filterNotNull()
                .collect { enabled ->
                    updateState { it.copy(beatGlowEnabled = enabled) }
                }
        }
        viewModelScope.launch {
            UserPreferences.coverVisualizerEnabledFlow
                .filterNotNull()
                .collect { enabled ->
                    updateState { it.copy(coverVisualizerEnabled = enabled) }
                }
        }
        refreshLibrary()
        observeDownloads()
    }

    private fun observeDownloads() {
        viewModelScope.launch {
            DownloadQueueManager.state.collect { queue ->
                if (queue.libraryUpdateTick > lastHandledTick) {
                    lastHandledTick = queue.libraryUpdateTick
                    refreshLibrary()
                }
            }
        }
    }

    fun toggleSmartNormalization() {
        userPrefs.smartNormalization = !_uiState.value.smartNormalization
    }
    private fun updateState(transform: (LibraryUiState) -> LibraryUiState) {
        _uiState.update { prev ->
            val next = transform(prev)
            val tracksChanged = next.tracks !== prev.tracks
            val viewChanged = tracksChanged ||
                    next.activePlaylistId != prev.activePlaylistId ||
                    next.showAllTracks != prev.showAllTracks ||
                    next.sortOption != prev.sortOption ||
                    next.sortAscending != prev.sortAscending

            if (!viewChanged) {
                next
            } else {
                val byPlaylist = if (tracksChanged) {
                    next.tracks.filter { it.playlistId != null }.groupBy { it.playlistId!! }
                } else {
                    next.tracksByPlaylist
                }
                val filtered = when {
                    next.activePlaylistId != null ->
                        next.tracks.filter { it.playlistId == next.activePlaylistId }
                    next.showAllTracks ->
                        next.tracks
                    else ->
                        next.tracks.filter { it.playlistId == null }
                }
                next.copy(
                    tracksByPlaylist = byPlaylist,
                    sortedTracks = sortTrackList(filtered, next.sortOption, next.sortAscending)
                )
            }
        }
    }

    private fun sortTrackList(
        list: List<Track>,
        option: SortOption,
        ascending: Boolean
    ): List<Track> = when (option) {
        SortOption.DATE -> if (ascending) {
            list.sortedBy { it.createdAt }
        } else {
            list.sortedByDescending { it.createdAt }
        }
        SortOption.NAME -> if (ascending) {
            list.sortedBy { it.title.lowercase() }
        } else {
            list.sortedByDescending { it.title.lowercase() }
        }
    }

    private fun applyLibrarySnapshot(snapshot: LibrarySnapshot) {
        updateState { state ->
            val keepActivePlaylist = state.activePlaylistId != null &&
                    snapshot.playlists.any { it.id == state.activePlaylistId }
            val validPlaybackScope = when (val scope = state.playbackScope) {
                is PlaybackScope.Playlist -> if (snapshot.playlists.any { it.id == scope.playlistId }) {
                    scope
                } else {
                    PlaybackScope.LooseTracks
                }
                else -> scope
            }
            state.copy(
                tracks = snapshot.tracks,
                playlists = snapshot.playlists,
                activePlaylistId = if (keepActivePlaylist) state.activePlaylistId else null,
                showAllTracks = if (snapshot.playlists.isEmpty()) false else state.showAllTracks,
                showExpandedPlaylists = if (snapshot.playlists.size <= 3) false else state.showExpandedPlaylists,
                playbackScope = validPlaybackScope,
                selectedTrackIds = state.selectedTrackIds.filter { id ->
                    snapshot.tracks.any { it.id == id }
                }.toSet(),
                selectedPlaylistIds = state.selectedPlaylistIds.filter { id ->
                    snapshot.playlists.any { it.id == id }
                }.toSet()
            )
        }
        AudioPlayer.syncTrackEffects(snapshot.tracks)
        hasLoadedLibrary = true
        if (playbackState.value.isConnected && !hasRestoredSession) {
            restoreSessionIfNeeded()
        } else {
            syncQueueWithCurrentOrder()
        }
    }

    private fun syncQueueWithCurrentOrder() {
        val state = _uiState.value
        val pb = playbackState.value
        val curId = pb.currentTrackId ?: return
        val playing = state.tracks.find { it.id == curId } ?: return
        val scopeTracks = when (val scope = state.playbackScope) {
            PlaybackScope.AllTracks -> state.tracks
            PlaybackScope.LooseTracks -> state.tracks.filter { it.playlistId == null }
            is PlaybackScope.Playlist -> state.tracks.filter { it.playlistId == scope.playlistId }
        }
        val effectiveTracks = if (pb.isPlayingFromManualQueue || scopeTracks.any { it.id == curId }) {
            scopeTracks
        } else {
            state.tracks.filter { it.playlistId == playing.playlistId }
        }
        val sortedScope = sortTrackList(
            list = effectiveTracks,
            option = state.sortOption,
            ascending = state.sortAscending
        )
        AudioPlayer.updateQueueAroundCurrent(sortedScope)
    }

    fun refreshLibrary() {
        viewModelScope.launch {
            applyLibrarySnapshot(LibraryRepository.loadLibrary(appContext))
        }
    }

    private fun emitToast(message: String) {
        _events.tryEmit(LibraryEvent.ShowToast(message))
    }

    private fun emitShare(tracks: List<Track>) {
        if (tracks.isNotEmpty()) {
            _events.tryEmit(LibraryEvent.ShareTracks(tracks))
        }
    }

    // --- Навигация и настройки отображения ---

    fun openPlaylist(playlistId: String?) = updateState { it.copy(activePlaylistId = playlistId) }

    fun toggleGridView() {
        val next = !_uiState.value.isGridView
        userPrefs.isGridView = next
        updateState { it.copy(isGridView = next) }
    }

    fun selectSortOption(clickedOption: SortOption) {
        val prev = _uiState.value
        val nextOption: SortOption
        val nextAscending: Boolean
        if (prev.sortOption == clickedOption) {
            nextOption = prev.sortOption
            nextAscending = !prev.sortAscending
        } else {
            nextOption = clickedOption
            nextAscending = (clickedOption == SortOption.NAME)
        }
        userPrefs.sortOption = nextOption
        userPrefs.sortAscending = nextAscending
        updateState { it.copy(sortOption = nextOption, sortAscending = nextAscending) }
        syncQueueWithCurrentOrder()
    }

    fun setSettingsVisible(visible: Boolean) = updateState { it.copy(showSettingsScreen = visible) }
    fun setDownloadsVisible(visible: Boolean) = updateState { it.copy(showDownloadsScreen = visible) }
    fun setPlayerVisible(visible: Boolean) = updateState { it.copy(showPlayerScreen = visible) }
    fun setAddMenuVisible(visible: Boolean) = updateState { it.copy(showAddMenu = visible) }
    fun setSortMenuVisible(visible: Boolean) = updateState { it.copy(showSortMenu = visible) }

    fun openDownloadsFromNotification() = updateState {
        it.copy(
            showSettingsScreen = false,
            showPlayerScreen = false,
            showAddMenu = false,
            showSortMenu = false,
            showExpandedPlaylists = false,
            activeDialog = null,
            showDownloadsScreen = true,
            showSearchScreen = false,
            showQueueScreen = false
        )
    }

    fun openExpandedPlaylists(anchor: PlaylistShelfAnchor) {
        if (!_uiState.value.isTrackSelectionMode) {
            updateState {
                it.copy(expandedPlaylistsAnchor = anchor, showExpandedPlaylists = true)
            }
        }
    }

    fun dismissExpandedPlaylists() = updateState { it.copy(showExpandedPlaylists = false) }

    fun clearSelection() = updateState {
        it.copy(selectedTrackIds = emptySet(), selectedPlaylistIds = emptySet())
    }


    fun onTrackClick(track: Track) {
        val state = _uiState.value
        if (state.isPlaylistSelectionMode) return
        if (state.isTrackSelectionMode) {
            val next = if (track.id in state.selectedTrackIds) {
                state.selectedTrackIds - track.id
            } else {
                state.selectedTrackIds + track.id
            }
            updateState { it.copy(selectedTrackIds = next) }
        } else {
            val scope = state.currentViewScope
            val isSameTrackDifferentScope =
                playbackState.value.currentTrackId == track.id && scope != state.playbackScope

            updateState { it.copy(playbackScope = scope) }
            persistPlaybackScope(scope)
            if (isSameTrackDifferentScope) {
                AudioPlayer.updateQueueAroundCurrent(
                    newTracks = state.sortedTracks,
                    promoteCurrentToBase = true
                )
                if (!playbackState.value.isPlaying) {
                    AudioPlayer.togglePlayPause()
                }
            } else {
                AudioPlayer.playFromList(state.sortedTracks, track)
            }
        }
    }

    fun onTrackLongClick(track: Track, anchor: TrackAnchor) {
        if (!_uiState.value.isSelectionMode) {
            updateState { it.copy(contextMenuTrack = track, contextMenuAnchor = anchor) }
        }
    }
    fun onTrackSwipeAction(track: Track) {
        val state = _uiState.value
        if (state.isSelectionMode || state.isGridView) return

        when (state.trackSwipeAction) {
            TrackSwipeAction.NONE -> Unit
            TrackSwipeAction.DELETE -> openDeleteTrackDialog(track)
            TrackSwipeAction.QUEUE -> addToQueue(track)
            TrackSwipeAction.SHARE -> shareTrack(track)
            TrackSwipeAction.PLAYLIST -> {
                if (track.playlistId != null) {
                    requestRemoveFromPlaylist(track)
                } else {
                    openPlaylistPicker(listOf(track.id))
                }
            }
            TrackSwipeAction.EDIT -> openEditTrackDialog(track)
        }
    }

    fun dismissTrackContextMenu() = updateState { it.copy(contextMenuTrack = null) }

    fun startTrackSelection(track: Track) = updateState {
        it.copy(selectedTrackIds = setOf(track.id))
    }

    fun onPlaylistClick(playlist: Playlist, fromExpandedOverlay: Boolean = false) {
        val state = _uiState.value
        if (state.isPlaylistSelectionMode) {
            val next = if (playlist.id in state.selectedPlaylistIds) {
                state.selectedPlaylistIds - playlist.id
            } else {
                state.selectedPlaylistIds + playlist.id
            }
            updateState { it.copy(selectedPlaylistIds = next) }
        } else if (!state.isTrackSelectionMode) {
            updateState {
                it.copy(
                    showExpandedPlaylists = if (fromExpandedOverlay) false else it.showExpandedPlaylists,
                    activePlaylistId = playlist.id
                )
            }
        }
    }

    fun onPlaylistLongClick(playlist: Playlist, anchor: PlaylistAnchor) {
        if (!_uiState.value.isSelectionMode) {
            updateState { it.copy(contextMenuPlaylist = playlist, playlistMenuAnchor = anchor) }
        }
    }

    fun dismissPlaylistContextMenu() = updateState { it.copy(contextMenuPlaylist = null) }

    fun startPlaylistSelection(playlist: Playlist) = updateState {
        it.copy(selectedPlaylistIds = setOf(playlist.id))
    }


    fun openAddLinkDialog() {
        updateState {
            it.copy(
                addLinkUrl = "",
                downloadTargetPlaylistId = it.activePlaylistId,
                isCreatingDownloadPlaylist = false,
                newDownloadPlaylistName = "",
                activeDialog = LibraryDialog.AddLink
            )
        }
    }

    fun onAddLinkUrlChange(url: String) = updateState { it.copy(addLinkUrl = url) }

    fun onDownloadTargetPlaylistChange(playlistId: String?) = updateState {
        it.copy(
            downloadTargetPlaylistId = playlistId,
            isCreatingDownloadPlaylist = false,
            newDownloadPlaylistName = ""
        )
    }

    fun onSelectCreateDownloadPlaylist() = updateState {
        it.copy(
            downloadTargetPlaylistId = null,
            isCreatingDownloadPlaylist = true
        )
    }

    fun onNewDownloadPlaylistNameChange(name: String) = updateState {
        it.copy(newDownloadPlaylistName = name)
    }

    fun submitAddLink() {
        val state = _uiState.value
        val url = state.addLinkUrl.trim()
        if (url.isBlank()) return

        val targetPlaylistId: String?
        val targetPlaylistName: String?

        if (state.isCreatingDownloadPlaylist) {
            val trimmedName = state.newDownloadPlaylistName.trim()
            if (trimmedName.isBlank()) return
            val existing = state.playlists.find { it.name.equals(trimmedName, ignoreCase = true) }
            targetPlaylistId = existing?.id
            targetPlaylistName = existing?.name ?: trimmedName
        } else {
            targetPlaylistId = state.downloadTargetPlaylistId
            targetPlaylistName = state.playlists.find { it.id == targetPlaylistId }?.name
        }

        updateState {
            it.copy(
                activeDialog = null,
                addLinkUrl = "",
                isCreatingDownloadPlaylist = false,
                newDownloadPlaylistName = ""
            )
        }

        viewModelScope.launch {
            val res = DownloadQueueManager.enqueueUrl(
                context = appContext,
                rawUrl = url,
                targetPlaylistId = targetPlaylistId,
                targetPlaylistName = targetPlaylistName
            )
            when (res) {
                is EnqueueResult.Enqueued -> {
                    val activeCount = DownloadQueueManager.state.value.activeAndQueuedCount
                    val msg = if (activeCount > 1) {
                        "Added to queue ($activeCount)"
                    } else {
                        "Downloading in background..."
                    }
                    emitToast(msg)
                }
                EnqueueResult.AlreadyInLibrary -> emitToast("Already in library")
                EnqueueResult.AlreadyInQueue -> emitToast("Already in download queue")
                EnqueueResult.QueueFull -> emitToast("Queue limit reached (100). Wait or clear failed items.")
                EnqueueResult.Empty -> emitToast("Invalid link")
            }
        }
    }
    fun retryDownloadTask(taskId: String) {
        viewModelScope.launch {
            DownloadQueueManager.retryTask(appContext, taskId)
        }
    }

    fun cancelOrRemoveDownloadTask(taskId: String) {
        viewModelScope.launch {
            DownloadQueueManager.cancelOrRemoveTask(appContext, taskId)
        }
    }

    fun clearCompletedDownloads() {
        viewModelScope.launch {
            DownloadQueueManager.clearCompleted(appContext)
        }
    }

    fun setQueueVisible(visible: Boolean) = updateState { it.copy(showQueueScreen = visible) }

    fun addToQueue(track: Track) {
        val state = _uiState.value
        val wasEmpty = playbackState.value.currentTrackId == null
        if (wasEmpty) {
            val scope = state.currentViewScope
            updateState { it.copy(playbackScope = scope) }
            persistPlaybackScope(scope)
        }
        val addedToUpcoming = AudioPlayer.addToManualQueue(
            track = track,
            fallbackScopeTracks = state.sortedTracks
        )
        emitToast(if (addedToUpcoming) "Added to queue" else "Ready to play")
    }

    fun removeFromQueue(entryId: Long) {
        AudioPlayer.removeFromManualQueue(entryId)
    }

    fun clearQueue() {
        AudioPlayer.clearManualQueue()
    }

    fun playQueueItem(entryId: Long) {
        AudioPlayer.playManualQueueEntry(entryId)
    }
    fun onSharedUrlReceived(sharedUrl: String) {
        updateState {
            it.copy(
                showSettingsScreen = false,
                showDownloadsScreen = false,
                showAddMenu = false,
                showPlayerScreen = false,
                showExpandedPlaylists = false,
                activeDialog = LibraryDialog.AddLink,
                addLinkUrl = sharedUrl,
                downloadTargetPlaylistId = it.activePlaylistId,
                isCreatingDownloadPlaylist = false,
                newDownloadPlaylistName = "",
                showSearchScreen = false,
                showQueueScreen = false
            )
        }
    }

    fun importLocalFiles(uris: List<Uri>) {
        if (uris.isEmpty()) return
        val targetPlaylistId = _uiState.value.activePlaylistId

        viewModelScope.launch {
            if (uris.size > 1) {
                emitToast("Importing ${uris.size} files...")
            }

            val result = LocalMediaImporter.importLocalFiles(
                context = appContext,
                uris = uris,
                targetPlaylistId = targetPlaylistId
            )

            if (result.addedCount > 0) {
                refreshLibrary()
            }

            val message = when {
                uris.size == 1 -> when {
                    result.addedCount == 1 -> "Track added!"
                    result.duplicateCount == 1 -> "Already in library"
                    else -> "Error: ${result.firstError ?: "Failed to import"}"
                }
                result.addedCount == 0 && result.duplicateCount > 0 && result.failedCount == 0 ->
                    "All ${result.duplicateCount} files are already in library"
                result.addedCount > 0 && result.duplicateCount == 0 && result.failedCount == 0 ->
                    "Added ${result.addedCount} tracks"
                result.addedCount > 0 && result.duplicateCount > 0 && result.failedCount == 0 ->
                    "Added ${result.addedCount} tracks (${result.duplicateCount} already in library)"
                result.addedCount > 0 && result.duplicateCount == 0 && result.failedCount > 0 ->
                    "Added ${result.addedCount} tracks, ${result.failedCount} failed"
                result.addedCount > 0 ->
                    "Added ${result.addedCount}, skipped ${result.duplicateCount}, ${result.failedCount} failed"
                result.duplicateCount > 0 && result.failedCount > 0 ->
                    "Skipped ${result.duplicateCount} duplicates, ${result.failedCount} failed"
                else ->
                    "Failed to import ${result.failedCount} files"
            }
            emitToast(message)
        }
    }

    fun openEditTrackDialog(track: Track) = updateState {
        it.copy(activeDialog = LibraryDialog.EditTrack(track))
    }

    fun openDeleteTrackDialog(track: Track) = updateState {
        it.copy(activeDialog = LibraryDialog.DeleteTrack(track))
    }

    fun openBatchDeleteTracksDialog() = updateState {
        it.copy(activeDialog = LibraryDialog.DeleteSelectedTracks)
    }

    fun openPlaylistPicker(trackIds: List<String>) {
        if (trackIds.isNotEmpty()) {
            updateState { it.copy(activeDialog = LibraryDialog.PlaylistPicker(trackIds)) }
        }
    }

    fun openCreatePlaylistDialog(trackIds: List<String>) = updateState {
        it.copy(activeDialog = LibraryDialog.CreatePlaylist(trackIds))
    }

    fun openEditPlaylistDialog(playlist: Playlist) = updateState {
        it.copy(activeDialog = LibraryDialog.EditPlaylist(playlist))
    }

    fun openDisbandPlaylistDialog(playlist: Playlist) = updateState {
        it.copy(activeDialog = LibraryDialog.DisbandPlaylist(playlist))
    }

    fun openDeletePlaylistsDialog(playlists: List<Playlist>) {
        if (playlists.isNotEmpty()) {
            updateState { it.copy(activeDialog = LibraryDialog.DeletePlaylists(playlists)) }
        }
    }

    fun openDeleteSelectedPlaylistsDialog() {
        val state = _uiState.value
        openDeletePlaylistsDialog(state.playlists.filter { it.id in state.selectedPlaylistIds })
    }

    fun dismissDialog() {
        updateState { state ->
            val nextDialog = when (val current = state.activeDialog) {
                is LibraryDialog.CreatePlaylist -> LibraryDialog.PlaylistPicker(current.trackIds)
                else -> null
            }
            state.copy(activeDialog = nextDialog)
        }
    }


    fun shareTrack(track: Track) = emitShare(listOf(track))

    fun shareSelectedTracks() {
        val state = _uiState.value
        val toShare = state.sortedTracks.filter { it.id in state.selectedTrackIds }
        updateState { it.copy(selectedTrackIds = emptySet()) }
        emitShare(toShare)
    }

    fun sharePlaylist(playlist: Playlist) {
        emitShare(_uiState.value.tracksByPlaylist[playlist.id].orEmpty())
    }

    fun shareSelectedPlaylists() {
        val state = _uiState.value
        val toShare = state.tracks.filter { it.playlistId in state.selectedPlaylistIds }
        updateState { it.copy(selectedPlaylistIds = emptySet()) }
        emitShare(toShare)
    }


    fun saveTrackEdits(
        track: Track,
        newArtist: String,
        newTitle: String,
        newCoverUri: Uri?,
        removeCover: Boolean,
        trimStartMs: Long = track.trimStartMs,
        trimEndMs: Long? = track.trimEndMs
    ) {
        val trimChanged = trimStartMs != track.trimStartMs || trimEndMs != track.trimEndMs
        updateState { it.copy(activeDialog = null) }
        viewModelScope.launch {
            val snapshot = LibraryRepository.updateTrackMeta(
                context = appContext,
                id = track.id,
                newArtist = newArtist,
                newTitle = newTitle,
                newCoverUri = newCoverUri,
                removeCover = removeCover,
                trimStartMs = trimStartMs,
                trimEndMs = trimEndMs
            )
            applyLibrarySnapshot(snapshot)
            snapshot.tracks.find { it.id == track.id }?.let {
                AudioPlayer.updateTrackInQueue(it, resetPositionIfCurrent = trimChanged)
            }
        }
    }

    fun confirmDeleteTrack(track: Track) {
        AudioPlayer.removeTrackFromQueue(track.id)
        val closePlayer = AudioPlayer.playbackState.value.currentTrackId == null
        updateState {
            it.copy(
                activeDialog = null,
                showPlayerScreen = if (closePlayer) false else it.showPlayerScreen
            )
        }
        viewModelScope.launch {
            applyLibrarySnapshot(LibraryRepository.deleteTracks(appContext, listOf(track)))
        }
    }

    fun confirmDeleteSelectedTracks() {
        val state = _uiState.value
        val toDelete = state.tracks.filter { it.id in state.selectedTrackIds }
        toDelete.forEach { AudioPlayer.removeTrackFromQueue(it.id) }
        val closePlayer = AudioPlayer.playbackState.value.currentTrackId == null
        updateState {
            it.copy(
                activeDialog = null,
                selectedTrackIds = emptySet(),
                showPlayerScreen = if (closePlayer) false else it.showPlayerScreen
            )
        }
        viewModelScope.launch {
            applyLibrarySnapshot(LibraryRepository.deleteTracks(appContext, toDelete))
        }
    }

    fun requestRemoveFromPlaylist(track: Track) {
        val pId = track.playlistId ?: return
        val countInPlaylist = _uiState.value.tracks.count { it.playlistId == pId }
        if (countInPlaylist <= 1) {
            updateState { it.copy(activeDialog = LibraryDialog.RemoveLastTrackFromPlaylist(track)) }
        } else {
            viewModelScope.launch {
                applyLibrarySnapshot(
                    LibraryRepository.assignTracksToPlaylist(appContext, listOf(track.id), null)
                )
                emitToast("Removed from playlist")
            }
        }
    }

    fun confirmRemoveLastTrackFromPlaylist(track: Track) {
        updateState { it.copy(activeDialog = null) }
        viewModelScope.launch {
            applyLibrarySnapshot(
                LibraryRepository.assignTracksToPlaylist(appContext, listOf(track.id), null)
            )
            emitToast("Removed and empty playlist deleted")
        }
    }

    private fun findEmptiedSourcePlaylist(trackIds: List<String>): Playlist? {
        if (trackIds.isEmpty()) return null
        val state = _uiState.value
        val sourceIds = state.tracks
            .filter { it.id in trackIds }
            .mapNotNull { it.playlistId }
            .distinct()
        if (sourceIds.size != 1) return null
        val sourceId = sourceIds.first()
        val remaining = state.tracks.count { it.playlistId == sourceId && it.id !in trackIds }
        return if (remaining == 0) state.playlists.find { it.id == sourceId } else null
    }

    fun assignTracksToExistingPlaylist(trackIds: List<String>, target: Playlist) {
        val emptiedSource = findEmptiedSourcePlaylist(trackIds)
        if (emptiedSource != null) {
            updateState {
                it.copy(
                    activeDialog = LibraryDialog.ConfirmEmptyMove(
                        trackIds = trackIds,
                        sourcePlaylistName = emptiedSource.name,
                        targetPlaylist = target
                    )
                )
            }
            return
        }
        updateState { it.copy(activeDialog = null, selectedTrackIds = emptySet()) }
        viewModelScope.launch {
            applyLibrarySnapshot(
                LibraryRepository.assignTracksToPlaylist(appContext, trackIds, target.id)
            )
            emitToast("Added to \"${target.name}\"")
        }
    }

    fun createPlaylistWithTracks(
        trackIds: List<String>,
        name: String,
        coverUri: Uri?,
        removeCover: Boolean
    ) {
        val emptiedSource = findEmptiedSourcePlaylist(trackIds)
        if (emptiedSource != null) {
            updateState {
                it.copy(
                    activeDialog = LibraryDialog.ConfirmEmptyMove(
                        trackIds = trackIds,
                        sourcePlaylistName = emptiedSource.name,
                        newPlaylistName = name,
                        newPlaylistCoverUri = coverUri,
                        newPlaylistHideAutoCover = removeCover
                    )
                )
            }
            return
        }
        val existingPlaylists = _uiState.value.playlists
        updateState { it.copy(activeDialog = null, selectedTrackIds = emptySet()) }
        viewModelScope.launch {
            val (created, snapshot) = LibraryRepository.createPlaylistAndAssignTracks(
                context = appContext,
                existingPlaylists = existingPlaylists,
                name = name,
                coverUri = coverUri,
                hideAutoCover = removeCover,
                trackIds = trackIds
            )
            applyLibrarySnapshot(snapshot)
            emitToast("Created \"${created.name}\"")
        }
    }

    fun confirmEmptyMove(move: LibraryDialog.ConfirmEmptyMove) {
        val destName = move.targetPlaylist?.name ?: move.newPlaylistName.orEmpty()
        val existingPlaylists = _uiState.value.playlists
        updateState { it.copy(activeDialog = null, selectedTrackIds = emptySet()) }
        viewModelScope.launch {
            val snapshot = if (move.targetPlaylist != null) {
                LibraryRepository.assignTracksToPlaylist(appContext, move.trackIds, move.targetPlaylist.id)
            } else {
                LibraryRepository.createPlaylistAndAssignTracks(
                    context = appContext,
                    existingPlaylists = existingPlaylists,
                    name = move.newPlaylistName.orEmpty(),
                    coverUri = move.newPlaylistCoverUri,
                    hideAutoCover = move.newPlaylistHideAutoCover,
                    trackIds = move.trackIds
                ).second
            }
            applyLibrarySnapshot(snapshot)
            emitToast("Moved to \"$destName\"")
        }
    }

    fun savePlaylistEdits(
        target: Playlist,
        newName: String,
        newCoverUri: Uri?,
        removeCover: Boolean,
        restoreAutoCover: Boolean
    ) {
        val existingPlaylists = _uiState.value.playlists
        updateState { it.copy(activeDialog = null) }
        viewModelScope.launch {
            val updated = LibraryRepository.updatePlaylist(
                context = appContext,
                existingPlaylists = existingPlaylists,
                playlistId = target.id,
                newName = newName,
                newCoverUri = newCoverUri,
                removeCover = removeCover,
                restoreAutoCover = restoreAutoCover
            )
            updateState { it.copy(playlists = updated) }
        }
    }

    fun reorderPlaylists(reordered: List<Playlist>) {
        updateState { it.copy(playlists = reordered) }
        viewModelScope.launch {
            LibraryRepository.reorderPlaylists(appContext, reordered)
        }
    }

    fun setShowAllTracks(showAll: Boolean) {
        if (_uiState.value.isSelectionMode) return
        updateState { it.copy(showAllTracks = showAll) }
    }

    fun onSearchClick() {
        if (_uiState.value.isSelectionMode) return
        updateState {
            it.copy(
                showAddMenu = false,
                showSortMenu = false,
                showExpandedPlaylists = false,
                showSearchScreen = true,
                showQueueScreen = false
            )
        }
    }

    fun setSearchVisible(visible: Boolean) = updateState {
        it.copy(showSearchScreen = visible)
    }

    fun onSearchPlaylistSelected(playlist: Playlist) {
        updateState {
            it.copy(
                showSearchScreen = false,
                activePlaylistId = playlist.id
            )
        }
    }

    fun onSearchTrackSelected(track: Track) {
        val state = _uiState.value
        val targetPlaylistId = track.playlistId?.takeIf { pId ->
            state.playlists.any { it.id == pId }
        }

        updateState {
            it.copy(
                showSearchScreen = false,
                activePlaylistId = targetPlaylistId,
                highlightedTrackId = track.id,
                scrollToTrackRequest = track.id to System.currentTimeMillis()
            )
        }

        highlightJob?.cancel()
        highlightJob = viewModelScope.launch {
            delay(1400L)
            updateState {
                if (it.highlightedTrackId == track.id) it.copy(highlightedTrackId = null) else it
            }
        }
    }
    private fun persistPlaybackScope(scope: PlaybackScope) {
        when (scope) {
            PlaybackScope.LooseTracks -> userPrefs.saveLastPlaybackScope(UserPreferences.SCOPE_LOOSE, null)
            PlaybackScope.AllTracks -> userPrefs.saveLastPlaybackScope(UserPreferences.SCOPE_ALL, null)
            is PlaybackScope.Playlist -> userPrefs.saveLastPlaybackScope(
                UserPreferences.SCOPE_PLAYLIST,
                scope.playlistId
            )
        }
    }

    private fun restoreSessionIfNeeded() {
        if (hasRestoredSession) return
        hasRestoredSession = true

        val state = _uiState.value
        val liveTrackId = playbackState.value.currentTrackId

        fun resolveSavedScope(track: Track): PlaybackScope {
            return when (userPrefs.lastScopeType) {
                UserPreferences.SCOPE_ALL -> PlaybackScope.AllTracks
                UserPreferences.SCOPE_PLAYLIST -> {
                    val pId = userPrefs.lastScopePlaylistId
                    if (pId != null && state.playlists.any { it.id == pId } && track.playlistId == pId) {
                        PlaybackScope.Playlist(pId)
                    } else {
                        track.playlistId?.let { PlaybackScope.Playlist(it) } ?: PlaybackScope.LooseTracks
                    }
                }
                UserPreferences.SCOPE_LOOSE -> {
                    if (track.playlistId == null) PlaybackScope.LooseTracks else PlaybackScope.AllTracks
                }
                else -> track.playlistId?.let { PlaybackScope.Playlist(it) } ?: PlaybackScope.LooseTracks
            }
        }

        if (liveTrackId != null) {
            val liveTrack = state.tracks.find { it.id == liveTrackId } ?: return
            val restoredScope = resolveSavedScope(liveTrack)
            updateState { it.copy(playbackScope = restoredScope) }
            return
        }

        val savedTrackId = userPrefs.lastTrackId ?: return
        val savedTrack = state.tracks.find { it.id == savedTrackId }
        if (savedTrack == null) {
            userPrefs.clearLastPlaybackSession()
            return
        }

        val restoredScope = resolveSavedScope(savedTrack)
        val scopeTracks = when (restoredScope) {
            PlaybackScope.AllTracks -> state.tracks
            PlaybackScope.LooseTracks -> state.tracks.filter { it.playlistId == null }
            is PlaybackScope.Playlist -> state.tracks.filter { it.playlistId == restoredScope.playlistId }
        }
        val sortedScope = sortTrackList(scopeTracks, state.sortOption, state.sortAscending)

        updateState { it.copy(playbackScope = restoredScope) }
        AudioPlayer.restoreSession(
            tracks = sortedScope,
            track = savedTrack,
            positionMs = userPrefs.lastPositionMs
        )
    }

    fun setCurrentTrackAudioEffects(effects: TrackAudioEffects, persist: Boolean) {
        val trackId = playbackState.value.currentTrackId ?: return
        val clean = AudioPlayer.sanitizeEffects(effects)
        val finalEffects = if (persist && !clean.isCustomSpeed) {
            clean.copy(isPitchLinked = false)
        } else {
            clean
        }

        AudioPlayer.setCurrentTrackEffects(trackId, finalEffects)

        if (persist) {
            updateState { state ->
                state.copy(
                    tracks = state.tracks.map {
                        if (it.id == trackId) {
                            it.copy(
                                playbackSpeed = finalEffects.speed,
                                isPitchLinked = finalEffects.isPitchLinked,
                                reverbEnabled = finalEffects.reverbEnabled,
                                bassEnabled = finalEffects.bassEnabled
                            )
                        } else {
                            it
                        }
                    }
                )
            }
            viewModelScope.launch {
                LibraryRepository.updateTrackAudioEffects(appContext, trackId, finalEffects)
            }
        }
    }

    fun stopPlayback() {
        AudioPlayer.stopAndClear()
        updateState { it.copy(playbackScope = PlaybackScope.LooseTracks) }
    }
    fun consumeScrollToTrackRequest() = updateState {
        it.copy(scrollToTrackRequest = null)
    }
    fun confirmDisbandPlaylist(target: Playlist) {
        val existingPlaylists = _uiState.value.playlists
        updateState { it.copy(activeDialog = null) }
        viewModelScope.launch {
            applyLibrarySnapshot(LibraryRepository.disbandPlaylist(appContext, existingPlaylists, target.id))
            emitToast("Playlist disbanded")
        }
    }

    fun confirmDeletePlaylists(playlistsToDelete: List<Playlist>) {
        val state = _uiState.value
        val idsToDelete = playlistsToDelete.map { it.id }.toSet()
        val tracksInTarget = state.tracks.filter { it.playlistId in idsToDelete }
        tracksInTarget.forEach { AudioPlayer.removeTrackFromQueue(it.id) }
        val closePlayer = AudioPlayer.playbackState.value.currentTrackId == null
        updateState {
            it.copy(
                activeDialog = null,
                selectedPlaylistIds = emptySet(),
                showPlayerScreen = if (closePlayer) false else it.showPlayerScreen
            )
        }
        viewModelScope.launch {
            applyLibrarySnapshot(
                LibraryRepository.deletePlaylistsWithTracks(
                    context = appContext,
                    existingPlaylists = state.playlists,
                    playlistIds = idsToDelete,
                    tracksInPlaylists = tracksInTarget
                )
            )
            emitToast("Deleted")
        }
    }
}