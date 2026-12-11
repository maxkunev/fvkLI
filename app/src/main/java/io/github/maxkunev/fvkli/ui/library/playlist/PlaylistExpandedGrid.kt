package io.github.maxkunev.fvkli.ui.library.playlist

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateIntOffsetAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.maxkunev.fvkli.models.Playlist
import io.github.maxkunev.fvkli.models.Track
import io.github.maxkunev.fvkli.ui.theme.FvkColors
import kotlin.math.roundToInt

@Composable
fun PlaylistExpandedGridOverlay(
    visible: Boolean,
    playlists: List<Playlist>,
    tracksByPlaylist: Map<String, List<Track>>,
    isPlaylistSelectionMode: Boolean,
    selectedPlaylistIds: Set<String>,
    playingPlaylistId: String? = null,
    isPlaying: Boolean = false,
    anchor: PlaylistShelfAnchor = PlaylistShelfAnchor(),
    onDismiss: () -> Unit,
    onPlaylistClick: (Playlist) -> Unit,
    onPlaylistLongClick: (Playlist, PlaylistAnchor) -> Unit,
    onCancelContextMenu: () -> Unit,
    onReorderPlaylists: (List<Playlist>) -> Unit
) {
    AnimatedVisibility(
        visible = visible && playlists.isNotEmpty(),
        enter = fadeIn(),
        exit = fadeOut()
    ) {
        BackHandler(onBack = onDismiss)

        val haptic = LocalHapticFeedback.current
        val density = LocalDensity.current
        val maxGridHeight = (LocalConfiguration.current.screenHeightDp * 0.62f).dp
        val dragSlopPx = with(density) { 10.dp.toPx() }
        val hysteresisPx = with(density) { 10.dp.toPx() }
        val hGap = 12.dp
        val vGap = 14.dp
        val cardHeaderHeight = 44.dp
        val cardHeaderHeightPx = with(density) { cardHeaderHeight.toPx() }
        val statusBarTopPx = WindowInsets.statusBars.getTop(density).toFloat()
        val minTopPx = statusBarTopPx + with(density) { 4.dp.toPx() }

        val scrollState = rememberScrollState()
        var pressedId by remember { mutableStateOf<String?>(null) }
        var workingPlaylists by remember { mutableStateOf(playlists) }
        LaunchedEffect(playlists) {
            if (pressedId == null) {
                workingPlaylists = playlists
            }
        }
        var isDragging by remember { mutableStateOf(false) }
        var cumulativeDrag by remember { mutableStateOf(Offset.Zero) }
        var dragStartSlotOffset by remember { mutableStateOf(Offset.Zero) }
        var dragTileWidthDp by remember { mutableStateOf(0.dp) }
        var dragTileHeightDp by remember { mutableStateOf(0.dp) }

        var overlayRootOffset by remember { mutableStateOf(Offset.Zero) }
        var contentRootOffset by remember { mutableStateOf(Offset.Zero) }

        val latestOnClick by rememberUpdatedState(onPlaylistClick)
        val latestOnLongClick by rememberUpdatedState(onPlaylistLongClick)
        val latestOnCancelMenu by rememberUpdatedState(onCancelContextMenu)
        val latestOnReorder by rememberUpdatedState(onReorderPlaylists)

        val desiredTilesTopPx = if (anchor.topPx > 0f) {
            anchor.topPx - overlayRootOffset.y
        } else {
            statusBarTopPx + with(density) { 56.dp.toPx() }
        }
        val cardTopDp = with(density) {
            (desiredTilesTopPx - cardHeaderHeightPx).coerceAtLeast(minTopPx).toDp()
        }

        val tileSideInsetPx = if (anchor.widthPx > 0) {
            (anchor.leftPx - overlayRootOffset.x).coerceAtLeast(0f)
        } else {
            with(density) { 20.dp.toPx() }
        }
        val outerSidePx = (tileSideInsetPx - with(density) { 10.dp.toPx() })
            .coerceAtLeast(with(density) { 4.dp.toPx() })
        val innerSidePx = (tileSideInsetPx - outerSidePx).coerceAtLeast(0f)
        val outerSideDp = with(density) { outerSidePx.toDp() }
        val innerSideDp = with(density) { innerSidePx.toDp() }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .onGloballyPositioned { coords ->
                    overlayRootOffset = coords.positionInRoot()
                }
                .background(FvkColors.ScrimStrong)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onDismiss
                )
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = cardTopDp, start = outerSideDp, end = outerSideDp)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {}
                    ),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = FvkColors.SurfaceDark,
                    shadowElevation = 16.dp,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 12.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(cardHeaderHeight),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "Playlists",
                                color = FvkColors.TextPrimary,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }

                        BoxWithConstraints(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = maxGridHeight)
                                .padding(horizontal = innerSideDp)
                                .verticalScroll(scrollState, enabled = pressedId == null)
                        ) {
                            val tileWidth = (maxWidth - hGap * 2) / 3f
                            val labelAllowance = (30f * density.fontScale.coerceAtLeast(1f)).dp
                            val tileHeight = tileWidth + labelAllowance

                            val tileWidthPx = with(density) { tileWidth.toPx() }
                            val tileHeightPx = with(density) { tileHeight.toPx() }
                            val hGapPx = with(density) { hGap.toPx() }
                            val vGapPx = with(density) { vGap.toPx() }
                            val stepXPx = tileWidthPx + hGapPx
                            val stepYPx = tileHeightPx + vGapPx

                            val rows = ((workingPlaylists.size + 2) / 3).coerceAtLeast(1)
                            val totalHeight = tileHeight * rows + vGap * (rows - 1).coerceAtLeast(0)

                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(totalHeight)
                                    .onGloballyPositioned { coords ->
                                        contentRootOffset = coords.positionInRoot()
                                    }
                                    .pointerInput(tileWidthPx, tileHeightPx, isPlaylistSelectionMode) {
                                        val touchSlop = viewConfiguration.touchSlop
                                        val longPressTimeout = viewConfiguration.longPressTimeoutMillis

                                        awaitEachGesture {
                                            val down = awaitFirstDown(requireUnconsumed = false)
                                            val hitCol = (down.position.x / stepXPx).toInt()
                                            val hitRow = (down.position.y / stepYPx).toInt()
                                            val inCol = hitCol in 0..2 &&
                                                    (down.position.x - hitCol * stepXPx) <= tileWidthPx
                                            val inRow = hitRow >= 0 &&
                                                    (down.position.y - hitRow * stepYPx) <= tileHeightPx
                                            val hitIndex = hitRow * 3 + hitCol
                                            if (!inCol || !inRow || hitIndex !in workingPlaylists.indices) {
                                                return@awaitEachGesture
                                            }

                                            val hitPlaylist = workingPlaylists[hitIndex]
                                            var liftedBeforeTimeout = false
                                            var movedBeforeTimeout = false
                                            var lastPos = down.position

                                            val longPressed = withTimeoutOrNull(longPressTimeout) {
                                                while (true) {
                                                    val event = awaitPointerEvent(PointerEventPass.Main)
                                                    val change = event.changes.firstOrNull { it.id == down.id }
                                                    if (change == null || !change.pressed) {
                                                        liftedBeforeTimeout = true
                                                        break
                                                    }
                                                    lastPos = change.position
                                                    if ((change.position - down.position).getDistance() > touchSlop) {
                                                        movedBeforeTimeout = true
                                                        break
                                                    }
                                                }
                                                false
                                            } == null

                                            if (liftedBeforeTimeout && !movedBeforeTimeout) {
                                                latestOnClick(hitPlaylist)
                                                return@awaitEachGesture
                                            }
                                            if (!longPressed || isPlaylistSelectionMode) {
                                                return@awaitEachGesture
                                            }

                                            val startSlotX = hitCol * stepXPx
                                            val startSlotY = hitRow * stepYPx
                                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                            pressedId = hitPlaylist.id
                                            isDragging = false
                                            cumulativeDrag = Offset.Zero
                                            dragStartSlotOffset = Offset(startSlotX, startSlotY)
                                            dragTileWidthDp = tileWidth
                                            dragTileHeightDp = tileHeight

                                            latestOnLongClick(
                                                hitPlaylist,
                                                PlaylistAnchor(
                                                    x = contentRootOffset.x + startSlotX,
                                                    y = contentRootOffset.y + startSlotY,
                                                    widthPx = tileWidthPx.roundToInt()
                                                )
                                            )

                                            val dragOriginPos = lastPos
                                            var didReorder = false
                                            var lastSwapFromIndex = -1
                                            var lastSwapPos = Offset.Zero

                                            try {
                                                while (true) {
                                                    val event = awaitPointerEvent(PointerEventPass.Initial)
                                                    val change = event.changes.firstOrNull { it.id == down.id }
                                                    if (change == null || !change.pressed) {
                                                        if (change != null && isDragging) {
                                                            change.consume()
                                                        }
                                                        break
                                                    }

                                                    change.consume()
                                                    val delta = change.position - dragOriginPos

                                                    if (!isDragging) {
                                                        if (delta.getDistance() < dragSlopPx) continue
                                                        isDragging = true
                                                        latestOnCancelMenu()
                                                    }

                                                    cumulativeDrag = delta

                                                    val currentIndex = workingPlaylists.indexOfFirst {
                                                        it.id == hitPlaylist.id
                                                    }
                                                    if (currentIndex < 0) continue

                                                    val centerX = startSlotX + tileWidthPx / 2f + delta.x
                                                    val centerY = startSlotY + tileHeightPx / 2f + delta.y

                                                    val totalRows = ((workingPlaylists.size + 2) / 3).coerceAtLeast(1)
                                                    val targetCol = ((centerX + hGapPx / 2f) / stepXPx)
                                                        .toInt()
                                                        .coerceIn(0, 2)
                                                    val targetRow = ((centerY + vGapPx / 2f) / stepYPx)
                                                        .toInt()
                                                        .coerceIn(0, totalRows - 1)
                                                    val targetIndex = (targetRow * 3 + targetCol)
                                                        .coerceIn(0, workingPlaylists.lastIndex)

                                                    if (targetIndex != currentIndex) {
                                                        val currentCenter = Offset(centerX, centerY)
                                                        val bouncingBack = targetIndex == lastSwapFromIndex &&
                                                                (currentCenter - lastSwapPos).getDistance() < hysteresisPx
                                                        if (!bouncingBack) {
                                                            lastSwapFromIndex = currentIndex
                                                            lastSwapPos = currentCenter
                                                            val mutable = workingPlaylists.toMutableList()
                                                            val movedItem = mutable.removeAt(currentIndex)
                                                            mutable.add(targetIndex, movedItem)
                                                            workingPlaylists = mutable
                                                            didReorder = true
                                                            haptic.performHapticFeedback(
                                                                HapticFeedbackType.TextHandleMove
                                                            )
                                                        }
                                                    }
                                                }
                                            } finally {
                                                pressedId = null
                                                isDragging = false
                                                cumulativeDrag = Offset.Zero
                                                if (didReorder) {
                                                    latestOnReorder(workingPlaylists)
                                                }
                                            }
                                        }
                                    }
                            ) {
                                workingPlaylists.forEachIndexed { index, playlist ->
                                    key(playlist.id) {
                                        val row = index / 3
                                        val col = index % 3
                                        val targetOffset = IntOffset(
                                            (col * stepXPx).roundToInt(),
                                            (row * stepYPx).roundToInt()
                                        )
                                        val animatedOffset by animateIntOffsetAsState(
                                            targetValue = targetOffset,
                                            animationSpec = spring(
                                                dampingRatio = 0.85f,
                                                stiffness = 500f
                                            ),
                                            label = "playlistTilePos"
                                        )
                                        val isHiddenSlot = isDragging && playlist.id == pressedId

                                        Box(
                                            modifier = Modifier
                                                .offset { animatedOffset }
                                                .width(tileWidth)
                                                .height(tileHeight)
                                                .graphicsLayer { alpha = if (isHiddenSlot) 0f else 1f }
                                        ) {
                                            PlaylistTile(
                                                playlist = playlist,
                                                isCurrent = playlist.id == playingPlaylistId,
                                                isPlaying = isPlaying,
                                                playlistTracks = tracksByPlaylist[playlist.id].orEmpty(),
                                                isSelectionMode = isPlaylistSelectionMode,
                                                isSelected = playlist.id in selectedPlaylistIds,
                                                enabled = false,
                                                onClick = {},
                                                onLongClick = null
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            if (isDragging && pressedId != null) {
                val draggedPlaylist = workingPlaylists.find { it.id == pressedId }
                if (draggedPlaylist != null) {
                    val originX = contentRootOffset.x - overlayRootOffset.x + dragStartSlotOffset.x
                    val originY = contentRootOffset.y - overlayRootOffset.y + dragStartSlotOffset.y

                    Box(
                        modifier = Modifier
                            .offset {
                                IntOffset(
                                    (originX + cumulativeDrag.x).roundToInt(),
                                    (originY + cumulativeDrag.y).roundToInt()
                                )
                            }
                            .width(dragTileWidthDp)
                            .height(dragTileHeightDp)
                            .graphicsLayer {
                                scaleX = 1.06f
                                scaleY = 1.06f
                            }
                    ) {
                        PlaylistTile(
                            playlist = draggedPlaylist,
                            playlistTracks = tracksByPlaylist[draggedPlaylist.id].orEmpty(),
                            isCurrent = draggedPlaylist.id == playingPlaylistId,
                            isPlaying = isPlaying,
                            isElevated = true,
                            enabled = false,
                            onClick = {}
                        )
                    }
                }
            }
        }
    }
}