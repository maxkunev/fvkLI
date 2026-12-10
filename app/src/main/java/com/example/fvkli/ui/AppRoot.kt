package com.example.fvkli.ui

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.fvkli.core.util.ShareHelper
import com.example.fvkli.player.AudioPlayer
import com.example.fvkli.ui.components.MiniPlayer
import com.example.fvkli.ui.downloads.DownloadsScreen
import com.example.fvkli.ui.library.AddSourceMenuOverlay
import com.example.fvkli.ui.library.LibraryDialogsHost
import com.example.fvkli.ui.library.LibraryEvent
import com.example.fvkli.ui.library.LibraryScreen
import com.example.fvkli.ui.library.LibraryViewModel
import com.example.fvkli.ui.library.SortMenuOverlay
import com.example.fvkli.ui.library.TrackContextMenuOverlay
import com.example.fvkli.ui.library.playlist.PlaylistContextMenuOverlay
import com.example.fvkli.ui.library.playlist.PlaylistExpandedGridOverlay
import com.example.fvkli.ui.player.PlayerScreen
import com.example.fvkli.ui.settings.SettingsScreen
import kotlinx.coroutines.launch
import com.example.fvkli.ui.search.SearchScreen
import com.example.fvkli.ui.components.common.FloatingMenuToggleRow
import com.example.fvkli.models.Track
import com.example.fvkli.ui.player.VideoExportScreen
import com.example.fvkli.ui.queue.PlaybackQueueScreen
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.ui.graphics.Color
import com.example.fvkli.player.ProximityEarController

