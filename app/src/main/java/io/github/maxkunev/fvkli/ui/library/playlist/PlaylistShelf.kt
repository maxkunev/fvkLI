package io.github.maxkunev.fvkli.ui.library.playlist

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import io.github.maxkunev.fvkli.models.Playlist
import io.github.maxkunev.fvkli.models.Track
import io.github.maxkunev.fvkli.ui.components.LibraryScopeToggle
import io.github.maxkunev.fvkli.ui.theme.FvkColors
import kotlin.math.roundToInt

@Composable
fun PlaylistShelf(
    playlists: List<Playlist>,
    tracksByPlaylist: Map<String, List<Track>>,
    showAllTracks: Boolean,
    isPlaylistSelectionMode: Boolean,
    selectedPlaylistIds: Set<String>,
    dimmed: Boolean,
    isRightHandedLayout: Boolean = true,
    playingPlaylistId: String? = null,
    isPlaying: Boolean = false,
    onShowAllTracksChange: (Boolean) -> Unit,
    onPlaylistClick: (Playlist) -> Unit,
    onPlaylistLongClick: (Playlist, PlaylistAnchor) -> Unit,
    onExpandGrid: (PlaylistShelfAnchor) -> Unit,
    modifier: Modifier = Modifier
) {
    if (playlists.isEmpty()) return

    val density = LocalDensity.current
    val pageCount = ((playlists.size + 2) / 3).coerceAtLeast(1)
    val pagerState = rememberPagerState(pageCount = { pageCount })
    val hasOverflow = playlists.size > 3

    val shelfHorizontalInset = 6.dp
    val insetPx = with(density) { shelfHorizontalInset.toPx() }
    var shelfAnchor by remember { mutableStateOf(PlaylistShelfAnchor()) }

    val toggleAlignment = if (isRightHandedLayout) Alignment.CenterEnd else Alignment.CenterStart
    val expandAlignment = if (isRightHandedLayout) Alignment.CenterStart else Alignment.CenterEnd

    Column(
        modifier = modifier
            .fillMaxWidth()
            .graphicsLayer { alpha = if (dimmed) 0.45f else 1f },
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        HorizontalPager(
            state = pagerState,
            modifier = Modifier
                .fillMaxWidth()
                .onGloballyPositioned { coords ->
                    val pos = coords.positionInRoot()
                    shelfAnchor = PlaylistShelfAnchor(
                        leftPx = pos.x + insetPx,
                        topPx = pos.y,
                        widthPx = (coords.size.width - insetPx * 2f).roundToInt().coerceAtLeast(0)
                    )
                },
            contentPadding = PaddingValues(horizontal = shelfHorizontalInset),
            pageSpacing = 12.dp
        ) { page ->
            val startIndex = page * 3
            val pageItems = if (startIndex < playlists.size) {
                playlists.subList(startIndex, minOf(startIndex + 3, playlists.size))
            } else {
                emptyList()
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                for (slot in 0 until 3) {
                    val playlist = pageItems.getOrNull(slot)
                    if (playlist != null) {
                        PlaylistTile(
                            playlist = playlist,
                            isCurrent = playlist.id == playingPlaylistId,
                            isPlaying = isPlaying,
                            playlistTracks = tracksByPlaylist[playlist.id].orEmpty(),
                            isSelectionMode = isPlaylistSelectionMode,
                            isSelected = playlist.id in selectedPlaylistIds,
                            onClick = { onPlaylistClick(playlist) },
                            onLongClick = { anchor -> onPlaylistLongClick(playlist, anchor) },
                            modifier = Modifier.weight(1f)
                        )
                    } else {
                        Spacer(modifier = Modifier.weight(1f))
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(6.dp))

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(28.dp)
                .padding(horizontal = shelfHorizontalInset)
        ) {
            LibraryScopeToggle(
                showAllTracks = showAllTracks,
                onShowAllTracksChange = onShowAllTracksChange,
                modifier = Modifier.align(toggleAlignment)
            )

            if (hasOverflow) {
                Row(
                    modifier = Modifier.align(Alignment.Center),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    repeat(pageCount) { index ->
                        val active = pagerState.currentPage == index
                        Box(
                            modifier = Modifier
                                .size(if (active) 6.dp else 5.dp)
                                .clip(CircleShape)
                                .background(
                                    if (active) FvkColors.Accent else Color.White.copy(alpha = 0.25f)
                                )
                        )
                    }
                }

                Surface(
                    onClick = { onExpandGrid(shelfAnchor) },
                    shape = RoundedCornerShape(50),
                    color = FvkColors.SurfaceElevated,
                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.08f)),
                    modifier = Modifier.align(expandAlignment)
                ) {
                    Box(
                        modifier = Modifier
                            .width(36.dp)
                            .height(28.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.KeyboardArrowDown,
                            contentDescription = "Expand playlists",
                            tint = FvkColors.TextPrimary.copy(alpha = 0.85f),
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }

        HorizontalDivider(
            color = FvkColors.DividerSubtle,
            modifier = Modifier.padding(top = 8.dp, bottom = 6.dp)
        )
    }
}