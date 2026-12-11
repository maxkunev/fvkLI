package io.github.maxkunev.fvkli.ui.library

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
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import io.github.maxkunev.fvkli.models.DownloadQueueState
import io.github.maxkunev.fvkli.models.Playlist
import io.github.maxkunev.fvkli.models.Track
import io.github.maxkunev.fvkli.player.PlaybackState
import io.github.maxkunev.fvkli.ui.components.TrackAnchor
import io.github.maxkunev.fvkli.ui.components.TrackItem
import io.github.maxkunev.fvkli.ui.library.playlist.PlaylistAnchor
import io.github.maxkunev.fvkli.ui.library.playlist.PlaylistShelf
import io.github.maxkunev.fvkli.ui.library.playlist.PlaylistShelfAnchor
import io.github.maxkunev.fvkli.ui.theme.FvkColors
import io.github.maxkunev.fvkli.ui.components.SwipeableTrackRow
import androidx.compose.runtime.remember
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.lazy.grid.LazyGridState
import kotlinx.coroutines.delay
import kotlin.math.abs
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.unit.Dp
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.grid.items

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
    onQueueBadgeClick: () -> Unit,
    onSearchClick: () -> Unit,
    onOpenSettings: () -> Unit,
    onToggleShowAllTracks: (Boolean) -> Unit,
    onFabClick: () -> Unit,
    onDownloadBadgeClick: () -> Unit,
    onPlaylistClick: (Playlist) -> Unit,
    onPlaylistLongClick: (Playlist, PlaylistAnchor) -> Unit,
    onExpandPlaylists: (PlaylistShelfAnchor) -> Unit,
    onTrackClick: (Track) -> Unit,
    onTrackLongClick: (Track, TrackAnchor) -> Unit,
    onTrackSwipeAction: (Track) -> Unit,
    onScrollRequestConsumed: () -> Unit,

    blurRadius: Dp = 0.dp,
    shelfBlurRadius: Dp = 0.dp,


    modifier: Modifier = Modifier
) {
    val fabBottomPadding by animateDpAsState(
        targetValue = if (currentTrack != null) 74.dp else 0.dp,
        animationSpec = tween(durationMillis = 250, easing = FastOutSlowInEasing),
        label = "fabBottomPadding"
    )
    val playlistNamesById = remember(uiState.playlists) {
        uiState.playlists.associate { it.id to it.name }
    }
    val hideBadges = uiState.isSelectionMode
    val badgesEnabled = !uiState.showDownloadsScreen && !uiState.showQueueScreen

    val gridState = rememberLazyGridState()

    LaunchedEffect(uiState.scrollToTrackRequest) {
        val targetId = uiState.scrollToTrackRequest?.first ?: return@LaunchedEffect
        val trackIndex = uiState.sortedTracks.indexOfFirst { it.id == targetId }
        if (trackIndex >= 0) {
            delay(150L)
            val hasShelf = uiState.activePlaylist == null && uiState.playlists.isNotEmpty()
            val gridIndex = if (hasShelf) trackIndex + 1 else trackIndex
            gridState.smoothScrollToIndex(gridIndex)
        }
        onScrollRequestConsumed()
    }

    val contentBlurModifier = if (blurRadius > 0.dp) {
        Modifier.blur(blurRadius, BlurredEdgeTreatment.Unbounded)
    } else {
        Modifier
    }
    val shelfBlurModifier = if (shelfBlurRadius > 0.dp) {
        Modifier.blur(shelfBlurRadius, BlurredEdgeTreatment.Unbounded)
    } else {
        Modifier
    }

    Scaffold(
        modifier = modifier,
        containerColor = FvkColors.Background,
        floatingActionButton = {
            Box(modifier = contentBlurModifier) {
                DownloadFab(
                    queueState = downloadQueueState,
                    hideBadge = hideBadges,
                    playbackQueueCount = playbackState.manualQueue.size,
                    hideQueueBadge = hideBadges,
                    badgesEnabled = badgesEnabled,
                    bottomPadding = fabBottomPadding,
                    onFabClick = onFabClick,
                    onBadgeClick = onDownloadBadgeClick,
                    onQueueBadgeClick = onQueueBadgeClick,
                    onFabPositioned = onFabPositioned
                )
            }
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
            Box(modifier = contentBlurModifier) {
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
                onSearchClick = onSearchClick,
                onOpenSettings = onOpenSettings
            )
            }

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
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                state = gridState
            ) {
                if (uiState.activePlaylist == null && uiState.playlists.isNotEmpty()) {
                    item(
                        key = "playlist_shelf",
                        span = { GridItemSpan(maxLineSpan) }
                    ) {
                        PlaylistShelf(
                            playlists = uiState.playlists,
                            playingPlaylistId = uiState.resolvePlayingPlaylistId(currentTrack),
                            modifier = shelfBlurModifier,
                            isPlaying = playbackState.isPlaying,
                            tracksByPlaylist = uiState.tracksByPlaylist,
                            showAllTracks = uiState.showAllTracks,
                            isPlaylistSelectionMode = uiState.isPlaylistSelectionMode,
                            selectedPlaylistIds = uiState.selectedPlaylistIds,
                            dimmed = uiState.isTrackSelectionMode,
                            onShowAllTracksChange = onToggleShowAllTracks,
                            onPlaylistClick = onPlaylistClick,
                            onPlaylistLongClick = onPlaylistLongClick,
                            onExpandGrid = onExpandPlaylists,
                            isRightHandedLayout = uiState.isRightHandedLayout,
                        )
                    }
                }

                items(uiState.sortedTracks, key = { it.id }) { track ->
                    val isSelected = track.id in uiState.selectedTrackIds
                    val playlistLabel = if (uiState.activePlaylist == null && uiState.showAllTracks) {
                        track.playlistId?.let { playlistNamesById[it] }
                    } else {
                        null
                    }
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
                            .then(contentBlurModifier)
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
                                isCurrent = uiState.isTrackCurrentInCurrentView(track.id, playbackState.currentTrackId),
                                isPlaying = playbackState.isPlaying,
                                playlistLabel = playlistLabel,
                                isGrid = uiState.isGridView,
                                isSelected = isSelected,
                                onClick = { onTrackClick(track) },
                                onLongClick = { anchor -> onTrackLongClick(track, anchor) },
                                isHighlighted = uiState.highlightedTrackId == track.id
                            )
                        }
                    }
                }
            }
        }
    }
}

