package io.github.maxkunev.fvkli.ui.library.playlist

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Shortcut
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.rounded.CheckCircleOutline
import androidx.compose.material.icons.rounded.Unarchive
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import io.github.maxkunev.fvkli.models.Playlist
import io.github.maxkunev.fvkli.models.Track
import io.github.maxkunev.fvkli.ui.components.common.FloatingMenuCard
import io.github.maxkunev.fvkli.ui.components.common.FloatingMenuDivider
import io.github.maxkunev.fvkli.ui.components.common.FloatingMenuRow
import io.github.maxkunev.fvkli.ui.theme.FvkColors
import kotlin.math.roundToInt

@Composable
fun PlaylistContextMenuOverlay(
    playlist: Playlist?,
    playlistTracks: List<Track>,
    anchor: PlaylistAnchor,
    isCurrent: Boolean = false,
    isPlaying: Boolean = false,
    onDismiss: () -> Unit,
    onSelect: (Playlist) -> Unit,
    onEdit: (Playlist) -> Unit,
    onDisband: (Playlist) -> Unit,
    onShare: (Playlist) -> Unit,
    onDelete: (Playlist) -> Unit
) {
    AnimatedVisibility(
        visible = playlist != null,
        enter = fadeIn(tween(140)),
        exit = fadeOut(tween(100))
    ) {
        playlist?.let { selected ->
            BackHandler(onBack = onDismiss)

            val density = LocalDensity.current
            val config = LocalConfiguration.current
            val screenWidthPx = with(density) { config.screenWidthDp.dp.toPx() }
            val screenHeightPx = with(density) { config.screenHeightDp.dp.toPx() }

            val minTopPx = with(density) { 48.dp.toPx() }
            val bottomReservePx = with(density) { 410.dp.toPx() }
            val maxTopPx = (screenHeightPx - bottomReservePx).coerceAtLeast(minTopPx)
            val clampedY = anchor.y.coerceIn(minTopPx, maxTopPx).roundToInt()

            val cardWidthDp = if (anchor.widthPx > 0) {
                with(density) { anchor.widthPx.toDp() }
            } else {
                104.dp
            }
            val menuWidthDp = 160.dp
            val menuWidthPx = with(density) { menuWidthDp.toPx() }
            val edgePadPx = with(density) { 12.dp.toPx() }

            val cardCenterX = anchor.x + anchor.widthPx / 2f
            val rawMenuOffsetX = when {
                cardCenterX < screenWidthPx / 3f -> 0
                cardCenterX > screenWidthPx * 2f / 3f -> (anchor.widthPx - menuWidthPx).roundToInt()
                else -> ((anchor.widthPx - menuWidthPx) / 2f).roundToInt()
            }
            val minOffsetX = (-anchor.x + edgePadPx).roundToInt()
            val maxOffsetX = (screenWidthPx - anchor.x - menuWidthPx - edgePadPx).roundToInt()
            val menuOffsetX = rawMenuOffsetX.coerceIn(minOffsetX, maxOffsetX.coerceAtLeast(minOffsetX))

            val liftScale by animateFloatAsState(
                targetValue = if (playlist != null) 1.04f else 1f,
                label = "playlistCardLift"
            )

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.5f))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = onDismiss
                    )
            ) {
                Column(
                    modifier = Modifier
                        .offset { IntOffset(anchor.x.roundToInt(), clampedY) }
                        .width(cardWidthDp)
                ) {
                    Box(
                        modifier = Modifier.graphicsLayer {
                            scaleX = liftScale
                            scaleY = liftScale
                        }
                    ) {
                        PlaylistTile(
                            isCurrent = isCurrent,
                            isPlaying = isPlaying,
                            playlist = selected,
                            playlistTracks = playlistTracks,
                            isElevated = true,
                            onClick = onDismiss
                        )
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    FloatingMenuCard(
                        modifier = Modifier
                            .offset { IntOffset(menuOffsetX, 0) }
                            .width(menuWidthDp)
                    ) {
                        FloatingMenuRow("Select", Icons.Rounded.CheckCircleOutline) {
                            onDismiss()
                            onSelect(selected)
                        }
                        FloatingMenuDivider()
                        FloatingMenuRow("Edit", Icons.Filled.Edit) {
                            onDismiss()
                            onEdit(selected)
                        }
                        FloatingMenuDivider()
                        FloatingMenuRow("Disband", Icons.Rounded.Unarchive) {
                            onDismiss()
                            onDisband(selected)
                        }
                        FloatingMenuDivider()
                        FloatingMenuRow("Share", Icons.AutoMirrored.Rounded.Shortcut) {
                            onDismiss()
                            onShare(selected)
                        }
                        FloatingMenuDivider()
                        FloatingMenuRow("Delete", Icons.Filled.Delete, FvkColors.Danger) {
                            onDismiss()
                            onDelete(selected)
                        }
                    }
                }
            }
        }
    }
}