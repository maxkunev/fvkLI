package com.example.fvkli.ui.library

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.fvkli.data.DownloadState
import com.example.fvkli.ui.theme.FvkColors

@Composable
fun DownloadFab(
    downloadState: DownloadState,
    showBadge: Boolean,
    bottomPadding: Dp,
    onFabClick: () -> Unit,
    onBadgeClick: () -> Unit,
    onFabPositioned: (Offset) -> Unit,
    modifier: Modifier = Modifier
) {
    val isLoading = downloadState.isLoading

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier
            .padding(bottom = bottomPadding)
            .then(
                if (showBadge) {
                    Modifier.clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = onBadgeClick
                    )
                } else {
                    Modifier
                }
            )
    ) {
        AnimatedVisibility(
            visible = showBadge,
            enter = fadeIn() + expandVertically(),
            exit = fadeOut() + shrinkVertically()
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Surface(
                    shape = CircleShape,
                    color = FvkColors.SurfaceElevated,
                    border = BorderStroke(1.dp, FvkColors.Accent.copy(alpha = 0.65f)),
                    shadowElevation = 8.dp,
                    modifier = Modifier.defaultMinSize(minWidth = 60.dp, minHeight = 32.dp)
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        Text(
                            text = if (downloadState.totalCount > 0) {
                                "${downloadState.currentIndex}/${downloadState.totalCount}"
                            } else {
                                "..."
                            },
                            color = FvkColors.TextPrimary,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }

                Spacer(modifier = Modifier.height(4.dp))
            }
        }

        Box(
            modifier = Modifier.size(64.dp),
            contentAlignment = Alignment.Center
        ) {
            if (isLoading) {
                if (downloadState.totalCount > 0) {
                    val currentFraction = downloadState.progress ?: 0f
                    val completedBeforeCurrent = (downloadState.currentIndex - 1).coerceAtLeast(0)
                    val overallProgress =
                        ((completedBeforeCurrent + currentFraction) / downloadState.totalCount.toFloat())
                            .coerceIn(0f, 1f)
                    val animatedRing by animateFloatAsState(
                        targetValue = overallProgress,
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