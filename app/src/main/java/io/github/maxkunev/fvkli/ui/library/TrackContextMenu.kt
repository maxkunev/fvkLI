package io.github.maxkunev.fvkli.ui.library

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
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
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.automirrored.rounded.Shortcut
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.rounded.CheckCircleOutline
import androidx.compose.material.icons.rounded.DriveFileMove
import androidx.compose.material.icons.rounded.PlaylistRemove
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import io.github.maxkunev.fvkli.models.Track
import io.github.maxkunev.fvkli.ui.components.TrackAnchor
import io.github.maxkunev.fvkli.ui.components.TrackItem
import io.github.maxkunev.fvkli.ui.components.common.FloatingMenuCard
import io.github.maxkunev.fvkli.ui.components.common.FloatingMenuDivider
import io.github.maxkunev.fvkli.ui.components.common.FloatingMenuRow
import io.github.maxkunev.fvkli.ui.theme.FvkColors
import kotlin.math.roundToInt
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.material.icons.automirrored.rounded.QueueMusic

@Composable
fun TrackContextMenuOverlay(
    track: Track?,
    anchor: TrackAnchor,
    isGrid: Boolean,
    isCurrent: Boolean,
    isPlaying: Boolean,
    onDismiss: () -> Unit,
    onSelect: (Track) -> Unit = {},
    onAddToQueue: (Track) -> Unit = {},
    onAddOrMoveToPlaylist: (Track) -> Unit = {},
    onRemoveFromPlaylist: (Track) -> Unit = {},
    onShare: (Track) -> Unit = {},
    onEdit: (Track) -> Unit,
    onDelete: (Track) -> Unit
) {
    AnimatedVisibility(
        visible = track != null,
        enter = fadeIn(),
        exit = fadeOut()
    ) {
        track?.let { selectedTrack ->
            BackHandler(onBack = onDismiss)

            val density = LocalDensity.current
            val inPlaylist = selectedTrack.playlistId != null
            var measuredContentHeightPx by remember(selectedTrack.id) { mutableIntStateOf(0) }
            var measuredMenuWidthPx by remember(selectedTrack.id) { mutableIntStateOf(0) }

            val liftScale by animateFloatAsState(
                targetValue = if (track != null) 1.03f else 1f,
                label = "cardLift"
            )

            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxSize()
                    .background(FvkColors.Scrim)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = onDismiss
                    )
            ) {
                val screenWidthPx = constraints.maxWidth.toFloat()
                val screenHeightPx = constraints.maxHeight.toFloat()

                val minTopPx = with(density) { 48.dp.toPx() }
                val bottomPadPx = with(density) { 24.dp.toPx() }
                val fallbackReservePx = with(density) {
                    if (isGrid) 380.dp.toPx() else if (inPlaylist) 340.dp.toPx() else 290.dp.toPx()
                }
                val effectiveHeightPx = if (measuredContentHeightPx > 0) {
                    measuredContentHeightPx + bottomPadPx
                } else {
                    fallbackReservePx
                }
                val maxTopPx = (screenHeightPx - effectiveHeightPx).coerceAtLeast(minTopPx)
                val clampedY = anchor.y.coerceIn(minTopPx, maxTopPx).roundToInt()

                val cardWidthDp = if (anchor.widthPx > 0) {
                    with(density) { anchor.widthPx.toDp() }
                } else {
                    maxWidth - 16.dp
                }
                val minMenuWidthDp = if (inPlaylist) 210.dp else 178.dp
                val effectiveMenuWidthPx = if (measuredMenuWidthPx > 0) {
                    measuredMenuWidthPx.toFloat()
                } else {
                    with(density) { minMenuWidthDp.toPx() }
                }
                val isLeftColumn = isGrid && (anchor.x + anchor.widthPx / 2f) < (screenWidthPx / 2f)
                val rawMenuOffsetX = if (isLeftColumn) {
                    0
                } else {
                    (anchor.widthPx - effectiveMenuWidthPx).roundToInt()
                }
                val edgePadPx = with(density) { 12.dp.toPx() }
                val minOffsetX = (-anchor.x + edgePadPx).roundToInt()
                val maxOffsetX = (screenWidthPx - anchor.x - effectiveMenuWidthPx - edgePadPx).roundToInt()
                val menuOffsetX = rawMenuOffsetX.coerceIn(minOffsetX, maxOffsetX.coerceAtLeast(minOffsetX))

                Column(
                    modifier = Modifier
                        .offset { IntOffset(anchor.x.roundToInt(), clampedY) }
                        .width(cardWidthDp)
                        .onSizeChanged { measuredContentHeightPx = it.height }
                ) {
                    Box(
                        modifier = Modifier.graphicsLayer {
                            scaleX = liftScale
                            scaleY = liftScale
                        }
                    ) {
                        TrackItem(
                            track = selectedTrack,
                            isCurrent = isCurrent,
                            isPlaying = isPlaying,
                            isGrid = isGrid,
                            isElevated = true,
                            onClick = onDismiss
                        )
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    FloatingMenuCard(
                        modifier = Modifier
                            .offset { IntOffset(menuOffsetX, 0) }
                            .width(IntrinsicSize.Max)
                            .widthIn(min = minMenuWidthDp)
                            .onSizeChanged { measuredMenuWidthPx = it.width }
                    ) {
                        FloatingMenuRow("Select", Icons.Rounded.CheckCircleOutline) {
                            onDismiss()
                            onSelect(selectedTrack)
                        }
                        FloatingMenuDivider()
                        FloatingMenuRow("Add to queue", Icons.AutoMirrored.Rounded.QueueMusic) {
                            onDismiss()
                            onAddToQueue(selectedTrack)
                        }
                        FloatingMenuDivider()
                        FloatingMenuRow(
                            text = if (inPlaylist) "Move to playlist" else "Add to playlist",
                            icon = if (inPlaylist) {
                                Icons.Rounded.DriveFileMove
                            } else {
                                Icons.AutoMirrored.Rounded.PlaylistAdd
                            }
                        ) {
                            onDismiss()
                            onAddOrMoveToPlaylist(selectedTrack)
                        }
                        if (inPlaylist) {
                            FloatingMenuDivider()
                            FloatingMenuRow("Remove from playlist", Icons.Rounded.PlaylistRemove) {
                                onDismiss()
                                onRemoveFromPlaylist(selectedTrack)
                            }
                        }
                        FloatingMenuDivider()
                        FloatingMenuRow("Share", Icons.AutoMirrored.Rounded.Shortcut) {
                            onDismiss()
                            onShare(selectedTrack)
                        }
                        FloatingMenuDivider()
                        FloatingMenuRow("Edit", Icons.Filled.Edit) {
                            onDismiss()
                            onEdit(selectedTrack)
                        }
                        FloatingMenuDivider()
                        FloatingMenuRow("Delete", Icons.Filled.Delete, FvkColors.Danger) {
                            onDismiss()
                            onDelete(selectedTrack)
                        }
                    }
                }
            }
        }
    }
}