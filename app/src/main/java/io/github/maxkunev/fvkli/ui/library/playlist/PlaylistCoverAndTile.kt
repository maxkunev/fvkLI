package io.github.maxkunev.fvkli.ui.library.playlist

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.QueueMusic
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import io.github.maxkunev.fvkli.models.Playlist
import io.github.maxkunev.fvkli.models.Track
import io.github.maxkunev.fvkli.ui.theme.FvkColors
import java.io.File

data class PlaylistAnchor(
    val x: Float = 0f,
    val y: Float = 0f,
    val widthPx: Int = 0
)

data class PlaylistShelfAnchor(
    val leftPx: Float = 0f,
    val topPx: Float = 0f,
    val widthPx: Int = 0
)

@Composable
fun PlaylistCover(
    playlist: Playlist,
    playlistTracks: List<Track>,
    modifier: Modifier = Modifier,
    cornerRadiusDp: Int = 14,
    showCountBadge: Boolean = true
) {
    val shape = RoundedCornerShape(cornerRadiusDp.dp)
    val customCover = remember(playlist.coverFile) {
        playlist.coverFile?.takeIf(File::exists)
    }
    val trackCovers = remember(playlistTracks, playlist.hideAutoCover) {
        if (playlist.hideAutoCover) emptyList()
        else playlistTracks.mapNotNull { it.coverFile?.takeIf(File::exists) }.distinct().take(4)
    }

    Box(
        modifier = modifier
            .aspectRatio(1f)
            .clip(shape)
            .background(FvkColors.Surface)
            .border(1.dp, FvkColors.Divider, shape),
        contentAlignment = Alignment.Center
    ) {
        when {
            customCover != null -> {
                AsyncImage(
                    model = customCover,
                    contentDescription = playlist.name,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            }
            trackCovers.size >= 4 -> {
                Column(modifier = Modifier.fillMaxSize()) {
                    Row(modifier = Modifier.weight(1f).fillMaxWidth()) {
                        AsyncImage(
                            model = trackCovers[0],
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.weight(1f).fillMaxHeight()
                        )
                        AsyncImage(
                            model = trackCovers[1],
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.weight(1f).fillMaxHeight()
                        )
                    }
                    Row(modifier = Modifier.weight(1f).fillMaxWidth()) {
                        AsyncImage(
                            model = trackCovers[2],
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.weight(1f).fillMaxHeight()
                        )
                        AsyncImage(
                            model = trackCovers[3],
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.weight(1f).fillMaxHeight()
                        )
                    }
                }
            }
            trackCovers.isNotEmpty() -> {
                AsyncImage(
                    model = trackCovers.first(),
                    contentDescription = playlist.name,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            }
            else -> {
                Icon(
                    imageVector = Icons.Rounded.QueueMusic,
                    contentDescription = null,
                    tint = Color.Gray,
                    modifier = Modifier.size(34.dp)
                )
            }
        }

        if (showCountBadge && playlistTracks.isNotEmpty()) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(5.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(Color.Black.copy(alpha = 0.65f))
                    .padding(horizontal = 6.dp, vertical = 2.dp)
            ) {
                Text(
                    text = "${playlistTracks.size}",
                    color = FvkColors.TextPrimary,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun PlaylistTile(
    playlist: Playlist,
    playlistTracks: List<Track>,
    isSelectionMode: Boolean = false,
    isSelected: Boolean = false,
    isElevated: Boolean = false,
    enabled: Boolean = true,
    isCurrent: Boolean = false,
    isPlaying: Boolean = false,
    onClick: () -> Unit,
    onLongClick: ((PlaylistAnchor) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    var anchor by remember { mutableStateOf(PlaylistAnchor()) }
    val shape = RoundedCornerShape(14.dp)

    Column(
        modifier = modifier
            .onGloballyPositioned { coords ->
                val pos = coords.positionInRoot()
                anchor = PlaylistAnchor(pos.x, pos.y, coords.size.width)
            }
            .clip(RoundedCornerShape(12.dp))
            .combinedClickable(
                enabled = enabled,
                onClick = onClick,
                onLongClick = if (onLongClick != null) {
                    {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        onLongClick(anchor)
                    }
                } else null
            )
            .padding(2.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .then(if (isElevated) Modifier.shadow(14.dp, shape) else Modifier)
        ) {
            val borderColor = if (isCurrent) FvkColors.Accent.copy(alpha = 0.85f) else null

            PlaylistCover(
                playlist = playlist,
                playlistTracks = playlistTracks,
                modifier = Modifier
                    .fillMaxWidth()
                    .then(
                        if (borderColor != null) {
                            Modifier.border(width = 1.5.dp, color = borderColor, shape = shape)
                        } else Modifier
                    )
            )

            if (isCurrent) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(5.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(Color.Black.copy(alpha = 0.72f))
                        .padding(vertical = 2.dp)
                ) {
                    PlaylistPlayingWave(isPlaying = isPlaying)
                }
            }

            if (isSelectionMode) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(6.dp)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.6f))
                ) {
                    Icon(
                        imageVector = if (isSelected) {
                            Icons.Rounded.CheckCircle
                        } else {
                            Icons.Rounded.RadioButtonUnchecked
                        },
                        contentDescription = null,
                        tint = if (isSelected) FvkColors.Accent else FvkColors.TextPrimary.copy(alpha = 0.85f),
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(6.dp))

        Text(
            text = playlist.name,
            color = if (isSelected || isCurrent) FvkColors.Accent else FvkColors.TextPrimary,
            fontSize = 12.sp,
            fontWeight = if (isCurrent) FontWeight.SemiBold else FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 2.dp)
        )

        Spacer(modifier = Modifier.height(3.dp))

        Box(
            modifier = Modifier
                .width(24.dp)
                .height(2.dp)
                .clip(RoundedCornerShape(1.dp))
                .background(if (isCurrent) FvkColors.Accent else Color.Transparent)
        )
    }
}

@Composable
private fun PlaylistPlayingWave(
    isPlaying: Boolean,
    modifier: Modifier = Modifier
) {
    val heights = if (isPlaying) {
        val infiniteTransition = rememberInfiniteTransition(label = "playlistWave")
        val bar1 by infiniteTransition.animateFloat(
            initialValue = 0.28f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(420, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "waveBar1"
        )
        val bar2 by infiniteTransition.animateFloat(
            initialValue = 0.95f,
            targetValue = 0.25f,
            animationSpec = infiniteRepeatable(
                animation = tween(340, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "waveBar2"
        )
        val bar3 by infiniteTransition.animateFloat(
            initialValue = 0.35f,
            targetValue = 0.9f,
            animationSpec = infiniteRepeatable(
                animation = tween(500, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "waveBar3"
        )
        listOf(bar1, bar2, bar3)
    } else {
        listOf(0.42f, 0.72f, 0.42f)
    }

    Row(
        modifier = modifier
            .height(14.dp)
            .padding(horizontal = 5.dp, vertical = 2.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalAlignment = Alignment.Bottom
    ) {
        heights.forEach { fraction ->
            Box(
                modifier = Modifier
                    .width(2.5.dp)
                    .fillMaxHeight(fraction.coerceIn(0.2f, 1f))
                    .clip(RoundedCornerShape(1.5.dp))
                    .background(FvkColors.Accent)
            )
        }
    }
}