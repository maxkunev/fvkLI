package io.github.maxkunev.fvkli.ui.library

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.automirrored.rounded.Shortcut
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DriveFileMove
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.material.icons.rounded.ViewAgenda
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.maxkunev.fvkli.R
import io.github.maxkunev.fvkli.models.Playlist
import io.github.maxkunev.fvkli.ui.theme.FvkColors
import androidx.compose.material.icons.rounded.Search

@Composable
fun LibraryTopBar(
    activePlaylist: Playlist?,
    tracksCount: Int,
    isGridView: Boolean,
    isTrackSelectionMode: Boolean,
    isPlaylistSelectionMode: Boolean,
    selectedCount: Int,
    hideSortIcon: Boolean,
    onClearSelection: () -> Unit,
    onBackFromPlaylist: () -> Unit,
    onToggleGridView: () -> Unit,
    onOpenSortMenu: () -> Unit,
    onSortButtonPositioned: (Offset) -> Unit,
    onShareSelectedPlaylists: () -> Unit,
    onDeleteSelectedPlaylists: () -> Unit,
    onAddOrMoveSelectedTracks: () -> Unit,
    onShareSelectedTracks: () -> Unit,
    onDeleteSelectedTracks: () -> Unit,
    onSearchClick: () -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isSelectionMode = isTrackSelectionMode || isPlaylistSelectionMode

    val leftSlot: @Composable () -> Unit = {
        when {
            isSelectionMode -> {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = onClearSelection,
                        modifier = Modifier.size(44.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Cancel selection",
                            tint = FvkColors.TextPrimary,
                            modifier = Modifier.size(24.dp)
                        )
                    }
                    Text(
                        text = "$selectedCount",
                        color = FvkColors.TextPrimary,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }

            activePlaylist != null -> {
                IconButton(
                    onClick = onBackFromPlaylist,
                    modifier = Modifier.size(44.dp)
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = "Back to library",
                        tint = FvkColors.TextPrimary,
                        modifier = Modifier.size(24.dp)
                    )
                }
            }

            else -> {
                ViewAndSortActions(
                    isGridView = isGridView,
                    hideSortIcon = hideSortIcon,
                    onToggleGridView = onToggleGridView,
                    onOpenSortMenu = onOpenSortMenu,
                    onSortButtonPositioned = onSortButtonPositioned
                )
            }
        }
    }

    val rightSlot: @Composable () -> Unit = {
        when {
            isPlaylistSelectionMode -> {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = onShareSelectedPlaylists,
                        modifier = Modifier.size(44.dp)
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.Shortcut,
                            contentDescription = "Share playlists",
                            tint = FvkColors.TextPrimary,
                            modifier = Modifier.size(23.dp)
                        )
                    }
                    IconButton(
                        onClick = onDeleteSelectedPlaylists,
                        modifier = Modifier.size(44.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Delete,
                            contentDescription = "Delete playlists",
                            tint = FvkColors.Danger,
                            modifier = Modifier.size(24.dp)
                        )
                    }
                }
            }

            isTrackSelectionMode -> {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = onAddOrMoveSelectedTracks,
                        modifier = Modifier.size(38.dp)
                    ) {
                        Icon(
                            imageVector = if (activePlaylist != null) {
                                Icons.Rounded.DriveFileMove
                            } else {
                                Icons.AutoMirrored.Rounded.PlaylistAdd
                            },
                            contentDescription = "Add or move to playlist",
                            tint = FvkColors.Accent,
                            modifier = Modifier.size(23.dp)
                        )
                    }
                    IconButton(
                        onClick = onShareSelectedTracks,
                        modifier = Modifier.size(38.dp)
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.Shortcut,
                            contentDescription = "Share selected tracks",
                            tint = FvkColors.TextPrimary,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                    IconButton(
                        onClick = onDeleteSelectedTracks,
                        modifier = Modifier.size(38.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Delete,
                            contentDescription = "Delete selected tracks",
                            tint = FvkColors.Danger,
                            modifier = Modifier.size(23.dp)
                        )
                    }
                }
            }

            activePlaylist != null -> {
                ViewAndSortActions(
                    isGridView = isGridView,
                    hideSortIcon = hideSortIcon,
                    onToggleGridView = onToggleGridView,
                    onOpenSortMenu = onOpenSortMenu,
                    onSortButtonPositioned = onSortButtonPositioned
                )
            }

            else -> {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = onSearchClick,
                        modifier = Modifier.size(44.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Search,
                            contentDescription = "Search",
                            tint = FvkColors.TextPrimary,
                            modifier = Modifier.size(24.dp)
                        )
                    }

                    IconButton(
                        onClick = onOpenSettings,
                        modifier = Modifier.size(44.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Settings,
                            contentDescription = "Settings",
                            tint = FvkColors.TextPrimary,
                            modifier = Modifier.size(24.dp)
                        )
                    }
                }
            }
        }
    }

    if (activePlaylist != null) {
        Row(
            modifier = modifier
                .fillMaxWidth()
                .height(44.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            leftSlot()
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 6.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = activePlaylist.name,
                    color = FvkColors.TextPrimary,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "$tracksCount ${if (tracksCount == 1) "track" else "tracks"}",
                    color = FvkColors.TextMuted,
                    fontSize = 11.sp,
                    maxLines = 1
                )
            }
            rightSlot()
        }
    } else {
        Box(
            modifier = modifier
                .fillMaxWidth()
                .height(44.dp)
        ) {
            Box(modifier = Modifier.align(Alignment.CenterStart)) { leftSlot() }
            Image(
                painter = painterResource(id = R.drawable.logo_li_no_bg),
                contentDescription = "LI Logo",
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .align(Alignment.Center)
                    .height(36.dp)
            )
            Box(modifier = Modifier.align(Alignment.CenterEnd)) { rightSlot() }
        }
    }
}

@Composable
private fun ViewAndSortActions(
    isGridView: Boolean,
    hideSortIcon: Boolean,
    onToggleGridView: () -> Unit,
    onOpenSortMenu: () -> Unit,
    onSortButtonPositioned: (Offset) -> Unit
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        IconButton(
            onClick = onToggleGridView,
            modifier = Modifier.size(44.dp)
        ) {
            Icon(
                imageVector = if (isGridView) Icons.Rounded.ViewAgenda else Icons.Rounded.GridView,
                contentDescription = "Toggle grid view",
                tint = FvkColors.TextPrimary,
                modifier = Modifier.size(24.dp)
            )
        }
        IconButton(
            onClick = onOpenSortMenu,
            modifier = Modifier.size(44.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.SwapVert,
                contentDescription = "Sort tracks",
                tint = FvkColors.TextPrimary,
                modifier = Modifier
                    .size(24.dp)
                    .onGloballyPositioned { coords ->
                        onSortButtonPositioned(coords.positionInRoot())
                    }
                    .graphicsLayer {
                        alpha = if (hideSortIcon) 0f else 1f
                    }
            )
        }
    }
}