@Composable
fun AppRoot(
    sharedUrlEvent: Pair<String, Long>? = null,
    openDownloadsEvent: Long? = null,
    viewModel: LibraryViewModel = viewModel()
) {
    val context = LocalContext.current
    val uiState by viewModel.uiState.collectAsState()
    val playbackState by viewModel.playbackState.collectAsState()
    val downloadQueueState by viewModel.downloadQueueState.collectAsState()
    val isEarScreenBlackout by ProximityEarController.isEarScreenBlackout.collectAsState()
    var fabOffset by remember { mutableStateOf(Offset.Zero) }
    var videoExportTrack by remember { mutableStateOf<Track?>(null) }
    var videoExportStartPosMs by remember { mutableStateOf(0L) }
    var sortButtonOffset by remember { mutableStateOf(Offset.Zero) }

    val localFilePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isNotEmpty()) {
            viewModel.importLocalFiles(uris)
        }
    }

    LaunchedEffect(sharedUrlEvent) {
        val sharedUrl = sharedUrlEvent?.first ?: return@LaunchedEffect
        viewModel.onSharedUrlReceived(sharedUrl)
    }

    LaunchedEffect(openDownloadsEvent) {
        if (openDownloadsEvent != null) {
            viewModel.openDownloadsFromNotification()
        }
    }

    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            when (event) {
                is LibraryEvent.ShowToast -> {
                    Toast.makeText(context, event.message, Toast.LENGTH_SHORT).show()
                }
                is LibraryEvent.ShareTracks -> {
                    launch { ShareHelper.shareTracks(context, event.tracks) }
                }
            }
        }
    }

    BackHandler(enabled = uiState.activePlaylistId != null && !uiState.isSelectionMode) {
        viewModel.openPlaylist(null)
    }
    BackHandler(enabled = uiState.isSelectionMode) {
        viewModel.clearSelection()
    }

    val blurRadius by animateDpAsState(
        targetValue = if (uiState.isOverlayOpen) 14.dp else 0.dp,
        label = "bgBlur"
    )
    val shelfBlurRadius by animateDpAsState(
        targetValue = if (uiState.isOverlayOpen && !uiState.showExpandedPlaylists) 14.dp else 0.dp,
        label = "shelfBlur"
    )
    val currentTrack = remember(uiState.tracks, playbackState.currentTrackId) {
        uiState.tracks.find { it.id == playbackState.currentTrackId }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        LibraryScreen(
            uiState = uiState,
            playbackState = playbackState,
            downloadQueueState = downloadQueueState,
            currentTrack = currentTrack,
            onFabPositioned = { fabOffset = it },
            onSortButtonPositioned = { sortButtonOffset = it },
            onClearSelection = viewModel::clearSelection,
            onBackFromPlaylist = { viewModel.openPlaylist(null) },
            onToggleGridView = viewModel::toggleGridView,
            onOpenSortMenu = { viewModel.setSortMenuVisible(true) },
            onShareSelectedPlaylists = viewModel::shareSelectedPlaylists,
            onDeleteSelectedPlaylists = viewModel::openDeleteSelectedPlaylistsDialog,
            onAddOrMoveSelectedTracks = {
                viewModel.openPlaylistPicker(uiState.selectedTrackIds.toList())
            },
            onShareSelectedTracks = viewModel::shareSelectedTracks,
            onQueueBadgeClick = { viewModel.setQueueVisible(true) },
            onDeleteSelectedTracks = viewModel::openBatchDeleteTracksDialog,
            onSearchClick = viewModel::onSearchClick,
            onOpenSettings = { viewModel.setSettingsVisible(true) },
            onToggleShowAllTracks = viewModel::setShowAllTracks,
            onFabClick = { viewModel.setAddMenuVisible(true) },
            onDownloadBadgeClick = { viewModel.setDownloadsVisible(true) },
            onPlaylistClick = { viewModel.onPlaylistClick(it) },
            onPlaylistLongClick = viewModel::onPlaylistLongClick,
            onExpandPlaylists = viewModel::openExpandedPlaylists,
            onTrackClick = viewModel::onTrackClick,
            onTrackLongClick = viewModel::onTrackLongClick,
            onTrackSwipeAction = viewModel::onTrackSwipeAction,
            onScrollRequestConsumed = viewModel::consumeScrollToTrackRequest,
            blurRadius = blurRadius,
            shelfBlurRadius = shelfBlurRadius
        )

        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .then(if (blurRadius > 0.dp) Modifier.blur(blurRadius) else Modifier)
        ) {
            MiniPlayer(
                track = currentTrack,
                isPlaying = playbackState.isPlaying,
                isShuffleEnabled = playbackState.shuffleEnabled,
                isRepeatOneEnabled = playbackState.repeatOneEnabled,
                playbackSpeed = playbackState.playbackSpeed,
                onClick = { viewModel.setPlayerVisible(true) },
                onPrevious = { AudioPlayer.previous() },
                onPlayPause = { AudioPlayer.togglePlayPause() },
                onNext = { AudioPlayer.next() },
                onCloseClick = viewModel::stopPlayback,
                hasActiveEffects = playbackState.audioEffects.hasActiveEffects,
            )
        }

        TrackContextMenuOverlay(
            track = uiState.contextMenuTrack,
            anchor = uiState.contextMenuAnchor,
            isGrid = uiState.isGridView,
            isCurrent = uiState.isTrackCurrentInCurrentView(
                trackId = uiState.contextMenuTrack?.id,
                playingTrackId = playbackState.currentTrackId
            ),
            isPlaying = playbackState.isPlaying,
            onDismiss = viewModel::dismissTrackContextMenu,
            onSelect = viewModel::startTrackSelection,
            onAddOrMoveToPlaylist = { track -> viewModel.openPlaylistPicker(listOf(track.id)) },
            onRemoveFromPlaylist = viewModel::requestRemoveFromPlaylist,
            onShare = viewModel::shareTrack,
            onEdit = viewModel::openEditTrackDialog,
            onAddToQueue = viewModel::addToQueue,
            onDelete = viewModel::openDeleteTrackDialog
        )

        AddSourceMenuOverlay(
            visible = uiState.showAddMenu,
            fabOffset = fabOffset,
            hasMiniPlayer = currentTrack != null,
            onDismiss = { viewModel.setAddMenuVisible(false) },
            onFromLinkClick = viewModel::openAddLinkDialog,
            onFromDeviceClick = {
                localFilePicker.launch(arrayOf("audio/*", "video/*"))
            },
            onDownloadsClick = { viewModel.setDownloadsVisible(true) }
        )

        SortMenuOverlay(
            visible = uiState.showSortMenu,
            buttonOffset = sortButtonOffset,
            selectedOption = uiState.sortOption,
            isAscending = uiState.sortAscending,
            onDismiss = { viewModel.setSortMenuVisible(false) },
            onSelectOption = viewModel::selectSortOption
        )

        PlaylistExpandedGridOverlay(
            visible = uiState.showExpandedPlaylists && uiState.activePlaylist == null,
            playlists = uiState.playlists,
            playingPlaylistId = uiState.resolvePlayingPlaylistId(currentTrack),
            isPlaying = playbackState.isPlaying,
            tracksByPlaylist = uiState.tracksByPlaylist,
            anchor = uiState.expandedPlaylistsAnchor,
            isPlaylistSelectionMode = uiState.isPlaylistSelectionMode,
            selectedPlaylistIds = uiState.selectedPlaylistIds,
            onDismiss = viewModel::dismissExpandedPlaylists,
            onPlaylistClick = { playlist ->
                viewModel.onPlaylistClick(playlist, fromExpandedOverlay = true)
            },
            onPlaylistLongClick = viewModel::onPlaylistLongClick,
            onCancelContextMenu = viewModel::dismissPlaylistContextMenu,
            onReorderPlaylists = viewModel::reorderPlaylists
        )

        PlaylistContextMenuOverlay(
            playlist = uiState.contextMenuPlaylist,
            isCurrent = uiState.contextMenuPlaylist != null &&
                    uiState.resolvePlayingPlaylistId(currentTrack) == uiState.contextMenuPlaylist?.id,
            isPlaying = playbackState.isPlaying,
            playlistTracks = uiState.contextMenuPlaylist
                ?.let { uiState.tracksByPlaylist[it.id].orEmpty() }
                .orEmpty(),
            anchor = uiState.playlistMenuAnchor,
            onDismiss = viewModel::dismissPlaylistContextMenu,
            onSelect = viewModel::startPlaylistSelection,
            onEdit = viewModel::openEditPlaylistDialog,
            onDisband = viewModel::openDisbandPlaylistDialog,
            onShare = viewModel::sharePlaylist,
            onDelete = { playlist -> viewModel.openDeletePlaylistsDialog(listOf(playlist)) }
        )

        currentTrack?.let { track ->
            val previousTrack = playbackState.previousTrackId?.let { id ->
                uiState.tracks.find { it.id == id }
            }
            val nextTrack = playbackState.nextTrackId?.let { id ->
                uiState.tracks.find { it.id == id }
            }

            PlayerScreen(
                visible = uiState.showPlayerScreen,
                track = track,
                previousTrack = previousTrack,
                nextTrack = nextTrack,
                isPlaying = playbackState.isPlaying,
                isShuffleEnabled = playbackState.shuffleEnabled,
                isRepeatOneEnabled = playbackState.repeatOneEnabled,
                audioEffects = playbackState.audioEffects,
                onAudioEffectsChange = viewModel::setCurrentTrackAudioEffects,
                onPrevious = { AudioPlayer.previous() },
                onPlayPause = { AudioPlayer.togglePlayPause() },
                onNext = { AudioPlayer.next() },
                onToggleShuffle = { AudioPlayer.toggleShuffle() },
                onToggleRepeatOne = { AudioPlayer.toggleRepeatOne() },
                onEdit = viewModel::openEditTrackDialog,
                onShare = viewModel::shareTrack,
                onCreateVideo = { target ->
                    videoExportStartPosMs = AudioPlayer.getCurrentPosition()
                    AudioPlayer.pause()
                    videoExportTrack = target
                },
                onAddOrMoveToPlaylist = { viewModel.openPlaylistPicker(listOf(it.id)) },
                onRemoveFromPlaylist = viewModel::requestRemoveFromPlaylist,
                onDelete = viewModel::openDeleteTrackDialog,
                onClose = { viewModel.setPlayerVisible(false) },
                verticalCoverSwipe = uiState.verticalCoverSwipe,
                smartNormalizationEnabled = uiState.smartNormalization,
                onToggleSmartNormalization = viewModel::toggleSmartNormalization,
                beatGlowEnabled = uiState.beatGlowEnabled,
                coverVisualizerEnabled = uiState.coverVisualizerEnabled,
            )
        }

        DownloadsScreen(
            visible = uiState.showDownloadsScreen,
            queueState = downloadQueueState,
            onRetryTask = viewModel::retryDownloadTask,
            onCancelOrRemoveTask = viewModel::cancelOrRemoveDownloadTask,
            onDismissCompletedTask = viewModel::cancelOrRemoveDownloadTask,
            onClearCompleted = viewModel::clearCompletedDownloads,
            onClose = { viewModel.setDownloadsVisible(false) }
        )

        PlaybackQueueScreen(
            visible = uiState.showQueueScreen,
            currentTrack = currentTrack,
            isPlayingFromManualQueue = playbackState.isPlayingFromManualQueue,
            queueItems = playbackState.manualQueue,
            tracks = uiState.tracks,
            onPlayQueueItem = viewModel::playQueueItem,
            onRemoveQueueItem = viewModel::removeFromQueue,
            onClearQueue = viewModel::clearQueue,
            onClose = { viewModel.setQueueVisible(false) }
        )

        SearchScreen(
            visible = uiState.showSearchScreen,
            tracks = uiState.tracks,
            playlists = uiState.playlists,
            tracksByPlaylist = uiState.tracksByPlaylist,
            currentTrackId = playbackState.currentTrackId,
            playingPlaylistId = uiState.resolvePlayingPlaylistId(currentTrack),
            isPlaying = playbackState.isPlaying,
            onTrackSelect = viewModel::onSearchTrackSelected,
            onPlaylistSelect = viewModel::onSearchPlaylistSelected,
            onClose = { viewModel.setSearchVisible(false) }
        )

        SettingsScreen(
            visible = uiState.showSettingsScreen,
            tracks = uiState.tracks,
            playlists = uiState.playlists,
            onImportStarted = { viewModel.setSettingsVisible(false) },
            onClose = { viewModel.setSettingsVisible(false) }
        )

        VideoExportScreen(
            track = videoExportTrack,
            audioEffects = playbackState.audioEffects,
            initialPositionMs = videoExportStartPosMs,
            smartNormalizationEnabled = uiState.smartNormalization,
            onClose = { videoExportTrack = null }
        )
        if (isEarScreenBlackout) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {}
                    )
            )
        }
    }

    LibraryDialogsHost(
        uiState = uiState,
        viewModel = viewModel
    )
}