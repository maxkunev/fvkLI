package com.example.fvkli.ui.library

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import com.example.fvkli.models.DownloadQueueState
import com.example.fvkli.models.Playlist
import com.example.fvkli.models.Track
import com.example.fvkli.player.PlaybackState
import com.example.fvkli.ui.components.TrackAnchor
import com.example.fvkli.ui.components.TrackItem
import com.example.fvkli.ui.library.playlist.PlaylistAnchor
import com.example.fvkli.ui.library.playlist.PlaylistShelf
import com.example.fvkli.ui.library.playlist.PlaylistShelfAnchor
import com.example.fvkli.ui.theme.FvkColors
import com.example.fvkli.ui.components.SwipeableTrackRow

@Composable
fun LibraryScreen(
    uiState: LibraryUiState,
    playbackState: PlaybackState,
    downloadQueueState: DownloadQueueState,
    currentTrack: Track?,
    onFabPositioned: (Offset) -> Unit,
    onSortButtonPositioned: (Offset) -> Unit,
    onClearSelection: () -> Unit,
    onBackFromPlaylist: () -> Unit,
    onToggleGridView: () -> Unit,
    onOpenSortMenu: () -> Unit,
    onShareSelectedPlaylists: () -> Unit,
    onDeleteSelectedPlaylists: () -> Unit,
    onAddOrMoveSelectedTracks: () -> Unit,
    onShareSelectedTracks: () -> Unit,
    onDeleteSelectedTracks: () -> Unit,
    onOpenSettings: () -> Unit,
    onFabClick: () -> Unit,
    onDownloadBadgeClick: () -> Unit,
    onPlaylistClick: (Playlist) -> Unit,
    onPlaylistLongClick: (Playlist, PlaylistAnchor) -> Unit,
    onExpandPlaylists: (PlaylistShelfAnchor) -> Unit,
    onTrackClick: (Track) -> Unit,
    onTrackLongClick: (Track, TrackAnchor) -> Unit,
    onTrackSwipeAction: (Track) -> Unit,
    modifier: Modifier = Modifier
) {
    val fabBottomPadding by animateDpAsState(
        targetValue = if (currentTrack != null) 74.dp else 0.dp,
        animationSpec = tween(durationMillis = 250, easing = FastOutSlowInEasing),
        label = "fabBottomPadding"
    )

    val hideDownloadBadge = uiState.isSelectionMode || uiState.showDownloadsScreen

    Scaffold(
        modifier = modifier,
        containerColor = FvkColors.Background,
        floatingActionButton = {
            DownloadFab(
                queueState = downloadQueueState,
                hideBadge = hideDownloadBadge,
                bottomPadding = fabBottomPadding,
                onFabClick = onFabClick,
                onBadgeClick = onDownloadBadgeClick,
                onFabPositioned = onFabPositioned
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(horizontal = 8.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.Top,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            LibraryTopBar(
                activePlaylist = uiState.activePlaylist,
                tracksCount = uiState.sortedTracks.size,
                isGridView = uiState.isGridView,
                isTrackSelectionMode = uiState.isTrackSelectionMode,
                isPlaylistSelectionMode = uiState.isPlaylistSelectionMode,
                selectedCount = if (uiState.isPlaylistSelectionMode) {
                    uiState.selectedPlaylistIds.size
                } else {
                    uiState.selectedTrackIds.size
                },
                hideSortIcon = uiState.showSortMenu,
                onClearSelection = onClearSelection,
                onBackFromPlaylist = onBackFromPlaylist,
                onToggleGridView = onToggleGridView,
                onOpenSortMenu = onOpenSortMenu,
                onSortButtonPositioned = onSortButtonPositioned,
                onShareSelectedPlaylists = onShareSelectedPlaylists,
                onDeleteSelectedPlaylists = onDeleteSelectedPlaylists,
                onAddOrMoveSelectedTracks = onAddOrMoveSelectedTracks,
                onShareSelectedTracks = onShareSelectedTracks,
                onDeleteSelectedTracks = onDeleteSelectedTracks,
                onOpenSettings = onOpenSettings
            )

            Spacer(modifier = Modifier.height(12.dp))

            LazyVerticalGrid(
                columns = if (uiState.isGridView) {
                    GridCells.Adaptive(minSize = 156.dp)
                } else {
                    GridCells.Fixed(1)
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentPadding = PaddingValues(bottom = if (currentTrack != null) 144.dp else 88.dp),
                verticalArrangement = Arrangement.spacedBy(if (uiState.isGridView) 10.dp else 8.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (uiState.activePlaylist == null && uiState.playlists.isNotEmpty()) {
                    item(
                        key = "playlist_shelf",
                        span = { GridItemSpan(maxLineSpan) }
                    ) {
                        PlaylistShelf(
                            playlists = uiState.playlists,
                            playingPlaylistId = currentTrack?.playlistId,
                            isPlaying = playbackState.isPlaying,
                            tracksByPlaylist = uiState.tracksByPlaylist,
                            isPlaylistSelectionMode = uiState.isPlaylistSelectionMode,
                            selectedPlaylistIds = uiState.selectedPlaylistIds,
                            dimmed = uiState.isTrackSelectionMode,
                            onPlaylistClick = onPlaylistClick,
                            onPlaylistLongClick = onPlaylistLongClick,
                            onExpandGrid = onExpandPlaylists
                        )
                    }
                }

                items(uiState.sortedTracks, key = { it.id }) { track ->
                    val isSelected = track.id in uiState.selectedTrackIds

                    Box(
                        modifier = Modifier
                            .graphicsLayer {
                                alpha = if (uiState.isPlaylistSelectionMode) 0.4f else 1f
                            }
                            .animateItem(
                                fadeInSpec = tween(420, easing = FastOutSlowInEasing),
                                placementSpec = tween(480, easing = FastOutSlowInEasing),
                                fadeOutSpec = tween(300, easing = FastOutSlowInEasing)
                            )
                    ) {
                        SwipeableTrackRow(
                            trackId = track.id,
                            inPlaylist = track.playlistId != null,
                            swipeAction = uiState.trackSwipeAction,
                            enabled = !uiState.isGridView && !uiState.isSelectionMode,
                            onSwipeTriggered = { onTrackSwipeAction(track) }
                        ) {
                            TrackItem(
                                track = track,
                                isCurrent = playbackState.currentTrackId == track.id,
                                isPlaying = playbackState.isPlaying,
                                isGrid = uiState.isGridView,
                                isSelected = isSelected,
                                onClick = { onTrackClick(track) },
                                onLongClick = { anchor -> onTrackLongClick(track, anchor) }
                            )
                        }
                    }
                }
            }
        }
    }
}