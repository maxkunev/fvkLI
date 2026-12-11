package io.github.maxkunev.fvkli.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.automirrored.rounded.Shortcut
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.rounded.PlaylistRemove
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.maxkunev.fvkli.models.TrackSwipeAction
import io.github.maxkunev.fvkli.ui.theme.FvkColors
import kotlinx.coroutines.launch
import androidx.compose.material.icons.automirrored.rounded.QueueMusic

@Composable
fun SwipeableTrackRow(
    trackId: String,
    inPlaylist: Boolean,
    swipeAction: TrackSwipeAction,
    enabled: Boolean,
    onSwipeTriggered: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    if (!enabled || swipeAction == TrackSwipeAction.NONE) {
        Box(modifier = modifier.fillMaxWidth()) { content() }
        return
    }

    val density = LocalDensity.current
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val latestOnTriggered by rememberUpdatedState(onSwipeTriggered)

    val rowShape = remember { RoundedCornerShape(14.dp) }
    val thresholdPx = with(density) { 78.dp.toPx() }
    val maxDragPx = with(density) { 116.dp.toPx() }

    val offsetX = remember(trackId) { Animatable(0f) }
    var passedThreshold by remember(trackId) { mutableStateOf(false) }
    val isSwiping by remember(trackId) {
        derivedStateOf { offsetX.value < -0.5f }
    }

    val icon = when (swipeAction) {
        TrackSwipeAction.DELETE -> Icons.Filled.Delete
        TrackSwipeAction.SHARE -> Icons.AutoMirrored.Rounded.Shortcut
        TrackSwipeAction.QUEUE -> Icons.AutoMirrored.Rounded.QueueMusic
        TrackSwipeAction.PLAYLIST -> if (inPlaylist) {
            Icons.Rounded.PlaylistRemove
        } else {
            Icons.AutoMirrored.Rounded.PlaylistAdd
        }
        TrackSwipeAction.EDIT -> Icons.Filled.Edit
        TrackSwipeAction.NONE -> Icons.Filled.Edit
    }

    val shortLabel = when (swipeAction) {
        TrackSwipeAction.DELETE -> "Delete"
        TrackSwipeAction.SHARE -> "Share"
        TrackSwipeAction.QUEUE -> "Queue"
        TrackSwipeAction.PLAYLIST -> if (inPlaylist) "Remove" else "Playlist"
        TrackSwipeAction.EDIT -> "Edit"
        TrackSwipeAction.NONE -> ""
    }

    val activeColor = when (swipeAction) {
        TrackSwipeAction.DELETE -> Color(0xFFD9383A)
        TrackSwipeAction.SHARE -> Color(0xFF3B7DDD)
        TrackSwipeAction.QUEUE -> Color(0xFFD9A000)
        TrackSwipeAction.PLAYLIST -> if (inPlaylist) Color(0xFFD97706) else Color(0xFF1AA34A)
        TrackSwipeAction.EDIT -> Color(0xFF6366F1)
        TrackSwipeAction.NONE -> FvkColors.SurfaceElevated
    }

    val backdropColor by animateColorAsState(
        targetValue = if (passedThreshold) activeColor else activeColor.copy(alpha = 0.42f),
        animationSpec = tween(durationMillis = 160),
        label = "swipeBackdropColor"
    )

    val iconScale by animateFloatAsState(
        targetValue = if (passedThreshold) 1.15f else 0.92f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium
        ),
        label = "swipeIconScale"
    )

    Box(
        modifier = modifier
            .fillMaxWidth()
            .clip(rowShape)
            .pointerInput(trackId, swipeAction, enabled) {
                detectHorizontalDragGestures(
                    onDragStart = {
                        passedThreshold = false
                    },
                    onHorizontalDrag = { change, dragAmount ->
                        val current = offsetX.value
                        if (current == 0f && dragAmount > 0f) return@detectHorizontalDragGestures
                        change.consume()

                        val dampedDelta = if (current <= -thresholdPx && dragAmount < 0f) {
                            dragAmount * 0.28f
                        } else {
                            dragAmount
                        }
                        val next = (current + dampedDelta).coerceIn(-maxDragPx, 0f)

                        scope.launch {
                            offsetX.snapTo(next)
                        }

                        val nowPassed = next <= -thresholdPx
                        if (nowPassed && !passedThreshold) {
                            passedThreshold = true
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        } else if (!nowPassed && passedThreshold) {
                            passedThreshold = false
                        }
                    },
                    onDragEnd = {
                        val shouldTrigger = offsetX.value <= -thresholdPx
                        passedThreshold = false
                        if (shouldTrigger) {
                            latestOnTriggered()
                        }
                        scope.launch {
                            offsetX.animateTo(
                                targetValue = 0f,
                                animationSpec = spring(
                                    dampingRatio = 0.78f,
                                    stiffness = Spring.StiffnessMedium
                                )
                            )
                        }
                    },
                    onDragCancel = {
                        passedThreshold = false
                        scope.launch {
                            offsetX.animateTo(
                                targetValue = 0f,
                                animationSpec = spring(
                                    dampingRatio = 0.78f,
                                    stiffness = Spring.StiffnessMedium
                                )
                            )
                        }
                    }
                )
            }
    ) {
        if (isSwiping) {
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .background(FvkColors.SurfaceElevated)
                    .background(backdropColor)
            ) {
                Column(
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        .width(88.dp)
                        .graphicsLayer {
                            val progress = (-offsetX.value / thresholdPx).coerceIn(0f, 1f)
                            alpha = (progress * 1.3f).coerceIn(0f, 1f)
                        },
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = shortLabel,
                        tint = Color.White,
                        modifier = Modifier
                            .size(21.dp)
                            .graphicsLayer {
                                scaleX = iconScale
                                scaleY = iconScale
                            }
                    )
                    Spacer(modifier = Modifier.height(3.dp))
                    Text(
                        text = shortLabel,
                        color = Color.White,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Clip
                    )
                }
            }
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .graphicsLayer { translationX = offsetX.value }
                .then(
                    if (isSwiping) {
                        Modifier
                            .clip(rowShape)
                            .background(FvkColors.Background)
                    } else {
                        Modifier
                    }
                )
        ) {
            content()
        }
    }
}