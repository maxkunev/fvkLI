package io.github.maxkunev.fvkli.ui.library

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.maxkunev.fvkli.models.DownloadQueueState
import io.github.maxkunev.fvkli.ui.theme.FvkColors
import androidx.compose.material.icons.automirrored.rounded.QueueMusic

@Composable
fun DownloadFab(
    queueState: DownloadQueueState,
    hideBadge: Boolean,
    playbackQueueCount: Int,
    hideQueueBadge: Boolean,
    badgesEnabled: Boolean = true,
    bottomPadding: Dp,
    onFabClick: () -> Unit,
    onBadgeClick: () -> Unit,
    onQueueBadgeClick: () -> Unit,
    onFabPositioned: (Offset) -> Unit,
    modifier: Modifier = Modifier
){
    val isDownloading = queueState.isDownloading
    val failedCount = queueState.failedCount
    val showBadge = !hideBadge && (isDownloading || failedCount > 0)
    val showPlaybackQueueBadge = !hideQueueBadge && playbackQueueCount > 0
    val active = queueState.activeTask

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier.padding(bottom = bottomPadding)
    ) {
        AnimatedVisibility(
            visible = showBadge,
            enter = fadeIn() + expandVertically(),
            exit = fadeOut() + shrinkVertically()
        ) {
            val isErrorOnly = !isDownloading && failedCount > 0
            val borderColor = if (isErrorOnly) {
                FvkColors.Danger.copy(alpha = 0.85f)
            } else {
                FvkColors.Accent.copy(alpha = 0.65f)
            }

            val badgeText = when {
                isErrorOnly -> "! $failedCount"
                queueState.activeAndQueuedCount > 1 -> "${queueState.activeAndQueuedCount}"
                active != null && active.totalCount > 1 -> "${active.currentIndex}/${active.totalCount}"
                active?.progress != null -> "${(active.progress * 100).toInt()}%"
                else -> "..."
            }

            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Surface(
                    shape = CircleShape,
                    color = FvkColors.SurfaceElevated,
                    border = BorderStroke(1.dp, borderColor),
                    shadowElevation = 8.dp,
                    modifier = Modifier
                        .defaultMinSize(minWidth = 54.dp, minHeight = 32.dp)
                        .clip(CircleShape)
                        .clickable(enabled = badgesEnabled, onClick = onBadgeClick)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp, Alignment.CenterHorizontally),
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        Text(
                            text = badgeText,
                            color = if (isErrorOnly) FvkColors.Danger else FvkColors.TextPrimary,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold
                        )
                        if (isDownloading && failedCount > 0) {
                            Box(
                                modifier = Modifier
                                    .size(7.dp)
                                    .clip(CircleShape)
                                    .background(FvkColors.Danger)
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(6.dp))
            }
        }

        AnimatedVisibility(
            visible = showPlaybackQueueBadge,
            enter = fadeIn() + expandVertically(),
            exit = fadeOut() + shrinkVertically()
        ) {
            val queueAccent = Color(0xFFF5B700)
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Surface(
                    shape = CircleShape,
                    color = FvkColors.SurfaceElevated,
                    border = BorderStroke(1.dp, queueAccent.copy(alpha = 0.7f)),
                    shadowElevation = 8.dp,
                    modifier = Modifier
                        .defaultMinSize(minWidth = 54.dp, minHeight = 32.dp)
                        .clip(CircleShape)
                        .clickable(enabled = badgesEnabled, onClick = onQueueBadgeClick)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally),
                        modifier = Modifier.padding(horizontal = 11.dp, vertical = 6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.QueueMusic,
                            contentDescription = "Playback queue",
                            tint = queueAccent,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = "$playbackQueueCount",
                            color = FvkColors.TextPrimary,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }

                Spacer(modifier = Modifier.height(6.dp))
            }
        }

        Box(
            modifier = Modifier.size(64.dp),
            contentAlignment = Alignment.Center
        ) {
            if (isDownloading) {
                val ringProgress: Float? = when {
                    active == null -> null
                    active.totalCount > 1 -> {
                        val completedBefore = (active.currentIndex - 1).coerceAtLeast(0)
                        ((completedBefore + (active.progress ?: 0f)) / active.totalCount.toFloat())
                            .coerceIn(0f, 1f)
                    }
                    else -> active.progress?.coerceIn(0f, 1f)
                }

                if (ringProgress != null) {
                    val animatedRing by animateFloatAsState(
                        targetValue = ringProgress,
                        animationSpec = tween(durationMillis = 250),
                        label = "fabRingProgress"
                    )
                    CircularProgressIndicator(
                        progress = { animatedRing },
                        color = FvkColors.TextPrimary,
                        trackColor = Color.White.copy(alpha = 0.18f),
                        strokeWidth = 3.dp,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    CircularProgressIndicator(
                        color = FvkColors.TextPrimary,
                        trackColor = Color.White.copy(alpha = 0.18f),
                        strokeWidth = 3.dp,
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }

            FloatingActionButton(
                onClick = onFabClick,
                shape = CircleShape,
                containerColor = FvkColors.Accent,
                contentColor = Color.Black,
                modifier = Modifier
                    .size(56.dp)
                    .onGloballyPositioned { coords ->
                        onFabPositioned(coords.positionInRoot())
                    }
            ) {
                Icon(Icons.Rounded.Add, contentDescription = "Add track")
            }
        }
    }
}