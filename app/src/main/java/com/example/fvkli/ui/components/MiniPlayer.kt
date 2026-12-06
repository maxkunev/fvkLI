package com.example.fvkli.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.fvkli.models.Track
import com.example.fvkli.ui.components.common.CurvedTab
import com.example.fvkli.ui.theme.FvkColors
import kotlin.math.abs
import com.example.fvkli.ui.components.common.PlaybackIcons

@Composable
fun MiniPlayer(
    track: Track?,
    isPlaying: Boolean,
    isShuffleEnabled: Boolean,
    isRepeatOneEnabled: Boolean,
    playbackSpeed: Float,
    hasActiveEffects: Boolean = false,
    onClick: () -> Unit,
    onPrevious: () -> Unit,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
    onCloseClick: () -> Unit
) {
    var displayedTrack by remember { mutableStateOf(track) }
    if (track != null) {
        displayedTrack = track
    }

    val isAudioModified = abs(playbackSpeed - 1f) > 0.01f || hasActiveEffects
    val inactiveIndicator = Color.White.copy(alpha = 0.28f)

    AnimatedVisibility(
        visible = track != null,
        enter = slideInVertically(
            initialOffsetY = { it },
            animationSpec = tween(durationMillis = 260, easing = FastOutSlowInEasing)
        ) + fadeIn(animationSpec = tween(durationMillis = 200)),
        exit = slideOutVertically(
            targetOffsetY = { it },
            animationSpec = tween(durationMillis = 240, easing = FastOutSlowInEasing)
        ) + fadeOut(animationSpec = tween(durationMillis = 180))
    ) {
        val activeTrack = displayedTrack ?: return@AnimatedVisibility

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(Color.Transparent)
        ) {
            CurvedTab(
                icon = Icons.Rounded.Close,
                contentDescription = "Close player",
                backgroundColor = FvkColors.SurfaceContainer,
                onClick = onCloseClick,
                width = 69.dp,
                height = 26.dp,
                iconSize = 18.dp,
                modifier = Modifier.padding(start = 6.dp)
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(FvkColors.SurfaceContainer)
                    .clickable(onClick = onClick)
                    .navigationBarsPadding()
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(42.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(FvkColors.Surface),
                    contentAlignment = Alignment.Center
                ) {
                    if (activeTrack.coverFile != null) {
                        AsyncImage(
                            model = activeTrack.coverFile,
                            contentDescription = "Cover",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    } else {
                        Icon(Icons.Rounded.MusicNote, contentDescription = null, tint = Color.Gray)
                    }
                }

                Spacer(modifier = Modifier.width(10.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = activeTrack.title,
                        color = FvkColors.TextPrimary,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 15.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = activeTrack.artist,
                        color = FvkColors.TextSecondary,
                        fontSize = 13.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Spacer(modifier = Modifier.width(4.dp))

                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(
                            onClick = onPrevious,
                            modifier = Modifier.size(width = 40.dp, height = 34.dp)
                        ) {
                            Icon(
                                Icons.Rounded.SkipPrevious,
                                contentDescription = "Prev",
                                tint = FvkColors.TextPrimary
                            )
                        }
                        IconButton(
                            onClick = onPlayPause,
                            modifier = Modifier.size(width = 40.dp, height = 34.dp)
                        ) {
                            Icon(
                                imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                contentDescription = "Play/Pause",
                                tint = FvkColors.Accent
                            )
                        }
                        IconButton(
                            onClick = onNext,
                            modifier = Modifier.size(width = 40.dp, height = 34.dp)
                        ) {
                            Icon(
                                Icons.Rounded.SkipNext,
                                contentDescription = "Next",
                                tint = FvkColors.TextPrimary
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(2.dp))

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = PlaybackIcons.Shuffle,
                            contentDescription = null,
                            tint = if (isShuffleEnabled) FvkColors.Accent else inactiveIndicator,
                            modifier = Modifier.size(13.dp)
                        )
                        Icon(
                            imageVector = Icons.Rounded.Speed,
                            contentDescription = null,
                            tint = if (isAudioModified) FvkColors.Accent else inactiveIndicator,
                            modifier = Modifier.size(12.dp)
                        )
                        Icon(
                            imageVector = PlaybackIcons.Repeat,
                            contentDescription = null,
                            tint = if (isRepeatOneEnabled) FvkColors.Accent else inactiveIndicator,
                            modifier = Modifier.size(13.dp)
                        )
                    }
                }
            }
        }
    }
}