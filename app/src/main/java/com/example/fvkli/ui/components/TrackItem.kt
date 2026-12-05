package com.example.fvkli.ui.components

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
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
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.fvkli.models.Track
import com.example.fvkli.ui.components.common.SelectionCheckBadge
import com.example.fvkli.ui.theme.FvkColors
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.ui.unit.TextUnit
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.compositeOver

data class TrackAnchor(
    val x: Float = 0f,
    val y: Float = 0f,
    val widthPx: Int = 0
)

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun TrackItem(
    track: Track,
    isCurrent: Boolean,
    isPlaying: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    playlistLabel: String? = null,
    isGrid: Boolean = false,
    isSelected: Boolean = false,
    isHighlighted: Boolean = false,
    onLongClick: ((TrackAnchor) -> Unit)? = null,
    isElevated: Boolean = false
) {
    val haptic = LocalHapticFeedback.current
    var anchor by remember { mutableStateOf(TrackAnchor()) }

    val bgColor = when {
        isElevated -> FvkColors.SurfaceHighlight
        isCurrent -> FvkColors.Surface
        isGrid -> FvkColors.SurfaceCard
        else -> Color.Transparent
    }
    val badgeBorderColor = when {
        isElevated -> FvkColors.SurfaceHighlight
        isCurrent -> FvkColors.Surface
        isGrid -> FvkColors.SurfaceCard
        else -> FvkColors.Background
    }
    val highlightAlpha by animateFloatAsState(
        targetValue = if (isHighlighted) 1f else 0f,
        animationSpec = tween(
            durationMillis = if (isHighlighted) 260 else 650,
            easing = FastOutSlowInEasing
        ),
        label = "trackHighlight"
    )

    val surfaceColor = if (highlightAlpha > 0.001f) {
        Color.White.copy(alpha = 0.14f * highlightAlpha).compositeOver(bgColor)
    } else {
        bgColor
    }

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = surfaceColor,
        shadowElevation = if (isElevated) 14.dp else 0.dp,
        modifier = modifier
            .fillMaxWidth()
            .onGloballyPositioned { coords ->
                val pos = coords.positionInRoot()
                anchor = TrackAnchor(
                    x = pos.x,
                    y = pos.y,
                    widthPx = coords.size.width
                )
            }
    ) {
        val clickModifier = Modifier.combinedClickable(
            onClick = onClick,
            onLongClick = onLongClick?.let { callback ->
                {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    callback(anchor)
                }
            }
        )

        if (isGrid) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .then(clickModifier)
                    .padding(8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(1f)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .clip(RoundedCornerShape(10.dp))
                            .background(FvkColors.SurfaceItem),
                        contentAlignment = Alignment.Center
                    ) {
                        if (track.coverFile != null) {
                            AsyncImage(
                                model = track.coverFile,
                                contentDescription = "Cover",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Rounded.MusicNote,
                                contentDescription = null,
                                tint = Color.Gray,
                                modifier = Modifier.size(44.dp)
                            )
                        }

                        if (isCurrent && !isSelected) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.BottomEnd)
                                    .padding(8.dp)
                                    .size(30.dp)
                                    .clip(CircleShape)
                                    .background(Color.Black.copy(alpha = 0.72f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                    contentDescription = null,
                                    tint = FvkColors.Accent,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }

                    SelectionCheckBadge(
                        visible = isSelected,
                        borderColor = badgeBorderColor,
                        sizeDp = 26,
                        iconSizeDp = 16,
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .offset(x = 4.dp, y = 4.dp)
                    )
                }

                Spacer(modifier = Modifier.height(8.dp))

                Text(
                    text = track.title,
                    color = if (isCurrent) FvkColors.Accent else FvkColors.TextPrimary,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 14.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                TrackSubtitle(
                    artist = track.artist,
                    playlistLabel = playlistLabel,
                    fontSize = 12.sp,
                    maxPlaylistWidthDp = 76
                )
            }
        } else {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .then(clickModifier)
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (isCurrent) {
                    Icon(
                        imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                        contentDescription = null,
                        tint = FvkColors.Accent,
                        modifier = Modifier
                            .padding(end = 8.dp)
                            .size(20.dp)
                    )
                }

                Box(modifier = Modifier.size(46.dp)) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .clip(RoundedCornerShape(8.dp))
                            .background(FvkColors.SurfaceItem),
                        contentAlignment = Alignment.Center
                    ) {
                        if (track.coverFile != null) {
                            AsyncImage(
                                model = track.coverFile,
                                contentDescription = "Cover",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                        } else {
                            Icon(Icons.Rounded.MusicNote, contentDescription = null, tint = Color.Gray)
                        }
                    }

                    SelectionCheckBadge(
                        visible = isSelected,
                        borderColor = badgeBorderColor,
                        sizeDp = 21,
                        iconSizeDp = 13,
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .offset(x = 4.dp, y = 4.dp)
                    )
                }

                Spacer(modifier = Modifier.width(12.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = track.title,
                        color = if (isCurrent) FvkColors.Accent else FvkColors.TextPrimary,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 15.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    TrackSubtitle(
                        artist = track.artist,
                        playlistLabel = playlistLabel,
                        fontSize = 12.sp,
                        maxPlaylistWidthDp = 76
                    )
                }
            }
        }
    }
}

@Composable
private fun TrackSubtitle(
    artist: String,
    playlistLabel: String?,
    fontSize: TextUnit,
    maxPlaylistWidthDp: Int
) {
    if (playlistLabel.isNullOrBlank()) {
        Text(
            text = artist,
            color = FvkColors.TextSecondary,
            fontSize = fontSize,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        return
    }

    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth()
    ) {
        Text(
            text = artist,
            color = FvkColors.TextSecondary,
            fontSize = fontSize,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false)
        )
        Text(
            text = " · ",
            color = FvkColors.TextMuted,
            fontSize = fontSize,
            maxLines = 1
        )
        Icon(
            imageVector = Icons.AutoMirrored.Rounded.QueueMusic,
            contentDescription = null,
            tint = FvkColors.TextMuted,
            modifier = Modifier.size(if (fontSize.value >= 13f) 14.dp else 12.dp)
        )
        Spacer(modifier = Modifier.width(3.dp))
        Text(
            text = playlistLabel,
            color = FvkColors.TextMuted,
            fontSize = fontSize,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.widthIn(max = maxPlaylistWidthDp.dp)
        )
    }
}