private suspend fun LazyGridState.smoothScrollToIndex(targetIndex: Int) {
    val viewportHeight = layoutInfo.viewportSize.height
    if (viewportHeight <= 0) {
        animateScrollToItem(targetIndex)
        return
    }

    val targetOffset = (viewportHeight * 0.28f).toInt()

    val visibleItem = layoutInfo.visibleItemsInfo.firstOrNull { it.index == targetIndex }
    if (visibleItem != null) {
        val delta = (visibleItem.offset.y - targetOffset).toFloat()
        val canMove = (delta > 0f && canScrollForward) || (delta < 0f && canScrollBackward)
        if (canMove && abs(delta) > 6f) {
            animateScrollBy(
                value = delta,
                animationSpec = tween(durationMillis = 520, easing = FastOutSlowInEasing)
            )
        }
        return
    }

    val firstVisible = layoutInfo.visibleItemsInfo.firstOrNull()
    if (firstVisible == null) {
        animateScrollToItem(targetIndex, -targetOffset)
        return
    }

    val distance = targetIndex - firstVisible.index
    if (abs(distance) > 18) {
        val lastIdx = (layoutInfo.totalItemsCount - 1).coerceAtLeast(0)
        val preJump = if (distance > 0) {
            (targetIndex - 10).coerceAtLeast(0)
        } else {
            (targetIndex + 10).coerceAtMost(lastIdx)
        }
        scrollToItem(preJump)
    }

    val sampleItems = layoutInfo.visibleItemsInfo.filter { it.size.height < viewportHeight / 2 }
    val avgRowHeight = sampleItems
        .map { it.size.height }
        .average()
        .takeIf { !it.isNaN() && it > 0.0 }
        ?.toFloat() ?: 180f

    val columns = sampleItems
        .groupBy { it.offset.y }
        .values
        .maxOfOrNull { it.size }
        ?.coerceAtLeast(1) ?: 1

    val currentFirst = layoutInfo.visibleItemsInfo.firstOrNull()?.index ?: 0
    val rowDiff = (targetIndex - currentFirst) / columns.toFloat()
    val estimatedDelta = rowDiff * avgRowHeight - targetOffset

    animateScrollBy(
        value = estimatedDelta,
        animationSpec = tween(durationMillis = 560, easing = FastOutSlowInEasing)
    )

    val settledItem = layoutInfo.visibleItemsInfo.firstOrNull { it.index == targetIndex }
    if (settledItem != null) {
        val correction = (settledItem.offset.y - targetOffset).toFloat()
        val canMove = (correction > 0f && canScrollForward) || (correction < 0f && canScrollBackward)
        if (canMove && abs(correction) > 12f) {
            animateScrollBy(
                value = correction,
                animationSpec = tween(durationMillis = 280, easing = FastOutSlowInEasing)
            )
        }
    } else {
        animateScrollToItem(targetIndex, -targetOffset)
    }
}