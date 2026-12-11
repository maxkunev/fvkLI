package io.github.maxkunev.fvkli.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.maxkunev.fvkli.ui.theme.FvkColors

@Composable
fun LibraryScopeToggle(
    showAllTracks: Boolean,
    onShowAllTracksChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    val pillShape = remember { RoundedCornerShape(50) }

    val thumbOffset by animateDpAsState(
        targetValue = if (showAllTracks) 30.dp else 0.dp,
        animationSpec = spring(
            dampingRatio = 0.82f,
            stiffness = Spring.StiffnessMediumLow
        ),
        label = "scopeThumbOffset"
    )

    val thumbFill by animateColorAsState(
        targetValue = if (showAllTracks) {
            FvkColors.Accent.copy(alpha = 0.22f)
        } else {
            Color.White.copy(alpha = 0.14f)
        },
        animationSpec = tween(durationMillis = 180),
        label = "scopeThumbFill"
    )

    val thumbBorder by animateColorAsState(
        targetValue = if (showAllTracks) {
            FvkColors.Accent.copy(alpha = 0.42f)
        } else {
            Color.White.copy(alpha = 0.12f)
        },
        animationSpec = tween(durationMillis = 180),
        label = "scopeThumbBorder"
    )

    val looseIconTint by animateColorAsState(
        targetValue = if (!showAllTracks) FvkColors.TextPrimary else Color.White.copy(alpha = 0.42f),
        animationSpec = tween(durationMillis = 160),
        label = "looseIconTint"
    )

    val allIconTint by animateColorAsState(
        targetValue = if (showAllTracks) FvkColors.Accent else Color.White.copy(alpha = 0.42f),
        animationSpec = tween(durationMillis = 160),
        label = "allIconTint"
    )

    Box(
        modifier = modifier
            .width(64.dp)
            .height(28.dp)
            .clip(pillShape)
            .background(FvkColors.SurfaceElevated)
            .border(1.dp, Color.White.copy(alpha = 0.08f), pillShape)
            .padding(2.dp)
    ) {
        Box(
            modifier = Modifier
                .offset(x = thumbOffset)
                .width(30.dp)
                .fillMaxHeight()
                .clip(pillShape)
                .background(thumbFill)
                .border(0.75.dp, thumbBorder, pillShape)
        )

        Row(modifier = Modifier.fillMaxSize()) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .semantics { contentDescription = "Library tracks" }
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        role = Role.Tab
                    ) {
                        if (showAllTracks) {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onShowAllTracksChange(false)
                        }
                    },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.MusicNote,
                    contentDescription = null,
                    tint = looseIconTint,
                    modifier = Modifier.size(15.dp)
                )
            }

            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .semantics { contentDescription = "All tracks" }
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        role = Role.Tab
                    ) {
                        if (!showAllTracks) {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onShowAllTracksChange(true)
                        }
                    },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.LibraryMusic,
                    contentDescription = null,
                    tint = allIconTint,
                    modifier = Modifier.size(15.dp)
                )
            }
        }
    }
}